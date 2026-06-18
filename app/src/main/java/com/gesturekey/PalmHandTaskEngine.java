package com.gesturekey;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.core.Delegate;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;

import java.util.Arrays;
import java.util.List;

public class PalmHandTaskEngine {
    private static final String TAG        = "PalmHandTaskEngine";
    private static final String MODEL_TASK = "hand_landmarker.task";

    private int numHands = GestureKeySettings.DEFAULT_NUM_HANDS;
    private static final float MIN_HAND_DETECTION_CONF = 0.45f;
    private static final float MIN_HAND_PRESENCE_CONF  = 0.45f;
    private static final float MIN_HAND_TRACKING_CONF  = 0.40f;

    private static final int RING_SIZE              = 8;
    private static final int VOTE_WINDOW            = 5;

    private static final int NEUTRAL_CLEAR_FRAMES   = 3;

    private static final int   CALIBRATION_FRAMES = 8;
    private static final float CALIBRATION_EMA    = 0.06f;
    private static final float REFERENCE_PALM     = 0.38f;
    private static final float MIN_SCALE          = 0.4f;
    private static final float MAX_SCALE          = 2.2f;

    private static final float PF_EXTEND_MARGIN = 0.10f;

    private static final float EXTEND_SCORE_THRESHOLD = 0.55f;

    private static final float PF_HALF_TIP_MIN_ABOVE_PIP = 0.03f;

    private static final float PF_SPREAD_PEACE  = 0.32f;
    private static final float PF_CROSS_THRESH  = 0.10f;
    private static final float PF_SURFER_SPREAD = 0.75f;

    private static final int STABLE_MIN_FAST    = 1;
    private static final int STABLE_MIN_NORMAL  = 2;
    private static final int STABLE_MIN_COMPLEX = 3;

    private static final float BASE_PINCH_CLOSE = 0.07f;
    private static final float BASE_PINCH_OPEN  = 0.13f;
    private static final float BASE_DIRECTION   = 0.10f;
    private static final float BASE_SPREAD_HIGH = 0.04f;
    private static final float BASE_SPREAD_LOW  = 0.02f;

    private static final float BUNNY_MIDDLE_RESCUE  = 0.82f;

    private static final float BUNNY_THUMB_GAP_MAX  = 0.20f;

    private HandLandmarker   handLandmarker;
    private volatile boolean initialized = false;
    private final Handler    handlerMain = new Handler(Looper.getMainLooper());

    private static final int  ACTIVE_HAND_HYSTERESIS = 6;
    private static final int  GESTURE_ID_OPEN_HAND   = 0;
    private static final int  GESTURE_ID_FIST        = 1;
    private int   activeHandScore0   = 0;
    private int   activeHandScore1   = 0;
    private int   activeHandIndex    = 0;
    private int   stableHandFrames   = 0;

    private final int[] ringIds       = new int[RING_SIZE];
    private int         ringHead      = 0;
    private int         lastStable    = -1;
    private int         consecutive   = 0;
    private int         neutralStreak = 0;

    private float   smoothConf  = 0f;
    private float   calibSum    = 0f;
    private int     calibFrames = 0;
    private boolean calibrated  = false;
    private float   scaleFactor = 1.0f;

    private float threshPinchCloseSq;
    private float threshPinchOpenSq;
    private float threshDirection;

    private float pfAxX, pfAxY;
    private float pfAyX, pfAyY;
    private float pfScale;

    private ThumbClassifierEngine thumbClassifier;

    private final MotionTrackers.IndexTipTracker indexTipTracker = new MotionTrackers.IndexTipTracker();

    private final MotionTrackers.PointHistoryTracker wristTracker = new MotionTrackers.PointHistoryTracker();

    private static final int   ANGLE_HIST_SIZE = 10;

    private static final float TILT_DELTA_DEG  = 18f;

    private static final float TILT_SPEED_MIN  = 2.2f;

    private static final int   TILT_WINDOW     = 4;
    private final float[] palmAngleHist  = new float[ANGLE_HIST_SIZE];
    private int           palmAngleHead  = 0;
    private int           palmAngleCount = 0;

    private final HandFeatureExtractor.LandmarkStabilityTracker indexStabilityTracker =
            new HandFeatureExtractor.LandmarkStabilityTracker(8);

    private final PalmStabilizer palmStabilizer = new PalmStabilizer();

    public interface ResultListener {
        void onResult(EngineResult result);
        void onError(String message);
    }

    public static class EngineResult {
        public final float[][] landmarks;
        public final boolean   isRightHand;
        public final int       gestureId;
        public final String    gestureName;
        public final float     confidence;
        public final boolean   stable;
        public final boolean   handPresent;
        public final float     handednessScore;

        public final HandFeatureExtractor.HullFeatures hull;
        public final MotionTrackers.IndexTipTracker.TipSnapshot     tipSnapshot;

        public EngineResult(float[][] lm, boolean rh, int gid, String gname,
                            float conf, boolean stable, boolean present, float score,
                            HandFeatureExtractor.HullFeatures h,
                            MotionTrackers.IndexTipTracker.TipSnapshot t) {
            this.landmarks       = lm;
            this.isRightHand     = rh;
            this.gestureId       = gid;
            this.gestureName     = gname;
            this.confidence      = conf;
            this.stable          = stable;
            this.handPresent     = present;
            this.handednessScore = score;
            this.hull            = (h != null) ? h : HandFeatureExtractor.HullFeatures.empty();
            this.tipSnapshot     = (t != null) ? t : MotionTrackers.IndexTipTracker.TipSnapshot.empty();
        }

        public EngineResult(float[][] lm, boolean rh, int gid, String gname,
                            float conf, boolean stable, boolean present, float score) {
            this(lm, rh, gid, gname, conf, stable, present, score, null, null);
        }

        public static EngineResult noHand() {
            return new EngineResult(null, false, -1, "NO_HAND", 0f, false, false, 0f);
        }
    }

    public void initialize(Context context, ResultListener listener) {
        applyScale(1.0f);
        numHands = GestureKeySettings.getNumHands(context);

        thumbClassifier = new ThumbClassifierEngine();
        thumbClassifier.initialize(context);

        long t0 = android.os.SystemClock.elapsedRealtime();
        if (!tryInitWithDelegate(context, listener, Delegate.GPU)) {
            Log.w(TAG, "GPU falhou — iniciando com CPU");
            tryInitWithDelegate(context, listener, Delegate.CPU);
        }
        if (initialized) {
            Log.i(TAG, "HandLandmarker pronto em "
                    + (android.os.SystemClock.elapsedRealtime() - t0) + "ms | Thumb: "
                    + (thumbClassifier.isAvailable() ? "neural" : "geometrico"));
        }
    }

    public void detectAsync(Bitmap bitmap, long frameTimestampMs) {
        if (!initialized || handLandmarker == null) return;
        try {
            handLandmarker.detectAsync(new BitmapImageBuilder(bitmap).build(), frameTimestampMs);
        } catch (Exception e) {
            Log.w(TAG, "detectAsync: " + e.getMessage());
        }
    }

    private int selectActiveHand(HandLandmarkerResult result,
                                  int[] gestureIds, float[] confs) {
        boolean h0Active = (gestureIds[0] != GESTURE_ID_OPEN_HAND
                && gestureIds[0] != GESTURE_ID_FIST && gestureIds[0] >= 0);
        boolean h1Active = (gestureIds[1] != GESTURE_ID_OPEN_HAND
                && gestureIds[1] != GESTURE_ID_FIST && gestureIds[1] >= 0);

        boolean h0Better = confs[0] > confs[1] + 0.10f;
        boolean h1Better = confs[1] > confs[0] + 0.10f;

        if (h0Active) activeHandScore0 = Math.min(activeHandScore0 + 2, 20);
        else          activeHandScore0 = Math.max(activeHandScore0 - 1, 0);
        if (h1Active) activeHandScore1 = Math.min(activeHandScore1 + 2, 20);
        else          activeHandScore1 = Math.max(activeHandScore1 - 1, 0);

        int candidate = (activeHandScore0 >= activeHandScore1) ? 0 : 1;

        if (Math.abs(activeHandScore0 - activeHandScore1) <= 2) {
            if (h0Better) candidate = 0;
            else if (h1Better) candidate = 1;
        }

        if (candidate == activeHandIndex) {
            stableHandFrames = 0;
        } else {
            stableHandFrames++;
            if (stableHandFrames < ACTIVE_HAND_HYSTERESIS) {
                candidate = activeHandIndex;
            } else {
                activeHandIndex  = candidate;
                stableHandFrames = 0;
            }
        }
        return activeHandIndex;
    }

    private EngineResult processSDKResult(HandLandmarkerResult result) {
        if (result == null || result.landmarks() == null || result.landmarks().isEmpty()) {
            pushRing(-1);
            indexStabilityTracker.reset();
            indexTipTracker.reset();
            wristTracker.reset();
            palmAngleCount = 0;
            palmStabilizer.reset();

            smoothConf *= 0.60f;
            return EngineResult.noHand();
        }

        int handIndex = 0;
        if (numHands == 2 && result.landmarks().size() >= 2) {
            int[]   quickIds  = {-1, -1};
            float[] quickConf = {0f, 0f};
            for (int hi = 0; hi < 2; hi++) {
                List<NormalizedLandmark> hl = result.landmarks().get(hi);
                if (hl.size() < 21) continue;

                float minX = 1f, maxX = 0f, minY = 1f, maxY = 0f;
                for (NormalizedLandmark nl : hl) {
                    if (nl.x() < minX) minX = nl.x(); if (nl.x() > maxX) maxX = nl.x();
                    if (nl.y() < minY) minY = nl.y(); if (nl.y() > maxY) maxY = nl.y();
                }
                float sx = maxX - minX, sy = maxY - minY;

                quickConf[hi] = (float) Math.sqrt(sx * sx + sy * sy);

                quickIds[hi]  = (sy > 0.25f && sx > 0.20f) ? GESTURE_ID_OPEN_HAND
                                                             : GESTURE_ID_FIST + 1;
            }
            handIndex = selectActiveHand(result, quickIds, quickConf);
        }

        List<NormalizedLandmark> lmList = result.landmarks().get(handIndex);
        if (lmList.size() < 21) { pushRing(-1); smoothConf *= 0.60f; return EngineResult.noHand(); }

        float[][] lm = new float[21][3];
        float minX = 1f, maxX = 0f, minY = 1f, maxY = 0f;
        for (int i = 0; i < 21; i++) {
            NormalizedLandmark nl = lmList.get(i);
            lm[i][0] = nl.x();
            lm[i][1] = nl.y();
            lm[i][2] = nl.z();
            if (nl.x() < minX) minX = nl.x();
            if (nl.x() > maxX) maxX = nl.x();
            if (nl.y() < minY) minY = nl.y();
            if (nl.y() > maxY) maxY = nl.y();
        }

        float spreadX = maxX - minX;
        float spreadY = maxY - minY;
        if (spreadX < 0.02f && spreadY < 0.02f) {
            pushRing(-1); smoothConf *= 0.60f;
            return EngineResult.noHand();
        }

        float spreadMin = Math.min(spreadX, spreadY);
        float spreadMax = Math.max(spreadX, spreadY);
        float spreadQuality;
        if (spreadMin < 0.05f) {
            spreadQuality = spreadMin / 0.05f;
        } else if (spreadMax > 0.95f) {
            spreadQuality = Math.max(0f, 1f - (spreadMax - 0.95f) / 0.05f);
        } else {
            spreadQuality = 1.0f;
        }

        float boneIdx  = palmBone(lm, 5);
        float boneMid  = palmBone(lm, 9);
        float boneRatio = (boneMid > 0.001f) ? boneIdx / boneMid : 1f;
        float boneQuality = Math.max(0f, 1f - Math.abs(boneRatio - 1.0f) / 0.6f);
        float landmarkQuality = 0.70f * spreadQuality + 0.30f * boneQuality;

        boolean isRightHand     = false;
        float   handednessScore = 0f;
        if (result.handedness() != null && !result.handedness().isEmpty()
                && !result.handedness().get(0).isEmpty()) {
            isRightHand     = "Right".equalsIgnoreCase(result.handedness().get(0).get(0).categoryName());
            handednessScore = result.handedness().get(0).get(0).score();
        }

        float[][] stableLm = palmStabilizer.stabilize(lm);

        updateCalibration(stableLm);
        indexStabilityTracker.update(stableLm);
        indexTipTracker.update(stableLm, android.os.SystemClock.uptimeMillis());
        wristTracker.update(stableLm);

        float _paDx = lm[9][0] - lm[0][0];
        float _paDy = lm[9][1] - lm[0][1];
        palmAngleHist[palmAngleHead % ANGLE_HIST_SIZE] = (float) Math.toDegrees(Math.atan2(_paDy, _paDx));
        palmAngleHead++;
        if (palmAngleCount < ANGLE_HIST_SIZE) palmAngleCount++;

        HandFeatureExtractor.HullFeatures hull = HandFeatureExtractor.analyze(stableLm);

        int gestureId = classifyGesture(stableLm, hull);

        if (gestureId < 0) {
            neutralStreak++;
            if (neutralStreak >= NEUTRAL_CLEAR_FRAMES) {
                clearRing();
                lastStable  = -1;
                consecutive = 0;
            }
        } else {
            neutralStreak = 0;
        }

        pushRing(gestureId);

        int stableId = majorityVote();
        if (stableId == lastStable) consecutive++;
        else { consecutive = 1; lastStable = stableId; }

        boolean stable = consecutive >= stableMinFor(stableId) && stableId >= 0;

        float rawConf;
        if (stable) {
            float stabilityBonus = Math.min(1f, 0.75f + 0.05f * Math.min(consecutive, 5));
            rawConf = stabilityBonus * (0.70f + 0.30f * landmarkQuality);
        } else {
            rawConf = 0.45f + 0.30f * landmarkQuality;
        }

        final float CONF_EMA_ALPHA = 0.35f;
        smoothConf = smoothConf + CONF_EMA_ALPHA * (rawConf - smoothConf);
        float conf = Math.max(0f, Math.min(1f, smoothConf));

        int     outId = stable ? stableId : gestureId;
        String  name  = outId >= 0 ? gestureIdToName(outId) : "NO_GESTURE";

        MotionTrackers.IndexTipTracker.TipSnapshot tip = indexTipTracker.getSnapshot();

        return new EngineResult(stableLm, isRightHand, outId, name, conf,
                stable, true, handednessScore, hull, tip);
    }

    private void pushRing(int id) {
        ringIds[ringHead % RING_SIZE] = id;
        ringHead++;
    }

    private void clearRing() {
        Arrays.fill(ringIds, -1);
    }

    private int majorityVote() {
        int[] count = new int[36];
        int start = Math.max(0, ringHead - VOTE_WINDOW);
        for (int i = start; i < ringHead; i++) {
            int id = ringIds[i % RING_SIZE];
            count[id < 0 ? 35 : id]++;
        }
        int best = 35;
        for (int i = 0; i < 35; i++) {
            if (count[i] > count[best]) best = i;
        }
        return best == 35 ? -1 : best;
    }

    private void updateCalibration(float[][] lm) {
        float bone = (palmBone(lm, 5) + palmBone(lm, 9) + palmBone(lm, 17)) / 3f;
        if (bone < 0.04f || bone > 0.9f) return;

        if (!calibrated) {
            calibSum += bone;
            calibFrames++;
            if (calibFrames >= CALIBRATION_FRAMES) {
                applyScale(computeScale(calibSum / calibFrames));
                calibrated = true;
                Log.i(TAG, String.format("Calibrado: bone=%.3f scale=%.2f", calibSum / calibFrames, scaleFactor));
            }
        } else {
            float avg     = calibSum / calibFrames;
            float updated = avg * (1f - CALIBRATION_EMA) + bone * CALIBRATION_EMA;
            calibSum = updated * calibFrames;
            float newScale = computeScale(updated);
            if (Math.abs(newScale - scaleFactor) > 0.05f) applyScale(newScale);
        }
    }

    private float palmBone(float[][] lm, int mcpIdx) {
        float dx = lm[mcpIdx][0] - lm[0][0];
        float dy = lm[mcpIdx][1] - lm[0][1];
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private float computeScale(float measured) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, measured / REFERENCE_PALM));
    }

    private void applyScale(float scale) {
        scaleFactor       = scale;
        float pc          = BASE_PINCH_CLOSE * scale;
        float po          = BASE_PINCH_OPEN  * scale;
        threshPinchCloseSq = pc * pc;
        threshPinchOpenSq  = po * po;
        threshDirection    = BASE_DIRECTION * scale;
    }

    private void computePalmFrame(float[][] lm) {
        float dx = lm[9][0] - lm[0][0];
        float dy = lm[9][1] - lm[0][1];
        pfScale = (float) Math.sqrt(dx * dx + dy * dy);
        if (pfScale < 1e-6f) pfScale = 1e-6f;
        pfAxX =  dx / pfScale;
        pfAxY =  dy / pfScale;
        pfAyX = -pfAxY;
        pfAyY =  pfAxX;
    }

    private float pfX(float[][] lm, int i) {
        float dx = lm[i][0] - lm[0][0];
        float dy = lm[i][1] - lm[0][1];
        return (dx * pfAxX + dy * pfAxY) / pfScale;
    }

    private float pfY(float[][] lm, int i) {
        float dx = lm[i][0] - lm[0][0];
        float dy = lm[i][1] - lm[0][1];
        return (dx * pfAyX + dy * pfAyY) / pfScale;
    }

    public static float[] computePalmFrameFeatures(float[][] lm) {
        float ox  = lm[0][0], oy = lm[0][1];
        float dx  = lm[9][0] - ox;
        float dy  = lm[9][1] - oy;
        float sc  = (float) Math.sqrt(dx * dx + dy * dy);
        if (sc < 1e-6f) sc = 1e-6f;
        float axX =  dx / sc, axY =  dy / sc;
        float ayX = -axY,     ayY =  axX;

        float[] out = new float[42];
        for (int i = 0; i < 21; i++) {
            float ex = lm[i][0] - ox;
            float ey = lm[i][1] - oy;
            out[i*2]   = (ex*axX + ey*axY) / sc;
            out[i*2+1] = (ex*ayX + ey*ayY) / sc;
        }
        return out;
    }

    static float[] computeThumbFeatures(float[][] lm) {
        float ox  = lm[0][0], oy = lm[0][1];
        float dx  = lm[9][0] - ox;
        float dy  = lm[9][1] - oy;
        float sc  = (float) Math.sqrt(dx * dx + dy * dy);
        if (sc < 1e-6f) sc = 1e-6f;
        float axX =  dx / sc, axY =  dy / sc;
        float ayX = -axY,     ayY =  axX;

        float[] out = new float[8];
        for (int k = 0; k < 4; k++) {
            int i = k + 1;
            float ex = lm[i][0] - ox;
            float ey = lm[i][1] - oy;
            out[k*2]   = (ex*axX + ey*axY) / sc;
            out[k*2+1] = (ex*ayX + ey*ayY) / sc;
        }
        return out;
    }

    private int classifyGesture(float[][] lm, HandFeatureExtractor.HullFeatures hull) {
        computePalmFrame(lm);

        boolean thmb = isThumbExtendedPF(lm);
        boolean indx = isExtendedPF(lm, 8, 7, 6);
        boolean midl = isExtendedPF(lm, 12, 11, 10);
        boolean ring = isExtendedPF(lm, 16, 15, 14);
        boolean pnky = isExtendedPF(lm, 20, 19, 18);

        float pinchIdxSq     = dist2dSq(lm[4], lm[8]);
        float pinchMidSq     = dist2dSq(lm[4], lm[12]);
        float spreadIdxMidPF = Math.abs(pfY(lm, 8) - pfY(lm, 12));
        float idxDx          = lm[8][0] - lm[5][0];
        float idxDy          = lm[8][1] - lm[5][1];

        if (indx && midl && ring && pnky) {
            MotionTrackers.PointHistoryTracker.Movement _mv = wristTracker.getMovement();
            if (_mv.active && _mv.velocity > 0.22f) {
                if (_mv.direction == MotionTrackers.PointHistoryTracker.Direction.LEFT)  return 19;
                if (_mv.direction == MotionTrackers.PointHistoryTracker.Direction.RIGHT) return 20;
            }
        }

        if (palmAngleCount >= TILT_WINDOW) {
            int _old = (palmAngleHead - TILT_WINDOW + ANGLE_HIST_SIZE * 2) % ANGLE_HIST_SIZE;
            int _new = (palmAngleHead - 1 + ANGLE_HIST_SIZE * 2) % ANGLE_HIST_SIZE;
            float _delta = palmAngleHist[_new] - palmAngleHist[_old];
            while (_delta >  180f) _delta -= 360f;
            while (_delta < -180f) _delta += 360f;
            if (Math.abs(_delta) / TILT_WINDOW >= TILT_SPEED_MIN && Math.abs(_delta) >= TILT_DELTA_DEG) {
                return _delta < 0 ? 33 : 34;
            }
        }

        if (pinchIdxSq < threshPinchCloseSq && !midl && !ring && !pnky) return 8;
        if (pinchMidSq < threshPinchCloseSq && !indx && !ring && !pnky) return 9;
        if (pinchIdxSq < threshPinchCloseSq && midl  && ring  && pnky)  return 10;

        if (thmb && indx && midl && ring && pnky) return 0;

        if (!indx && !midl && !ring && !pnky) return classifyThumb(lm);

        if (!thmb && indx && midl && ring && pnky) return 7;

        if (thmb && indx && midl && !ring && !pnky) return 27;
        if (indx && midl && ring && !pnky)          return 6;

        if (indx && midl && !ring && !pnky) {
            if (spreadIdxMidPF < PF_CROSS_THRESH && pfX(lm, 8) > 0.5f && pfX(lm, 12) > 0.5f)
                return 24;
            return HandFeatureExtractor.disambiguatePeaceVsBunnyV2(lm);
        }

        if (!thmb && indx && !midl && !ring && pnky) return 11;

        if (thmb && indx && !midl && !ring && pnky)
            return dist2dSq(lm[4], lm[8]) > threshPinchOpenSq * 3f ? 14 : 13;

        if (thmb && !indx && !midl && !ring && pnky) {
            float _tp = Math.abs(pfY(lm, 4) - pfY(lm, 20));
            return _tp > PF_SURFER_SPREAD ? 28 : 12;
        }

        if (!thmb && indx && !midl && !ring && !pnky) {
            float _mes = HandFeatureExtractor.middleFingerExtensionScore(lm);
            if (_mes > BUNNY_MIDDLE_RESCUE) {
                float _tg = Math.abs(pfY(lm, 4) - pfY(lm, 5));
                if (_tg < BUNNY_THUMB_GAP_MAX)
                    return HandFeatureExtractor.disambiguatePeaceVsBunnyV2(lm);
            }
        }

        if (indx && !midl && !ring && !pnky) {
            boolean clearDir = false;
            int dirResult = -1;
            if      (idxDy < -threshDirection && Math.abs(idxDy) > Math.abs(idxDx) * 1.2f) { clearDir = true; dirResult = 15; }
            else if (idxDy >  threshDirection && Math.abs(idxDy) > Math.abs(idxDx) * 1.2f) { clearDir = true; dirResult = 16; }
            else if (idxDx < -threshDirection && Math.abs(idxDx) > Math.abs(idxDy) * 1.2f) { clearDir = true; dirResult = 17; }
            else if (idxDx >  threshDirection && Math.abs(idxDx) > Math.abs(idxDy) * 1.2f) { clearDir = true; dirResult = 18; }

            if (clearDir && !thmb) return dirResult;

            if (hull != null && HandFeatureExtractor.hullSuggestsHook(hull)) return 25;
            int _ir = disambiguateIndexGestureEnhanced(lm, thmb);
            if (clearDir && _ir == 4) return dirResult;
            return _ir;
        }

        if (!midl && !ring && !pnky && HandFeatureExtractor.isIndexHooked(lm)) {
            return 25;
        }

        if (!thmb && !pnky) {
            boolean backFacing = HandFeatureExtractor.isPalmBackFacing(lm);
            float _midPip = HandFeatureExtractor.jointAngle(lm, 9,  10, 11, !backFacing);
            float _idxPip = HandFeatureExtractor.jointAngle(lm, 5,  6,  7,  !backFacing);
            float _rngPip = HandFeatureExtractor.jointAngle(lm, 13, 14, 15, !backFacing);
            if (_midPip > 140f && _idxPip < 110f && _rngPip < 110f) return 29;
        }
        if (!thmb && !indx && !midl && ring && !pnky) return 30;
        if (!thmb && !indx && !midl && !ring && pnky) return 31;

        if (isClawFinger(lm, 8, 7, 6) && isClawFinger(lm, 12, 11, 10)
                && isClawFinger(lm, 16, 15, 14) && isClawFinger(lm, 20, 19, 18)) {
            return HandFeatureExtractor.disambiguateClawVsHalfOpen(lm);
        }

        if (isHalfOpenPF(lm, 8, 7, 6) && isHalfOpenPF(lm, 12, 11, 10)
                && isHalfOpenPF(lm, 16, 15, 14) && isHalfOpenPF(lm, 20, 19, 18)) {
            return 32;
        }

        return -1;
    }

    private int classifyThumb(float[][] lm) {
        if (thumbClassifier != null && thumbClassifier.isAvailable()) {
            float[] feats = computeThumbFeatures(lm);
            ThumbClassifierEngine.ThumbResult tr = thumbClassifier.classify(feats);
            if (tr.valid) {
                switch (tr.thumbClass) {
                    case 0: return 1;
                    case 1: return 2;
                    case 2: return 3;
                    case 3: return 21;
                    case 4: return 22;
                }
            }
        }

        float thDx  = lm[4][0] - lm[2][0];
        float thDy  = lm[4][1] - lm[2][1];
        float absDx = Math.abs(thDx);
        float absDy = Math.abs(thDy);

        if (thDx * thDx + thDy * thDy > threshPinchCloseSq * 1.2f) {
            if (thDy < -threshDirection && absDy > absDx) return 2;
            if (thDy >  threshDirection && absDy > absDx) return 3;
            if (thDx < -threshDirection && absDx > absDy) return 21;
            if (thDx >  threshDirection && absDx > absDy) return 22;
        }

        float cmcAngle = HandFeatureExtractor.thumbCMCAngle(lm);
        if (cmcAngle < 40f) return 1;

        return 1;
    }

    private static int okOrFist(HandFeatureExtractor.HullFeatures hull) {
        if (hull != null && HandFeatureExtractor.looksLikeOK(hull)) return 10;
        return 1;
    }

    private static int stableMinFor(int gestureId) {
        switch (gestureId) {
            case 0:  case 1:  case 2:  case 3:
            case 15: case 16: case 17: case 18:
            case 19: case 20:
            case 21: case 22:
            case 33: case 34:
                return STABLE_MIN_FAST;
            case 4:  case 25:

                return STABLE_MIN_NORMAL;
            case 23:
                return STABLE_MIN_NORMAL;
            case 24: case 26: case 32:
                return STABLE_MIN_COMPLEX;
            default:
                return STABLE_MIN_NORMAL;
        }
    }

    private float fingerExtensionScore(float[][] lm, int tip, int dip, int pip) {
        float angleScore = HandFeatureExtractor.fingerExtensionRatio(lm, pip - 1, pip, dip, tip);

        float tipX = pfX(lm, tip);
        float dipX = pfX(lm, dip);
        float pipX = pfX(lm, pip);
        float pfScore;
        if (tipX > dipX + PF_EXTEND_MARGIN && dipX > pipX) {
            pfScore = Math.min(1f, 0.70f + (tipX - dipX - PF_EXTEND_MARGIN) / 0.30f * 0.30f);
        } else if (tipX > pipX) {
            float range = (dipX + PF_EXTEND_MARGIN) - pipX;
            pfScore = range > 1e-6f ? Math.max(0f, Math.min(0.70f, (tipX - pipX) / range * 0.70f)) : 0f;
        } else {
            pfScore = 0f;
        }

        return 0.65f * angleScore + 0.35f * pfScore;
    }

    private float thumbExtensionScore(float[][] lm) {
        float angleScore = HandFeatureExtractor.thumbFlexRatio(lm);

        float tipX = pfX(lm, 4), ipX = pfX(lm, 3), mcpX = pfX(lm, 2);
        float pfScore;
        if (tipX > ipX + PF_EXTEND_MARGIN && ipX > mcpX) {
            pfScore = Math.min(1f, 0.70f + (tipX - ipX - PF_EXTEND_MARGIN) / 0.30f * 0.30f);
        } else if (tipX > mcpX) {
            float range = (ipX + PF_EXTEND_MARGIN) - mcpX;
            pfScore = range > 1e-6f ? Math.max(0f, Math.min(0.70f, (tipX - mcpX) / range * 0.70f)) : 0f;
        } else {
            pfScore = 0f;
        }

        return 0.65f * angleScore + 0.35f * pfScore;
    }

    private boolean isExtendedPF(float[][] lm, int tip, int dip, int pip) {
        return fingerExtensionScore(lm, tip, dip, pip) > EXTEND_SCORE_THRESHOLD;
    }

    private boolean isThumbExtendedPF(float[][] lm) {
        return thumbExtensionScore(lm) > EXTEND_SCORE_THRESHOLD;
    }

    private static final float CLAW_RATIO_MIN = 0.08f;
    private static final float CLAW_RATIO_MAX = 0.74f;

    private boolean isClawFinger(float[][] lm, int tip, int dip, int pip) {
        float ratio = HandFeatureExtractor.fingerExtensionRatio(lm, pip - 1, pip, dip, tip);
        return ratio >= CLAW_RATIO_MIN && ratio <= CLAW_RATIO_MAX;
    }

    private boolean isHalfOpenPF(float[][] lm, int tip, int dip, int pip) {
        float score = fingerExtensionScore(lm, tip, dip, pip);
        if (score >= EXTEND_SCORE_THRESHOLD) return false;
        if (score < 0.18f) return false;

        float tipX = pfX(lm, tip);
        float pipX = pfX(lm, pip);
        return tipX > pipX + PF_HALF_TIP_MIN_ABOVE_PIP;
    }

    private float dist2dSq(float[] a, float[] b) {
        float dx = a[0] - b[0];
        float dy = a[1] - b[1];
        return dx * dx + dy * dy;
    }

    public static String gestureIdToName(int id) {
        if (id < 0 || id >= GkUI.GESTURE_NAMES.length) return "UNKNOWN";
        return GkUI.GESTURE_NAMES[id];
    }

    private int disambiguateIndexGestureEnhanced(float[][] lm, boolean thumbExtended) {
        float idxStraight = HandFeatureExtractor.indexStraightness(lm);

        if (idxStraight > 0.82f) return 4;

        if (HandFeatureExtractor.isIndexHooked(lm)) return 25;

        return HandFeatureExtractor.disambiguatePointVsHook(lm, thumbExtended);
    }

    private boolean tryInitWithDelegate(Context context, ResultListener listener, Delegate delegate) {
        try {
            BaseOptions baseOptions = BaseOptions.builder()
                    .setModelAssetPath(MODEL_TASK)
                    .setDelegate(delegate)
                    .build();

            HandLandmarker.HandLandmarkerOptions options =
                    HandLandmarker.HandLandmarkerOptions.builder()
                            .setBaseOptions(baseOptions)
                            .setRunningMode(RunningMode.LIVE_STREAM)
                            .setNumHands(numHands)
                            .setMinHandDetectionConfidence(MIN_HAND_DETECTION_CONF)
                            .setMinHandPresenceConfidence(MIN_HAND_PRESENCE_CONF)
                            .setMinTrackingConfidence(MIN_HAND_TRACKING_CONF)
                            .setResultListener((result, image) -> {
                                EngineResult r = processSDKResult(result);
                                handlerMain.post(() -> listener.onResult(r));
                            })
                            .setErrorListener(error -> {
                                Log.e(TAG, "MediaPipe erro: " + error.getMessage());
                                handlerMain.post(() -> listener.onError(error.getMessage()));
                            })
                            .build();

            handLandmarker = HandLandmarker.createFromOptions(context, options);
            initialized    = true;
            return true;
        } catch (Exception e) {
            Log.w(TAG, "tryInit(" + delegate + ") falhou: " + e.getMessage());
            if (handLandmarker != null) {
                try { handLandmarker.close(); } catch (Exception ignored) {}
                handLandmarker = null;
            }
            initialized = false;
            if (delegate == Delegate.CPU) {
                handlerMain.post(() -> listener.onError("Falha ao carregar " + MODEL_TASK));
            }
            return false;
        }
    }

    public void close() {
        initialized = false;
        if (handLandmarker != null) {
            try { handLandmarker.close(); } catch (Exception e) { Log.w(TAG, e.getMessage()); }
            handLandmarker = null;
        }
        if (thumbClassifier != null) {
            thumbClassifier.close();
            thumbClassifier = null;
        }
        Arrays.fill(ringIds, -1);
        ringHead    = 0;
        lastStable  = -1;
        consecutive = 0;
        calibSum    = 0f;
        calibFrames = 0;
        calibrated     = false;
        palmAngleCount = 0;
        applyScale(1.0f);
        Log.i(TAG, "PalmHandTaskEngine fechado");
    }

    public boolean isInitialized() { return initialized; }
    public boolean isCalibrated()  { return calibrated; }

    public boolean isIndexStable() { return indexStabilityTracker.isStable(); }
    public float   indexVariance() { return indexStabilityTracker.variance(); }
    public MotionTrackers.IndexTipTracker getIndexTipTracker() { return indexTipTracker; }
    public float   getScaleFactor(){ return scaleFactor; }

    public String getStatusString() {
        if (!initialized) return "Motor: não inicializado";
        if (!calibrated)  return String.format("Calibrando... %d/%d", calibFrames, CALIBRATION_FRAMES);
        String mode = (thumbClassifier != null && thumbClassifier.isAvailable())
                ? "thumb:🧠" : "thumb:geo";
        return String.format("Pronto | scale=%.2f | %s", scaleFactor, mode);
    }
}
