package com.gesturekey;

import static com.gesturekey.GestureBinding.Layer;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

public class PalmKeyboardOverlay extends View
        implements PalmKeyboardDispatcher.OverlayCallback {
    private static final int   ALPHA_IDLE         = 48;

    private static final int   ALPHA_CANDIDATE    = 170;

    private static final float CORNER_RADIUS_DP   = 8f;

    private static final float LABEL_SIZE_SP      = 13f;

    private static final float BORDER_STROKE_DP   = 2.5f;

    private static final int COLOR_BASE  = GkUI.C_ACCENT;
    private static final int COLOR_SHIFT = GkUI.C_LAYER_SHIFT;
    private static final int COLOR_CAPS  = GkUI.C_LAYER_CAPS;
    private static final int COLOR_NUM   = GkUI.C_LAYER_NUM;

    private static final long  CONFIRM_ANIM_MS   = 220L;

    private static final float CONFIRM_SCALE_MAX = 1.18f;

    private static final float ARC_STROKE_DP  = 3.5f;

    private static final float ARC_MARGIN_DP  = 4f;

    private static final float ARC_START_DEG  = -90f;

    private final Paint paintFill      = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintBorder    = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintLabel     = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintArcTrack  = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintArcFill   = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rectBuf        = new RectF();
    private final RectF arcRectBuf     = new RectF();

    private final PalmKeyboardLayout layout;

    private volatile float[][] landmarks = null;

    private volatile boolean isRightHand = true;

    private volatile PalmZoneDetector.ActiveZone activeZone = PalmZoneDetector.ActiveZone.NONE;

    private volatile float   dwellProgress  = 0f;
    private volatile int     dwellZoneId    = PalmZoneDetector.ActiveZone.NO_ZONE;

    private volatile Layer currentLayer = Layer.BASE;

    private volatile float frameW = 0f, frameH = 0f;

    private final float arcMarginPx;

    private int           confirmZoneId    = PalmZoneDetector.ActiveZone.NO_ZONE;
    private float         confirmAnimValue = 0f;
    private ValueAnimator confirmAnimator  = null;

    public PalmKeyboardOverlay(Context context, PalmKeyboardLayout layout) {
        super(context);
        this.layout = layout;
        setWillNotDraw(false);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);

        float density = context.getResources().getDisplayMetrics().density;
        float sp      = context.getResources().getDisplayMetrics().scaledDensity;

        paintFill.setStyle(Paint.Style.FILL);

        paintBorder.setStyle(Paint.Style.STROKE);
        paintBorder.setStrokeWidth(BORDER_STROKE_DP * density);

        paintLabel.setStyle(Paint.Style.FILL);
        paintLabel.setTextAlign(Paint.Align.CENTER);
        paintLabel.setTextSize(LABEL_SIZE_SP * sp);
        paintLabel.setTypeface(Typeface.DEFAULT_BOLD);

        paintArcTrack.setStyle(Paint.Style.STROKE);
        paintArcTrack.setStrokeWidth(ARC_STROKE_DP * density);
        paintArcTrack.setStrokeCap(Paint.Cap.ROUND);
        paintArcTrack.setColor(GkUI.C_DWELL_TRACK);

        paintArcFill.setStyle(Paint.Style.STROKE);
        paintArcFill.setStrokeWidth(ARC_STROKE_DP * density);
        paintArcFill.setStrokeCap(Paint.Cap.ROUND);

        arcMarginPx = ARC_MARGIN_DP * density;
    }

    public void updateFrame(float[][] lm, PalmZoneDetector.ActiveZone zone, boolean isRightHand) {
        if (lm != null && lm.length == 21) {
            float[][] copy = new float[21][3];
            for (int i = 0; i < 21; i++) {
                copy[i][0] = lm[i][0];
                copy[i][1] = lm[i][1];
                copy[i][2] = lm[i][2];
            }
            this.landmarks = copy;
        }
        this.isRightHand = isRightHand;
        this.activeZone = (zone != null) ? zone : PalmZoneDetector.ActiveZone.NONE;
        postInvalidate();
    }

    public void updateFrame(float[][] lm, PalmZoneDetector.ActiveZone zone) {
        updateFrame(lm, zone, this.isRightHand);
    }

    public void setActiveZone(PalmZoneDetector.ActiveZone zone) {
        this.activeZone = (zone != null) ? zone : PalmZoneDetector.ActiveZone.NONE;
        postInvalidate();
    }

    public void setFrameSize(int fw, int fh) {
        this.frameW = fw;
        this.frameH = fh;
    }

    public void setLayer(Layer layer) {
        this.currentLayer = (layer != null) ? layer : Layer.BASE;
        postInvalidate();
    }

    @Override
    public void onDwellProgress(int zoneId, float progress) {
        this.dwellZoneId   = zoneId;
        this.dwellProgress = Math.max(0f, progress);
        postInvalidate();
    }

    @Override
    public void onZoneConfirmed(int zoneId) {
        startConfirmAnimation(zoneId);
    }

    private void startConfirmAnimation(int zoneId) {
        if (confirmAnimator != null) confirmAnimator.cancel();
        confirmZoneId    = zoneId;
        confirmAnimValue = 1f;

        confirmAnimator = ValueAnimator.ofFloat(1f, 0f);
        confirmAnimator.setDuration(CONFIRM_ANIM_MS);
        confirmAnimator.setInterpolator(new DecelerateInterpolator(1.5f));
        confirmAnimator.addUpdateListener(a -> {
            confirmAnimValue = (float) a.getAnimatedValue();
            invalidate();
        });
        confirmAnimator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                confirmZoneId    = PalmZoneDetector.ActiveZone.NO_ZONE;
                confirmAnimValue = 0f;
                invalidate();
            }
        });
        confirmAnimator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float[][] lm = this.landmarks;
        if (lm == null) return;

        PalmZoneDetector.ActiveZone az = this.activeZone;

        if (!az.hasZone() && confirmZoneId == PalmZoneDetector.ActiveZone.NO_ZONE) return;

        float vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        float fw = this.frameW, fh = this.frameH;
        float scaleX, scaleY, offX, offY;
        if (fw > 0 && fh > 0) {
            float scale = Math.max(vw / fw, vh / fh);
            offX   = (fw * scale - vw) / 2f;
            offY   = (fh * scale - vh) / 2f;
            scaleX = fw * scale;
            scaleY = fh * scale;
        } else {
            scaleX = vw; scaleY = vh; offX = 0; offY = 0;
        }

        float ox  = lm[0][0], oy  = lm[0][1];
        float dxP = lm[9][0] - ox, dyP = lm[9][1] - oy;
        float pfScale = (float) Math.sqrt(dxP * dxP + dyP * dyP);
        if (pfScale < 1e-6f) return;
        float axX =  dxP / pfScale,  axY =  dyP / pfScale;
        float ayX = -axY,            ayY =  axX;

        Layer layer = this.currentLayer;
        int baseColor = layerColor(layer);

        int   candidateZone = az.hasZone() ? az.zoneId : PalmZoneDetector.ActiveZone.NO_ZONE;
        int   dwellZone     = this.dwellZoneId;
        float dwellPrg      = this.dwellProgress;
        float cornerR       = CORNER_RADIUS_DP
                * getContext().getResources().getDisplayMetrics().density;

        PalmKeyboardLayout.PalmZone[] zones = layout.getZones();
        for (PalmKeyboardLayout.PalmZone zone : zones) {
            float cx_n, cy_n;
            if (zone.anchorLandmark >= 0 && zone.anchorLandmark < 21) {
                cx_n = lm[zone.anchorLandmark][0];
                cy_n = lm[zone.anchorLandmark][1];
            } else {
                float palmCy = isRightHand ? zone.centroidY : -zone.centroidY;
                cx_n = ox + (zone.centroidX * axX + palmCy * ayX) * pfScale;
                cy_n = oy + (zone.centroidX * axY + palmCy * ayY) * pfScale;
            }
            float cx_px = cx_n * scaleX - offX;
            float cy_px = cy_n * scaleY - offY;

            float hw_px = zone.halfW * pfScale * scaleX;
            float hh_px = zone.halfH * pfScale * scaleY;

            hw_px = Math.max(hw_px, 16f);
            hh_px = Math.max(hh_px, 14f);

            boolean isCandidate = (zone.id == candidateZone);
            boolean isDwelling  = (zone.id == dwellZone) && dwellPrg > 0f;
            boolean isConfirm   = (zone.id == confirmZoneId) && confirmAnimValue > 0f;

            float confirmScale = 1f;
            if (isConfirm) {
                float sinVal   = (float) Math.sin(confirmAnimValue * Math.PI);
                confirmScale   = 1f + sinVal * (CONFIRM_SCALE_MAX - 1f);
            }

            float hw_eff = hw_px * confirmScale;
            float hh_eff = hh_px * confirmScale;

            int fillAlpha = isCandidate ? ALPHA_CANDIDATE : ALPHA_IDLE;
            if (isConfirm) fillAlpha = Math.min(255,
                    fillAlpha + (int)(confirmAnimValue * 180));

            paintFill.setColor(baseColor);
            paintFill.setAlpha(fillAlpha);
            rectBuf.set(cx_px - hw_eff, cy_px - hh_eff,
                    cx_px + hw_eff, cy_px + hh_eff);
            canvas.drawRoundRect(rectBuf, cornerR, cornerR, paintFill);

            if (isCandidate) {
                paintBorder.setColor(baseColor);
                paintBorder.setAlpha(220);
                canvas.drawRoundRect(rectBuf, cornerR, cornerR, paintBorder);
            }

            if (isDwelling || isConfirm) {
                float arcR = (float) Math.sqrt(hw_eff * hw_eff + hh_eff * hh_eff)
                        + arcMarginPx;
                arcRectBuf.set(cx_px - arcR, cy_px - arcR,
                        cx_px + arcR, cy_px + arcR);

                canvas.drawArc(arcRectBuf, 0f, 360f, false, paintArcTrack);

                float sweep = isDwelling
                        ? dwellPrg * 360f
                        : confirmAnimValue * 360f;
                paintArcFill.setColor(baseColor);
                paintArcFill.setAlpha(isConfirm ? (int)(confirmAnimValue * 230) : 220);
                canvas.drawArc(arcRectBuf, ARC_START_DEG, sweep, false, paintArcFill);
            }

            String label = zone.labelFor(layer);
            paintLabel.setColor(isCandidate || isConfirm ? 0xFFFFFFFF : baseColor);
            paintLabel.setAlpha(isCandidate ? 230 : isConfirm
                    ? Math.min(255, (int)(confirmAnimValue * 255) + 180) : 160);
            float textY = cy_px - (paintLabel.ascent() + paintLabel.descent()) / 2f;
            canvas.drawText(label, cx_px, textY, paintLabel);
        }

        if (az.hasZone() && az.thumbPosition != null) {
            float tx_n = ox + (az.thumbPosition[0] * axX + az.thumbPosition[1] * ayX) * pfScale;
            float ty_n = oy + (az.thumbPosition[0] * axY + az.thumbPosition[1] * ayY) * pfScale;
            float tx_px = tx_n * scaleX - offX;
            float ty_px = ty_n * scaleY - offY;
            paintFill.setColor(0xFFFFFFFF);
            paintFill.setAlpha(180);
            canvas.drawCircle(tx_px, ty_px, 8f, paintFill);
        }
    }

    private static int layerColor(Layer layer) {
        switch (layer) {
            case SHIFT: case CAPS: return COLOR_SHIFT;
            case NUM:              return COLOR_NUM;
            default:               return COLOR_BASE;
        }
    }
}
