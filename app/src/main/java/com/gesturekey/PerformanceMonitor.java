package com.gesturekey;

import android.os.SystemClock;
import android.util.Log;

public final class PerformanceMonitor {
    private static final String TAG = "PerfMonitor";

    private static final int LATENCY_HISTORY = 120;
    private static final int N_GESTURES      = 36;
    private static final int RECENT_WINDOW   = 30;

    private final long[] latencyRingMs  = new long[LATENCY_HISTORY];
    private final long[] mediapipeRingMs= new long[LATENCY_HISTORY];
    private final long[] classifyRingMs = new long[LATENCY_HISTORY];
    private int latencyHead  = 0;
    private int latencyCount = 0;

    private long frameStartMs   = 0L;
    private long mediapipeEndMs = 0L;

    private final int[] dispatchCount   = new int[N_GESTURES];
    private final int[] correctionCount = new int[N_GESTURES];
    private int totalDispatches    = 0;
    private int totalCorrections   = 0;
    private long lastDispatchMs    = 0L;
    private int  lastDispatchId    = -1;

    private final int[] recentIds = new int[RECENT_WINDOW];
    private int recentHead = 0;

    private int    frameCount    = 0;
    private long   fpsWindowStart= 0L;
    private float  recentFPS     = 0f;
    private static final long FPS_WINDOW_MS = 3000L;

    public enum LatencyPhase { CAMERA, MEDIAPIPE, CLASSIFY, DISPATCH }

    public void onFrameStart() {
        frameStartMs = SystemClock.elapsedRealtime();
        frameCount++;
        long now = SystemClock.elapsedRealtime();
        if (now - fpsWindowStart >= FPS_WINDOW_MS) {
            recentFPS = frameCount * 1000f / (now - fpsWindowStart + 1);
            frameCount = 0;
            fpsWindowStart = now;
        }
    }

    public void onMediaPipeDone() {
        mediapipeEndMs = SystemClock.elapsedRealtime();
    }

    public void onFrameClassified(int gestureId) {
        long now     = SystemClock.elapsedRealtime();
        long totalMs = now - frameStartMs;
        long mpMs    = mediapipeEndMs - frameStartMs;
        long clMs    = now - mediapipeEndMs;

        latencyRingMs[latencyHead % LATENCY_HISTORY]   = totalMs;
        mediapipeRingMs[latencyHead % LATENCY_HISTORY] = mpMs;
        classifyRingMs[latencyHead % LATENCY_HISTORY]  = clMs;
        latencyHead++;
        if (latencyCount < LATENCY_HISTORY) latencyCount++;

        recentIds[recentHead % RECENT_WINDOW] = (gestureId >= 0 && gestureId < N_GESTURES)
                ? gestureId : N_GESTURES - 1;
        recentHead++;
    }

    public void onGestureDispatched(int gestureId) {
        if (gestureId < 0 || gestureId >= N_GESTURES) return;
        dispatchCount[gestureId]++;
        totalDispatches++;
        lastDispatchMs = SystemClock.elapsedRealtime();
        lastDispatchId = gestureId;
    }

    public void onCorrection(int predictedId, int correctId) {
        if (predictedId >= 0 && predictedId < N_GESTURES) correctionCount[predictedId]++;
        totalCorrections++;
        long sinceLast = SystemClock.elapsedRealtime() - lastDispatchMs;
        if (sinceLast < 2000L && predictedId == lastDispatchId) {
            Log.d(TAG, "False positive detectado: " + gestureNameShort(predictedId)
                    + " → " + gestureNameShort(correctId)
                    + " (" + sinceLast + "ms após dispatch)");
        }
    }

    public long latencyPercentile(int p) {
        if (latencyCount == 0) return 0L;
        long[] sorted = new long[latencyCount];
        System.arraycopy(latencyRingMs, 0, sorted, 0, latencyCount);
        java.util.Arrays.sort(sorted);
        int idx = (int)Math.ceil(p / 100.0 * latencyCount) - 1;
        return sorted[Math.max(0, Math.min(idx, latencyCount-1))];
    }

    public float avgMediaPipeMs() {
        if (latencyCount == 0) return 0f;
        long sum = 0;
        for (int i = 0; i < latencyCount; i++) sum += mediapipeRingMs[i];
        return (float)sum / latencyCount;
    }

    public float avgClassifyMs() {
        if (latencyCount == 0) return 0f;
        long sum = 0;
        for (int i = 0; i < latencyCount; i++) sum += classifyRingMs[i];
        return (float)sum / latencyCount;
    }

    public float gestureEstimatedPrecision(int gestureId) {
        if (gestureId < 0 || gestureId >= N_GESTURES) return 0f;
        int dispatched = dispatchCount[gestureId];
        if (dispatched == 0) return 1f;
        int corrected  = correctionCount[gestureId];
        return Math.max(0f, 1f - (float)corrected / dispatched);
    }

    public float classifierStability() {
        if (recentHead == 0) return 0f;
        int n = Math.min(recentHead, RECENT_WINDOW);
        int[] count = new int[N_GESTURES];
        for (int i = 0; i < n; i++) {
            int id = recentIds[(recentHead - n + i + RECENT_WINDOW * 100) % RECENT_WINDOW];
            if (id >= 0 && id < N_GESTURES) count[id]++;
        }
        int maxCount = 0;
        for (int c : count) if (c > maxCount) maxCount = c;
        return (float)maxCount / n;
    }

    public float fps() { return recentFPS; }

    public float falsePositiveRate() {
        if (totalDispatches == 0) return 0f;
        return (float)totalCorrections / totalDispatches;
    }

    public int mostProblematicGesture() {
        int best = -1, bestCount = 0;
        for (int i = 0; i < N_GESTURES; i++) {
            if (correctionCount[i] > bestCount) { bestCount=correctionCount[i]; best=i; }
        }
        return best;
    }

    public String toDebugOverlay() {
        long p50 = latencyPercentile(50);
        long p95 = latencyPercentile(95);
        float stab = classifierStability();
        return String.format("%.0ffps | lat: %dms p50 / %dms p95 | stab: %.0f%%",
                recentFPS, p50, p95, stab * 100f);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("PerformanceMonitor {\n");
        sb.append(String.format("  FPS: %.1f\n", recentFPS));
        sb.append(String.format("  Latência (p50/p95/p99): %d/%d/%dms\n",
                latencyPercentile(50), latencyPercentile(95), latencyPercentile(99)));
        sb.append(String.format("  MediaPipe avg: %.1fms  |  Classify avg: %.1fms\n",
                avgMediaPipeMs(), avgClassifyMs()));
        sb.append(String.format("  Estabilidade: %.1f%%\n", classifierStability()*100f));
        sb.append(String.format("  Dispatches: %d  |  Correções: %d  |  FP rate: %.1f%%\n",
                totalDispatches, totalCorrections, falsePositiveRate()*100f));
        int prob = mostProblematicGesture();
        if (prob >= 0 && correctionCount[prob] > 0) {
            sb.append(String.format("  Gesto mais problemático: %s (%d correções, prec=%.0f%%)\n",
                    gestureNameShort(prob), correctionCount[prob],
                    gestureEstimatedPrecision(prob)*100f));
        }
        sb.append("}");
        return sb.toString();
    }

    public void logReport() {
        Log.i(TAG, toString());
    }

    public void reset() {
        java.util.Arrays.fill(latencyRingMs, 0L);
        java.util.Arrays.fill(dispatchCount, 0);
        java.util.Arrays.fill(correctionCount, 0);
        latencyHead = latencyCount = 0;
        totalDispatches = totalCorrections = 0;
        frameCount = 0;
        fpsWindowStart = SystemClock.elapsedRealtime();
    }

    private static String gestureNameShort(int id) {
        if (id < 0 || id >= 35) return "NO_GESTURE";
        try { return PalmHandTaskEngine.gestureIdToName(id); } catch (Exception e) { return "G"+id; }
    }
}
