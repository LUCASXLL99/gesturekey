package com.gesturekey;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.lang.ref.WeakReference;

public class CollectorBridge {
    private static final String TAG = "CollectorBridge";

    public static final String ACTION_START   = "com.gesturekey.collector.START";
    public static final String ACTION_STOP    = "com.gesturekey.collector.STOP";
    public static final String EXTRA_LABEL    = "label";

    public static final String ACTION_PROGRESS = "com.gesturekey.collector.PROGRESS";
    public static final String ACTION_STATUS   = "com.gesturekey.collector.STATUS";
    public static final String EXTRA_KP_COUNT  = "kp_count";
    public static final String EXTRA_MESSAGE   = "message";
    public static final String EXTRA_RUNNING   = "running";

    private static WeakReference<GestureKeyboardService> serviceRef;

    public static void setServiceInstance(GestureKeyboardService svc) {
        serviceRef = new WeakReference<>(svc);
    }

    public static void clearServiceInstance() {
        if (serviceRef != null) {
            serviceRef.clear();
            serviceRef = null;
        }
    }

    public static GestureKeyboardService getService() {
        return serviceRef != null ? serviceRef.get() : null;
    }

    public static volatile DiagnosticSnapshot lastSnapshot = null;

    public static final class DiagnosticSnapshot {
        public final long    capturedAtMs;

        public final int     geoGestureId;
        public final float   geoConfidence;
        public final boolean geoStable;

        public final float[] neuralTopProbs;
        public final boolean neuralActive;
        public final int     neuralInputSize;

        public final int     finalGestureId;
        public final float   finalConfidence;
        public final boolean finalStable;
        public final String  source;
        public final float   apexProbability;

        public final float   palmFacing;
        public final boolean handPresent;
        public final String  engineStatus;

        public final int     activeZoneId;
        public final float   dwellProgress;
        public final String  activeMode;

        public DiagnosticSnapshot(
                long capturedAtMs,
                int geoGestureId, float geoConfidence, boolean geoStable,
                float[] neuralTopProbs, boolean neuralActive, int neuralInputSize,
                int finalGestureId, float finalConfidence, boolean finalStable,
                String source, float apexProbability,
                float palmFacing, boolean handPresent, String engineStatus,
                int activeZoneId, float dwellProgress, String activeMode) {
            this.capturedAtMs    = capturedAtMs;
            this.geoGestureId    = geoGestureId;
            this.geoConfidence   = geoConfidence;
            this.geoStable       = geoStable;
            this.neuralTopProbs  = (neuralTopProbs != null) ? neuralTopProbs.clone() : new float[35];
            this.neuralActive    = neuralActive;
            this.neuralInputSize = neuralInputSize;
            this.finalGestureId  = finalGestureId;
            this.finalConfidence = finalConfidence;
            this.finalStable     = finalStable;
            this.source          = (source != null) ? source : "NONE";
            this.apexProbability = apexProbability;
            this.palmFacing      = palmFacing;
            this.handPresent     = handPresent;
            this.engineStatus    = (engineStatus != null) ? engineStatus : "";
            this.activeZoneId    = activeZoneId;
            this.dwellProgress   = dwellProgress;
            this.activeMode      = (activeMode != null) ? activeMode : "GESTURE";
        }

        public static DiagnosticSnapshot noHand(String engineStatus) {
            return new DiagnosticSnapshot(
                    android.os.SystemClock.elapsedRealtime(),
                    -1, 0f, false,
                    null, false, 0,
                    -1, 0f, false,
                    "NONE", 0f,
                    0f, false, engineStatus != null ? engineStatus : "",
                    -1, 0f, "GESTURE");
        }
    }

    public static void broadcastProgress(Context ctx, int label, int kpCount) {
        Intent intent = new Intent(ACTION_PROGRESS);
        intent.putExtra(EXTRA_LABEL,    label);
        intent.putExtra(EXTRA_KP_COUNT, kpCount);
        LocalBroadcastManager.getInstance(ctx).sendBroadcast(intent);
    }

    public static void broadcastStatus(Context ctx, boolean running, String message) {
        Intent intent = new Intent(ACTION_STATUS);
        intent.putExtra(EXTRA_RUNNING, running);
        intent.putExtra(EXTRA_MESSAGE, message);
        LocalBroadcastManager.getInstance(ctx).sendBroadcast(intent);
    }

    public interface Listener {
        void onProgress(int label, int kpCount);
        void onStatusChanged(boolean running, String message);
    }

    private final Context  context;
    private final Handler  mainHandler = new Handler(Looper.getMainLooper());
    private Listener       listener;
    private boolean        registered  = false;

    public CollectorBridge(Context context) {
        this.context = context.getApplicationContext();
    }

    public void setListener(Listener l) { this.listener = l; }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            if (listener == null) return;
            String action = intent.getAction();
            if (ACTION_PROGRESS.equals(action)) {
                int label   = intent.getIntExtra(EXTRA_LABEL, -1);
                int kpCount = intent.getIntExtra(EXTRA_KP_COUNT, 0);
                mainHandler.post(() -> listener.onProgress(label, kpCount));
            } else if (ACTION_STATUS.equals(action)) {
                boolean running = intent.getBooleanExtra(EXTRA_RUNNING, false);
                String  msg     = intent.getStringExtra(EXTRA_MESSAGE);
                mainHandler.post(() -> listener.onStatusChanged(running, msg != null ? msg : ""));
            }
        }
    };

    public void register() {
        if (registered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_PROGRESS);
        filter.addAction(ACTION_STATUS);
        LocalBroadcastManager.getInstance(context).registerReceiver(receiver, filter);
        registered = true;
    }

    public void unregister() {
        if (!registered) return;
        LocalBroadcastManager.getInstance(context).unregisterReceiver(receiver);
        registered = false;
    }

    public void startCollecting(int gestureId) {
        GestureKeyboardService svc = getService();
        if (svc != null) {
            svc.startDataCollection(gestureId);
            Log.d(TAG, "startCollecting via instância direta: gesto=" + gestureId);
        } else {
            Intent cmd = new Intent(ACTION_START);
            cmd.putExtra(EXTRA_LABEL, gestureId);
            LocalBroadcastManager.getInstance(context).sendBroadcast(cmd);
            Log.d(TAG, "startCollecting via broadcast: gesto=" + gestureId);
        }
    }

    public void stopCollecting() {
        GestureKeyboardService svc = getService();
        if (svc != null) {
            svc.stopDataCollection();
        } else {
            LocalBroadcastManager.getInstance(context).sendBroadcast(new Intent(ACTION_STOP));
        }
    }

    public boolean isServiceRunning() { return getService() != null; }

    public boolean isCollecting() {
        GestureKeyboardService svc = getService();
        return svc != null && svc.isCollectingData();
    }

    public int getCurrentKpCount() {
        GestureKeyboardService svc = getService();
        GestureDataCollector dc = (svc != null) ? svc.getDataCollector() : null;
        return (dc != null) ? dc.getSamplesKp() : 0;
    }

    public String getOutputPath() {
        GestureKeyboardService svc = getService();
        return svc != null ? svc.getDataOutputPath() : "—";
    }
}
