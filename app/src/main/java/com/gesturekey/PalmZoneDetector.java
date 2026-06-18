package com.gesturekey;

import android.os.SystemClock;
import android.util.Log;

public class PalmZoneDetector {
    private static final String TAG = "PalmZoneDetector";

    private static final float PALM_FACING_ENTER = 0.60f;

    private static final float PALM_FACING_EXIT  = 0.45f;

    private static final long PALM_GATE_GRACE_MS = 200L;

    private static final float[] ROW_BASE_THRESHOLDS = {
        0.20f,
        0.22f,
        0.25f,
        0.28f,
        0.35f
    };

    private final float[] rowThresholds = ROW_BASE_THRESHOLDS.clone();

    private float zoneDistThreshold = ROW_BASE_THRESHOLDS[3];

    private static final int SMOOTH_FRAMES = 5;

    private final int[]   smoothRing = new int[SMOOTH_FRAMES];

    private final float[] smoothConf = new float[SMOOTH_FRAMES];
    private int smoothHead  = 0;
    private int smoothCount = 0;

    private boolean palmGateOpen    = false;

    private long    palmGateCloseMs = 0L;

    private int lastLoggedZone = ActiveZone.NO_ZONE;

    private final PalmKeyboardLayout layout;

    public static final class ActiveZone {
        public static final int NO_ZONE = -1;

        public final int     zoneId;
        public final float   confidence;
        public final float[] thumbPosition;
        public final float   palmFacing;

        public ActiveZone(int zoneId, float confidence,
                          float[] thumbPosition, float palmFacing) {
            this.zoneId        = zoneId;
            this.confidence    = confidence;
            this.thumbPosition = thumbPosition;
            this.palmFacing    = palmFacing;
        }

        public boolean hasZone() { return zoneId != NO_ZONE; }

        public static final ActiveZone NONE = new ActiveZone(
                NO_ZONE, 0f, new float[]{0f, 0f}, 0f);
    }

    public PalmZoneDetector(PalmKeyboardLayout layout) {
        this.layout = layout;
        java.util.Arrays.fill(smoothRing, ActiveZone.NO_ZONE);
        java.util.Arrays.fill(smoothConf, 0f);
        Log.d(TAG, "PalmZoneDetector pronto | zonas=" + layout.getZoneCount()
                + " SMOOTH_FRAMES=" + SMOOTH_FRAMES
                + " thresholds[TIP..PALM]="
                + ROW_BASE_THRESHOLDS[0] + "…" + ROW_BASE_THRESHOLDS[4]);
    }

    public ActiveZone detect(float[][] landmarks, boolean isRightHand) {
        if (landmarks == null || landmarks.length < 21) {
            pushSmooth(ActiveZone.NO_ZONE, 0f);
            return ActiveZone.NONE;
        }

        float[] normal  = HandFeatureExtractor.palmNormal(landmarks);
        float   palmZ   = normal[2];
        float   absPalmZ = Math.abs(palmZ);

        if (!palmGateOpen) {
            if (absPalmZ >= PALM_FACING_ENTER) {
                palmGateOpen    = true;
                palmGateCloseMs = 0L;
                Log.v(TAG, "Gate palma ABERTO | palmZ=" + String.format("%.2f", palmZ));
            } else {
                pushSmooth(ActiveZone.NO_ZONE, 0f);
                return ActiveZone.NONE;
            }
        } else {
            if (absPalmZ < PALM_FACING_EXIT) {
                long now = SystemClock.elapsedRealtime();
                if (palmGateCloseMs == 0L) {
                    palmGateCloseMs = now;
                } else if ((now - palmGateCloseMs) > PALM_GATE_GRACE_MS) {
                    palmGateOpen    = false;
                    palmGateCloseMs = 0L;
                    reset();
                    Log.v(TAG, "Gate palma FECHADO | palmZ=" + String.format("%.2f", palmZ));
                    return ActiveZone.NONE;
                }
            } else {
                palmGateCloseMs = 0L;
            }
        }

        float ox  = landmarks[0][0], oy = landmarks[0][1];
        float dx  = landmarks[9][0] - ox;
        float dy  = landmarks[9][1] - oy;
        float sc  = (float) Math.sqrt(dx * dx + dy * dy);
        if (sc < 1e-6f) {
            pushSmooth(ActiveZone.NO_ZONE, 0f);
            return ActiveZone.NONE;
        }
        float axX =  dx / sc, axY =  dy / sc;
        float ayX = -axY,     ayY =  axX;

        float tex      = landmarks[4][0] - ox;
        float tey      = landmarks[4][1] - oy;
        float thumbPfX =  (tex * axX + tey * axY) / sc;
        float thumbPfY =  (tex * ayX + tey * ayY) / sc;

        float cmpThumbPfY = isRightHand ? thumbPfY : -thumbPfY;

        int   bestZone = ActiveZone.NO_ZONE;
        float bestDist = Float.MAX_VALUE;
        int   bestRow  = -1;

        PalmKeyboardLayout.PalmZone[] zones = layout.getZones();
        for (PalmKeyboardLayout.PalmZone zone : zones) {
            float rowThreshold = rowThresholds[zone.row];

            float cx, cy;
            if (zone.anchorLandmark >= 0 && zone.anchorLandmark < 21) {
                float aex = landmarks[zone.anchorLandmark][0] - ox;
                float aey = landmarks[zone.anchorLandmark][1] - oy;
                cx = (aex * axX + aey * axY) / sc;
                cy = (aex * ayX + aey * ayY) / sc;
                if (!isRightHand) cy = -cy;
            } else {
                cx = zone.centroidX;
                cy = zone.centroidY;
            }

            float diffX = thumbPfX  - cx;
            float diffY = cmpThumbPfY - cy;
            float dist  = (float) Math.sqrt(diffX * diffX + diffY * diffY);

            if (dist < rowThreshold && dist < bestDist) {
                bestDist = dist;
                bestZone = zone.id;
                bestRow  = zone.row;
            }
        }

        float rawConf;
        if (bestZone != ActiveZone.NO_ZONE) {
            float thr = rowThresholds[bestRow];
            rawConf = Math.max(0f, 1f - bestDist / thr);
        } else {
            rawConf   = 0f;
            bestDist  = rowThresholds[3];
        }

        pushSmooth(bestZone, rawConf);
        int   smoothedZone = majorityZone();
        float smoothedConf = avgConfFor(smoothedZone);

        if (smoothedZone != lastLoggedZone) {
            if (smoothedZone == ActiveZone.NO_ZONE) {
                Log.v(TAG, "Zona: NONE | palmZ=" + String.format("%.2f", palmZ));
            } else {
                PalmKeyboardLayout.PalmZone z = layout.getZone(smoothedZone);
                Log.v(TAG, String.format(
                        "Zona: %d [f%d r%d %s]  thumb=(%.2f, %.2f)  dist=%.3f  conf=%.2f  palmZ=%.2f",
                        smoothedZone, z.finger, z.row, z.labelBase,
                        thumbPfX, thumbPfY, bestDist, smoothedConf, palmZ));
            }
            lastLoggedZone = smoothedZone;
        }

        if (smoothedZone == ActiveZone.NO_ZONE) return ActiveZone.NONE;

        return new ActiveZone(
                smoothedZone,
                smoothedConf,
                new float[]{thumbPfX, thumbPfY},
                absPalmZ
        );
    }

    public void applyCalibration(float scaleFactor) {
        float clamped = Math.max(0.5f, Math.min(2.0f, scaleFactor));
        for (int r = 0; r < ROW_BASE_THRESHOLDS.length; r++) {
            rowThresholds[r] = ROW_BASE_THRESHOLDS[r] * clamped;
        }
        zoneDistThreshold = rowThresholds[3];
        Log.i(TAG, "Calibração aplicada: scaleFactor=" + scaleFactor
                + " → thresholds[TIP..PALM]="
                + rowThresholds[0] + "…" + rowThresholds[4]);
    }

    public void reset() {
        java.util.Arrays.fill(smoothRing, ActiveZone.NO_ZONE);
        java.util.Arrays.fill(smoothConf, 0f);
        smoothHead     = 0;
        smoothCount    = 0;
        lastLoggedZone = ActiveZone.NO_ZONE;
    }

    private void pushSmooth(int zoneId, float conf) {
        smoothRing[smoothHead] = zoneId;
        smoothConf[smoothHead] = conf;
        smoothHead = (smoothHead + 1) % SMOOTH_FRAMES;
        if (smoothCount < SMOOTH_FRAMES) smoothCount++;
    }

    private int majorityZone() {
        if (smoothCount == 0) return ActiveZone.NO_ZONE;

        int[] votes = new int[21];
        for (int i = 0; i < smoothCount; i++) {
            int id = smoothRing[i];
            votes[id == ActiveZone.NO_ZONE ? 20 : id]++;
        }

        int bestId    = ActiveZone.NO_ZONE;
        int bestVotes = 0;
        for (int id = 0; id < 20; id++) {
            if (votes[id] > bestVotes) {
                bestVotes = votes[id];
                bestId    = id;
            }
        }

        int required = (smoothCount / 2) + 1;
        return (bestVotes >= required) ? bestId : ActiveZone.NO_ZONE;
    }

    private float avgConfFor(int zoneId) {
        if (zoneId == ActiveZone.NO_ZONE) return 0f;
        float sum = 0f;
        int   cnt = 0;
        for (int i = 0; i < smoothCount; i++) {
            if (smoothRing[i] == zoneId) {
                sum += smoothConf[i];
                cnt++;
            }
        }
        return (cnt > 0) ? sum / cnt : 0f;
    }
}
