package com.gesturekey;

import android.content.Context;
import android.os.Environment;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class GestureDataCollector {
    private static final String TAG = "GestureDataCollector";

    private static final String DIR_NAME = "gesturekey_data";
    private static final String KP_FILE  = "keypoint.csv";
    private static final String KP_RICH  = "keypoint_rich.csv";
    private static final String PH_RICH  = "point_history_rich.csv";

    public static final int FEATURES_PALM_FRAME = 42;

    public static final int FEATURES_RICH = 36;

    public static final int FEATURES_TOTAL = FEATURES_PALM_FRAME + FEATURES_RICH;

    public static final int HISTORY_WINDOW = 16;

    public static final int HISTORY_FEATURES_PER_FRAME = 4;

    public static final int HISTORY_FEATURES_TOTAL =
            HISTORY_WINDOW * HISTORY_FEATURES_PER_FRAME + 2;

    public static final int MOVEMENT_STATIONARY  = 0;
    public static final int MOVEMENT_SWIPE_LEFT  = 1;
    public static final int MOVEMENT_SWIPE_RIGHT = 2;
    public static final int MOVEMENT_SWIPE_UP    = 3;
    public static final int MOVEMENT_SWIPE_DOWN  = 4;

    public static final String[] MOVEMENT_NAMES = {
            "STATIONARY", "SWIPE_LEFT", "SWIPE_RIGHT", "SWIPE_UP", "SWIPE_DOWN"
    };

    private volatile boolean collecting   = false;
    private volatile boolean movementMode = false;
    private volatile int     gestureLabel = -1;
    private volatile int     movementLabel = -1;

    private final AtomicInteger samplesKp   = new AtomicInteger(0);
    private final AtomicInteger samplesRich = new AtomicInteger(0);
    private final AtomicInteger samplesPh   = new AtomicInteger(0);

    private final float[][] wristHistory3D = new float[HISTORY_WINDOW][4];
    private int historyHead  = 0;
    private int historyCount = 0;

    private final ExecutorService executorIO = Executors.newSingleThreadExecutor();
    private FileWriter kpWriter;
    private FileWriter kpRichWriter;
    private FileWriter phRichWriter;
    private File outputDir;

    public interface ProgressListener {
        void onSampleCaptured(int label, int totalKp, int totalRich, int totalPh);
        void onError(String message);
    }

    private ProgressListener listener;

    public void initialize(Context context) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            outputDir = new File(context.getExternalFilesDir(null), DIR_NAME);
        } else {
            outputDir = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    DIR_NAME);
        }
        if (!outputDir.exists() && !outputDir.mkdirs()) {
            Log.e(TAG, "Falha ao criar diretório: " + outputDir.getAbsolutePath());
        }
        Log.i(TAG, "Dados → " + outputDir.getAbsolutePath());
    }

    public void setProgressListener(ProgressListener l) { this.listener = l; }

    public void startCollecting(int gestureId, boolean append) {
        if (outputDir == null) { Log.e(TAG, "initialize() não chamado"); return; }
        stopCollecting();

        executorIO.execute(() -> {
            try {
                File kpFile   = new File(outputDir, KP_FILE);
                File richFile = new File(outputDir, KP_RICH);

                kpWriter     = new FileWriter(kpFile,   append);
                kpRichWriter = new FileWriter(richFile, append);

                if (!append || kpFile.length()   == 0) kpWriter.write(buildKpHeader() + "\n");
                if (!append || richFile.length()  == 0) kpRichWriter.write(buildRichHeader() + "\n");

                gestureLabel  = gestureId;
                movementLabel = -1;
                movementMode  = false;
                collecting    = true;
                historyHead   = 0;
                historyCount  = 0;

                Log.i(TAG, "[POSTURA] id=" + gestureId
                        + " (" + PalmHandTaskEngine.gestureIdToName(gestureId) + ")");
            } catch (IOException e) {
                Log.e(TAG, "startCollecting: " + e.getMessage());
                if (listener != null) listener.onError("Erro CSV: " + e.getMessage());
            }
        });
    }

    public void startCollectingMovement(int movementId, boolean append) {
        if (outputDir == null) { Log.e(TAG, "initialize() não chamado"); return; }
        if (movementId < 0 || movementId >= MOVEMENT_NAMES.length) {
            Log.e(TAG, "movementId inválido: " + movementId);
            return;
        }
        stopCollecting();

        executorIO.execute(() -> {
            try {
                File phFile  = new File(outputDir, PH_RICH);
                phRichWriter = new FileWriter(phFile, append);

                if (!append || phFile.length() == 0)
                    phRichWriter.write(buildPhRichHeader() + "\n");

                gestureLabel  = -1;
                movementLabel = movementId;
                movementMode  = true;
                collecting    = true;
                historyHead   = 0;
                historyCount  = 0;

                Log.i(TAG, "[MOVIMENTO] id=" + movementId
                        + " (" + MOVEMENT_NAMES[movementId] + ")");
            } catch (IOException e) {
                Log.e(TAG, "startCollectingMovement: " + e.getMessage());
                if (listener != null) listener.onError("Erro CSV: " + e.getMessage());
            }
        });
    }

    public void stopCollecting() {
        collecting    = false;
        gestureLabel  = -1;
        movementLabel = -1;
        movementMode  = false;
        executorIO.execute(() -> {
            try {
                if (kpWriter     != null) { kpWriter.flush();     kpWriter.close();     kpWriter = null; }
                if (kpRichWriter != null) { kpRichWriter.flush(); kpRichWriter.close(); kpRichWriter = null; }
                if (phRichWriter != null) { phRichWriter.flush(); phRichWriter.close(); phRichWriter = null; }
            } catch (IOException e) {
                Log.w(TAG, "fechar CSVs: " + e.getMessage());
            }
        });
    }

    public void collect(float[][] landmarks) {
        if (!collecting || landmarks == null || landmarks.length < 21) return;

        final int  kpLbl  = gestureLabel;
        final int  phLbl  = movementLabel;
        final boolean isMov = movementMode;

        final float[] palmFrameFeats = new float[FEATURES_PALM_FRAME];
        KeypointClassifierEngine.palmFrameNormalize(landmarks, palmFrameFeats);

        final float[] richFeats = extractRichFeatures(landmarks);

        long nowMs = SystemClock.uptimeMillis();
        int  slot  = historyHead % HISTORY_WINDOW;
        wristHistory3D[slot][0] = landmarks[0][0];
        wristHistory3D[slot][1] = landmarks[0][1];
        wristHistory3D[slot][2] = landmarks[0][2];
        wristHistory3D[slot][3] = nowMs / 1000f;
        historyHead++;
        if (historyCount < HISTORY_WINDOW) historyCount++;

        final float[][] histSnap      = captureHistory3DSnapshot();
        final float     palmFacingNow = HandFeatureExtractor.palmFacingCamera(landmarks);
        final float     thumbZNow     = HandFeatureExtractor.thumbZOffset(landmarks);

        executorIO.execute(() -> {
            try {
                if (!isMov && kpLbl >= 0 && kpWriter != null) {
                    kpWriter.write(buildCsvLine(kpLbl, palmFrameFeats));
                    samplesKp.incrementAndGet();
                }

                if (!isMov && kpLbl >= 0 && kpRichWriter != null) {
                    float[] combined = new float[FEATURES_TOTAL];
                    System.arraycopy(palmFrameFeats, 0, combined, 0,                    FEATURES_PALM_FRAME);
                    System.arraycopy(richFeats,      0, combined, FEATURES_PALM_FRAME,  FEATURES_RICH);
                    kpRichWriter.write(buildCsvLine(kpLbl, combined));
                    samplesRich.incrementAndGet();
                }

                if (phLbl >= 0 && phRichWriter != null
                        && historyCount >= HISTORY_WINDOW && histSnap != null) {
                    float[] phLine = buildPhRichLine(histSnap, palmFacingNow, thumbZNow);
                    phRichWriter.write(buildCsvLine(phLbl, phLine));
                    samplesPh.incrementAndGet();
                }

                if (listener != null) {
                    listener.onSampleCaptured(
                            isMov ? phLbl : kpLbl,
                            samplesKp.get(), samplesRich.get(), samplesPh.get());
                }
            } catch (IOException e) {
                Log.w(TAG, "write: " + e.getMessage());
            }
        });
    }

    static float[] extractRichFeatures(float[][] lm) {
        float[] f = new float[FEATURES_RICH];
        int i = 0;

        f[i++] = HandFeatureExtractor.thumbZOffset(lm);
        f[i++] = HandFeatureExtractor.fingerZSpread(lm);
        f[i++] = clamp(HandFeatureExtractor.thumbZRelativeToIndexMiddle(lm) * 0.5f + 0.5f, 0f, 1f);
        f[i++] = HandFeatureExtractor.palmFacingCamera(lm);

        float[] curl = HandFeatureExtractor.fingerCurlProfile(lm);
        for (int k = 0; k < 15; k++) f[i++] = curl[k];

        f[i++] = clamp(HandFeatureExtractor.thumbCMCAngle(lm) / 90f, 0f, 1.5f);
        f[i++] = clamp(HandFeatureExtractor.thumbAbductionAngle(lm) / 90f, 0f, 1.5f);
        f[i++] = HandFeatureExtractor.thumbFlexRatio(lm);
        f[i++] = HandFeatureExtractor.thumbCurvatureScore(lm);
        f[i++] = clamp(HandFeatureExtractor.thumbTipPalmProximity(lm) * 2f + 0.5f, 0f, 1f);

        f[i++] = clamp(HandFeatureExtractor.thumbTipToIndexBaseDist(lm) / 1.2f, 0f, 1f);
        f[i++] = clamp(HandFeatureExtractor.thumbIndexOpenAngle(lm) / 90f, 0f, 1.5f);
        f[i++] = HandFeatureExtractor.indexStraightness(lm);
        f[i++] = HandFeatureExtractor.indexFingerExtensionScore(lm);

        f[i++] = HandFeatureExtractor.middleFingerExtensionScore(lm);
        f[i++] = clamp(HandFeatureExtractor.indexMiddleAxisAngle(lm) / 30f * 0.5f, 0f, 1f);
        f[i++] = clamp(HandFeatureExtractor.indexMiddleMCPSpread(lm) / 0.5f, 0f, 1f);
        f[i++] = (HandFeatureExtractor.indexMiddleParallelism3D(lm) + 1f) * 0.5f;

        float[] tipDist = HandFeatureExtractor.tipDistanceMatrix(lm);
        f[i++] = clamp(tipDist[0] * 0.8f, 0f, 1f);
        f[i++] = clamp(tipDist[3] * 0.8f, 0f, 1f);
        f[i++] = clamp(tipDist[4] * 0.8f, 0f, 1f);
        f[i++] = clamp(tipDist[7] * 0.8f, 0f, 1f);

        if (i != FEATURES_RICH) Log.e(TAG, "BUG extractRichFeatures: i=" + i);
        return f;
    }

    private static float[] buildPhRichLine(float[][] hist, float palmFacing, float thumbZ) {
        float[] out = new float[HISTORY_FEATURES_TOTAL];
        int idx = 0;

        float ox = hist[0][0], oy = hist[0][1], oz = hist[0][2];

        for (int k = 0; k < HISTORY_WINDOW; k++) {
            out[idx++] = hist[k][0] - ox;
            out[idx++] = hist[k][1] - oy;
            out[idx++] = hist[k][2] - oz;

            if (k == 0) {
                out[idx++] = 0f;
            } else {
                float ddx = hist[k][0] - hist[k-1][0];
                float ddy = hist[k][1] - hist[k-1][1];
                float ddz = hist[k][2] - hist[k-1][2];
                float dist = (float) Math.sqrt(ddx*ddx + ddy*ddy + ddz*ddz);
                float dt   = Math.max(1e-4f, hist[k][3] - hist[k-1][3]);
                out[idx++] = Math.min(dist / dt, 3f);
            }
        }

        out[idx++] = palmFacing;
        out[idx]   = clamp(thumbZ * 5f + 0.5f, 0f, 1f);
        return out;
    }

    private static String buildKpHeader() {
        StringBuilder sb = new StringBuilder("label");
        for (int i = 0; i < 21; i++) sb.append(",pf_x").append(i).append(",pf_y").append(i);
        return sb.toString();
    }

    private static String buildRichHeader() {
        StringBuilder sb = new StringBuilder(buildKpHeader());

        sb.append(",z_thumb_offset,z_finger_spread,z_thumb_rel_im,palm_facing");

        String[] fg = {"idx","mid","rng","pky"};
        String[] jt = {"mcp","pip","dip"};
        for (String fi : fg) for (String ji : jt) sb.append(",curl_").append(fi).append("_").append(ji);
        sb.append(",curl_mid_avg,curl_idx_avg,curl_pky_avg");

        sb.append(",thumb_cmc_norm,thumb_abduction_norm,thumb_flex_ratio");
        sb.append(",thumb_curvature,thumb_palm_prox");

        sb.append(",thumb_tip_idx_dist,thumb_idx_open_norm");
        sb.append(",idx_straightness,idx_ext_score");

        sb.append(",mid_ext_score,idx_mid_axis_norm");
        sb.append(",idx_mid_mcp_spread,idx_mid_par3d");

        sb.append(",tipdist_thumb_idx,tipdist_thumb_pky");
        sb.append(",tipdist_idx_mid,tipdist_mid_rng");
        return sb.toString();
    }

    private static String buildPhRichHeader() {
        StringBuilder sb = new StringBuilder("label");
        for (int k = 0; k < HISTORY_WINDOW; k++) {
            sb.append(",dx").append(k).append(",dy").append(k)
                    .append(",dz").append(k).append(",vel").append(k);
        }
        sb.append(",palm_facing,thumb_z_ctx");
        return sb.toString();
    }

    private static String buildCsvLine(int label, float[] features) {
        StringBuilder sb = new StringBuilder();
        sb.append(label);
        for (float v : features) sb.append(',').append(String.format("%.6f", v));
        sb.append('\n');
        return sb.toString();
    }

    private float[][] captureHistory3DSnapshot() {
        if (historyCount < HISTORY_WINDOW) return null;
        float[][] snap = new float[HISTORY_WINDOW][4];
        for (int k = 0; k < HISTORY_WINDOW; k++) {
            int idx = (historyHead - HISTORY_WINDOW + k) % HISTORY_WINDOW;
            if (idx < 0) idx += HISTORY_WINDOW;
            System.arraycopy(wristHistory3D[idx], 0, snap[k], 0, 4);
        }
        return snap;
    }

    private static float clamp(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    @Deprecated
    static float[] normalizeLandmarks(float[][] lm) {
        float ox = lm[0][0], oy = lm[0][1];
        float dx = lm[9][0] - ox, dy = lm[9][1] - oy;
        float scale = (float) Math.sqrt(dx * dx + dy * dy);
        if (scale < 1e-6f) scale = 1f;
        float[] out = new float[42];
        for (int i = 0; i < 21; i++) {
            out[i*2]   = (lm[i][0] - ox) / scale;
            out[i*2+1] = (lm[i][1] - oy) / scale;
        }
        return out;
    }

    public boolean isCollecting()    { return collecting; }
    public boolean isMovementMode()  { return movementMode; }
    public int     getCurrentLabel() { return movementMode ? movementLabel : gestureLabel; }
    public int     getSamplesKp()    { return samplesKp.get(); }
    public int     getSamplesRich()  { return samplesRich.get(); }
    public int     getSamplesPh()    { return samplesPh.get(); }
    public String  getOutputPath()   { return outputDir != null ? outputDir.getAbsolutePath() : "N/A"; }

    public void close() {
        stopCollecting();
        executorIO.shutdown();
    }
}
