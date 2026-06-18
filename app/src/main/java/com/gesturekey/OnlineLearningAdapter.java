package com.gesturekey;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class OnlineLearningAdapter {
    private static final String TAG        = "OnlineLearning";
    private static final String PREFS_NAME = "gesturekey_learning_v3";
    private static final String PREFS_KEY  = "data_v3";

    static final int FEAT_DIM = 42;

    static final int PCA_K    = 8;

    private static final float OVERRIDE_DIST   = 0.30f;

    private static final int   MAX_PER_GESTURE = 12;

    private static final int   STALE_FRAMES    = 600;

    private final PcaModel       pca;
    private final CorrectionStore store;
    private final Context        context;
    private final PerformanceMonitor monitor;

    private int totalObservations = 0;
    private int totalMatches      = 0;

    public OnlineLearningAdapter(Context context, PerformanceMonitor monitor) {
        this.context = context;
        this.monitor = monitor;
        this.pca     = new PcaModel();
        this.store   = new CorrectionStore();
        load();
        Log.i(TAG, "v3: " + store.size() + " correções | PCA: " + pca.status());
    }

    public int correct(float[][] lm, int predictedId) {
        if (lm == null || store.isEmpty()) return predictedId;

        float[] raw     = extractFeatures(lm);
        float[] pcaFeat = pca.project(raw);
        pca.addSample(raw);
        totalObservations++;
        store.ageAll();

        CorrectionStore.Entry best = store.nearest(pcaFeat);
        if (best == null || best.dist > OVERRIDE_DIST) {
            if (totalObservations % 200 == 0) store.pruneStale(STALE_FRAMES);
            return predictedId;
        }

        best.recordMatch();
        totalMatches++;

        if (totalObservations % 200 == 0) store.pruneStale(STALE_FRAMES);

        return best.correctLabel != predictedId ? best.correctLabel : predictedId;
    }

    public boolean recordCorrection(float[][] lm, int wrongId, int correctId) {
        if (lm == null || correctId < 0) return false;

        float[] raw     = extractFeatures(lm);
        float[] pcaFeat = pca.project(raw);

        if (!store.isConsistent(pcaFeat, correctId, OVERRIDE_DIST)) {
            pcaFeat = store.blendTowardMean(pcaFeat, correctId);
            Log.w(TAG, "Correção outlier para " + correctId + " — aceita com regressão");
        }

        store.add(raw, pcaFeat, correctId, MAX_PER_GESTURE);
        monitor.onCorrection(wrongId, correctId);
        save();

        Log.i(TAG, "Correção: " + wrongId + " → " + correctId
                + " | total=" + store.size());
        return true;
    }

    public String calibrationStatus() { return pca.status(); }

    public String summaryStats() {
        float rate = totalObservations > 0
                ? (float) totalMatches / totalObservations : 0f;
        return String.format("Correções: %d | Obs: %d | Match: %.1f%%",
                store.size(), totalObservations, rate * 100f);
    }

    public boolean isPcaCalibrated()  { return pca.isCalibrated(); }
    public int     correctionCount()  { return store.size(); }

    public void clearAll() {
        store.clear();
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().clear().apply();
    }

    static float[] extractFeatures(float[][] lm) {
        float[] out = new float[FEAT_DIM];
        KeypointClassifierEngine.palmFrameNormalize(lm, out);
        return out;
    }

    private android.os.Handler saveHandler;

    private android.os.Handler getSaveHandler() {
        if (saveHandler == null) {
            android.os.HandlerThread ht = new android.os.HandlerThread(
                    "gesturekey-save", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            ht.start();
            saveHandler = new android.os.Handler(ht.getLooper());
        }
        return saveHandler;
    }

    private static final Object MSG_SAVE = new Object();

    private void save() {
        final int   snapObs  = totalObservations;
        final float[] snapMean = pca.isCalibrated() ? pca.mean.clone() : null;
        final org.json.JSONArray snapCorrections;
        try {
            snapCorrections = store.toJson();
        } catch (JSONException e) {
            Log.e(TAG, "save: snapshot falhou: " + e.getMessage());
            return;
        }

        android.os.Handler h = getSaveHandler();
        h.removeCallbacksAndMessages(MSG_SAVE);
        h.postAtTime(new Runnable() {
            @Override public void run() {
                try {
                    JSONObject root = new JSONObject();
                    root.put("corrections", snapCorrections);
                    root.put("totalObs", snapObs);
                    if (snapMean != null) root.put("pcaMean", floatArrayToJson(snapMean));
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit().putString(PREFS_KEY, root.toString()).apply();
                } catch (JSONException e) {
                    Log.e(TAG, "save (bg): " + e.getMessage());
                }
            }
        }, MSG_SAVE, android.os.SystemClock.uptimeMillis());
    }

    private void load() {
        try {
            String json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(PREFS_KEY, null);
            if (json == null) return;
            JSONObject root = new JSONObject(json);
            totalObservations = root.optInt("totalObs", 0);
            store.fromJson(root.optJSONArray("corrections"));
        } catch (JSONException e) {
            Log.w(TAG, "load: " + e.getMessage());
        }
    }

    private static JSONArray floatArrayToJson(float[] arr) throws JSONException {
        JSONArray a = new JSONArray();
        for (float v : arr) a.put(v);
        return a;
    }

    static final class PcaModel {
        private static final int WARMUP = 60;

        final float[]   mean       = new float[FEAT_DIM];
        final float[][] components = new float[PCA_K][FEAT_DIM];

        private final float[][] sampleBuf = new float[WARMUP][FEAT_DIM];
        private final float[][] cov       = new float[FEAT_DIM][FEAT_DIM];
        private int     sampleCount = 0;
        private boolean calibrated  = false;

        void addSample(float[] feat) {
            if (sampleCount < WARMUP) {
                System.arraycopy(feat, 0, sampleBuf[sampleCount], 0, FEAT_DIM);
            }
            sampleCount++;

            float alpha = sampleCount < WARMUP ? 1f / sampleCount : 0.01f;
            for (int i = 0; i < FEAT_DIM; i++) {
                mean[i] += alpha * (feat[i] - mean[i]);
            }

            if (sampleCount == WARMUP
                    || (sampleCount > WARMUP && sampleCount % 100 == 0)) {
                estimatePca();
            }
        }

        float[] project(float[] feat) {
            if (!calibrated) {
                return Arrays.copyOf(feat, Math.min(feat.length, PCA_K));
            }
            float[] out = new float[PCA_K];
            for (int k = 0; k < PCA_K; k++) {
                for (int i = 0; i < FEAT_DIM; i++) {
                    out[k] += components[k][i] * (feat[i] - mean[i]);
                }
            }
            return out;
        }

        boolean isCalibrated() { return calibrated; }

        String status() {
            if (!calibrated) return String.format("PCA: %d/%d amostras", sampleCount, WARMUP);
            return String.format("PCA: calibrado (%d amostras)", sampleCount);
        }

        private void estimatePca() {
            int n = Math.min(sampleCount, WARMUP);

            for (int i = 0; i < FEAT_DIM; i++) Arrays.fill(cov[i], 0f);
            for (int s = 0; s < n; s++) {
                for (int i = 0; i < FEAT_DIM; i++) {
                    float di = sampleBuf[s][i] - mean[i];
                    for (int j = i; j < FEAT_DIM; j++) {
                        float v = di * (sampleBuf[s][j] - mean[j]) / n;
                        cov[i][j] += v;
                        cov[j][i] += v;
                    }
                }
            }

            float[][] work = deepCopy(cov);
            for (int k = 0; k < PCA_K; k++) {
                float[] v = powerIterate(work, 25);
                components[k] = v;

                float var = rayleighQuotient(work, v);

                for (int i = 0; i < FEAT_DIM; i++) {
                    for (int j = 0; j < FEAT_DIM; j++) {
                        work[i][j] -= var * v[i] * v[j];
                    }
                }
            }
            calibrated = true;
        }

        private static float[] powerIterate(float[][] M, int iters) {
            float[] v = new float[FEAT_DIM];
            for (int i = 0; i < FEAT_DIM; i++) v[i] = (i % 7 == 0) ? 1f : 0.3f;
            for (int iter = 0; iter < iters; iter++) {
                float[] Mv = new float[FEAT_DIM];
                for (int i = 0; i < FEAT_DIM; i++) {
                    for (int j = 0; j < FEAT_DIM; j++) Mv[i] += M[i][j] * v[j];
                }
                float norm = 0f;
                for (float x : Mv) norm += x * x;
                norm = (float) Math.sqrt(norm);
                if (norm < 1e-9f) break;
                for (int i = 0; i < FEAT_DIM; i++) v[i] = Mv[i] / norm;
            }
            return v;
        }

        private static float rayleighQuotient(float[][] M, float[] v) {
            float result = 0f;
            for (int i = 0; i < FEAT_DIM; i++) {
                float mv = 0f;
                for (int j = 0; j < FEAT_DIM; j++) mv += M[i][j] * v[j];
                result += v[i] * mv;
            }
            return result;
        }

        private static float[][] deepCopy(float[][] src) {
            float[][] dst = new float[src.length][];
            for (int i = 0; i < src.length; i++) dst[i] = src[i].clone();
            return dst;
        }
    }

    static final class CorrectionStore {
        static final class Entry {
            final float[] rawFeatures;
            float[]       pcaFeatures;
            final int     correctLabel;
            int   matchCount;
            int   framesSinceMatch;
            float dist;

            Entry(float[] raw, float[] pca, int label) {
                this.rawFeatures  = raw.clone();
                this.pcaFeatures  = pca.clone();
                this.correctLabel = label;
            }

            void recordMatch() { matchCount++; framesSinceMatch = 0; }
        }

        private final List<Entry> entries = new ArrayList<>();

        boolean isEmpty()  { return entries.isEmpty(); }
        int     size()     { return entries.size(); }
        void    clear()    { entries.clear(); }

        void ageAll() {
            for (Entry e : entries) e.framesSinceMatch++;
        }

        void pruneStale(int threshold) {
            entries.removeIf(e -> e.framesSinceMatch > threshold && e.matchCount == 0);
        }

        void add(float[] raw, float[] pca, int label, int maxPerGesture) {
            int count = 0;
            for (Entry e : entries) if (e.correctLabel == label) count++;
            if (count >= maxPerGesture) {
                Entry lru = null;
                int lruCount = Integer.MAX_VALUE;
                for (Entry e : entries) {
                    if (e.correctLabel == label && e.matchCount < lruCount) {
                        lruCount = e.matchCount;
                        lru = e;
                    }
                }
                if (lru != null) entries.remove(lru);
            }
            entries.add(new Entry(raw, pca, label));
        }

        Entry nearest(float[] pcaFeat) {
            Entry best = null;
            float bestDist = Float.MAX_VALUE;
            for (Entry e : entries) {
                float d = euclidean(pcaFeat, e.pcaFeatures);
                e.dist = d;
                if (d < bestDist) { bestDist = d; best = e; }
            }
            if (best != null) best.dist = bestDist;
            return best;
        }

        boolean isConsistent(float[] pcaFeat, int label, float threshold) {
            List<float[]> existing = new ArrayList<>();
            for (Entry e : entries) if (e.correctLabel == label) existing.add(e.pcaFeatures);
            if (existing.size() < 3) return true;
            float avg = 0f;
            for (float[] ex : existing) avg += euclidean(pcaFeat, ex);
            avg /= existing.size();
            return avg < threshold * 2f;
        }

        float[] blendTowardMean(float[] pcaFeat, int label) {
            List<float[]> existing = new ArrayList<>();
            for (Entry e : entries) if (e.correctLabel == label) existing.add(e.pcaFeatures);
            if (existing.isEmpty()) return pcaFeat;
            int K = pcaFeat.length;
            float[] mean = new float[K];
            for (float[] ex : existing) for (int i = 0; i < K; i++) mean[i] += ex[i];
            for (int i = 0; i < K; i++) mean[i] /= existing.size();
            float[] out = new float[K];
            for (int i = 0; i < K; i++) out[i] = 0.7f * pcaFeat[i] + 0.3f * mean[i];
            return out;
        }

        void reproject(PcaModel pca) {
            for (Entry e : entries) e.pcaFeatures = pca.project(e.rawFeatures);
        }

        JSONArray toJson() throws JSONException {
            JSONArray arr = new JSONArray();
            for (Entry e : entries) {
                JSONObject obj = new JSONObject();
                obj.put("label", e.correctLabel);
                obj.put("mc", e.matchCount);
                JSONArray feats = new JSONArray();
                for (float v : e.rawFeatures) feats.put(v);
                obj.put("feats", feats);
                arr.put(obj);
            }
            return arr;
        }

        void fromJson(JSONArray arr) throws JSONException {
            entries.clear();
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj  = arr.getJSONObject(i);
                int     label   = obj.getInt("label");
                JSONArray feats = obj.getJSONArray("feats");
                float[] raw     = new float[FEAT_DIM];
                for (int f = 0; f < Math.min(feats.length(), FEAT_DIM); f++) {
                    raw[f] = (float) feats.getDouble(f);
                }

                Entry entry = new Entry(raw, Arrays.copyOf(raw, PCA_K), label);
                entry.matchCount = obj.optInt("mc", 0);
                entries.add(entry);
            }
        }

        private static float euclidean(float[] a, float[] b) {
            int n = Math.min(a.length, b.length);
            float sum = 0f;
            for (int i = 0; i < n; i++) { float d = a[i] - b[i]; sum += d * d; }
            return (float) Math.sqrt(sum);
        }
    }
}
