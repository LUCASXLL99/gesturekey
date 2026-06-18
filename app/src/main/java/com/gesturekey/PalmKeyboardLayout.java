package com.gesturekey;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStream;
import java.io.InputStreamReader;

import static com.gesturekey.GestureBinding.GestureAction;

public class PalmKeyboardLayout {
    private static final String TAG       = "PalmKeyboardLayout";
    private static final String ASSET     = "palm_layout.json";
    private static final String USER_FILE = "palm_layout_user.json";

    static final int[][] FINGER_LM = {
        { 5,  6,  7,  8 },
        { 9, 10, 11, 12 },
        {13, 14, 15, 16 },
        {17, 18, 19, 20 }
    };

    private static final int[] ROW_TO_LM_OFFSET = { 3, 2, 1, 0, -1 };

    public static int anchorFor(int finger, int row) {
        if (row == 4 || row < 0 || row > 4) return -1;
        if (finger < 0 || finger > 3)       return -1;
        return FINGER_LM[finger][ROW_TO_LM_OFFSET[row]];
    }

    public static final class PalmZone {
        public final int           id;
        public final int           finger;
        public final int           row;

        public final String        labelBase;
        public final String        labelShift;
        public final String        labelNum;

        public final GestureAction actionBase;
        public final GestureAction actionShift;
        public final GestureAction actionNum;

        public final float centroidX;
        public final float centroidY;
        public final float halfW;
        public final float halfH;
        public final float[] polygon;

        public final int anchorLandmark;

        public PalmZone(int id, int finger, int row,
                        String labelBase,  GestureAction actionBase,
                        String labelShift, GestureAction actionShift,
                        String labelNum,   GestureAction actionNum,
                        float centroidX, float centroidY,
                        float halfW,     float halfH,
                        int anchorLandmark) {
            this.id             = id;
            this.finger         = finger;
            this.row            = row;
            this.labelBase      = labelBase;
            this.actionBase     = actionBase;
            this.labelShift     = labelShift;
            this.actionShift    = actionShift;
            this.labelNum       = labelNum;
            this.actionNum      = actionNum;
            this.centroidX      = centroidX;
            this.centroidY      = centroidY;
            this.halfW          = halfW;
            this.halfH          = halfH;
            this.anchorLandmark = anchorLandmark;
            this.polygon        = buildPolygon(centroidX, centroidY, halfW, halfH);
        }

        public String labelFor(GestureBinding.Layer layer) {
            switch (layer) {
                case SHIFT: case CAPS: return labelShift;
                case NUM:              return labelNum;
                default:               return labelBase;
            }
        }

        public GestureAction actionFor(GestureBinding.Layer layer) {
            switch (layer) {
                case SHIFT: case CAPS: return actionShift;
                case NUM:              return actionNum;
                default:               return actionBase;
            }
        }

        private static float[] buildPolygon(float cx, float cy, float hw, float hh) {
            return new float[] {
                cx - hw, cy - hh,
                cx + hw, cy - hh,
                cx + hw, cy + hh,
                cx - hw, cy + hh
            };
        }
    }

    private PalmZone[] zones;
    private String     source = "fallback";

    public PalmKeyboardLayout(Context ctx) {
        String json = loadJson(ctx);
        if (json != null) {
            PalmZone[] parsed = parseJson(json);
            if (parsed != null && parsed.length == 20) {
                zones = parsed;
                logZones();
                return;
            }
            Log.w(TAG, "JSON inválido ou incompleto — usando fallback");
        }
        zones  = buildFallbackTable();
        source = "fallback";
        logZones();
    }

    public PalmZone[] getZones() { return zones; }

    public int getZoneCount() { return zones.length; }

    public PalmZone getZone(int id) {
        if (id < 0 || id >= zones.length) return null;
        return zones[id];
    }

    public PalmZone getZone(int finger, int row) {
        return getZone(finger * 5 + row);
    }

    public void reload(Context ctx) {
        String json = loadJson(ctx);
        if (json != null) {
            PalmZone[] parsed = parseJson(json);
            if (parsed != null && parsed.length == 20) {
                zones = parsed;
                Log.i(TAG, "reload: 20 zonas recarregadas | fonte=" + source);
                return;
            }
        }
        zones  = buildFallbackTable();
        source = "fallback";
        Log.w(TAG, "reload: fallback para tabela embutida");
    }

    public void resetUserOverride(Context ctx) {
        java.io.File f = new java.io.File(ctx.getFilesDir(), USER_FILE);
        if (f.exists()) f.delete();
        reload(ctx);
        Log.i(TAG, "resetUserOverride: override removido");
    }

    private String loadJson(Context ctx) {
        if (ctx == null) return null;

        try {
            File f = new File(ctx.getFilesDir(), USER_FILE);
            if (f.exists()) {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                source = "user";
                Log.i(TAG, "Carregado " + USER_FILE);
                return sb.toString();
            }
        } catch (Exception e) {
            Log.w(TAG, "Erro lendo user override: " + e.getMessage());
        }

        try {
            InputStream is = ctx.getAssets().open(ASSET);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            source = "assets";
            Log.i(TAG, "Carregado " + ASSET);
            return sb.toString();
        } catch (Exception e) {
            Log.d(TAG, ASSET + " não encontrado em assets/ — usando tabela embutida");
        }

        return null;
    }

    private PalmZone[] parseJson(String json) {
        try {
            JSONArray arr = new JSONObject(json).getJSONArray("zones");
            if (arr.length() != 20) return null;
            PalmZone[] result = new PalmZone[20];
            for (int i = 0; i < 20; i++) {
                JSONObject z   = arr.getJSONObject(i);
                int id         = z.getInt("id");
                int finger     = z.getInt("finger");
                int row        = z.getInt("row");
                if (id < 0 || id >= 20) return null;

                String lb = z.optString("labelBase",  "");
                String ls = z.optString("labelShift", lb);
                String ln = z.optString("labelNum",   lb);
                float  cx = (float) z.optDouble("centroidX", 1.5);
                float  cy = (float) z.optDouble("centroidY", 0.0);
                float  hw = (float) z.optDouble("halfW", 0.17);
                float  hh = (float) z.optDouble("halfH", 0.14);
                int    al = z.optInt("anchorLandmark", anchorFor(finger, row));

                result[id] = new PalmZone(
                    id, finger, row,
                    lb, actionFromLabel(lb),
                    ls, actionFromLabel(ls),
                    ln, actionFromLabel(ln),
                    cx, cy, hw, hh, al);
            }
            return result;
        } catch (Exception e) {
            Log.w(TAG, "Erro parseando JSON: " + e.getMessage());
            return null;
        }
    }

    private static PalmZone[] buildFallbackTable() {
        float[] rowCx  = { 2.12f, 1.85f, 1.52f, 1.18f, 0.55f };
        float[] colCy  = { +0.46f,  0.00f, -0.33f, -0.63f };

        float[] rowHalfW = { 0.14f, 0.15f, 0.16f, 0.18f, 0.22f };
        float[] colHalfH = { 0.12f, 0.13f, 0.13f, 0.12f };

        String[][] base = {
            {"A",   "B",   "C",   "D"},
            {"E",   "F",   "G",   "H"},
            {"I",   "J",   "K",   "L"},
            {"M",   "N",   "O",   "P"},
            {"SPC", "⌫",  "ENT", "SHF"}
        };

        String[][] shift = {
            {"Q",   "R",   "S",   "T"},
            {"U",   "V",   "W",   "X"},
            {"Y",   "Z",   ".",   ","},
            {"!",   "?",   "(",   ")"},
            {"SPC", "⌫",  "ENT", "CAP"}
        };

        String[][] num = {
            {"1",   "2",   "3",   "4"},
            {"5",   "6",   "7",   "8"},
            {"9",   "0",   "+",   "-"},
            {"*",   "/",   "=",   "@"},
            {"SPC", "⌫",  "ENT", "SHF"}
        };

        PalmZone[] zones = new PalmZone[20];
        for (int finger = 0; finger < 4; finger++) {
            for (int row = 0; row < 5; row++) {
                int id = finger * 5 + row;
                zones[id] = new PalmZone(
                    id, finger, row,
                    base [row][finger], actionFromLabel(base [row][finger]),
                    shift[row][finger], actionFromLabel(shift[row][finger]),
                    num  [row][finger], actionFromLabel(num  [row][finger]),
                    rowCx[row], colCy[finger], rowHalfW[row], colHalfH[finger],
                    anchorFor(finger, row)
                );
            }
        }
        return zones;
    }

    public static GestureAction actionFromLabel(String label) {
        if (label == null || label.isEmpty()) return GestureAction.none();
        switch (label) {
            case "SPC": return GestureAction.of(GestureAction.Type.SPACE);
            case "⌫":   return GestureAction.of(GestureAction.Type.BACKSPACE);
            case "ENT": return GestureAction.of(GestureAction.Type.ENTER);
            case "SHF": return GestureAction.of(GestureAction.Type.LAYER_SHIFT);
            case "CAP": return GestureAction.of(GestureAction.Type.LAYER_CAPS);
            case "NUM": return GestureAction.of(GestureAction.Type.LAYER_NUM);
            case "SYM": return GestureAction.of(GestureAction.Type.LAYER_SYM);
            case "BSE": return GestureAction.of(GestureAction.Type.LAYER_BASE);
            default:    return GestureAction.ch(label.charAt(0));
        }
    }

    private void logZones() {
        Log.i(TAG, "PalmKeyboardLayout: " + zones.length + " zonas | fonte=" + source);
        for (PalmZone z : zones) {
            Log.d(TAG, String.format(
                "  zone[%02d] f%d r%d  base=%-3s shift=%-3s num=%-3s"
                    + "  cx=%5.2f cy=%+5.2f  hw=%.2f hh=%.2f  anchor=%d",
                z.id, z.finger, z.row,
                z.labelBase, z.labelShift, z.labelNum,
                z.centroidX, z.centroidY, z.halfW, z.halfH,
                z.anchorLandmark));
        }
    }
}
