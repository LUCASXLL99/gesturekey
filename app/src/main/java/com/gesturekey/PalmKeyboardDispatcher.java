package com.gesturekey;

import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.inputmethod.InputConnection;

import static com.gesturekey.GestureBinding.GestureAction;
import static com.gesturekey.GestureBinding.Layer;

public class PalmKeyboardDispatcher {
    private static final String TAG = "PalmKeyboardDispatcher";

    private static final long COMMIT_MIN_GAP_MS = 18L;

    private static final long DOUBLE_TAP_MS = 450L;

    public interface UICallback {
        InputConnection getInputConnection();
        void sendEditorEnterAction();
        void onLayerChanged(Layer layer);
        void onPalmKeyFired();
    }

    public interface OverlayCallback {
        void onDwellProgress(int zoneId, float progress);
        void onZoneConfirmed(int zoneId);
    }

    private final UICallback              uiCallback;
    private final Handler                 handlerMain;
    private final PalmKeyboardLayout      layout;
    private       OverlayCallback         overlayCallback;

    private long dwellMs;
    private long guardMs;

    private int     dwellZoneId  = PalmZoneDetector.ActiveZone.NO_ZONE;
    private long    dwellStartMs = 0L;
    private boolean dwellFired   = false;

    private long lastFireMs   = 0L;
    private long lastCommitMs = 0L;

    private Layer currentLayer    = Layer.BASE;
    private long  lastShiftFireMs = 0L;

    private volatile boolean destroyed = false;

    public PalmKeyboardDispatcher(UICallback uiCallback, Handler handlerMain,
                                  PalmKeyboardLayout layout,
                                  android.content.Context ctx) {
        this.uiCallback  = uiCallback;
        this.handlerMain = handlerMain;
        this.layout      = layout;
        loadConfig(ctx);
        Log.d(TAG, "PalmKeyboardDispatcher pronto | dwell=" + dwellMs
                + "ms guard=" + guardMs + "ms");
    }

    public void setOverlayCallback(OverlayCallback cb) {
        this.overlayCallback = cb;
    }

    public void markDestroyed() {
        destroyed = true;
    }

    public Layer getCurrentLayer() {
        return currentLayer;
    }

    public void syncLayer(Layer layer) {
        currentLayer = (layer != null) ? layer : Layer.BASE;
    }

    public float getCurrentDwellProgress() {
        if (dwellZoneId == PalmZoneDetector.ActiveZone.NO_ZONE || dwellFired) return 0f;
        if (dwellMs <= 0) return 0f;
        long elapsed = SystemClock.uptimeMillis() - dwellStartMs;
        return Math.min(1f, (float) elapsed / dwellMs);
    }

    public void setLayer(Layer layer) {
        if (currentLayer != layer) {
            currentLayer = layer;
            final Layer l = layer;
            handlerMain.post(() -> uiCallback.onLayerChanged(l));
        }
    }

    public void reloadConfig(android.content.Context ctx) {
        loadConfig(ctx);
        Log.d(TAG, "reloadConfig: dwell=" + dwellMs + "ms guard=" + guardMs + "ms");
    }

    public void onFrame(PalmZoneDetector.ActiveZone zone) {
        if (destroyed) return;

        if (zone == null || !zone.hasZone()) {
            if (dwellZoneId != PalmZoneDetector.ActiveZone.NO_ZONE) {
                resetDwell();
            }
            return;
        }

        long now = SystemClock.uptimeMillis();

        long sinceLastFire = now - lastFireMs;
        if (sinceLastFire < guardMs) {
            float guardProgress = -(sinceLastFire / (float) guardMs);
            notifyProgress(zone.zoneId, guardProgress);
            if (zone.zoneId != dwellZoneId) resetDwell();
            return;
        }

        if (zone.zoneId != dwellZoneId) {
            dwellZoneId  = zone.zoneId;
            dwellStartMs = now;
            dwellFired   = false;
            notifyProgress(dwellZoneId, 0f);
            return;
        }

        long  elapsed  = now - dwellStartMs;
        float progress = (dwellMs > 0) ? Math.min(1f, (float) elapsed / dwellMs) : 1f;
        notifyProgress(dwellZoneId, progress);

        if (dwellFired) return;
        if (elapsed < dwellMs) return;

        dwellFired = true;
        lastFireMs = now;

        final int firedZoneId = dwellZoneId;
        PalmKeyboardLayout.PalmZone zone_ = layout.getZone(firedZoneId);
        if (zone_ == null) return;

        GestureAction action = zone_.actionFor(currentLayer);
        Log.d(TAG, "FIRE zone=" + firedZoneId
                + " [" + zone_.labelFor(currentLayer) + "]"
                + " layer=" + currentLayer.name()
                + " action=" + action.type);

        executeAction(action);

        notifyConfirmed(firedZoneId);

        handlerMain.post(uiCallback::onPalmKeyFired);
    }

    private void executeAction(GestureAction action) {
        if (action == null || action.type == GestureAction.Type.NONE) return;

        InputConnection ic = uiCallback.getInputConnection();

        switch (action.type) {
            case CHAR: {
                char ch = action.ch;
                if (currentLayer == Layer.SHIFT || currentLayer == Layer.CAPS) {
                    ch = Character.toUpperCase(ch);
                    if (currentLayer == Layer.SHIFT) applyLayer(Layer.BASE);
                }
                commitSafe(ic, String.valueOf(ch));
                break;
            }
            case SPACE:     commitSafe(ic, " "); break;
            case BACKSPACE: if (ic != null) ic.deleteSurroundingText(1, 0); break;
            case ENTER:     handlerMain.post(uiCallback::sendEditorEnterAction); break;

            case LAYER_SHIFT: {
                long now = SystemClock.uptimeMillis();
                if (currentLayer == Layer.CAPS) {
                    applyLayer(Layer.BASE);
                } else if (currentLayer == Layer.SHIFT
                        && (now - lastShiftFireMs) < DOUBLE_TAP_MS) {
                    applyLayer(Layer.CAPS);
                } else {
                    applyLayer(Layer.SHIFT);
                }
                lastShiftFireMs = now;
                break;
            }
            case LAYER_CAPS:
                applyLayer(currentLayer == Layer.CAPS ? Layer.BASE : Layer.CAPS);
                break;
            case LAYER_NUM:
                applyLayer(currentLayer == Layer.NUM  ? Layer.BASE : Layer.NUM);
                break;
            case LAYER_SYM:
                applyLayer(currentLayer == Layer.SYM  ? Layer.BASE : Layer.SYM);
                break;
            case LAYER_BASE:
                applyLayer(Layer.BASE);
                break;

            default:
                Log.w(TAG, "Ação não suportada no modo palma: " + action.type);
                break;
        }
    }

    private void applyLayer(Layer l) {
        currentLayer = l;

        handlerMain.post(() -> uiCallback.onLayerChanged(l));
    }

    private void resetDwell() {
        dwellZoneId  = PalmZoneDetector.ActiveZone.NO_ZONE;
        dwellFired   = false;
        dwellStartMs = 0L;
        notifyProgress(PalmZoneDetector.ActiveZone.NO_ZONE, 0f);
    }

    private void notifyProgress(int zoneId, float progress) {
        if (overlayCallback == null) return;
        final int   z = zoneId;
        final float p = progress;
        handlerMain.post(() -> {
            if (!destroyed && overlayCallback != null)
                overlayCallback.onDwellProgress(z, p);
        });
    }

    private void notifyConfirmed(int zoneId) {
        if (overlayCallback == null) return;
        final int z = zoneId;
        handlerMain.post(() -> {
            if (!destroyed && overlayCallback != null)
                overlayCallback.onZoneConfirmed(z);
        });
    }

    private void commitSafe(InputConnection ic, String text) {
        if (ic == null) return;
        long now = SystemClock.uptimeMillis();
        long gap = now - lastCommitMs;
        if (gap >= COMMIT_MIN_GAP_MS) {
            lastCommitMs = now;
            ic.commitText(text, 1);
        } else {
            long delay = COMMIT_MIN_GAP_MS - gap;
            handlerMain.postDelayed(() -> {
                if (destroyed) return;
                InputConnection ic2 = uiCallback.getInputConnection();
                if (ic2 != null) {
                    lastCommitMs = SystemClock.uptimeMillis();
                    ic2.commitText(text, 1);
                }
            }, delay);
        }
    }

    private void loadConfig(android.content.Context ctx) {
        dwellMs = GestureKeySettings.getDwellDelayMs(ctx);
        guardMs = GestureConfig.getGuardMs();
    }
}
