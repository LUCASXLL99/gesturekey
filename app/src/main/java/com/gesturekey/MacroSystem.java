package com.gesturekey;

import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.inputmethod.InputConnection;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

final class MacroBinding {
    public static final class MacroAction {
        public final String type;
        public final String value;
        public MacroAction(String type, String value) {
            this.type  = type  != null ? type  : "text";
            this.value = value != null ? value : "";
        }
        @Override public String toString() { return "[" + type + ":" + value + "]"; }
    }

    public String            id;
    public String            name;
    public String            description;
    public boolean           enabled;
    public int[]             triggerSequence;
    public long              triggerWindowMs;
    public List<MacroAction> actions;

    public MacroBinding() {
        this.id = ""; this.name = "Nova macro"; this.description = ""; this.enabled = true;
        this.triggerSequence = new int[]{}; this.triggerWindowMs = 1800L;
        this.actions = new ArrayList<>();
    }

    public MacroBinding(String id, String name, String description, boolean enabled,
                        int[] triggerSequence, long triggerWindowMs, List<MacroAction> actions) {
        this.id              = id;
        this.name            = name;
        this.description     = description != null ? description : "";
        this.enabled         = enabled;
        this.triggerSequence = triggerSequence != null ? triggerSequence : new int[]{};
        this.triggerWindowMs = triggerWindowMs > 0 ? triggerWindowMs : 1800L;
        this.actions         = actions != null ? actions : new ArrayList<>();
    }

    public boolean isValid() {
        return !id.isEmpty() && triggerSequence.length >= 1
            && triggerSequence.length <= 6 && !actions.isEmpty();
    }

    public String triggerDescription() {
        if (triggerSequence.length == 0) return "(sem trigger)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < triggerSequence.length; i++) {
            if (i > 0) sb.append(" → ");
            sb.append(PalmHandTaskEngine.gestureIdToName(triggerSequence[i]));
        }
        return sb.toString();
    }

    public String actionsDescription() {
        if (actions.isEmpty()) return "(sem ações)";
        StringBuilder sb = new StringBuilder();
        for (MacroAction a : actions) {
            if (sb.length() > 0) sb.append("  ");
            switch (a.type) {
                case "text":    sb.append("\"").append(truncate(a.value, 20)).append("\""); break;
                case "command": sb.append("[").append(a.value).append("]"); break;
                case "wait":    sb.append("⏱").append(a.value).append("ms"); break;
                case "key":     sb.append("⌨").append(a.value); break;
                case "layer":   sb.append("◈").append(a.value); break;
                default:        sb.append(a.type).append(":").append(truncate(a.value, 10));
            }
        }
        return sb.toString();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    @Override public String toString() {
        return "MacroBinding{id=" + id + ", trigger=" + triggerDescription()
            + ", actions=" + actions.size() + ", enabled=" + enabled + "}";
    }
}

class MacroConfig {
    private static final String TAG           = "MacroConfig";
    private static final String ASSET_NAME    = "macros.json";
    private static final String USER_OVERRIDE = "macros_user.json";

    private static List<MacroBinding> cachedMacros = null;

    public static synchronized List<MacroBinding> load(Context ctx) {
        if (cachedMacros == null) {
            cachedMacros = loadInternal(ctx);
            Log.i(TAG, "load(): " + cachedMacros.size() + " macros");
        }
        return new ArrayList<>(cachedMacros);
    }

    public static synchronized void reload(Context ctx) { cachedMacros = null; }

    public static synchronized boolean save(Context ctx, List<MacroBinding> macros) {
        try {
            JSONObject root = new JSONObject(); root.put("_version", 1);
            JSONArray arr = new JSONArray();
            for (MacroBinding m : macros) arr.put(toJson(m));
            root.put("macros", arr);
            File f = new File(ctx.getFilesDir(), USER_OVERRIDE);
            FileWriter fw = new FileWriter(f);
            fw.write(root.toString(2)); fw.flush(); fw.close();
            cachedMacros = new ArrayList<>(macros);
            return true;
        } catch (Exception e) { Log.e(TAG, "save: " + e.getMessage()); return false; }
    }

    private static List<MacroBinding> loadInternal(Context ctx) {
        File userFile = new File(ctx.getFilesDir(), USER_OVERRIDE);
        if (userFile.exists()) {
            try { return parseJson(readFile(userFile)); }
            catch (Exception e) { Log.w(TAG, "user json corrompido: " + e.getMessage()); }
        }
        try { return parseJson(readAsset(ctx, ASSET_NAME)); }
        catch (Exception e) { Log.w(TAG, ASSET_NAME + " não encontrado: " + e.getMessage()); }
        return new ArrayList<>();
    }

    private static List<MacroBinding> parseJson(String json) throws JSONException {
        List<MacroBinding> result = new ArrayList<>();
        JSONObject root = new JSONObject(json);
        JSONArray arr = root.optJSONArray("macros");
        if (arr == null) return result;
        for (int i = 0; i < arr.length(); i++) {
            try { result.add(fromJson(arr.getJSONObject(i))); }
            catch (Exception e) { Log.w(TAG, "Macro " + i + " inválida: " + e.getMessage()); }
        }
        return result;
    }

    private static MacroBinding fromJson(JSONObject o) throws JSONException {
        MacroBinding m = new MacroBinding();
        m.id = o.optString("id", "macro_" + System.currentTimeMillis());
        m.name = o.optString("name", "Sem nome");
        m.description = o.optString("description", "");
        m.enabled = o.optBoolean("enabled", true);
        m.triggerWindowMs = o.optLong("trigger_window_ms", 1800L);
        JSONArray seq = o.optJSONArray("trigger_sequence");
        if (seq != null) {
            m.triggerSequence = new int[seq.length()];
            for (int j = 0; j < seq.length(); j++) m.triggerSequence[j] = seq.getInt(j);
        }
        JSONArray acts = o.optJSONArray("actions");
        if (acts != null) {
            for (int j = 0; j < acts.length(); j++) {
                JSONObject a = acts.getJSONObject(j);
                m.actions.add(new MacroBinding.MacroAction(a.optString("type","text"), a.optString("value","")));
            }
        }
        return m;
    }

    static JSONObject toJson(MacroBinding m) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", m.id); o.put("name", m.name); o.put("description", m.description);
        o.put("enabled", m.enabled); o.put("trigger_window_ms", m.triggerWindowMs);
        JSONArray seq = new JSONArray();
        for (int id : m.triggerSequence) seq.put(id);
        o.put("trigger_sequence", seq);
        JSONArray acts = new JSONArray();
        for (MacroBinding.MacroAction a : m.actions) {
            JSONObject ao = new JSONObject(); ao.put("type", a.type); ao.put("value", a.value); acts.put(ao);
        }
        o.put("actions", acts);
        return o;
    }

    private static String readFile(File f) throws IOException {
        BufferedReader br = new BufferedReader(new FileReader(f));
        StringBuilder sb = new StringBuilder(); String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close(); return sb.toString();
    }

    private static String readAsset(Context ctx, String name) throws IOException {
        InputStream is = ctx.getAssets().open(name);
        byte[] buf = new byte[is.available()]; is.read(buf); is.close();
        return new String(buf, StandardCharsets.UTF_8);
    }
}

class MacroEngine {
    private static final String TAG          = "MacroEngine";
    private static final int    HISTORY_SIZE = 8;

    private final Context                   context;
    private final Handler                   handler;
    private final GestureDispatcher.UICallback callback;

    private final int[]  histGesture   = new int[HISTORY_SIZE];
    private final long[] histTimestamp = new long[HISTORY_SIZE];
    private int          histHead      = 0;
    private int          histCount     = 0;

    private List<MacroBinding> macros = new ArrayList<>();

    public interface MacroListener {
        void onMacroFired(MacroBinding macro);
        void onMacroProgress(String macroName, int stepsCompleted, int stepsTotal);
    }
    private MacroListener macroListener;

    public MacroEngine(Context context, Handler handler, GestureDispatcher.UICallback callback) {
        this.context = context; this.handler = handler; this.callback = callback;
    }

    public void setMacroListener(MacroListener l) { this.macroListener = l; }

    public void reloadMacros() {
        MacroConfig.reload(context);
        List<MacroBinding> all = MacroConfig.load(context);
        List<MacroBinding> enabled = new ArrayList<>();
        for (MacroBinding m : all) if (m.enabled && m.isValid()) enabled.add(m);
        Collections.sort(enabled, (a, b) -> b.triggerSequence.length - a.triggerSequence.length);
        macros = enabled;
        Log.i(TAG, "Macros recarregadas: " + macros.size());
    }

    public void initialize() { reloadMacros(); }

    public boolean onStableGesture(int gestureId) {
        if (macros.isEmpty()) return false;
        histGesture[histHead]   = gestureId;
        histTimestamp[histHead] = SystemClock.elapsedRealtime();
        histHead = (histHead + 1) % HISTORY_SIZE;
        if (histCount < HISTORY_SIZE) histCount++;

        for (MacroBinding macro : macros) {
            if (histCount < macro.triggerSequence.length) continue;
            if (matchesSequence(macro)) {
                clearHistory(); executeMacro(macro);
                if (macroListener != null) macroListener.onMacroFired(macro);
                return true;
            }
        }
        notifyProgress();
        return false;
    }

    private boolean matchesSequence(MacroBinding macro) {
        int seqLen = macro.triggerSequence.length;
        int tail = (histHead - 1 + HISTORY_SIZE) % HISTORY_SIZE;
        for (int i = seqLen - 1; i >= 0; i--) {
            int bufIdx = (tail - (seqLen - 1 - i) + HISTORY_SIZE) % HISTORY_SIZE;
            if (histGesture[bufIdx] != macro.triggerSequence[i]) return false;
        }
        int firstIdx = (tail - (seqLen - 1) + HISTORY_SIZE) % HISTORY_SIZE;
        return (histTimestamp[tail] - histTimestamp[firstIdx]) <= macro.triggerWindowMs;
    }

    private void notifyProgress() {
        if (macroListener == null) return;
        for (MacroBinding macro : macros) {
            int seqLen = macro.triggerSequence.length;
            if (seqLen < 2 || histCount < 1) continue;
            int matched = 0, tail = (histHead - 1 + HISTORY_SIZE) % HISTORY_SIZE;
            for (int i = seqLen - 1; i > 0; i--) {
                int depth = seqLen - 1 - i;
                if (depth >= histCount) break;
                int bufIdx = (tail - depth + HISTORY_SIZE) % HISTORY_SIZE;
                if (histGesture[bufIdx] == macro.triggerSequence[i]) matched++;
                else break;
            }
            if (matched > 0) { macroListener.onMacroProgress(macro.name, matched, seqLen); break; }
        }
    }

    private void clearHistory() { histHead = 0; histCount = 0; }

    private void executeMacro(MacroBinding macro) {
        long cumulativeDelay = 50L;
        for (MacroBinding.MacroAction action : macro.actions) {
            final String type = action.type, value = action.value;
            final long delay = cumulativeDelay;
            if ("wait".equals(type)) {
                try { cumulativeDelay += Long.parseLong(value.trim()); }
                catch (NumberFormatException e) { cumulativeDelay += 100L; }
            } else {
                handler.postDelayed(() -> executeAction(type, value), delay);
                cumulativeDelay += 16L;
            }
        }
    }

    private void executeAction(String type, String value) {
        InputConnection ic = callback.getInputConnection();
        switch (type) {
            case "text":    if (ic != null) ic.commitText(resolveValue(value), 1); break;
            case "command": executeCommand(value, ic); break;
            case "key":     sendKeycode(value, ic); break;
        }
    }

    private String resolveValue(String value) {
        if (value == null) return "";
        if (value.contains("{{DATE}}"))
            value = value.replace("{{DATE}}", new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date()));
        if (value.contains("{{TIME}}"))
            value = value.replace("{{TIME}}", new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        if (value.contains("{{CLIPBOARD}}")) {
            ClipboardManager cm = (ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE);
            String clip = "";
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).getText();
                if (cs != null) clip = cs.toString();
            }
            value = value.replace("{{CLIPBOARD}}", clip);
        }
        return value;
    }

    private void executeCommand(String cmd, InputConnection ic) {
        if (ic == null) return;
        switch (cmd.toUpperCase()) {
            case "ENTER":       callback.sendEditorEnterAction(); break;
            case "BACKSPACE":   ic.deleteSurroundingText(1, 0); break;
            case "SPACE":       ic.commitText(" ", 1); break;
            case "SELECT_ALL":  ic.performContextMenuAction(android.R.id.selectAll); break;
            case "COPY":        ic.performContextMenuAction(android.R.id.copy); break;
            case "PASTE":       ic.performContextMenuAction(android.R.id.paste); break;
            case "CUT":         ic.performContextMenuAction(android.R.id.cut); break;
            case "CURSOR_END":
                ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END));
                ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MOVE_END)); break;
            case "CURSOR_HOME":
                ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_HOME));
                ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MOVE_HOME)); break;
            case "TAB":
                ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB));
                ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_TAB)); break;
            default: Log.w(TAG, "Comando desconhecido: " + cmd);
        }
    }

    private void sendKeycode(String keycodeName, InputConnection ic) {
        if (ic == null) return;
        try {
            String fieldName = keycodeName.startsWith("KEYCODE_") ? keycodeName : "KEYCODE_" + keycodeName;
            int code = KeyEvent.class.getField(fieldName).getInt(null);
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   code));
        } catch (Exception e) { Log.w(TAG, "Keycode inválido: " + keycodeName); }
    }

    public List<MacroBinding> getAllMacros() { return MacroConfig.load(context); }
    public void reset() { clearHistory(); }
}
