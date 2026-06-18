package com.gesturekey;

import android.os.SystemClock;
import java.util.Arrays;

final class GestureStabilizer {
    private static final float EWA_ALPHA     = 0.35f;
    private static final float WIN_THRESHOLD = 0.48f;
    private static final int   MIN_FRAMES    = 1;
    private static final long  MIN_ANY_MS    = 50L;

    private static final int[][] SLOW_PAIRS = {
        { 0,  1, 200}, { 1,  0, 180},
        { 1,  7, 200}, { 0,  5, 180},
        { 5, 26, 180}, {26,  5, 180},
        { 4, 25, 150}, {25,  4, 150},
        {23, 32, 160}, {32, 23, 160},
        {15,  4, 130}, { 4, 15, 130},
        { 6,  5, 160}, { 5,  6, 160},
        { 2, 25, 150}, {25,  2, 150},
        {11, 14, 140}, {14, 11, 140},
        {19,  0,  80}, {20,  0,  80},
        {33, 19, 120}, {34, 20, 120},
    };

    private static final int N_CLASSES      = 36;
    private static final int NO_GESTURE_IDX = 35;

    private final float[] scores = new float[N_CLASSES];
    private int   frameCount  = 0;
    private int   lastEmitted = -1;
    private long  lastEmitMs  = 0L;

    public int filter(float[] probs, boolean hasGesture) {
        frameCount++;

        if (!hasGesture || probs == null) {
            for (int i = 0; i < N_CLASSES; i++) scores[i] *= (1f - EWA_ALPHA);
            scores[NO_GESTURE_IDX] += EWA_ALPHA;
        } else {
            int limit = Math.min(probs.length, NO_GESTURE_IDX);
            for (int i = 0; i < limit; i++) {
                scores[i] = scores[i] * (1f - EWA_ALPHA) + probs[i] * EWA_ALPHA;
            }
            scores[NO_GESTURE_IDX] *= (1f - EWA_ALPHA);
        }

        if (frameCount < MIN_FRAMES) return lastEmitted;

        int   winner    = NO_GESTURE_IDX;
        float bestScore = WIN_THRESHOLD;
        for (int i = 0; i < N_CLASSES; i++) {
            if (scores[i] > bestScore) { bestScore = scores[i]; winner = i; }
        }
        int winnerId = fromIdx(winner);

        if (winnerId != lastEmitted && lastEmitted >= 0) {
            long elapsed = SystemClock.elapsedRealtime() - lastEmitMs;
            if (elapsed < minTransMs(lastEmitted, winnerId)) return lastEmitted;
            lastEmitMs = SystemClock.elapsedRealtime();
        } else if (lastEmitMs == 0L) {
            lastEmitMs = SystemClock.elapsedRealtime();
        }
        lastEmitted = winnerId;
        return lastEmitted;
    }

    public int filter(int gestureId) {
        if (gestureId < 0) return filter(null, false);
        float[] oneHot = new float[NO_GESTURE_IDX];
        int idx = toIdx(gestureId);
        if (idx >= 0 && idx < NO_GESTURE_IDX) oneHot[idx] = 1.0f;
        return filter(oneHot, true);
    }

    public void reset() {
        Arrays.fill(scores, 0f); frameCount = 0; lastEmitted = -1; lastEmitMs = 0L;
    }

    public float   scoreOf(int id) { int idx = toIdx(id); return idx >= 0 && idx < N_CLASSES ? scores[idx] : 0f; }

    public float[] getScoreDistribution() {
        float total = 0f; for (int i=0;i<35;i++) total += scores[i];
        float[] dist = new float[35];
        if (total > 1e-6f) for (int i=0;i<35;i++) dist[i] = scores[i] / total;
        return dist;
    }

    private long minTransMs(int from, int to) {
        for (int[] p : SLOW_PAIRS) if (p[0]==from && p[1]==to) return p[2];
        return MIN_ANY_MS;
    }

    private static int toIdx(int id)  { return (id >= 0 && id < NO_GESTURE_IDX) ? id : NO_GESTURE_IDX; }
    private static int fromIdx(int i) { return (i == NO_GESTURE_IDX) ? -1 : i; }
}

final class PalmStabilizer {
    private static final int WRIST=0, THUMB_CMC=1, INDEX_MCP=5, MIDDLE_MCP=9, RING_MCP=13, PINKY_MCP=17;
    private static final int[] PALM_BASE = {WRIST, THUMB_CMC, INDEX_MCP, MIDDLE_MCP, RING_MCP, PINKY_MCP};
    private static final int N_BASE = 6;

    private static final float Q_POS = 0.00015f, Q_VEL = 0.0012f, Q_ACC = 0.0080f;
    private static final float R_MEAS = 0.00008f;
    private static final float DT = 1f/30f, DT2 = 0.5f*DT*DT;
    private static final int   WARMUP_FRAMES = 2;

    private static final class EKF1D {
        float x, vx, ax;
        float p00, p01, p02, p11, p12, p22;
        boolean initialized;

        EKF1D() { initialized = false; }

        void init(float m) {
            x=m; vx=0f; ax=0f;
            p00=Q_POS*10f; p11=Q_VEL*10f; p22=Q_ACC*10f; p01=p02=p12=0f;
            initialized = true;
        }

        void predict() {
            float xN=x+vx*DT+ax*DT2, vxN=vx+ax*DT;
            float fp00=p00+p01*DT+p02*DT2, fp01=p01+p11*DT+p12*DT2, fp02=p02+p12*DT+p22*DT2;
            float fp11=p11+p12*DT, fp12=p12+p22*DT, fp22=p22;
            p00=fp00+fp01*DT+fp02*DT2+Q_POS; p01=fp01+fp11*DT+fp12*DT2;
            p02=fp02+fp12*DT+fp22*DT2; p11=fp11+fp12*DT+Q_VEL; p12=fp12+fp22*DT; p22=fp22+Q_ACC;
            x=xN; vx=vxN; ax=ax;
        }

        float update(float m) {
            float S=p00+R_MEAS, K0=p00/S, K1=p01/S, K2=p02/S, innov=m-x;
            x+=K0*innov; vx+=K1*innov; ax+=K2*innov;
            p00-=K0*p00; p01-=K0*p01; p02-=K0*p02;
            p11-=K1*p01; p12-=K1*p02; p22-=K2*p02;
            if(p00<Q_POS)p00=Q_POS; if(p11<Q_VEL)p11=Q_VEL; if(p22<Q_ACC)p22=Q_ACC;
            return x;
        }

        float estimatedPosition() { return x; }
        float estimatedVelocity() { return vx; }
    }

    private final EKF1D[] ekfX = new EKF1D[21];
    private final EKF1D[] ekfY = new EKF1D[21];
    private final float[] prevBaseX = new float[N_BASE], prevBaseY = new float[N_BASE];
    private final float[][] baseVarX = new float[N_BASE][3], baseVarY = new float[N_BASE][3];
    private int varHead = 0;
    private Quaternion smoothOrientation = Quaternion.IDENTITY;
    private static final float ORIENT_ALPHA = 0.25f;
    private int framesSeen = 0;
    private boolean anchorInitialized = false;
    private final float[][] outputLm = new float[21][3];

    public PalmStabilizer() {
        for (int i = 0; i < 21; i++) { ekfX[i] = new EKF1D(); ekfY[i] = new EKF1D(); }
    }

    public float[][] stabilize(float[][] lm) {
        framesSeen++;

        if (framesSeen <= WARMUP_FRAMES) {
            for (int i = 0; i < 21; i++) {
                if (!ekfX[i].initialized) { ekfX[i].init(lm[i][0]); ekfY[i].init(lm[i][1]); }
                outputLm[i][0]=lm[i][0]; outputLm[i][1]=lm[i][1]; outputLm[i][2]=lm[i][2];
            }
            for (int k=0;k<N_BASE;k++) { prevBaseX[k]=lm[PALM_BASE[k]][0]; prevBaseY[k]=lm[PALM_BASE[k]][1]; }
            anchorInitialized = true;
            updateOrientation(lm);
            return outputLm;
        }

        float[] transform = null;
        if (anchorInitialized) {
            float[] srcX=new float[N_BASE], srcY=new float[N_BASE];
            float[] dstX=new float[N_BASE], dstY=new float[N_BASE], weights=new float[N_BASE];
            for (int k=0;k<N_BASE;k++) {
                srcX[k]=prevBaseX[k]; srcY[k]=prevBaseY[k];
                dstX[k]=lm[PALM_BASE[k]][0]; dstY[k]=lm[PALM_BASE[k]][1];
                weights[k] = adaptiveWeight(k);
            }
            transform = Mat2.rigidTransform2D(srcX, srcY, dstX, dstY, weights);
        }

        float[][] anchoredLm = new float[21][3];
        for (int i=0;i<21;i++) {
            anchoredLm[i][2] = lm[i][2];
            if (transform != null) {
                float cos=transform[0], sin=transform[1], tx=transform[2], ty=transform[3];
                float dx=lm[i][0]-tx, dy=lm[i][1]-ty;
                anchoredLm[i][0] =  cos*dx + sin*dy;
                anchoredLm[i][1] = -sin*dx + cos*dy;
            } else { anchoredLm[i][0]=lm[i][0]; anchoredLm[i][1]=lm[i][1]; }
        }

        updateVarianceTrackers(lm);
        for (int k=0;k<N_BASE;k++) { prevBaseX[k]=lm[PALM_BASE[k]][0]; prevBaseY[k]=lm[PALM_BASE[k]][1]; }

        for (int i=0;i<21;i++) {
            ekfX[i].predict(); ekfY[i].predict();
            float fx=ekfX[i].update(anchoredLm[i][0]), fy=ekfY[i].update(anchoredLm[i][1]);
            if (transform != null) {
                float cos=transform[0], sin=transform[1], tx=transform[2], ty=transform[3];
                outputLm[i][0] = cos*fx - sin*fy + tx;
                outputLm[i][1] = sin*fx + cos*fy + ty;
            } else { outputLm[i][0]=fx; outputLm[i][1]=fy; }
            outputLm[i][2] = lm[i][2];
        }

        updateOrientation(outputLm);
        return outputLm;
    }

    private void updateOrientation(float[][] lm) {
        smoothOrientation = Quaternion.slerp(smoothOrientation, Quaternion.fromPalmLandmarks(lm), ORIENT_ALPHA);
    }

    public Quaternion getSmoothedOrientation() { return smoothOrientation; }

    public float getOrientationAngularSpeed() {
        float dvx = ekfX[9].estimatedVelocity() - ekfX[0].estimatedVelocity();
        float dvy = ekfY[9].estimatedVelocity() - ekfY[0].estimatedVelocity();
        float palmScale = HandFeatureExtractor.palmScaleRobust(outputLm);
        if (palmScale < 1e-6f) return 0f;
        return (float)Math.sqrt(dvx*dvx + dvy*dvy) / palmScale * (float)(180.0/Math.PI);
    }

    private float adaptiveWeight(int k) {
        int n = Math.min(varHead, 3);
        if (n < 2) return 1f;
        float sx=0,sy=0,sx2=0,sy2=0;
        for (int i=0;i<n;i++) { sx+=baseVarX[k][i]; sx2+=baseVarX[k][i]*baseVarX[k][i]; sy+=baseVarY[k][i]; sy2+=baseVarY[k][i]*baseVarY[k][i]; }
        return 1f / (1f + ((sx2/n-(sx/n)*(sx/n)) + (sy2/n-(sy/n)*(sy/n))) * 10000f);
    }

    private void updateVarianceTrackers(float[][] lm) {
        int idx = varHead % 3;
        for (int k=0;k<N_BASE;k++) { baseVarX[k][idx]=lm[PALM_BASE[k]][0]; baseVarY[k][idx]=lm[PALM_BASE[k]][1]; }
        varHead++;
    }

    public void reset() {
        for (int i=0;i<21;i++) { ekfX[i].initialized=false; ekfY[i].initialized=false; }
        anchorInitialized=false; framesSeen=0; varHead=0; smoothOrientation=Quaternion.IDENTITY;
    }

    public float[] estimatedVelocity(int i)     { return new float[]{ ekfX[i].estimatedVelocity(), ekfY[i].estimatedVelocity() }; }
    public float[] estimatedAcceleration(int i) { return new float[]{ ekfX[i].ax, ekfY[i].ax }; }
    public boolean isInitialized()              { return framesSeen > WARMUP_FRAMES; }
}
