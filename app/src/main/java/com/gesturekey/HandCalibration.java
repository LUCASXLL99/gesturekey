package com.gesturekey;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

public final class HandCalibration {
    private static final String TAG = "HandCalibration";

    private static final int   CALIB_FRAMES    = 18;

    private static final float REFERENCE_PALM  = 0.22f;

    private static final float SCALE_MIN       = 0.5f;
    private static final float SCALE_MAX       = 2.0f;

    private static final String PREFS          = "gesturekey_settings_v1";
    private static final String KEY_SCALE      = "palm_calibration_scale";
    private static final float  DEFAULT_SCALE  = 1.0f;

    public enum State { IDLE, OPEN_PALM, COLLECTING, DONE, ERROR }

    private State   state        = State.IDLE;
    private int     frameCount   = 0;
    private float   palmDistSum  = 0f;

    private final float[] palmDists = new float[CALIB_FRAMES];

    private final Handler handlerMain = new Handler(Looper.getMainLooper());

    public interface Listener {
        void onStateChanged(State state, int framesCollected, int framesTotal);

        void onCalibrationDone(float scaleFactor);

        void onCalibrationError(String message);
    }

    private Listener listener;

    public void setListener(Listener l) { this.listener = l; }

    public State getState() { return state; }

    public void start() {
        frameCount  = 0;
        palmDistSum = 0f;
        setState(State.OPEN_PALM, 0);
        Log.i(TAG, "Calibração iniciada — mostrando palma aberta");
    }

    public void cancel() {
        setState(State.IDLE, 0);
    }

    public void processFrame(float[][] landmarks, float palmFacing) {
        if (state == State.IDLE || state == State.DONE || state == State.ERROR) return;
        if (landmarks == null || landmarks.length < 21) return;

        if (state == State.OPEN_PALM) {
            if (palmFacing >= 0.45f) {
                setState(State.COLLECTING, 0);
            }
            return;
        }

        if (state == State.COLLECTING) {
            float dx   = landmarks[9][0] - landmarks[0][0];
            float dy   = landmarks[9][1] - landmarks[0][1];
            float dz   = landmarks[9][2] - landmarks[0][2];
            float dist = (float) Math.sqrt(dx * dx + dy * dy + 0.5f * dz * dz);
            palmDists[frameCount] = dist;
            palmDistSum += dist;
            frameCount++;

            final int fc = frameCount;
            handlerMain.post(() -> {
                if (listener != null)
                    listener.onStateChanged(State.COLLECTING, fc, CALIB_FRAMES);
            });

            if (frameCount >= CALIB_FRAMES) {
                finalize(null);
            }
        }
    }

    public static void applyToDetector(Context ctx, PalmZoneDetector detector) {
        if (detector == null) return;
        float scale = loadScale(ctx);
        detector.applyCalibration(scale);
        Log.i(TAG, "Calibração aplicada: scaleFactor=" + scale);
    }

    public static boolean isCalibrated(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                  .contains(KEY_SCALE);
    }

    public static float loadScale(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                  .getFloat(KEY_SCALE, DEFAULT_SCALE);
    }

    public static void reset(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
           .edit().remove(KEY_SCALE).apply();
        Log.i(TAG, "Calibração removida");
    }

    private void finalize(Context ctx) {
        float[] sorted = java.util.Arrays.copyOf(palmDists, frameCount);
        java.util.Arrays.sort(sorted);
        float medianDist = sorted[frameCount / 2];
        float scale      = medianDist / REFERENCE_PALM;
        scale            = Math.max(SCALE_MIN, Math.min(SCALE_MAX, scale));

        Log.i(TAG, String.format(
            "Calibração: medianDist=%.4f ref=%.4f → scaleFactor=%.3f",
            medianDist, REFERENCE_PALM, scale));

        final float finalScale = scale;
        handlerMain.post(() -> {
            setState(State.DONE, CALIB_FRAMES);
            if (listener != null) listener.onCalibrationDone(finalScale);
        });
    }

    public static void saveScale(Context ctx, float scale) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
           .edit().putFloat(KEY_SCALE, scale).apply();
        Log.i(TAG, "scaleFactor salvo: " + scale);
    }

    private void setState(State s, int frames) {
        state = s;
        final State fs = s;
        final int   ff = frames;
        handlerMain.post(() -> {
            if (listener != null)
                listener.onStateChanged(fs, ff, CALIB_FRAMES);
        });
    }
}
