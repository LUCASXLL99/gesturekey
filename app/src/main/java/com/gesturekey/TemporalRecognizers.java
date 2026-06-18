package com.gesturekey;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class DTWRecognizer {
    private static final String TAG        = "DTWRecognizer";
    private static final String PREFS_KEY  = "dtw_templates_v1";
    private static final String PREFS_NAME = "gesturekey_dtw";

    private static final int   FEAT_DIM         = 60;
    private static final int   MAX_SEQ_LEN      = 60;
    public  static final int   MIN_SEQ_LEN      = 6;
    private static final int   MAX_TEMPLATES    = 8;
    private static final float SACOE_BAND_RATIO = 0.20f;
    private static final float ACCEPT_THRESHOLD = 0.35f;

    public static class Template {
        public final int      labelId;
        public final String   labelName;
        public final float[][] frames;
        public Template(int labelId, String labelName, float[][] frames) {
            this.labelId = labelId; this.labelName = labelName; this.frames = frames;
        }
    }

    public static class DTWResult {
        public final int     gestureId;
        public final String  gestureName;
        public final float   confidence;
        public final boolean valid;
        DTWResult(int id, String name, float conf, boolean valid) {
            this.gestureId = id; this.gestureName = name; this.confidence = conf; this.valid = valid;
        }
        public static DTWResult noMatch() { return new DTWResult(-1, "NO_MATCH", 0f, false); }
    }

    private final List<Template> library = new ArrayList<>();
    private Context context;
    private float[][] captureBuffer = new float[MAX_SEQ_LEN][FEAT_DIM];
    private int captureHead = 0;
    private boolean capturing = false;
    private final float[][] dtwMatrix = new float[MAX_SEQ_LEN + 1][MAX_SEQ_LEN + 1];

    public DTWRecognizer(Context context) {
        this.context = context;
        loadFromPrefs();
        Log.i(TAG, "DTWRecognizer: " + library.size() + " templates carregados.");
    }

    public DTWResult recognize(float[][] sequence) {
        if (sequence == null || sequence.length < MIN_SEQ_LEN) return DTWResult.noMatch();
        if (library.isEmpty()) return DTWResult.noMatch();

        float[][] query = zNormalize(sequence);
        float bestDist = Float.MAX_VALUE;
        Template bestTemplate = null;

        for (Template t : library) {
            float[][] ref = zNormalize(t.frames);
            float normDist = dtwDistance(query, ref) / ((query.length + ref.length) * 0.5f);
            if (normDist < bestDist) { bestDist = normDist; bestTemplate = t; }
        }

        if (bestTemplate == null || bestDist > ACCEPT_THRESHOLD) return DTWResult.noMatch();
        float conf = Math.max(0f, 1f - bestDist / ACCEPT_THRESHOLD);
        return new DTWResult(bestTemplate.labelId, bestTemplate.labelName, conf, true);
    }

    public void startCapture() { captureHead = 0; capturing = true; }

    public void feedCaptureFrame(float[][] lm) {
        if (!capturing || captureHead >= MAX_SEQ_LEN) return;
        float[] bone = SkeletonGraph.boneFeatureVector(lm);
        System.arraycopy(bone, 0, captureBuffer[captureHead], 0, FEAT_DIM);
        captureHead++;
    }

    public boolean finishCapture(int gestureId, String gestureName) {
        capturing = false;
        if (captureHead < MIN_SEQ_LEN) { Log.w(TAG, "Captura muito curta: " + captureHead); return false; }
        float[][] frames = new float[captureHead][FEAT_DIM];
        for (int t = 0; t < captureHead; t++) System.arraycopy(captureBuffer[t], 0, frames[t], 0, FEAT_DIM);

        int count = 0;
        for (Template t : library) if (t.labelId == gestureId) count++;
        if (count >= MAX_TEMPLATES) {
            for (int i = 0; i < library.size(); i++) {
                if (library.get(i).labelId == gestureId) { library.remove(i); break; }
            }
        }
        library.add(new Template(gestureId, gestureName, frames));
        saveToPrefs();
        return true;
    }

    public boolean isCapturing()          { return capturing; }
    public int     captureFrames()        { return captureHead; }
    public int     templateCount()        { return library.size(); }
    public List<Template> getLibrary()    { return new ArrayList<>(library); }

    public int removeGesture(int gestureId) {
        int removed = 0;
        for (int i = library.size()-1; i >= 0; i--) {
            if (library.get(i).labelId == gestureId) { library.remove(i); removed++; }
        }
        if (removed > 0) saveToPrefs();
        return removed;
    }

    private float dtwDistance(float[][] q, float[][] r) {
        int n = q.length, m = r.length;
        int band = Math.max(1, (int)Math.ceil(Math.max(n,m) * SACOE_BAND_RATIO));
        for (int i=0;i<=n;i++) for (int j=0;j<=m;j++) dtwMatrix[i][j] = Float.MAX_VALUE / 2;
        dtwMatrix[0][0] = 0f;
        for (int i = 1; i <= n; i++) {
            int jLo = Math.max(1, i - band), jHi = Math.min(m, i + band);
            for (int j = jLo; j <= jHi; j++) {
                float cost = localDist(q[i-1], r[j-1]);
                float prev = Math.min(dtwMatrix[i-1][j], Math.min(dtwMatrix[i][j-1], dtwMatrix[i-1][j-1]));
                dtwMatrix[i][j] = prev == Float.MAX_VALUE / 2 ? Float.MAX_VALUE / 2 : cost + prev;
            }
        }
        float d = dtwMatrix[n][m];
        return d == Float.MAX_VALUE / 2 ? Float.MAX_VALUE : d;
    }

    private static float localDist(float[] a, float[] b) {
        float sum = 0f;
        for (int i = 0; i < Math.min(FEAT_DIM, a.length); i++) { float d = a[i]-b[i]; sum += d*d; }
        return (float)Math.sqrt(sum);
    }

    private static float[][] zNormalize(float[][] seq) {
        int T = seq.length, F = seq[0].length;
        float[] mean = new float[F], std = new float[F];
        for (int t=0;t<T;t++) for (int f=0;f<F;f++) mean[f] += seq[t][f];
        for (int f=0;f<F;f++) mean[f] /= T;
        for (int t=0;t<T;t++) for (int f=0;f<F;f++) { float d=seq[t][f]-mean[f]; std[f]+=d*d; }
        for (int f=0;f<F;f++) std[f] = (float)Math.sqrt(std[f]/T + 1e-8f);
        float[][] out = new float[T][F];
        for (int t=0;t<T;t++) for (int f=0;f<F;f++) out[t][f] = (seq[t][f]-mean[f])/std[f];
        return out;
    }

    private void saveToPrefs() {
        try {
            JSONArray root = new JSONArray();
            for (Template t : library) {
                JSONObject obj = new JSONObject();
                obj.put("id", t.labelId); obj.put("name", t.labelName);
                JSONArray fArr = new JSONArray();
                for (float[] frame : t.frames) {
                    JSONArray fv = new JSONArray();
                    for (float v : frame) fv.put(v);
                    fArr.put(fv);
                }
                obj.put("frames", fArr); root.put(obj);
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(PREFS_KEY, root.toString()).apply();
        } catch (JSONException e) { Log.e(TAG, "saveToPrefs: " + e.getMessage()); }
    }

    private void loadFromPrefs() {
        library.clear();
        try {
            String json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(PREFS_KEY, null);
            if (json == null) return;
            JSONArray root = new JSONArray(json);
            for (int i = 0; i < root.length(); i++) {
                JSONObject obj = root.getJSONObject(i);
                int id = obj.getInt("id"); String name = obj.getString("name");
                JSONArray fArr = obj.getJSONArray("frames");
                float[][] frames = new float[fArr.length()][FEAT_DIM];
                for (int t = 0; t < fArr.length(); t++) {
                    JSONArray fv = fArr.getJSONArray(t);
                    for (int f = 0; f < Math.min(fv.length(), FEAT_DIM); f++)
                        frames[t][f] = (float)fv.getDouble(f);
                }
                library.add(new Template(id, name, frames));
            }
        } catch (JSONException e) { Log.w(TAG, "loadFromPrefs: " + e.getMessage()); }
    }
}

final class GestureHMM {
    private static final String TAG        = "GestureHMM";
    private static final String PREFS_NAME = "gesturekey_hmm";
    private static final String PREFS_KEY  = "hmm_params_v1";

    public static final int N_STATES   = 3;
    public static final int N_SYMBOLS  = 36;
    public static final int OBS_WINDOW = 12;

    public static final String[] STATE_NAMES = {"PREP", "APEX", "RECOV"};

    public static final class HMMModel {
        public final int    gestureId;
        public final String gestureName;
        public final float[][] A;
        public final float[][] B;
        public final float[]   pi;
        float[][] obsCount;
        float[]   stateCount;
        int       totalObs;

        HMMModel(int gestureId, String gestureName) {
            this.gestureId = gestureId; this.gestureName = gestureName;
            A = new float[N_STATES][N_STATES]; B = new float[N_STATES][N_SYMBOLS];
            pi = new float[N_STATES]; obsCount = new float[N_STATES][N_SYMBOLS];
            stateCount = new float[N_STATES]; initDefaults();
        }

        private void initDefaults() {
            pi[0] = 0.85f; pi[1] = 0.10f; pi[2] = 0.05f;
            A[0][0]=0.70f; A[0][1]=0.30f; A[0][2]=0.00f;
            A[1][0]=0.00f; A[1][1]=0.60f; A[1][2]=0.40f;
            A[2][0]=0.00f; A[2][1]=0.00f; A[2][2]=1.00f;
            for (int s=0;s<N_STATES;s++) for (int o=0;o<N_SYMBOLS;o++) B[s][o] = 1f/N_SYMBOLS;
            if (gestureId >= 0 && gestureId < N_SYMBOLS) {
                B[1][gestureId] = 0.60f;
                float rest = 0.40f / (N_SYMBOLS - 1);
                for (int o=0;o<N_SYMBOLS;o++) if (o!=gestureId) B[1][o] = rest;
            }
            B[0][0]=0.30f; B[0][1]=0.20f;
            float restPrep = 0.50f / (N_SYMBOLS - 2);
            for (int o=2;o<N_SYMBOLS;o++) B[0][o] = restPrep;
            System.arraycopy(B[0], 0, B[2], 0, N_SYMBOLS);
        }
    }

    public static final class HMMResult {
        public final int     gestureId;
        public final float   apexProbability;
        public final boolean inApex;
        public final int[]   viterbiPath;
        HMMResult(int id, float apexProb, int[] path) {
            this.gestureId = id; this.apexProbability = apexProb;
            this.inApex = apexProb > APEX_THRESHOLD; this.viterbiPath = path;
        }
        public static HMMResult noResult() { return new HMMResult(-1, 0f, new int[0]); }
    }

    private static final float APEX_THRESHOLD = 0.55f;

    private final int[]      obsBuffer = new int[OBS_WINDOW];
    private int obsHead = 0, obsCount = 0;
    private final HMMModel[] models = new HMMModel[N_SYMBOLS];
    private Context context;

    public GestureHMM(Context context) {
        this.context = context; initModels(); loadFromPrefs();
    }

    private void initModels() {
        for (int id = 0; id < N_SYMBOLS; id++) {
            String name = id < 35 ? PalmHandTaskEngine.gestureIdToName(id) : "NO_GESTURE";
            models[id] = new HMMModel(id, name);
        }
    }

    public void observe(int gestureId) {
        int symbol = (gestureId >= 0 && gestureId < 35) ? gestureId : 35;
        obsBuffer[obsHead % OBS_WINDOW] = symbol;
        obsHead++;
        if (obsCount < OBS_WINDOW) obsCount++;
    }

    public HMMResult decode(int targetId) {
        if (obsCount < 3 || targetId < 0 || targetId >= N_SYMBOLS) return HMMResult.noResult();
        HMMModel m = models[targetId];
        int T = Math.min(obsCount, OBS_WINDOW);

        int[] obs = new int[T];
        for (int t=0;t<T;t++) obs[t] = obsBuffer[(obsHead - T + t + OBS_WINDOW*100) % OBS_WINDOW];

        float[][] viterbi = new float[T][N_STATES];
        int[][] psi = new int[T][N_STATES];

        for (int s=0;s<N_STATES;s++) {
            viterbi[0][s] = (float)Math.log(Math.max(m.pi[s],1e-9f) * Math.max(m.B[s][obs[0]],1e-9f));
        }

        for (int t=1;t<T;t++) {
            for (int s=0;s<N_STATES;s++) {
                float best = Float.NEGATIVE_INFINITY; int bestSt = 0;
                for (int prev=0;prev<N_STATES;prev++) {
                    if (m.A[prev][s] < 1e-12f) continue;
                    float score = viterbi[t-1][prev] + (float)Math.log(m.A[prev][s]);
                    if (score > best) { best = score; bestSt = prev; }
                }
                viterbi[t][s] = best + (float)Math.log(Math.max(m.B[s][obs[t]], 1e-9f));
                psi[t][s] = bestSt;
            }
        }

        int finalState = 0; float bestFinal = Float.NEGATIVE_INFINITY;
        for (int s=0;s<N_STATES;s++) if (viterbi[T-1][s] > bestFinal) { bestFinal=viterbi[T-1][s]; finalState=s; }

        int[] path = new int[T]; path[T-1] = finalState;
        for (int t=T-2;t>=0;t--) path[t] = psi[t+1][path[t+1]];

        int apexFrames = 0;
        for (int s : path) if (s == 1) apexFrames++;
        return new HMMResult(targetId, (float)apexFrames / T, path);
    }

    public void confirmApex(int gestureId, int[] recentObs) {
        if (gestureId < 0 || gestureId >= N_SYMBOLS || recentObs == null || recentObs.length == 0) return;
        HMMModel m = models[gestureId];
        int center = recentObs.length / 2;
        for (int t=0;t<recentObs.length;t++) {
            int stateGuess = (t < center/2) ? 0 : (t <= center + center/2) ? 1 : 2;
            int obs = recentObs[t];
            if (obs >= 0 && obs < N_SYMBOLS) { m.obsCount[stateGuess][obs] += 1f; m.stateCount[stateGuess] += 1f; }
        }
        m.totalObs++;
        if (m.totalObs % 20 == 0) { reestimateEmissions(m); saveToPrefs(); }
    }

    private void reestimateEmissions(HMMModel m) {
        for (int s=0;s<N_STATES;s++) {
            float total = m.stateCount[s];
            if (total < 5f) continue;
            float alpha = 0.3f;
            for (int o=0;o<N_SYMBOLS;o++) {
                float empirical = (m.obsCount[s][o] + alpha) / (total + alpha * N_SYMBOLS);
                m.B[s][o] = 0.70f * m.B[s][o] + 0.30f * empirical;
            }
        }
    }

    public int[] getRecentObservations(int n) {
        int len = Math.min(n, obsCount);
        int[] out = new int[len];
        for (int i=0;i<len;i++) out[i] = obsBuffer[(obsHead - len + i + OBS_WINDOW*100) % OBS_WINDOW];
        return out;
    }

    public void reset() { obsHead = 0; obsCount = 0; }

    private void saveToPrefs() {
        try {
            JSONArray root = new JSONArray();
            for (HMMModel m : models) {
                if (m.totalObs < 5) continue;
                JSONObject obj = new JSONObject(); obj.put("id", m.gestureId);
                JSONArray bArr = new JSONArray();
                for (float[] row : m.B) {
                    JSONArray r = new JSONArray(); for (float v : row) r.put(v); bArr.put(r);
                }
                obj.put("B", bArr); obj.put("totalObs", m.totalObs); root.put(obj);
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(PREFS_KEY, root.toString()).apply();
        } catch (JSONException e) { Log.e(TAG, "saveToPrefs: " + e.getMessage()); }
    }

    private void loadFromPrefs() {
        try {
            String json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(PREFS_KEY, null);
            if (json == null) return;
            JSONArray root = new JSONArray(json);
            for (int i=0;i<root.length();i++) {
                JSONObject obj = root.getJSONObject(i);
                int id = obj.getInt("id");
                if (id < 0 || id >= N_SYMBOLS) continue;
                JSONArray bArr = obj.getJSONArray("B");
                for (int s=0;s<Math.min(bArr.length(),N_STATES);s++) {
                    JSONArray row = bArr.getJSONArray(s);
                    for (int o=0;o<Math.min(row.length(),N_SYMBOLS);o++)
                        models[id].B[s][o] = (float)row.getDouble(o);
                }
                models[id].totalObs = obj.optInt("totalObs", 0);
            }
        } catch (JSONException e) { Log.w(TAG, "loadFromPrefs: " + e.getMessage()); }
    }
}
