package com.gesturekey;

public final class GestureProcessor {
    private static final String TAG = "GestureProcessor";

    private static final int DTW_MAX_FRAMES   = 30;

    private static final float DTW_ARC_MIN    = 0.08f;

    private static final float DTW_PRIORITY_CONF = 0.60f;

    private static final int BONE_HISTORY = 60;
    private final float[][] boneRing = new float[BONE_HISTORY][SkeletonGraph.N_BONES * 3];
    private int boneHead  = 0;
    private int boneCount = 0;

    private final KeypointClassifierEngine classifier;
    private final DTWRecognizer            dtw;
    private final OnlineLearningAdapter    learner;
    private final GestureHMM               hmm;
    private final GestureStabilizer        stabilizer;
    private final PerformanceMonitor       monitor;

    private ProcessedFrame.Source lastSource = ProcessedFrame.Source.NONE;

    private static final int N_GESTURE_CLASSES = KeypointClassifierEngine.N_CLASSES;
    private final float[] synthProbs = new float[N_GESTURE_CLASSES];

    public static final class ProcessedFrame {
        public enum Source {
            NEURAL,
            NEURAL_TEMPORAL,
            GEOMETRIC,
            DTW,
            LEARNING_CORRECTED,
            NONE
        }

        public final int       gestureId;
        public final float     confidence;
        public final boolean   stable;
        public final float     apexProbability;
        public final boolean   isDynamic;
        public final Source    source;

        public final float[][] landmarks;
        public final boolean   handPresent;
        public final MotionTrackers.IndexTipTracker.TipSnapshot tipSnapshot;

        ProcessedFrame(int id, float conf, boolean stable, float apex,
                       boolean dynamic, Source src,
                       float[][] lm, boolean present,
                       MotionTrackers.IndexTipTracker.TipSnapshot tip) {
            this.gestureId       = id;
            this.confidence      = conf;
            this.stable          = stable;
            this.apexProbability = apex;
            this.isDynamic       = dynamic;
            this.source          = src;
            this.landmarks       = lm;
            this.handPresent     = present;
            this.tipSnapshot     = tip;
        }

        public static ProcessedFrame absent() {
            return new ProcessedFrame(-1, 0f, false, 0f, false, Source.NONE,
                    null, false, null);
        }
    }

    public GestureProcessor(KeypointClassifierEngine classifier,
                            DTWRecognizer dtw,
                            OnlineLearningAdapter learner,
                            GestureHMM hmm,
                            GestureStabilizer stabilizer,
                            PerformanceMonitor monitor) {
        this.classifier = classifier;
        this.dtw        = dtw;
        this.learner    = learner;
        this.hmm        = hmm;
        this.stabilizer = stabilizer;
        this.monitor    = monitor;
    }

    public ProcessedFrame process(PalmHandTaskEngine.EngineResult result) {
        monitor.onFrameStart();

        if (result == null || !result.handPresent || result.landmarks == null) {
            reset();
            monitor.onFrameClassified(-1);
            return ProcessedFrame.absent();
        }

        float[][] lm = result.landmarks;

        float palmFacing = HandFeatureExtractor.palmFacingCamera(lm);
        KeypointClassifierEngine.ClassifierResult cr =
                classifier.classifyWithContext(lm, palmFacing);

        float[] probs = classifier.getLastSmoothedProbs();

        final boolean isWristTilt = (result.gestureId == 33 || result.gestureId == 34);

        int                   rawId;
        float                 rawConf;
        ProcessedFrame.Source src;

        if (isWristTilt) {
            rawId   = result.gestureId;
            rawConf = result.confidence;
            src     = ProcessedFrame.Source.GEOMETRIC;

            java.util.Arrays.fill(synthProbs, 0f);
            if (rawId < N_GESTURE_CLASSES) synthProbs[rawId] = rawConf;
            probs = synthProbs;
        } else {
            rawId   = cr.valid ? cr.gestureId  : result.gestureId;
            rawConf = cr.valid ? cr.confidence : result.confidence * 0.85f;
            src     = resolveSource(cr);

            if (!cr.valid && result.gestureId >= 0
                    && result.gestureId < N_GESTURE_CLASSES) {
                java.util.Arrays.fill(synthProbs, 0f);
                synthProbs[result.gestureId] = result.confidence * 0.85f;
                probs = synthProbs;
            }
        }

        pushBoneFrame(lm);

        MotionTrackers.IndexTipTracker.TipSnapshot tip = result.tipSnapshot;
        if (tip != null && isDynamicCandidate(tip) && boneCount >= DTWRecognizer.MIN_SEQ_LEN) {
            DTWRecognizer.DTWResult dtwResult =
                    dtw.recognize(extractRecentBones(Math.min(boneCount, DTW_MAX_FRAMES)));
            if (dtwResult.valid && dtwResult.confidence >= DTW_PRIORITY_CONF
                    && dtwResult.confidence > rawConf) {
                rawId   = dtwResult.gestureId;
                rawConf = dtwResult.confidence;
                src     = ProcessedFrame.Source.DTW;

                java.util.Arrays.fill(synthProbs, 0f);
                if (rawId >= 0 && rawId < N_GESTURE_CLASSES)
                    synthProbs[rawId] = rawConf;
                probs = synthProbs;
            }
        }

        int correctedId = learner.correct(lm, rawId);
        if (correctedId != rawId) {
            java.util.Arrays.fill(synthProbs, 0f);
            if (correctedId >= 0 && correctedId < N_GESTURE_CLASSES)
                synthProbs[correctedId] = Math.min(1f, rawConf + 0.15f);
            probs = synthProbs;
            rawId = correctedId;
            src   = ProcessedFrame.Source.LEARNING_CORRECTED;
        }

        hmm.observe(rawId);
        float apexProb = (rawId >= 0) ? hmm.decode(rawId).apexProbability : 0f;

        float blendedConf = rawConf * 0.90f + apexProb * 0.10f;

        int stableId = stabilizer.filter(probs, rawId >= 0);

        boolean stable = (stableId == rawId) && (blendedConf >= 0.38f);

        lastSource = src;
        monitor.onFrameClassified(stableId);

        return new ProcessedFrame(
                stableId, blendedConf, stable, apexProb,
                src == ProcessedFrame.Source.DTW, src,
                lm, true, tip);
    }

    public void recordCorrection(float[][] landmarks, int wrongId, int correctId) {
        learner.recordCorrection(landmarks, wrongId, correctId);
    }

    public void confirmHmmApex(int gestureId) {
        int[] recent = hmm.getRecentObservations(GestureHMM.OBS_WINDOW);
        hmm.confirmApex(gestureId, recent);
    }

    public void reset() {
        hmm.reset();
        stabilizer.reset();
        boneHead  = 0;
        boneCount = 0;
    }

    public ProcessedFrame.Source lastSource() { return lastSource; }

    private void pushBoneFrame(float[][] lm) {
        float[] bones = SkeletonGraph.boneFeatureVector(lm);
        boneRing[boneHead % BONE_HISTORY] = bones;
        boneHead++;
        if (boneCount < BONE_HISTORY) boneCount++;
    }

    private float[][] extractRecentBones(int n) {
        float[][] out = new float[n][SkeletonGraph.N_BONES * 3];
        for (int i = 0; i < n; i++) {
            int idx = (boneHead - n + i + BONE_HISTORY * 100) % BONE_HISTORY;
            out[i] = boneRing[idx].clone();
        }
        return out;
    }

    private static boolean isDynamicCandidate(
            MotionTrackers.IndexTipTracker.TipSnapshot tip) {
        boolean byArc = (tip.shape == MotionTrackers.IndexTipTracker.TrajectoryShape.LINEAR
                || tip.shape == MotionTrackers.IndexTipTracker.TrajectoryShape.ARC)
                && tip.arcLength >= DTW_ARC_MIN;

        boolean byVelocity = tip.speed > 0.05f && tip.intentScore > 0.35f;

        return byArc || byVelocity;
    }

    private static ProcessedFrame.Source resolveSource(
            KeypointClassifierEngine.ClassifierResult cr) {
        if (!cr.valid) return ProcessedFrame.Source.GEOMETRIC;
        switch (cr.source) {
            case NEURAL:          return ProcessedFrame.Source.NEURAL;
            case NEURAL_TEMPORAL: return ProcessedFrame.Source.NEURAL_TEMPORAL;
            case GEOMETRIC_Z:
            case GEOMETRIC_XY:   return ProcessedFrame.Source.GEOMETRIC;
            default:              return ProcessedFrame.Source.GEOMETRIC;
        }
    }

    public float[] getLastSmoothedProbs() { return classifier.getLastSmoothedProbs(); }
    public boolean isNeuralActive()       { return classifier.isAvailable(); }
    public int     getNeuralInputSize()   { return classifier.inputSize(); }
}
