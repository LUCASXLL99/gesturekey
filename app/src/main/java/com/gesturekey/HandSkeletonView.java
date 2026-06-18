package com.gesturekey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

final class HandSkeletonView extends View {
    private static final float MIN_CONFIDENCE      = 0.40f;
    private static final float SMOOTH_ALPHA        = 0.40f;
    private static final float SMOOTH_ALPHA_FAST   = 0.85f;
    private static final float JUMP_THRESHOLD      = 0.08f;
    private static final float ALPHA_FULL_CONF_THR = 0.80f;
    private static final int   ALPHA_LOW_CONF      = 80;
    private static final int   ALPHA_FULL          = 220;
    private static final int   FADE_OUT_FRAMES     = 8;

    private static final int[][] CONNECTIONS = {
            {0,1},{1,2},{2,3},{3,4},
            {0,5},{5,6},{6,7},{7,8},
            {0,9},{9,10},{10,11},{11,12},
            {0,13},{13,14},{14,15},{15,16},
            {0,17},{17,18},{18,19},{19,20},
            {5,9},{9,13},{13,17}
    };
    private static final int[] TIP_INDICES = {4, 8, 12, 16, 20};

    private float[]   frameWRef = null;
    private final float[][] smoothed = new float[21][2];
    private boolean   smoothInit       = false;
    private float     displayConfidence = 0f;
    private int       fadeOutCounter    = 0;
    private boolean   hasData          = false;

    private final Paint paintBone  = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintJoint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintTip   = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintWrist = new Paint(Paint.ANTI_ALIAS_FLAG);

    HandSkeletonView(Context ctx) {
        super(ctx);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setBackgroundColor(Color.TRANSPARENT);

        paintBone.setColor(0xFFFFFFFF);
        paintBone.setStrokeWidth(4.5f);
        paintBone.setStyle(Paint.Style.STROKE);
        paintBone.setStrokeCap(Paint.Cap.ROUND);

        paintJoint.setColor(0xFF4FC3F7);
        paintJoint.setStyle(Paint.Style.FILL);

        paintTip.setColor(0xFF00E676);
        paintTip.setStyle(Paint.Style.FILL);

        paintWrist.setColor(0xFFFFD740);
        paintWrist.setStyle(Paint.Style.FILL);
    }

    void setFrameSize(int fw, int fh) {
        if (fw > 0 && fh > 0) frameWRef = new float[]{fw, fh};
    }

    void updateLandmarks(float[][] lm, float confidence) {
        if (lm == null || lm.length < 21) {
            fadeOutCounter = FADE_OUT_FRAMES;
            invalidate();
            return;
        }
        if (confidence < MIN_CONFIDENCE) {
            if (fadeOutCounter > 0) { fadeOutCounter--; invalidate(); }
            return;
        }
        fadeOutCounter = 0;
        displayConfidence = confidence;
        hasData = true;

        if (!smoothInit) {
            for (int i = 0; i < 21; i++) {
                smoothed[i][0] = lm[i][0];
                smoothed[i][1] = lm[i][1];
            }
            smoothInit = true;
        } else {
            for (int i = 0; i < 21; i++) {
                float dx = lm[i][0] - smoothed[i][0];
                float dy = lm[i][1] - smoothed[i][1];
                float a  = (dx*dx + dy*dy > JUMP_THRESHOLD * JUMP_THRESHOLD)
                        ? SMOOTH_ALPHA_FAST : SMOOTH_ALPHA;
                smoothed[i][0] += a * dx;
                smoothed[i][1] += a * dy;
            }
        }
        invalidate();
    }

    void clearLandmarks() {
        fadeOutCounter = FADE_OUT_FRAMES;
        invalidate();
    }

    void resetSmoothing() {
        smoothInit     = false;
        hasData        = false;
        fadeOutCounter = 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        boolean inFadeOut = !hasData && fadeOutCounter > 0;
        if (inFadeOut) fadeOutCounter--;
        if (!hasData && !inFadeOut) return;
        if (!smoothInit) return;

        float vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        float frameW = (frameWRef != null) ? frameWRef[0] : 0;
        float frameH = (frameWRef != null) ? frameWRef[1] : 0;
        float scaleX, scaleY, offX, offY;
        if (frameW > 0 && frameH > 0) {
            float scale = Math.max(vw / frameW, vh / frameH);
            offX   = (frameW * scale - vw) / 2f;
            offY   = (frameH * scale - vh) / 2f;
            scaleX = frameW * scale;
            scaleY = frameH * scale;
        } else {
            scaleX = vw; scaleY = vh; offX = 0; offY = 0;
        }

        float confAlpha;
        if (inFadeOut) {
            confAlpha = (float) fadeOutCounter / FADE_OUT_FRAMES;
        } else if (displayConfidence >= ALPHA_FULL_CONF_THR) {
            confAlpha = 1f;
        } else {
            confAlpha = (displayConfidence - MIN_CONFIDENCE)
                    / (ALPHA_FULL_CONF_THR - MIN_CONFIDENCE);
            confAlpha = Math.max(0f, Math.min(1f, confAlpha));
        }
        int alpha = ALPHA_LOW_CONF + (int) ((ALPHA_FULL - ALPHA_LOW_CONF) * confAlpha);
        paintBone.setAlpha(alpha);
        paintJoint.setAlpha(alpha);
        paintTip.setAlpha(alpha);
        paintWrist.setAlpha(alpha);

        for (int[] c : CONNECTIONS) {
            canvas.drawLine(
                    smoothed[c[0]][0] * scaleX - offX, smoothed[c[0]][1] * scaleY - offY,
                    smoothed[c[1]][0] * scaleX - offX, smoothed[c[1]][1] * scaleY - offY,
                    paintBone);
        }

        for (int i = 0; i < 21; i++) {
            float px = smoothed[i][0] * scaleX - offX;
            float py = smoothed[i][1] * scaleY - offY;
            canvas.drawCircle(px, py, i == 0 ? 10f : 6f, i == 0 ? paintWrist : paintJoint);
        }

        for (int tip : TIP_INDICES) {
            canvas.drawCircle(
                    smoothed[tip][0] * scaleX - offX,
                    smoothed[tip][1] * scaleY - offY,
                    10f, paintTip);
        }

        if (inFadeOut && fadeOutCounter > 0) invalidate();
    }
}
