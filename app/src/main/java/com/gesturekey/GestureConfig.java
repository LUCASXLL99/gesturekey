package com.gesturekey;

import static com.gesturekey.GestureBinding.Builder;
import static com.gesturekey.GestureBinding.GestureAction;
import static com.gesturekey.GestureBinding.GestureAction.Type.BACKSPACE;
import static com.gesturekey.GestureBinding.GestureAction.Type.COPY;
import static com.gesturekey.GestureBinding.GestureAction.Type.CURSOR_DOWN;
import static com.gesturekey.GestureBinding.GestureAction.Type.CURSOR_LEFT;
import static com.gesturekey.GestureBinding.GestureAction.Type.CURSOR_RIGHT;
import static com.gesturekey.GestureBinding.GestureAction.Type.CURSOR_UP;
import static com.gesturekey.GestureBinding.GestureAction.Type.CUT;
import static com.gesturekey.GestureBinding.GestureAction.Type.DELETE_WORD;
import static com.gesturekey.GestureBinding.GestureAction.Type.ENTER;
import static com.gesturekey.GestureBinding.GestureAction.Type.LAYER_BASE;
import static com.gesturekey.GestureBinding.GestureAction.Type.LAYER_CAPS;
import static com.gesturekey.GestureBinding.GestureAction.Type.LAYER_NUM;
import static com.gesturekey.GestureBinding.GestureAction.Type.LAYER_SHIFT;
import static com.gesturekey.GestureBinding.GestureAction.Type.LAYER_SYM;
import static com.gesturekey.GestureBinding.GestureAction.Type.NONE;
import static com.gesturekey.GestureBinding.GestureAction.Type.PASTE;
import static com.gesturekey.GestureBinding.GestureAction.Type.SELECT_ALL;
import static com.gesturekey.GestureBinding.GestureAction.Type.SELECT_LEFT;
import static com.gesturekey.GestureBinding.GestureAction.Type.SELECT_RIGHT;
import static com.gesturekey.GestureBinding.GestureAction.Type.SPACE;
import static com.gesturekey.GestureBinding.Tier;
import static com.gesturekey.GestureBinding.TriggerMode;

import android.content.Context;
import android.util.Log;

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

public class GestureConfig {
    private static final String TAG           = "GestureConfig";
    private static final String ASSET_NAME    = "gestures.json";
    private static final String USER_OVERRIDE = "gestures_user.json";
    private static final int    GESTURE_COUNT = 35;

    private static final Object CACHE_LOCK     = new Object();
    private static GestureBinding[] cachedBindings = null;
    private static long             cacheVersion   = 0;

    private static long dwellChar    = 220L;
    private static long dwellCommand = 180L;
    private static long dwellMode    = 280L;
    private static long guardMs      = 350L;

    public static GestureBinding[] load(Context ctx) {
        synchronized (CACHE_LOCK) {
            if (cachedBindings != null) return cachedBindings;
        }
        return reload(ctx);
    }

    public static GestureBinding[] reload(Context ctx) {
        String json = loadJson(ctx);
        if (json != null) {
            GestureBinding[] parsed = parse(json);
            if (parsed != null) {
                cachedBindings = parsed;
                cacheVersion++;
                Log.i(TAG, "Config carregada: " + GESTURE_COUNT + " gestos, v" + cacheVersion);
                return cachedBindings;
            }
        }
        Log.w(TAG, "Fallback para tabela embutida");
        cachedBindings = buildFallbackTable();
        cacheVersion++;
        return cachedBindings;
    }

    public static long getCacheVersion() { return cacheVersion; }

    public static boolean setUserOverride(Context ctx, String gestureName,
                                          String layer, String actionValue) {
        try {
            String json = loadJson(ctx);
            JSONObject root = new JSONObject(json != null ? json : "{}");

            if (!root.has("gestures")) return false;
            JSONArray arr = root.getJSONArray("gestures");

            for (int i = 0; i < arr.length(); i++) {
                JSONObject g = arr.getJSONObject(i);
                if (gestureName.equalsIgnoreCase(g.optString("gesture", ""))) {
                    g.put(layer, actionValue);
                    arr.put(i, g);
                    break;
                }
            }

            File f = new File(ctx.getFilesDir(), USER_OVERRIDE);
            try (FileWriter w = new FileWriter(f)) {
                w.write(root.toString(2));
            }

            cachedBindings = null;
            Log.i(TAG, "Override salvo: " + gestureName + "." + layer + " = " + actionValue);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "setUserOverride falhou: " + e.getMessage());
            return false;
        }
    }

    public static void resetToDefaults(Context ctx) {
        File f = new File(ctx.getFilesDir(), USER_OVERRIDE);
        if (f.exists()) f.delete();
        cachedBindings = null;
        Log.i(TAG, "Reset para padrão de assets/");
    }

    public static String exportJson(Context ctx) {
        String json = loadJson(ctx);
        if (json == null) return "{}";
        try { return new JSONObject(json).toString(2); } catch (JSONException e) { return json; }
    }

    public static long getDwellChar()    { return dwellChar; }
    public static long getDwellCommand() { return dwellCommand; }
    public static long getDwellMode()    { return dwellMode; }
    public static long getGuardMs()      { return guardMs; }

    private static String loadJson(Context ctx) {
        if (ctx != null) {
            File userFile = new File(ctx.getFilesDir(), USER_OVERRIDE);
            if (userFile.exists()) {
                String content = readFile(userFile);
                if (content != null) {
                    Log.d(TAG, "Usando gestures_user.json");
                    return content;
                }
            }
        }

        if (ctx != null) {
            try {
                InputStream is = ctx.getAssets().open(ASSET_NAME);
                StringBuilder sb = new StringBuilder();
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                br.close();
                is.close();
                return sb.toString();
            } catch (IOException e) {
                Log.w(TAG, "Não encontrou assets/" + ASSET_NAME + ": " + e.getMessage());
            }
        }

        return null;
    }

    private static String readFile(File f) {
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        } catch (IOException e) {
            Log.w(TAG, "Falha ao ler " + f.getName() + ": " + e.getMessage());
            return null;
        }
    }

    private static GestureBinding[] parse(String json) {
        try {
            JSONObject root    = new JSONObject(json);
            GestureBinding[] t = new GestureBinding[GESTURE_COUNT];

            if (root.has("dwell_ms")) {
                JSONObject dwell = root.getJSONObject("dwell_ms");
                dwellChar    = dwell.optLong("CHAR",    dwellChar);
                dwellCommand = dwell.optLong("COMMAND", dwellCommand);
                dwellMode    = dwell.optLong("MODE",    dwellMode);
            }
            if (root.has("guard_ms")) {
                guardMs = root.getJSONObject("guard_ms").optLong("value", guardMs);
            }

            JSONArray gestures = root.getJSONArray("gestures");
            int parsed = 0;

            for (int i = 0; i < gestures.length(); i++) {
                JSONObject g = gestures.getJSONObject(i);
                int id = g.getInt("id");
                if (id < 0 || id >= GESTURE_COUNT) continue;

                String tierStr = g.optString("tier", "CHAR").toUpperCase();
                Tier   tier;
                try { tier = Tier.valueOf(tierStr); }
                catch (IllegalArgumentException e) { tier = Tier.CHAR; }

                TriggerMode trigger;
                switch (tier) {
                    case CONTROL: trigger = TriggerMode.CONTINUOUS;    break;
                    case COMMAND: trigger = TriggerMode.ON_HOLD_REPEAT; break;
                    default:      trigger = TriggerMode.ON_STABLE;     break;
                }

                long holdDelay  = g.optLong("holdDelayMs",  500L);
                long repeatRate = g.optLong("repeatRateMs",  80L);

                GestureAction actBase  = parseAction(g.optString("base",  null));
                GestureAction actShift = parseAction(g.optString("shift", null));
                GestureAction actCaps  = parseAction(g.optString("caps",  null));
                GestureAction actNum   = parseAction(g.optString("num",   null));
                GestureAction actSym   = parseAction(g.optString("sym",   null));

                Builder b = new Builder(id)
                        .tier(tier)
                        .trigger(trigger)
                        .holdDelay(holdDelay)
                        .repeatRate(repeatRate)
                        .base(actBase);

                if (actShift != null) b.shift(actShift);
                if (actCaps  != null) b.caps(actCaps);
                if (actNum   != null) b.num(actNum);
                if (actSym   != null) b.sym(actSym);

                t[id] = b.build();
                parsed++;
            }

            Log.d(TAG, "Parsed " + parsed + " gesture bindings from JSON");
            return t;
        } catch (JSONException e) {
            Log.e(TAG, "Erro ao parsear JSON: " + e.getMessage());
            return null;
        }
    }

    private static GestureAction parseAction(String value) {
        if (value == null || value.isEmpty() || value.equalsIgnoreCase("null")) {
            return null;
        }

        switch (value.toUpperCase()) {
            case "NONE":          return GestureAction.of(NONE);
            case "SPACE":         return GestureAction.of(SPACE);
            case "BACKSPACE":     return GestureAction.of(BACKSPACE);
            case "BACKSPACE_WORD":return GestureAction.of(DELETE_WORD);
            case "ENTER":         return GestureAction.of(ENTER);
            case "SHIFT":         return GestureAction.of(LAYER_SHIFT);
            case "CAPS_LOCK":     return GestureAction.of(LAYER_CAPS);
            case "NUM_MODE":      return GestureAction.of(LAYER_NUM);
            case "SYM_MODE":      return GestureAction.of(LAYER_SYM);
            case "BASE_MODE":     return GestureAction.of(LAYER_BASE);
            case "CURSOR_UP":     return GestureAction.of(CURSOR_UP);
            case "CURSOR_DOWN":   return GestureAction.of(CURSOR_DOWN);
            case "CURSOR_LEFT":   return GestureAction.of(CURSOR_LEFT);
            case "CURSOR_RIGHT":  return GestureAction.of(CURSOR_RIGHT);
            case "SELECT_LEFT":   return GestureAction.of(SELECT_LEFT);
            case "SELECT_RIGHT":  return GestureAction.of(SELECT_RIGHT);
            case "SELECT_ALL":    return GestureAction.of(SELECT_ALL);
            case "COPY":          return GestureAction.of(COPY);
            case "PASTE":         return GestureAction.of(PASTE);
            case "CUT":           return GestureAction.of(CUT);

            case "DELETE":        return GestureAction.of(BACKSPACE);
            case "DELETE_WORD":   return GestureAction.of(DELETE_WORD);
            case "NEWLINE":       return GestureAction.of(ENTER);
            case "UPPERCASE":     return GestureAction.of(LAYER_SHIFT);
            case "NUMBERS":       return GestureAction.of(LAYER_NUM);
            case "SYMBOLS":       return GestureAction.of(LAYER_SYM);
            case "NORMAL":        return GestureAction.of(LAYER_BASE);
        }

        if (value.length() >= 1) {
            return GestureAction.ch(value.charAt(0));
        }

        return GestureAction.none();
    }

    private static GestureBinding[] buildFallbackTable() {
        Log.w(TAG, "Usando tabela fallback hardcoded");
        GestureBinding[] t = new GestureBinding[GESTURE_COUNT];

        t[1]  = new Builder(1) .tier(Tier.CONTROL).trigger(TriggerMode.CONTINUOUS).base(GestureAction.of(NONE)).build();
        t[9]  = new Builder(9) .tier(Tier.CONTROL).trigger(TriggerMode.CONTINUOUS).base(GestureAction.of(NONE)).build();
        t[0]  = new Builder(0) .tier(Tier.COMMAND).trigger(TriggerMode.ON_HOLD_REPEAT).holdDelay(400).repeatRate(500).base(GestureAction.of(SPACE)).build();
        t[29] = new Builder(29).tier(Tier.COMMAND).trigger(TriggerMode.ON_HOLD_REPEAT).holdDelay(400).repeatRate(500).base(GestureAction.of(BACKSPACE)).build();
        t[33] = new Builder(33).tier(Tier.COMMAND).base(GestureAction.of(ENTER)).build();
        t[34] = new Builder(34).tier(Tier.COMMAND).base(GestureAction.ch('.')).build();
        t[5]  = new Builder(5) .tier(Tier.MODE).base(GestureAction.of(LAYER_SHIFT)).shift(GestureAction.of(LAYER_CAPS)).caps(GestureAction.of(LAYER_BASE)).num(GestureAction.of(LAYER_BASE)).sym(GestureAction.of(LAYER_BASE)).build();
        t[10] = new Builder(10).tier(Tier.MODE).base(GestureAction.of(LAYER_NUM)).num(GestureAction.of(LAYER_BASE)).build();
        t[11] = new Builder(11).tier(Tier.MODE).base(GestureAction.of(LAYER_SYM)).sym(GestureAction.of(LAYER_BASE)).build();

        t[4]  = new Builder(4) .base(GestureAction.ch('a')).num(GestureAction.ch('1')).build();
        t[6]  = new Builder(6) .base(GestureAction.ch('e')).num(GestureAction.ch('2')).build();
        t[7]  = new Builder(7) .base(GestureAction.ch('i')).num(GestureAction.ch('3')).build();
        t[8]  = new Builder(8) .base(GestureAction.ch('o')).num(GestureAction.ch('4')).build();
        t[15] = new Builder(15).base(GestureAction.ch('t')).num(GestureAction.ch('0')).build();
        t[29] = new Builder(29).tier(Tier.COMMAND).trigger(TriggerMode.ON_HOLD_REPEAT).holdDelay(400).repeatRate(500).base(GestureAction.of(BACKSPACE)).build();

        return t;
    }
}
