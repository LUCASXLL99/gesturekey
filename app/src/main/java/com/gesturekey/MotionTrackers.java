package com.gesturekey;

public final class MotionTrackers {
    private MotionTrackers() {}

    public static class IndexTipTracker {
    public enum TrajectoryShape {
        UNKNOWN,
        STATIC,
        LINEAR,
        ARC,
        CIRCULAR
    }

    public static class TipSnapshot {
        public final float           speed;
        public final float           intentScore;
        public final float           jitter;
        public final TrajectoryShape shape;
        public final float           arcLength;
        public final float           displacement;
        public final float           curvature;
        public final float           dx;
        public final float           dy;
        public final boolean         isStable;

        public TipSnapshot(float speed, float intentScore, float jitter,
                           TrajectoryShape shape, float arcLength, float displacement,
                           float curvature, float dx, float dy, boolean isStable) {
            this.speed       = speed;
            this.intentScore = intentScore;
            this.jitter      = jitter;
            this.shape       = shape;
            this.arcLength   = arcLength;
            this.displacement = displacement;
            this.curvature   = curvature;
            this.dx          = dx;
            this.dy          = dy;
            this.isStable    = isStable;
        }

        public static TipSnapshot empty() {
            return new TipSnapshot(0f, 0f, 0f, TrajectoryShape.UNKNOWN, 0f, 0f, 0f, 0f, 0f, false);
        }
    }

    private static final int   HISTORY    = 20;
    private static final int   VEL_WIN    = 5;

    private static final float STATIC_THR = 0.040f;
    private static final float JITTER_THR = 0.0008f;
    private static final float LINEAR_THR = 0.25f;
    private static final float ARC_THR    = 1.5f;

    private final float[] histX  = new float[HISTORY];
    private final float[] histY  = new float[HISTORY];
    private final long[]  histMs = new long[HISTORY];
    private int  head  = 0;
    private int  count = 0;

    public void update(float[][] lm, long nowMs) {
        if (lm == null || lm.length < 21) return;
        int i = head % HISTORY;

        float scale = HandFeatureExtractor.palmScaleRobust(lm);
        if (scale < 1e-6f) scale = 1e-6f;
        histX[i]  = (lm[8][0] - lm[0][0]) / scale;
        histY[i]  = (lm[8][1] - lm[0][1]) / scale;
        histMs[i] = nowMs;
        head++;
        if (count < HISTORY) count++;
    }

    public TipSnapshot getSnapshot() {
        if (count < 3) return TipSnapshot.empty();

        int n = Math.min(count, HISTORY);

        float speed = computeSpeed(n);

        float jitter = computeJitter(n);

        float arcLen    = computeArcLength(n);
        float dispX     = histX[(head - 1 + HISTORY) % HISTORY] - histX[(head - n + HISTORY) % HISTORY];
        float dispY     = histY[(head - 1 + HISTORY) % HISTORY] - histY[(head - n + HISTORY) % HISTORY];
        float disp      = (float) Math.sqrt(dispX * dispX + dispY * dispY);
        float curvature = (disp > 0.001f) ? ((arcLen / disp) - 1f) : 0f;

        float[] dir = computeMeanDirection(n);

        TrajectoryShape shape;
        if (arcLen < STATIC_THR * n) {
            shape = TrajectoryShape.STATIC;
        } else if (curvature < LINEAR_THR) {
            shape = TrajectoryShape.LINEAR;
        } else if (curvature < ARC_THR) {
            shape = TrajectoryShape.ARC;
        } else {
            shape = TrajectoryShape.CIRCULAR;
        }

        float intentScore = computeIntentScore(shape, speed, jitter, arcLen, curvature);

        boolean isStable = jitter < JITTER_THR && speed < STATIC_THR;

        return new TipSnapshot(speed, intentScore, jitter, shape, arcLen, disp, curvature,
                dir[0], dir[1], isStable);
    }

    private float computeSpeed(int n) {
        int window = Math.min(n - 1, VEL_WIN);
        if (window < 1) return 0f;
        float sumD = 0f;
        int   cnt  = 0;
        for (int i = 0; i < window; i++) {
            int ci = (head - 1 - i + HISTORY * 2) % HISTORY;
            int pi = (head - 2 - i + HISTORY * 2) % HISTORY;
            float dx = histX[ci] - histX[pi];
            float dy = histY[ci] - histY[pi];
            float dt = Math.max(1f, histMs[ci] - histMs[pi]) / 1000f;
            sumD += (float) Math.sqrt(dx * dx + dy * dy) / dt;
            cnt++;
        }
        return cnt > 0 ? sumD / cnt : 0f;
    }

    private float computeJitter(int n) {
        int win = Math.min(n, 8);
        float sx = 0, sy = 0;
        for (int i = 0; i < win; i++) {
            int idx = (head - 1 - i + HISTORY * 2) % HISTORY;
            sx += histX[idx]; sy += histY[idx];
        }
        float mx = sx / win, my = sy / win;
        float vx = 0, vy = 0;
        for (int i = 0; i < win; i++) {
            int idx = (head - 1 - i + HISTORY * 2) % HISTORY;
            float dx = histX[idx] - mx;
            float dy = histY[idx] - my;
            vx += dx * dx; vy += dy * dy;
        }
        return (vx + vy) / (2f * win);
    }

    private float computeArcLength(int n) {
        float total = 0f;
        for (int i = 1; i < n; i++) {
            int ci = (head - i     + HISTORY * 2) % HISTORY;
            int pi = (head - i - 1 + HISTORY * 2) % HISTORY;
            float dx = histX[ci] - histX[pi];
            float dy = histY[ci] - histY[pi];
            total += (float) Math.sqrt(dx * dx + dy * dy);
        }
        return total;
    }

    private float[] computeMeanDirection(int n) {
        int win = Math.min(n - 1, VEL_WIN);
        float sx = 0, sy = 0;
        for (int i = 0; i < win; i++) {
            int ci = (head - 1 - i + HISTORY * 2) % HISTORY;
            int pi = (head - 2 - i + HISTORY * 2) % HISTORY;
            sx += histX[ci] - histX[pi];
            sy += histY[ci] - histY[pi];
        }
        float mag = (float) Math.sqrt(sx * sx + sy * sy);
        if (mag < 1e-6f) return new float[]{0f, 0f};
        return new float[]{sx / mag, sy / mag};
    }

    private float computeIntentScore(TrajectoryShape shape, float speed,
                                     float jitter, float arcLen, float curvature) {
        float jitterPenalty = Math.min(1f, jitter / (JITTER_THR * 4f));

        float baseScore;
        switch (shape) {
            case STATIC:   baseScore = 0.9f; break;
            case LINEAR:   baseScore = 0.85f; break;
            case ARC:      baseScore = 0.65f; break;
            case CIRCULAR: baseScore = 0.30f; break;
            default:       baseScore = 0.40f; break;
        }

        if (arcLen < 0.01f && shape != TrajectoryShape.STATIC) {
            baseScore *= 0.7f;
        }

        return Math.max(0f, Math.min(1f, baseScore * (1f - jitterPenalty * 0.6f)));
    }

    public boolean isStatic() {
        TipSnapshot s = getSnapshot();
        return s.shape == TrajectoryShape.STATIC || s.isStable;
    }

    public boolean isLinearSwipe() {
        TipSnapshot s = getSnapshot();
        return s.shape == TrajectoryShape.LINEAR && s.arcLength > 0.03f;
    }

    public int swipeDirection() {
        TipSnapshot s = getSnapshot();
        if (s.arcLength < 0.02f) return -1;
        if (Math.abs(s.dy) > Math.abs(s.dx)) {
            return s.dy < 0 ? 0 : 1;
        } else {
            return s.dx < 0 ? 2 : 3;
        }
    }

    public float getIntentScore() { return getSnapshot().intentScore; }

    public void reset() { head = 0; count = 0; }
    }

    public static class PointHistoryTracker {
    public enum Direction { NONE, UP, DOWN, LEFT, RIGHT }

    public static class Movement {
        public final Direction direction;
        public final float     velocity;
        public final boolean   active;

        Movement(Direction d, float v, boolean a) {
            this.direction = d;
            this.velocity  = v;
            this.active    = a;
        }

        public static Movement none() { return new Movement(Direction.NONE, 0f, false); }
    }

    private static final int   HISTORY_SIZE      = 12;
    private static final int   VELOCITY_WINDOW   = 3;
    private static final float DEAD_ZONE         = 0.004f;
    private static final float CURSOR_THRESHOLD  = 0.007f;
    private static final float FAST_THRESHOLD    = 0.018f;

    private final float[][] wristHistory = new float[HISTORY_SIZE][2];
    private int  head  = 0;
    private int  count = 0;

    public void update(float[][] landmarks) {
        if (landmarks == null || landmarks.length < 1) return;
        wristHistory[head % HISTORY_SIZE][0] = landmarks[0][0];
        wristHistory[head % HISTORY_SIZE][1] = landmarks[0][1];
        head++;
        if (count < HISTORY_SIZE) count++;
    }

    public Movement getMovement() {
        int available = Math.min(count, VELOCITY_WINDOW + 1);
        if (available < 2) return Movement.none();

        float sumDx = 0f;
        float sumDy = 0f;
        int   samples = 0;

        for (int i = 1; i < available; i++) {
            int curIdx  = (head - i)     % HISTORY_SIZE;
            int prevIdx = (head - i - 1) % HISTORY_SIZE;
            if (curIdx  < 0) curIdx  += HISTORY_SIZE;
            if (prevIdx < 0) prevIdx += HISTORY_SIZE;

            float dx = wristHistory[curIdx][0] - wristHistory[prevIdx][0];
            float dy = wristHistory[curIdx][1] - wristHistory[prevIdx][1];

            if (Math.abs(dx) < DEAD_ZONE && Math.abs(dy) < DEAD_ZONE) continue;

            sumDx += dx;
            sumDy += dy;
            samples++;
        }

        if (samples == 0) return Movement.none();

        float avgDx  = sumDx / samples;
        float avgDy  = sumDy / samples;
        float speed  = (float) Math.sqrt(avgDx * avgDx + avgDy * avgDy);

        if (speed < CURSOR_THRESHOLD) return Movement.none();

        Direction dir;
        if (Math.abs(avgDy) > Math.abs(avgDx)) {
            dir = avgDy < 0 ? Direction.UP : Direction.DOWN;
        } else {
            dir = avgDx < 0 ? Direction.LEFT : Direction.RIGHT;
        }

        float velocity = Math.min(1f, speed / FAST_THRESHOLD);
        return new Movement(dir, velocity, true);
    }

    public void reset() {
        head  = 0;
        count = 0;
    }
    }
}
