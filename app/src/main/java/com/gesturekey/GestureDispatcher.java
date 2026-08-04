package com.gesturekey;

import static com.gesturekey.GestureBinding.GestureAction;
import static com.gesturekey.GestureBinding.GestureAction.Type.BACKSPACE;
import static com.gesturekey.GestureBinding.GestureAction.Type.NONE;
import static com.gesturekey.GestureBinding.Layer;
import static com.gesturekey.GestureBinding.Tier;

import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.inputmethod.InputConnection;

public final class GestureDispatcher {
    private static final String TAG = "GestureDispatcher";

    private long dwellControlMs = 0L;
    private long dwellCommandMs = 180L;
    private long dwellModeMs    = 280L;
    private long dwellCharMs    = 220L;
    private long guardMs        = 350L;

    private static final float MIN_CONF_CONTROL = 0.55f;
    private static final float MIN_CONF_COMMAND = 0.65f;
    private static final float MIN_CONF_MODE    = 0.70f;
    private static final float MIN_CONF_CHAR    = 0.65f;

    private static final float APEX_DWELL_FULL      = 0.65f;
    private static final float APEX_DWELL_MAX_EXT   = 0.30f;

    private static final float INTENT_LOW_THRESHOLD = 0.40f;
    private static final float INTENT_DWELL_FACTOR  = 1.40f;

    private static final long  CONTROL_RPT_MS  = 120L;
    private static final long  DOUBLE_TAP_MS   = 450L;
    private static final long  COMMIT_MIN_GAP  = 18L;

    public interface UICallback {
        InputConnection getInputConnection();
        void sendEditorEnterAction();
        void onLayerChanged(Layer layer);
        void onCommandFired(String name);
        void onGestureDisplayUpdate(String text);
        void onDwellProgress(float progress, String gestureName);
    }

    private final UICallback         callback;
    private final Handler            handler;
    private final PerformanceMonitor monitor;
    private final MotionTrackers.PointHistoryTracker tracker;

    private MacroEngine macroEngine  = null;
    private GestureProcessor processor = null;

    private volatile GestureBinding[] bindings;
    private volatile long             bindingsVersion = -1;

    private Layer currentLayer    = Layer.BASE;
    private long  lastShiftFireMs = 0L;

    private int     dwellGestureId = -1;
    private long    dwellStartMs   = 0L;
    private boolean dwellFired     = false;

    private long lastFireMs = 0L;

    private int      heldGestureId = -1;
    private Runnable repeatTask    = null;

    private int      controlGestureId = -1;
    private Runnable cursorRepeatTask = null;
    private boolean  selectMode       = false;

    private long lastCommitMs = 0L;

    private float[][] lastLandmarks = null;

    private volatile boolean destroyed = false;

    public GestureDispatcher(UICallback callback, Handler handler,
                             PerformanceMonitor monitor,
                             android.content.Context ctx) {
        this.callback = callback;
        this.handler  = handler;
        this.monitor  = monitor;
        this.tracker  = new MotionTrackers.PointHistoryTracker();
        loadConfig(ctx);
    }

    public void setMacroEngine(MacroEngine e)        { macroEngine = e; }
    public void setProcessor(GestureProcessor p)     { processor = p; }
    public void markDestroyed()                      { destroyed = true; }

    public void onFrame(GestureProcessor.ProcessedFrame pf) {
        if (destroyed) return;

        if (!pf.handPresent) {
            handleHandAbsent();
            updateDisplay(pf);
            return;
        }

        if (pf.landmarks != null) {
            tracker.update(pf.landmarks);
            lastLandmarks = pf.landmarks;
        }

        if (isControlId(pf.gestureId)) {
            handleControlTier(pf);
            updateDisplay(pf);
            return;
        }

        if (!pf.stable || pf.gestureId < 0) {
            stopCursorRepeat();
            if (pf.gestureId != dwellGestureId) resetDwell();
            updateDisplay(pf);
            return;
        }

        GestureBinding binding = getBinding(pf.gestureId);
        if (binding == null) { resetDwell(); return; }

        if (binding.tier == Tier.CONTROL) {
            handleControlTier(pf);
            updateDisplay(pf);
            return;
        }

        if (pf.confidence < minConfFor(binding.tier)) {
            if (pf.gestureId != dwellGestureId) resetDwell();
            callback.onDwellProgress(0f, "");
            updateDisplay(pf);
            return;
        }

        long now = SystemClock.uptimeMillis();
        long sinceLastFire = now - lastFireMs;
        if (sinceLastFire < guardMs) {
            callback.onDwellProgress(-(sinceLastFire / (float) guardMs), "guard");
            if (pf.gestureId != dwellGestureId) resetDwell();
            updateDisplay(pf);
            return;
        }

        if (pf.gestureId != dwellGestureId) {
            dwellGestureId = pf.gestureId;
            dwellStartMs   = now;
            dwellFired     = false;
        }

        long dwellReq = dwellFor(binding.tier);

        if (pf.apexProbability > 0f && pf.apexProbability < APEX_DWELL_FULL) {
            float deficit = 1f - pf.apexProbability / APEX_DWELL_FULL;
            dwellReq = (long) (dwellReq * (1f + deficit * APEX_DWELL_MAX_EXT));
        }

        if (pf.tipSnapshot != null
                && pf.tipSnapshot.intentScore > 0f
                && pf.tipSnapshot.intentScore < INTENT_LOW_THRESHOLD) {
            dwellReq = (long) (dwellReq * INTENT_DWELL_FACTOR);
        }

        long  elapsed  = now - dwellStartMs;
        float progress = dwellReq > 0 ? Math.min(1f, (float) elapsed / dwellReq) : 1f;
        callback.onDwellProgress(progress,
                PalmHandTaskEngine.gestureIdToName(pf.gestureId));

        updateDisplay(pf);
        if (dwellFired) return;
        if (elapsed < dwellReq) return;

        dwellFired = true;
        lastFireMs = now;
        monitor.onGestureDispatched(pf.gestureId);
        LocalGestureLog.log(PalmHandTaskEngine.gestureIdToName(pf.gestureId));

        if (processor != null) processor.confirmHmmApex(pf.gestureId);

        if (macroEngine != null && macroEngine.onStableGesture(pf.gestureId)) {
            callback.onCommandFired("MACRO");
            return;
        }

        switch (binding.tier) {
            case COMMAND: handleCommandTier(binding, pf.gestureId); break;
            case MODE:    handleModeTier(binding);    break;
            case CHAR:    handleCharTier(binding);    break;
        }
    }

    public void onLowQualityFrame(float[][] landmarks) {
        if (destroyed) return;
        lastLandmarks = landmarks;
        stopCursorRepeat();
    }

    public void recordCorrection(int correctId) {
        if (processor != null && lastLandmarks != null) {
            processor.recordCorrection(lastLandmarks, heldGestureId, correctId);
        }
    }

    private void handleControlTier(GestureProcessor.ProcessedFrame pf) {
        boolean active = isControlId(pf.gestureId)
                && pf.stable
                && pf.confidence >= MIN_CONF_CONTROL;

        if (!active) {
            if (controlGestureId >= 0) stopCursorRepeat();
            return;
        }

        selectMode       = (pf.gestureId == 9);
        controlGestureId = pf.gestureId;

        MotionTrackers.PointHistoryTracker.Movement mv = tracker.getMovement();
        if (!mv.active) return;

        if (cursorRepeatTask == null) {
            fireCursorEvent(mv.direction);
            scheduleCursorRepeat(mv);
        }
    }

    private void fireCursorEvent(MotionTrackers.PointHistoryTracker.Direction dir) {
        InputConnection ic = callback.getInputConnection();
        if (ic == null) return;
        int kc;
        switch (dir) {
            case UP:    kc = KeyEvent.KEYCODE_DPAD_UP;    break;
            case DOWN:  kc = KeyEvent.KEYCODE_DPAD_DOWN;  break;
            case LEFT:  kc = KeyEvent.KEYCODE_DPAD_LEFT;  break;
            case RIGHT: kc = KeyEvent.KEYCODE_DPAD_RIGHT; break;
            default: return;
        }
        long t = SystemClock.uptimeMillis();
        if (selectMode) {
            ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0));
            ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, kc, 0, KeyEvent.META_SHIFT_ON));
            ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP,   kc, 0, KeyEvent.META_SHIFT_ON));
            ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_SHIFT_LEFT, 0));
        } else {
            ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, kc, 0));
            ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP,   kc, 0));
        }
        callback.onCommandFired(selectMode ? "SEL_" + dir : "CUR_" + dir);
    }

    private void scheduleCursorRepeat(MotionTrackers.PointHistoryTracker.Movement mv) {
        long rate = mv.velocity > 0.7f ? CONTROL_RPT_MS / 2 : CONTROL_RPT_MS;
        cursorRepeatTask = () -> {
            if (destroyed) { cursorRepeatTask = null; return; }
            MotionTrackers.PointHistoryTracker.Movement cur = tracker.getMovement();
            if (cur.active && controlGestureId >= 0) {
                fireCursorEvent(cur.direction);
                handler.postDelayed(cursorRepeatTask, rate);
            } else {
                cursorRepeatTask = null;
            }
        };
        handler.postDelayed(cursorRepeatTask, rate);
    }

    private void stopCursorRepeat() {
        if (cursorRepeatTask != null) {
            handler.removeCallbacks(cursorRepeatTask);
            cursorRepeatTask = null;
        }
        controlGestureId = -1;
        tracker.reset();
    }

    private void handleCommandTier(GestureBinding binding, int gestureId) {
        if (gestureId == heldGestureId) return;
        cancelRepeat();
        heldGestureId = gestureId;

        GestureAction action = binding.actionFor(currentLayer);
        executeAction(action);
        callback.onCommandFired(action.type.name());
        scheduleRepeat(binding, gestureId);
    }

    private void scheduleRepeat(GestureBinding binding, int gestureId) {
        cancelRepeat();
        GestureAction action = binding.actionFor(currentLayer);
        repeatTask = new Runnable() {
            @Override public void run() {
                if (destroyed) { cancelRepeat(); return; }

                if (dwellGestureId != gestureId || !dwellFired) { cancelRepeat(); return; }
                executeAction(action);
                handler.postDelayed(this, binding.repeatRateMs);
            }
        };
        handler.postDelayed(repeatTask, binding.holdDelayMs);
    }

    private void cancelRepeat() {
        if (repeatTask != null) { handler.removeCallbacks(repeatTask); repeatTask = null; }
        heldGestureId = -1;
    }

    private void handleModeTier(GestureBinding binding) {
        executeAction(binding.actionFor(currentLayer));
        callback.onCommandFired("MODE");
    }

    private void handleCharTier(GestureBinding binding) {
        cancelRepeat();
        executeAction(binding.actionFor(currentLayer));
        callback.onCommandFired("CHAR");
    }

    private void executeAction(GestureAction action) {
        if (action == null || action.type == NONE) return;
        InputConnection ic = callback.getInputConnection();

        switch (action.type) {
            case CHAR: {
                if (ic == null) return;
                char ch = action.ch;
                if (currentLayer == Layer.SHIFT || currentLayer == Layer.CAPS) {
                    ch = Character.toUpperCase(ch);
                    if (currentLayer == Layer.SHIFT) setLayer(Layer.BASE);
                }
                commitSafe(ic, String.valueOf(ch));
                break;
            }
            case SPACE:       if (ic != null) commitSafe(ic, " "); break;
            case BACKSPACE:   if (ic != null) ic.deleteSurroundingText(1, 0); break;
            case ENTER: callback.sendEditorEnterAction(); break;
            case CURSOR_UP:    fireCursorEvent(MotionTrackers.PointHistoryTracker.Direction.UP);    break;
            case CURSOR_DOWN:  fireCursorEvent(MotionTrackers.PointHistoryTracker.Direction.DOWN);  break;
            case CURSOR_LEFT:  fireCursorEvent(MotionTrackers.PointHistoryTracker.Direction.LEFT);  break;
            case CURSOR_RIGHT: fireCursorEvent(MotionTrackers.PointHistoryTracker.Direction.RIGHT); break;
            case SELECT_LEFT: {
                boolean s = selectMode; selectMode = true;
                fireCursorEvent(MotionTrackers.PointHistoryTracker.Direction.LEFT);
                selectMode = s; break;
            }
            case SELECT_RIGHT: {
                boolean s = selectMode; selectMode = true;
                fireCursorEvent(MotionTrackers.PointHistoryTracker.Direction.RIGHT);
                selectMode = s; break;
            }
            case SELECT_ALL: sendCtrl(ic, KeyEvent.KEYCODE_A); break;
            case COPY:        sendCtrl(ic, KeyEvent.KEYCODE_C); break;
            case PASTE:       sendCtrl(ic, KeyEvent.KEYCODE_V); break;
            case LAYER_SHIFT: {
                long now = SystemClock.uptimeMillis();
                if (currentLayer == Layer.CAPS) setLayer(Layer.BASE);
                else if (currentLayer == Layer.SHIFT && (now - lastShiftFireMs) < DOUBLE_TAP_MS)
                    setLayer(Layer.CAPS);
                else setLayer(Layer.SHIFT);
                lastShiftFireMs = now;
                break;
            }
            case LAYER_CAPS: setLayer(currentLayer == Layer.CAPS ? Layer.BASE : Layer.CAPS); break;
            case LAYER_NUM:  setLayer(currentLayer == Layer.NUM  ? Layer.BASE : Layer.NUM);  break;
            case LAYER_SYM:  setLayer(currentLayer == Layer.SYM  ? Layer.BASE : Layer.SYM);  break;
            case LAYER_BASE: setLayer(Layer.BASE); break;
        }
    }

    private void sendCtrl(InputConnection ic, int keycode) {
        if (ic == null) return;
        long t = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, keycode, 0, KeyEvent.META_CTRL_ON));
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP,   keycode, 0, KeyEvent.META_CTRL_ON));
    }

    private void commitSafe(InputConnection ic, String text) {
        long now = SystemClock.uptimeMillis();
        long gap = now - lastCommitMs;
        if (gap >= COMMIT_MIN_GAP) {
            lastCommitMs = now;
            ic.commitText(text, 1);
        } else {
            long delay = COMMIT_MIN_GAP - gap;
            handler.postDelayed(() -> {
                if (destroyed) return;
                InputConnection ic2 = callback.getInputConnection();
                if (ic2 != null) { lastCommitMs = SystemClock.uptimeMillis(); ic2.commitText(text, 1); }
            }, delay);
        }
    }

    private void resetDwell() {
        dwellGestureId = -1;
        dwellFired     = false;
        dwellStartMs   = 0L;
        callback.onDwellProgress(0f, "");
    }

    private void handleHandAbsent() {
        lastLandmarks = null;
        stopCursorRepeat();
        cancelRepeat();
        resetDwell();
        tracker.reset();
    }

    private void setLayer(Layer l) {
        if (currentLayer != l) { currentLayer = l; callback.onLayerChanged(l); }
    }

    private void updateDisplay(GestureProcessor.ProcessedFrame pf) {
        if (!pf.handPresent) { callback.onGestureDisplayUpdate("Sem mão"); return; }
        String name  = pf.gestureId >= 0
                ? PalmHandTaskEngine.gestureIdToName(pf.gestureId) : "—";
        String layer = "[" + currentLayer.name().charAt(0) + "]";
        String mark  = pf.stable ? " ✓" : "";
        String dyn   = pf.isDynamic ? " DTW" : "";
        String src   = pf.source.name().substring(0, Math.min(pf.source.name().length(), 1));
        callback.onGestureDisplayUpdate(
                layer + " " + name + mark + dyn
                        + "[" + src + "]"
                        + String.format(" %.0f%%", pf.confidence * 100));
    }

    private long dwellFor(Tier t) {
        switch (t) {
            case CONTROL: return dwellControlMs;
            case COMMAND: return dwellCommandMs;
            case MODE:    return dwellModeMs;
            default:      return dwellCharMs;
        }
    }

    private float minConfFor(Tier t) {
        switch (t) {
            case CONTROL: return MIN_CONF_CONTROL;
            case COMMAND: return MIN_CONF_COMMAND;
            case MODE:    return MIN_CONF_MODE;
            default:      return MIN_CONF_CHAR;
        }
    }

    private GestureBinding getBinding(int id) {
        if (bindings == null || id < 0 || id >= bindings.length) return null;
        return bindings[id];
    }

    private boolean isControlId(int id) {
        GestureBinding b = getBinding(id);
        return b != null && b.tier == Tier.CONTROL;
    }

    private void loadConfig(android.content.Context ctx) {
        bindings        = GestureConfig.load(ctx);
        bindingsVersion = GestureConfig.getCacheVersion();
        dwellCharMs    = GestureConfig.getDwellChar();
        dwellCommandMs = GestureConfig.getDwellCommand();
        dwellModeMs    = GestureConfig.getDwellMode();
        guardMs        = GestureConfig.getGuardMs();
    }

    public void reloadConfig(android.content.Context ctx) {
        GestureConfig.reload(ctx);
        loadConfig(ctx);
        reset();
    }

    public void reset() {
        handleHandAbsent();
        setLayer(Layer.BASE);
        lastShiftFireMs = 0L;
        lastFireMs      = 0L;
        lastCommitMs    = 0L;
    }

    public Layer getCurrentLayer()   { return currentLayer; }
    public int   getDwellGestureId() { return dwellGestureId; }

    public void syncLayer(Layer l) { currentLayer = l; }

    public void suppressNextFire() {
        dwellGestureId = -1;
        dwellFired     = false;
        dwellStartMs   = 0L;
        lastFireMs     = SystemClock.uptimeMillis();
        callback.onDwellProgress(0f, "");
    }
}
