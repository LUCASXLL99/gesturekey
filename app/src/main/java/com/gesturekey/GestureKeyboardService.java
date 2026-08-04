package com.gesturekey;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.camera.core.AspectRatio;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GestureKeyboardService extends InputMethodService
        implements LifecycleOwner,
        GestureDispatcher.UICallback,
        PalmKeyboardDispatcher.UICallback {
    @Override public InputConnection getInputConnection() { return getCurrentInputConnection(); }
    @Override public void sendEditorEnterAction()         { sendDefaultEditorAction(true); }
    @Override public void onLayerChanged(GestureBinding.Layer l) {
        updateLayerIndicator(l);

        if (dispatcher            != null) dispatcher.syncLayer(l);
        if (palmKeyboardDispatcher != null) palmKeyboardDispatcher.syncLayer(l);
        if (palmKeyboardOverlay    != null) palmKeyboardOverlay.setLayer(l);
    }
    @Override public void onCommandFired(String n)        { triggerFlash(); Log.d(TAG, "CMD:" + n); }
    @Override public void onGestureDisplayUpdate(String t){ updateGestureText(t); }
    @Override public void onDwellProgress(float p, String n) { updateDwellBar(p); }

    @Override public void onPalmKeyFired() {
        triggerFlash();

        if (dispatcher != null) dispatcher.suppressNextFire();
    }

    private static final String TAG = "GestureKeyboard";

    private static final int  KEYBOARD_HEIGHT_DP       = 400;
    private static final int  STATUS_HEIGHT_DP          = 56;
    private static final long DEBOUNCE_CAMERA_MS        = 50L;
    private static final long DEBOUNCE_CAMERA_FIRST_MS  = 0L;
    private static final long FLASH_DURATION_MS         = 200L;
    private static final long ENGINE_RETRY_MS           = 100L;
    private static final int  MAX_ENGINE_RETRIES        = 5;
    private static final long CAMERA_ERROR_RECOVERY_MS  = 2000L;
    private static final long PERF_LOG_INTERVAL_MS      = 60_000L;
    private static final String CHANNEL_ID              = "gesturekey_camera";
    private static final int    NOTIF_ID                = 2001;
    private static final float  DISPATCH_MIN_CONF       = 0.38f;

    private static final long CAMERA_WATCHDOG_MS        = 5_000L;

    private static final long CAMERA_BIND_TIMEOUT_MS    = 8_000L;

    // Não-final: recriado em cada onCreate() para que o Android possa reusar a instância
    // do serviço sem que o LifecycleRegistry fique preso no estado DESTROYED.
    private LifecycleRegistry lifecycleRegistry;
    @Override public Lifecycle getLifecycle() { return lifecycleRegistry; }

    private volatile boolean serviceDestroyed = false;

    private volatile PalmHandTaskEngine engine;
    private volatile boolean            engineReady   = false;
    private int                         engineRetries = 0;

    private KeypointClassifierEngine classifier;
    private PerformanceMonitor       monitor;
    private GestureStabilizer        stabilizer;
    private GestureHMM               hmm;
    private DTWRecognizer            dtw;
    private OnlineLearningAdapter    learner;
    GestureProcessor                 processor;

    private volatile GestureDispatcher    dispatcher;
    private volatile MacroEngine          macroEngine;
    private volatile GestureDataCollector dataCollector;

    private volatile boolean collectingMode = false;
    private volatile int     collectLabel   = 0;

    public GestureDispatcher    getDispatcher()    { return dispatcher; }
    public MacroEngine          getMacroEngine()   { return macroEngine; }
    public GestureDataCollector getDataCollector() { return dataCollector; }

    public PalmKeyboardLayout   getPalmKeyboardLayout() { return palmKeyboardLayout; }

    private volatile boolean            usePalmKeyboard    = false;
    private PalmKeyboardLayout          palmKeyboardLayout;
    private PalmZoneDetector            palmZoneDetector;
    private PalmKeyboardDispatcher      palmKeyboardDispatcher;
    private PalmKeyboardOverlay         palmKeyboardOverlay;

    private volatile HandCalibration    activeCalibration  = null;

    private PowerManager.WakeLock    wakeLock;
    private Vibrator               vibrator;

    private ProcessCameraProvider    cameraProvider;
    private Preview                  cameraPreview;
    private ImageAnalysis            cameraAnalysis;
    private CameraSelector           cameraSelector;
    private boolean                  foregroundStarted = false;
    private boolean                  cameraPermOk      = false;

    private enum CameraState { IDLE, BINDING, BOUND, RECOVERING }
    private volatile CameraState cameraState         = CameraState.IDLE;
    private long                 cameraBindingStartMs = 0L;

    private enum SurfaceTarget { NONE, DUMMY, PREVIEW }
    private SurfaceTarget  currentSurfaceTarget  = SurfaceTarget.NONE;
    private Runnable       runnableSurfaceSwitch = null;
    private static final long SURFACE_SWITCH_MS  = 30L;
    private Camera         boundCamera           = null;

    private androidx.lifecycle.Observer<androidx.camera.core.CameraState> cameraStateObserver = null;

    private static final class FrameSize {
        final int w, h;
        FrameSize(int w, int h) { this.w = w; this.h = h; }
        static final FrameSize ZERO = new FrameSize(0, 0);
    }
    private volatile FrameSize analysisFrame = FrameSize.ZERO;

    private volatile long lastFrameTimestampMs = -1L;

    private volatile long lastFrameReceivedMs  = 0L;

    private android.graphics.SurfaceTexture dummySurfaceTexture;
    private android.view.Surface            dummySurface;
    private Preview.SurfaceProvider         dummySurfaceProvider;

    private ExecutorService  executorCamera;
    private final Handler    handlerMain = new Handler(Looper.getMainLooper());
    private Runnable         runnableDebounce;
    private Runnable         runnableFlash;
    private Runnable         runnableEngineRetry;
    private Runnable         runnablePerfLog;
    private Runnable         runnableCameraWatchdog;

    private FrameLayout      containerRoot;
    private PreviewView      previewView;
    private HandSkeletonView skeletonView;
    private View             flashOverlay;
    private TextView         tvGesture;
    private TextView         tvStatus;
    private TextView         tvShift;
    private View             dwellBarFill;

    private LinearLayout     statusBarOuter;

    private volatile boolean cvReady = false;
    private org.opencv.core.Mat yuvMat = null;
    private org.opencv.core.Mat rgbMat = null;

    private Runnable runnableDwellBar = null;

    @Override
    public void onCreate() {
        // Cria um novo registry antes de tudo — garante estado limpo mesmo que o Android
        // reutilize a instância do serviço após um onDestroy() anterior.
        lifecycleRegistry = new LifecycleRegistry(this);
        lifecycleRegistry.setCurrentState(Lifecycle.State.CREATED);
        lifecycleRegistry.setCurrentState(Lifecycle.State.STARTED);

        super.onCreate();

        executorCamera = Executors.newSingleThreadExecutor();
        checkCameraPermission();
        initDummySurface();

        executorCamera.execute(() -> {
            try {
                if (org.opencv.android.OpenCVLoader.initLocal()) {
                    cvReady = true;
                    Log.i(TAG, "OpenCV carregado.");
                } else {
                    Log.w(TAG, "OpenCV indisponivel — usando fallback Java LUT.");
                }
            } catch (Exception | UnsatisfiedLinkError e) {
                Log.w(TAG, "OpenCV falhou: " + e.getMessage() + " — usando fallback.");
            }
        });

        monitor    = new PerformanceMonitor();
        vibrator   = (Vibrator) getSystemService(VIBRATOR_SERVICE);

        initGesturePipeline();

        usePalmKeyboard = GestureKeySettings.isUsePalmKeyboard(this);
        initPalmKeyboardPipeline();

        CollectorBridge.setServiceInstance(this);

        schedulePerfLog();

        if (cameraPermOk) {
            ProcessCameraProvider.getInstance(this).addListener(
                    () -> Log.i(TAG, "CameraProvider pre-aquecido"),
                    ContextCompat.getMainExecutor(this));
        }

        scheduleEngineInit();
        Log.i(TAG, "Service criado | camPermOk=" + cameraPermOk);
    }

    private void handleEngineResult(PalmHandTaskEngine.EngineResult result) {
        if (result == null || serviceDestroyed) return;

        if (result.handPresent && result.landmarks != null) {
            if (skeletonView != null) {
                if (analysisFrame.w > 0) skeletonView.setFrameSize(analysisFrame.w, analysisFrame.h);
                skeletonView.updateLandmarks(result.landmarks, result.confidence);
            }

            if (palmKeyboardOverlay != null && analysisFrame.w > 0) {
                palmKeyboardOverlay.setFrameSize(analysisFrame.w, analysisFrame.h);
            }
            if (collectingMode && dataCollector != null) {
                dataCollector.collect(result.landmarks);
                int kp = dataCollector.getSamplesKp();
                if (kp % 10 == 0) CollectorBridge.broadcastProgress(this, collectLabel, kp);
            }
        } else {
            if (skeletonView != null) skeletonView.clearLandmarks();
        }

        if (engine != null) updateStatusText(engine.getStatusString());

        if (!result.handPresent) {
            String st = (engine != null) ? engine.getStatusString() : "";
            CollectorBridge.lastSnapshot = CollectorBridge.DiagnosticSnapshot.noHand(st);
            return;
        }

        if (result.confidence < DISPATCH_MIN_CONF) {
            dispatcher.onLowQualityFrame(result.landmarks);

            if (processor != null) {
                String st = (engine != null) ? engine.getStatusString() : "";
                float fc = HandFeatureExtractor.palmFacingCamera(result.landmarks);
                CollectorBridge.lastSnapshot = new CollectorBridge.DiagnosticSnapshot(
                        android.os.SystemClock.elapsedRealtime(),
                        result.gestureId, result.confidence, result.stable,
                        processor.getLastSmoothedProbs(), processor.isNeuralActive(), processor.getNeuralInputSize(),
                        -1, 0f, false, "LOW_QUALITY", 0f,
                        fc, true, st,
                        -1, 0f, "GESTURE");
            }
            return;
        }

        GestureProcessor.ProcessedFrame pf = processor.process(result);

        PalmZoneDetector.ActiveZone az = PalmZoneDetector.ActiveZone.NONE;
        if (usePalmKeyboard && palmZoneDetector != null) {
            az = palmZoneDetector.detect(result.landmarks, result.isRightHand);
            if (palmKeyboardDispatcher != null) palmKeyboardDispatcher.onFrame(az);

            if (palmKeyboardOverlay != null) {
                palmKeyboardOverlay.updateFrame(result.landmarks, az, result.isRightHand);
            }
        }

        if (!az.hasZone()) {
            dispatcher.onFrame(pf);
        } else {
            dispatcher.onLowQualityFrame(result.landmarks);
        }

        HandCalibration calib = activeCalibration;
        if (calib != null) {
            float palmFacingVal = HandFeatureExtractor.palmFacingCamera(result.landmarks);
            calib.processFrame(result.landmarks, palmFacingVal);
        }

        {
            String st    = (engine != null) ? engine.getStatusString() : "";
            float  fc    = (pf.landmarks != null)
                    ? HandFeatureExtractor.palmFacingCamera(pf.landmarks) : 0f;
            int    azId  = az.zoneId;
            float  azPrg = (palmKeyboardDispatcher != null && az.hasZone())
                    ? palmKeyboardDispatcher.getCurrentDwellProgress() : 0f;
            String mode  = az.hasZone() ? "PALM" : "GESTURE";
            CollectorBridge.lastSnapshot = new CollectorBridge.DiagnosticSnapshot(
                    android.os.SystemClock.elapsedRealtime(),
                    result.gestureId, result.confidence, result.stable,
                    processor.getLastSmoothedProbs(), processor.isNeuralActive(), processor.getNeuralInputSize(),
                    pf.gestureId, pf.confidence, pf.stable,
                    pf.source.name(), pf.apexProbability,
                    fc, pf.handPresent, st,
                    azId, azPrg, mode);
        }
    }

    private void initGesturePipeline() {
        stabilizer = new GestureStabilizer();
        classifier = new KeypointClassifierEngine();
        executorCamera.execute(() -> classifier.initialize(this));

        hmm     = new GestureHMM(this);
        dtw     = new DTWRecognizer(this);
        learner = new OnlineLearningAdapter(this, monitor);

        processor  = new GestureProcessor(classifier, dtw, learner, hmm, stabilizer, monitor);
        dispatcher = new GestureDispatcher(this, handlerMain, monitor, this);
        dispatcher.setProcessor(processor);

        macroEngine = new MacroEngine(this, handlerMain, this);
        macroEngine.initialize();
        dispatcher.setMacroEngine(macroEngine);

        dataCollector = new GestureDataCollector();
        dataCollector.initialize(this);
    }

    private void initPalmKeyboardPipeline() {
        palmKeyboardLayout = new PalmKeyboardLayout(this);

        palmZoneDetector   = new PalmZoneDetector(palmKeyboardLayout);

        HandCalibration.applyToDetector(this, palmZoneDetector);

        palmKeyboardDispatcher = new PalmKeyboardDispatcher(
                this, handlerMain, palmKeyboardLayout, this);

        palmKeyboardOverlay = new PalmKeyboardOverlay(this, palmKeyboardLayout);
        palmKeyboardDispatcher.setOverlayCallback(palmKeyboardOverlay);
    }

    public void startPalmCalibration(HandCalibration calib) {
        activeCalibration = calib;
        calib.start();
        Log.i(TAG, "startPalmCalibration: iniciado");
    }

    public void applyPalmCalibration(float scaleFactor) {
        activeCalibration = null;
        if (palmZoneDetector != null) {
            palmZoneDetector.applyCalibration(scaleFactor);
        }
        Log.i(TAG, "applyPalmCalibration: scale=" + scaleFactor);
    }

    private void schedulePerfLog() {
        runnablePerfLog = () -> {
            if (serviceDestroyed) return;
            monitor.logReport();
            Log.d(TAG, learner.summaryStats());
            Log.d(TAG, learner.calibrationStatus());
            handlerMain.postDelayed(runnablePerfLog, PERF_LOG_INTERVAL_MS);
        };
        handlerMain.postDelayed(runnablePerfLog, PERF_LOG_INTERVAL_MS);
    }

    private void scheduleCameraWatchdog() {
        cancelCameraWatchdog();
        runnableCameraWatchdog = new Runnable() {
            @Override public void run() {
                if (serviceDestroyed) return;
                long now = SystemClock.uptimeMillis();

                if (cameraState == CameraState.BINDING && (now - cameraBindingStartMs) > CAMERA_BIND_TIMEOUT_MS) {
                    Log.w(TAG, "Watchdog: BINDING travado " + (now - cameraBindingStartMs) + "ms — resetando");
                    cameraState = CameraState.IDLE;
                    cameraBindingStartMs = 0L;

                    scheduleCameraDebounce();
                }

                if (cameraState == CameraState.BOUND && lastFrameReceivedMs > 0
                        && (now - lastFrameReceivedMs) > CAMERA_WATCHDOG_MS) {
                    Log.w(TAG, "Watchdog: sem frames por " + (now - lastFrameReceivedMs) + "ms — rebind forcado");
                    forceRebindCamera();
                    return;
                }
                handlerMain.postDelayed(this, CAMERA_WATCHDOG_MS);
            }
        };
        handlerMain.postDelayed(runnableCameraWatchdog, CAMERA_WATCHDOG_MS);
    }

    private void cancelCameraWatchdog() {
        if (runnableCameraWatchdog != null) {
            handlerMain.removeCallbacks(runnableCameraWatchdog);
            runnableCameraWatchdog = null;
        }
    }

    private void forceRebindCamera() {
        if (serviceDestroyed) return;
        Log.i(TAG, "forceRebindCamera: iniciando recovery");
        unbindCamera();
        lastFrameReceivedMs = 0L;
        handlerMain.postDelayed(() -> {
            if (serviceDestroyed) return;
            scheduleCameraDebounce();
            scheduleCameraWatchdog();
        }, CAMERA_ERROR_RECOVERY_MS);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override
    public View onCreateInputView() {
        applyWindowSize();
        int statusHeightPx = dpToPx(STATUS_HEIGHT_DP);
        containerRoot = new FrameLayout(this);
        containerRoot.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        containerRoot.setBackgroundColor(Color.BLACK);
        previewView = new PreviewView(this);
        previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        previewView.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        containerRoot.addView(previewView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        skeletonView = new HandSkeletonView(this);

        skeletonView.setVisibility(
                GestureKeySettings.isShowSkeleton(this) ? View.VISIBLE : View.INVISIBLE);
        containerRoot.addView(skeletonView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        if (palmKeyboardOverlay != null) {
            palmKeyboardOverlay.setVisibility(
                    GestureKeySettings.isUsePalmKeyboard(this) ? View.VISIBLE : View.GONE);
            containerRoot.addView(palmKeyboardOverlay, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        flashOverlay = new View(this);
        flashOverlay.setBackgroundColor(Color.TRANSPARENT);
        containerRoot.addView(flashOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout statusBar = buildStatusBar(statusHeightPx);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, statusHeightPx);
        sp.gravity = Gravity.TOP;
        containerRoot.addView(statusBar, sp);
        return containerRoot;
    }

    private LinearLayout buildStatusBar(int heightPx) {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(0xCC000000);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpToPx(12), 0, dpToPx(12), 0);
        outer.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        tvShift = new TextView(this);
        tvShift.setText(""); tvShift.setTextColor(0xFFFFD740);
        tvShift.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tvShift.setTypeface(Typeface.DEFAULT_BOLD); tvShift.setMinWidth(dpToPx(48));
        bar.addView(tvShift);
        tvGesture = new TextView(this);
        tvGesture.setText("Aguardando mão..."); tvGesture.setTextColor(Color.WHITE);
        tvGesture.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); tvGesture.setGravity(Gravity.CENTER);
        bar.addView(tvGesture, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvStatus = new TextView(this);
        tvStatus.setText("Iniciando..."); tvStatus.setTextColor(0xFF90A4AE);
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tvStatus.setGravity(Gravity.END | Gravity.CENTER_VERTICAL); tvStatus.setMinWidth(dpToPx(80));
        bar.addView(tvStatus);

        android.widget.Button btnEnter = new android.widget.Button(this);
        btnEnter.setText("↵");
        btnEnter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        btnEnter.setTextColor(Color.WHITE);
        btnEnter.setTypeface(Typeface.DEFAULT_BOLD);
        btnEnter.setPadding(0, 0, 0, 0);
        android.graphics.drawable.GradientDrawable enterBg =
                new android.graphics.drawable.GradientDrawable();
        enterBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        enterBg.setCornerRadius(dpToPx(6));
        enterBg.setColor(0xFF2E7D32);
        btnEnter.setBackground(enterBg);
        btnEnter.setOnClickListener(v -> sendDefaultEditorAction(true));
        LinearLayout.LayoutParams enterLp = new LinearLayout.LayoutParams(dpToPx(36), dpToPx(28));
        enterLp.setMargins(dpToPx(8), 0, 0, 0);
        bar.addView(btnEnter, enterLp);
        FrameLayout dwellBarContainer = new FrameLayout(this);
        View bg = new View(this); bg.setBackgroundColor(0x33FFFFFF);
        dwellBarContainer.addView(bg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dpToPx(3)));
        dwellBarFill = new View(this); dwellBarFill.setBackgroundColor(0xFF00E676);
        dwellBarContainer.addView(dwellBarFill, new FrameLayout.LayoutParams(0, dpToPx(3)));
        outer.addView(dwellBarContainer, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(3)));
        return outer;
    }

    public void applySettings() {
        if (skeletonView != null) {
            skeletonView.setVisibility(GestureKeySettings.isShowSkeleton(this)
                    ? View.VISIBLE : View.INVISIBLE);
        }
        usePalmKeyboard = GestureKeySettings.isUsePalmKeyboard(this);
        if (palmKeyboardOverlay != null) {
            palmKeyboardOverlay.setVisibility(usePalmKeyboard ? View.VISIBLE : View.GONE);
        }
        if (palmKeyboardDispatcher != null) palmKeyboardDispatcher.reloadConfig(this);
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        if (serviceDestroyed) return;
        applyWindowSize();
        ensureLifecycleResumed();
        startForegroundService();

        android.view.Window win = getWindow() != null ? getWindow().getWindow() : null;
        if (win != null) {
            win.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        if (wakeLock == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            @SuppressWarnings("deprecation")
            PowerManager.WakeLock wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ON_AFTER_RELEASE,
                    "gesturekey:keyboard"
            );
            wakeLock = wl;
        }
        if (!wakeLock.isHeld()) {
            wakeLock.acquire();
        }

        if (engineRetries >= MAX_ENGINE_RETRIES) {
            Log.i(TAG, "onWindowShown: resetando engineRetries");
            engineRetries = 0;
        }

        if (engine != null && !engineReady) {
            final PalmHandTaskEngine old = engine;
            engine = null; engineReady = false; engineRetries = 0;
            executorCamera.execute(() -> { try { old.close(); } catch (Exception ignored) {} });
            scheduleEngineInit();
        } else if (engine == null && runnableEngineRetry == null) {
            scheduleEngineInit();
        }

        // Apps de banco (e outros com FLAG_SECURE) podem deixar a câmera em estado
        // RECOVERING quando o teclado some. Ao reaparecer, promove para IDLE para que
        // scheduleCameraDebounce() dispare um novo bind em vez de ficar bloqueado.
        if (cameraState == CameraState.RECOVERING) {
            Log.i(TAG, "onWindowShown: câmera estava RECOVERING — forçando IDLE para rebind");
            cameraState = CameraState.IDLE;
            cameraBindingStartMs = 0L;
        }

        if (cameraState != CameraState.BOUND) scheduleCameraDebounce();
        else                                    scheduleSurfaceSwitch(SurfaceTarget.PREVIEW);

        scheduleCameraWatchdog();
    }

    @Override
    public void onWindowHidden() {
        super.onWindowHidden();
        if (serviceDestroyed) return;

        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        android.view.Window win = getWindow() != null ? getWindow().getWindow() : null;
        if (win != null) {
            win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        cancelCameraWatchdog();
        cancelCameraDebounce();
        cancelSurfaceSwitch();

        unbindCamera();
        if (skeletonView != null) { skeletonView.clearLandmarks(); skeletonView.resetSmoothing(); }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (serviceDestroyed) return;
        applyWindowSize();
        currentSurfaceTarget = SurfaceTarget.NONE;
        scheduleSurfaceSwitch(SurfaceTarget.PREVIEW);
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (serviceDestroyed) return;
        checkCameraPermission();
        ensureLifecycleResumed();
        if (engine == null && runnableEngineRetry == null) {
            if (engineRetries >= MAX_ENGINE_RETRIES) engineRetries = 0;
            scheduleEngineInit();
        }
        if (cameraState != CameraState.BOUND) scheduleCameraDebounce();
        else                                    scheduleSurfaceSwitch(SurfaceTarget.PREVIEW);
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        if (serviceDestroyed) return;
        cancelCameraDebounce();
        cancelSurfaceSwitch();
        if (skeletonView != null) { skeletonView.clearLandmarks(); skeletonView.resetSmoothing(); }
    }

    @Override
    public void onDestroy() {
        serviceDestroyed = true;
        // Cancela todos os runnables antes do super para evitar callbacks durante o teardown.
        cancelCameraDebounce(); cancelFlash(); cancelEngineRetry();
        cancelSurfaceSwitch();  cancelCameraWatchdog();
        if (runnablePerfLog != null) handlerMain.removeCallbacks(runnablePerfLog);

        super.onDestroy();

        unbindCamera();
        if (wakeLock != null && wakeLock.isHeld()) { wakeLock.release(); wakeLock = null; }

        final PalmHandTaskEngine eng = engine;  engine = null; engineReady = false;
        final KeypointClassifierEngine cls = classifier; classifier = null;
        executorCamera.execute(() -> {
            if (eng != null) { try { eng.close(); } catch (Exception ignored) {} }
            if (cls != null) { try { cls.close(); } catch (Exception ignored) {} }
        });
        if (macroEngine   != null) { macroEngine.reset();        macroEngine   = null; }
        if (dispatcher    != null) { dispatcher.markDestroyed(); dispatcher.reset(); dispatcher = null; }
        if (dataCollector != null) { dataCollector.close();      dataCollector = null; }
        CollectorBridge.clearServiceInstance();
        if (executorCamera != null) executorCamera.shutdown();
        releaseCvMats();
        if (dummySurface        != null) { dummySurface.release();        dummySurface        = null; }
        if (dummySurfaceTexture != null) { dummySurfaceTexture.release(); dummySurfaceTexture = null; }
        dummySurfaceProvider = null;
        monitor.logReport();
        stopForegroundService();

        // DESTROYED deve ser o último passo — depois daqui o registry não pode mais avançar.
        // Mover para o fim (em vez do início) evita que runnables agendados durante o teardown
        // encontrem o lifecycle já destruído e tentem acessar recursos nulos.
        lifecycleRegistry.setCurrentState(Lifecycle.State.CREATED);
        lifecycleRegistry.setCurrentState(Lifecycle.State.DESTROYED);
        Log.i(TAG, "Service destruido");
    }

    private void scheduleEngineInit() {
        cancelEngineRetry();
        runnableEngineRetry = this::initEngine;
        handlerMain.postDelayed(runnableEngineRetry, engineRetries == 0 ? 0L : ENGINE_RETRY_MS);
    }

    private void initEngine() {
        runnableEngineRetry = null;

        if (serviceDestroyed || engine != null) return;
        engineRetries++;
        updateStatusText("Iniciando... (" + engineRetries + "/" + MAX_ENGINE_RETRIES + ")");

        executorCamera.execute(() -> {
            if (serviceDestroyed) return;
            PalmHandTaskEngine newEngine = new PalmHandTaskEngine();
            newEngine.initialize(GestureKeyboardService.this,
                    new PalmHandTaskEngine.ResultListener() {
                        @Override public void onResult(PalmHandTaskEngine.EngineResult result) {
                            handleEngineResult(result);
                        }
                        @Override public void onError(String message) {
                            if (serviceDestroyed) return;
                            Log.e(TAG, "Engine erro: " + message);
                            updateStatusText("Erro: " +
                                    message.substring(0, Math.min(message.length(), 28)));
                            engine = null; engineReady = false;
                            if (engineRetries < MAX_ENGINE_RETRIES) {
                                handlerMain.post(() -> { if (!serviceDestroyed) scheduleEngineInit(); });
                            } else {
                                handlerMain.post(() -> updateStatusText("Falha na inicialização — reabra o teclado"));
                            }
                        }
                    });
            if (newEngine.isInitialized()) {
                engine = newEngine; engineReady = true;
                lastFrameReceivedMs = SystemClock.uptimeMillis();
                handlerMain.post(() -> { if (!serviceDestroyed) updateStatusText("Calibrando câmera..."); });
            }
        });
    }

    private void cancelEngineRetry() {
        if (runnableEngineRetry != null) {
            handlerMain.removeCallbacks(runnableEngineRetry);
            runnableEngineRetry = null;
        }
    }

    public void startDataCollection(int gestureId) {
        collectLabel = gestureId; collectingMode = true;
        if (dataCollector != null) dataCollector.startCollecting(gestureId, true);
        CollectorBridge.broadcastStatus(this, true,
                "Coletando: " + PalmHandTaskEngine.gestureIdToName(gestureId));
    }

    public void stopDataCollection() {
        collectingMode = false;
        int kp = dataCollector != null ? dataCollector.getSamplesKp() : 0;
        if (dataCollector != null) dataCollector.stopCollecting();
        CollectorBridge.broadcastStatus(this, false, "Parado. " + kp + " amostras.");
    }

    public boolean isCollectingData() { return collectingMode; }
    public int     getCollectLabel()  { return collectLabel; }
    public String  getDataOutputPath(){ return dataCollector != null ? dataCollector.getOutputPath() : "N/A"; }
    public PerformanceMonitor getMonitor() { return monitor; }

    private void initDummySurface() {
        dummySurfaceTexture = new android.graphics.SurfaceTexture(10);
        dummySurfaceTexture.setDefaultBufferSize(1, 1);
        dummySurface = new android.view.Surface(dummySurfaceTexture);
        dummySurfaceProvider = request -> {
            if (serviceDestroyed || dummySurface == null) return;
            request.provideSurface(dummySurface,
                    ContextCompat.getMainExecutor(GestureKeyboardService.this), result -> {});
        };
    }

    private void checkCameraPermission() {
        cameraPermOk = ContextCompat.checkSelfPermission(this,
                Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void scheduleSurfaceSwitch(SurfaceTarget target) {
        cancelSurfaceSwitch();
        runnableSurfaceSwitch = () -> { runnableSurfaceSwitch = null; if (!serviceDestroyed) applySurfaceSwitch(target); };
        handlerMain.postDelayed(runnableSurfaceSwitch, SURFACE_SWITCH_MS);
    }

    private void cancelSurfaceSwitch() {
        if (runnableSurfaceSwitch != null) { handlerMain.removeCallbacks(runnableSurfaceSwitch); runnableSurfaceSwitch = null; }
    }

    private void applySurfaceSwitch(SurfaceTarget target) {
        if (serviceDestroyed || cameraPreview == null) return;
        if (currentSurfaceTarget == target || cameraState == CameraState.RECOVERING) return;
        if (target == SurfaceTarget.PREVIEW && previewView != null) {
            if (!previewView.isAttachedToWindow()) {
                Log.d(TAG, "applySurfaceSwitch: previewView nao anexada — reagendando");
                previewView.post(() -> { if (!serviceDestroyed) applySurfaceSwitch(SurfaceTarget.PREVIEW); });
                return;
            }
            cameraPreview.setSurfaceProvider(previewView.getSurfaceProvider());
            currentSurfaceTarget = SurfaceTarget.PREVIEW;
        } else if (target == SurfaceTarget.DUMMY && dummySurfaceProvider != null && dummySurface != null) {
            cameraPreview.setSurfaceProvider(dummySurfaceProvider);
            currentSurfaceTarget = SurfaceTarget.DUMMY;
        }
    }

    private void scheduleCameraDebounce() {
        cancelCameraDebounce();
        runnableDebounce = this::tryBindCamera;
        long delay = (cameraState == CameraState.BOUND) ? DEBOUNCE_CAMERA_MS : DEBOUNCE_CAMERA_FIRST_MS;
        handlerMain.postDelayed(runnableDebounce, delay);
    }

    private void cancelCameraDebounce() {
        if (runnableDebounce != null) { handlerMain.removeCallbacks(runnableDebounce); runnableDebounce = null; }
    }

    private void tryBindCamera() {
        if (serviceDestroyed) return;
        if (!lifecycleRegistry.getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) return;

        if (cameraState == CameraState.BINDING) {
            long age = SystemClock.uptimeMillis() - cameraBindingStartMs;
            if (age < CAMERA_BIND_TIMEOUT_MS) return;
            Log.w(TAG, "tryBindCamera: BINDING travado (" + age + "ms) — resetando");
            cameraState = CameraState.IDLE; cameraBindingStartMs = 0L;
        }
        if (cameraState == CameraState.BOUND) return;

        checkCameraPermission();
        if (!cameraPermOk) { updateStatusText("Câmera: sem permissão"); return; }

        cameraState = CameraState.BINDING;
        cameraBindingStartMs = SystemClock.uptimeMillis();
        ProcessCameraProvider.getInstance(this).addListener(() -> {
            if (serviceDestroyed) { cameraState = CameraState.IDLE; return; }

            if (cameraState != CameraState.BINDING) {
                Log.d(TAG, "tryBindCamera: callback tardio ignorado (cameraState=" + cameraState + ")");
                return;
            }
            try {
                cameraProvider = ProcessCameraProvider.getInstance(this).get();
                bindCameraUseCases();
            } catch (Exception e) {
                Log.e(TAG, "CameraProvider falhou: " + e.getMessage());
                cameraState = CameraState.IDLE; cameraBindingStartMs = 0L;
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bindCameraUseCases() {
        if (serviceDestroyed || cameraProvider == null || previewView == null) {
            cameraState = CameraState.IDLE; return;
        }
        cameraSelector = new CameraSelector.Builder().requireLensFacing(CameraSelector.LENS_FACING_FRONT).build();
        cameraPreview  = new Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_4_3).build();
        cameraPreview.setSurfaceProvider(previewView.getSurfaceProvider());
        cameraAnalysis = new ImageAnalysis.Builder()
                .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
        cameraAnalysis.setAnalyzer(executorCamera, this::analyzeFrame);
        try {
            cameraProvider.unbindAll();
            boundCamera          = cameraProvider.bindToLifecycle(this, cameraSelector, cameraPreview, cameraAnalysis);
            cameraState          = CameraState.BOUND;
            cameraBindingStartMs = 0L;
            currentSurfaceTarget = SurfaceTarget.PREVIEW;
            lastFrameReceivedMs  = SystemClock.uptimeMillis();
            Log.i(TAG, "Camera vinculada");

            cameraStateObserver = state -> {
                if (state == null || serviceDestroyed) return;
                if (state.getError() != null) {
                    Log.w(TAG, "CameraState erro " + state.getError().getCode() + " — iniciando rebind completo");

                    cameraState          = CameraState.RECOVERING;
                    currentSurfaceTarget  = SurfaceTarget.NONE;
                    handlerMain.postDelayed(() -> {
                        if (serviceDestroyed) return;
                        if (cameraState == CameraState.RECOVERING) cameraState = CameraState.BOUND;
                        forceRebindCamera();
                    }, CAMERA_ERROR_RECOVERY_MS);
                } else if (state.getType() != null && state.getType().name().equals("OPEN")) {
                    if (cameraState == CameraState.RECOVERING) cameraState = CameraState.BOUND;
                }
            };
            boundCamera.getCameraInfo().getCameraState().observeForever(cameraStateObserver);
        } catch (Exception e) {
            Log.e(TAG, "bindToLifecycle falhou: " + e.getMessage());
            cameraState = CameraState.IDLE; cameraBindingStartMs = 0L;
        }
    }

    private void analyzeFrame(ImageProxy imageProxy) {
        if (serviceDestroyed || !engineReady || engine == null) {
            imageProxy.close(); return;
        }

        Bitmap raw    = yuvToBitmap(imageProxy);
        int rotDeg    = imageProxy.getImageInfo().getRotationDegrees();
        imageProxy.close();
        if (raw == null) return;

        Matrix matrix = new Matrix();
        matrix.postRotate(rotDeg);
        boolean rot90  = (rotDeg == 90 || rotDeg == 270);
        int postRotW   = rot90 ? raw.getHeight() : raw.getWidth();
        int postRotH   = rot90 ? raw.getWidth()  : raw.getHeight();
        matrix.postScale(-1f, 1f, postRotW / 2f, postRotH / 2f);
        analysisFrame = new FrameSize(postRotW, postRotH);

        Bitmap processed;
        try {
            processed = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), matrix, true);
        } catch (OutOfMemoryError | Exception e) {
            Log.w(TAG, "analyzeFrame: falha ao criar bitmap — " + e.getMessage());
            raw.recycle();
            return;
        }
        raw.recycle();

        if (serviceDestroyed || engine == null) { processed.recycle(); return; }

        long ts = SystemClock.uptimeMillis();
        if (ts <= lastFrameTimestampMs) ts = lastFrameTimestampMs + 1;
        lastFrameTimestampMs = ts;
        lastFrameReceivedMs  = ts;

        try {
            engine.detectAsync(processed, ts);
        } catch (Exception e) {
            Log.w(TAG, "detectAsync falhou: " + e.getMessage());
            processed.recycle();
        }
    }

    private void unbindCamera() {
        if (cameraStateObserver != null) {
            try {
                if (boundCamera != null) {
                    boundCamera.getCameraInfo().getCameraState()
                            .removeObserver(cameraStateObserver);
                }
            } catch (Exception ignored) {}
            cameraStateObserver = null;
        }
        analysisFrame = FrameSize.ZERO;
        cancelSurfaceSwitch();
        currentSurfaceTarget  = SurfaceTarget.NONE;
        cameraState          = CameraState.IDLE;
        boundCamera          = null;
        cameraBindingStartMs = 0L;
        if (cameraProvider != null) {
            try { cameraProvider.unbindAll(); } catch (Exception ignored) {}
            cameraProvider = null;
        }
        stopForegroundService();
    }

    private Bitmap yuvToBitmap(ImageProxy p) { return cvReady ? yuvToBitmapCv(p) : yuvToBitmapJava(p); }

    private org.opencv.core.Mat ensureYuvMat(int w, int h) {
        if (yuvMat == null || yuvMat.rows() != h * 3 / 2 || yuvMat.cols() != w) {
            if (yuvMat != null) yuvMat.release();
            yuvMat = new org.opencv.core.Mat(h * 3 / 2, w, org.opencv.core.CvType.CV_8UC1);
        }
        return yuvMat;
    }

    private org.opencv.core.Mat ensureRgbMat(int w, int h) {
        if (rgbMat == null || rgbMat.rows() != h || rgbMat.cols() != w) {
            if (rgbMat != null) rgbMat.release();
            rgbMat = new org.opencv.core.Mat(h, w, org.opencv.core.CvType.CV_8UC3);
        }
        return rgbMat;
    }

    private void releaseCvMats() {
        if (yuvMat != null) { yuvMat.release(); yuvMat = null; }
        if (rgbMat != null) { rgbMat.release(); rgbMat = null; }
    }

    private Bitmap yuvToBitmapCv(ImageProxy p) {
        try {
            int w=p.getWidth(), h=p.getHeight();
            ImageProxy.PlaneProxy[] planes=p.getPlanes();
            if (planes==null||planes.length<2) return yuvToBitmapJava(p);
            int yStride=planes[0].getRowStride(), uvStride=planes[1].getRowStride(), uvPx=planes[1].getPixelStride();
            java.nio.ByteBuffer yB=planes[0].getBuffer(), uB=planes[1].getBuffer(), vB=planes[2].getBuffer();
            byte[] nv21=new byte[w*h+w*h/2];
            int yOff=0;
            for (int row=0;row<h;row++){yB.position(row*yStride);yB.get(nv21,yOff,w);yOff+=w;}
            int uvOff=w*h;
            for (int row=0;row<h/2;row++) for (int col=0;col<w/2;col++){int s=row*uvStride+col*uvPx;nv21[uvOff++]=vB.get(s);nv21[uvOff++]=uB.get(s);}
            org.opencv.core.Mat yuv = ensureYuvMat(w, h);
            org.opencv.core.Mat rgb = ensureRgbMat(w, h);
            yuv.put(0, 0, nv21);
            org.opencv.imgproc.Imgproc.cvtColor(yuv, rgb, org.opencv.imgproc.Imgproc.COLOR_YUV2RGB_NV21);
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            org.opencv.android.Utils.matToBitmap(rgb, bmp);
            return bmp;
        } catch (Exception e) { Log.w(TAG,"OpenCV YUV falhou: "+e.getMessage()); cvReady=false; return yuvToBitmapJava(p); }
    }

    private byte[] yuvYBuf, yuvUBuf, yuvVBuf;
    private int[]  yuvArgbBuf;
    private int    yuvBufW = 0, yuvBufH = 0;

    private static final int[] LUT_RV=new int[256],LUT_GU=new int[256],LUT_GV=new int[256],LUT_BU=new int[256];
    private static volatile boolean yuvLutReady=false;

    private static void initYuvLut(){
        if(yuvLutReady)return;
        for(int i=0;i<256;i++){int c=i-128;LUT_RV[i]=(int)(1.402f*c);LUT_GU[i]=(int)(0.344136f*c);LUT_GV[i]=(int)(0.714136f*c);LUT_BU[i]=(int)(1.772f*c);}
        yuvLutReady=true;
    }

    private Bitmap yuvToBitmapJava(ImageProxy p){
        ImageProxy.PlaneProxy[] planes=p.getPlanes();
        if(planes==null||planes.length<3)return null;
        initYuvLut();
        int w=p.getWidth(),h=p.getHeight();
        java.nio.ByteBuffer yB=planes[0].getBuffer(),uB=planes[1].getBuffer(),vB=planes[2].getBuffer();

        if(yuvArgbBuf==null||yuvBufW!=w||yuvBufH!=h){
            yuvYBuf   =new byte[yB.remaining()];
            yuvUBuf   =new byte[uB.remaining()];
            yuvVBuf   =new byte[vB.remaining()];
            yuvArgbBuf=new int[w*h];
            yuvBufW=w;yuvBufH=h;
        }
        int yS=planes[0].getRowStride(),uvS=planes[1].getRowStride(),uvP=planes[1].getPixelStride();
        yB.get(yuvYBuf,0,Math.min(yuvYBuf.length,yB.remaining()));
        uB.get(yuvUBuf,0,Math.min(yuvUBuf.length,uB.remaining()));
        vB.get(yuvVBuf,0,Math.min(yuvVBuf.length,vB.remaining()));
        for(int row=0;row<h;row++){int uvR=row>>1,uvBase=uvR*uvS,yBase=row*yS,outBase=row*w;
            for(int col=0;col<w;col++){int Y=yuvYBuf[yBase+col]&0xFF,uvIdx=uvBase+(col>>1)*uvP,U=yuvUBuf[uvIdx]&0xFF,V=yuvVBuf[uvIdx]&0xFF;
                int r=Y+LUT_RV[V],g=Y-LUT_GU[U]-LUT_GV[V],b=Y+LUT_BU[U];
                r=r<0?0:(r>255?255:r);g=g<0?0:(g>255?255:g);b=b<0?0:(b>255?255:b);
                yuvArgbBuf[outBase+col]=0xFF000000|(r<<16)|(g<<8)|b;}}
        return Bitmap.createBitmap(yuvArgbBuf,w,h,Bitmap.Config.ARGB_8888);
    }

    private void startForegroundService(){
        if(foregroundStarted||serviceDestroyed)return;
        try{
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O){
                NotificationChannel ch=new NotificationChannel(CHANNEL_ID,"GestureKey Camera",NotificationManager.IMPORTANCE_LOW);
                NotificationManager nm=getSystemService(NotificationManager.class);
                if(nm!=null)nm.createNotificationChannel(ch);}
            Notification n=new Notification.Builder(this,CHANNEL_ID)
                    .setContentTitle("GestureKey ativo").setContentText("Camera pronta")
                    .setSmallIcon(android.R.drawable.ic_menu_camera).build();
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q)
                startForeground(NOTIF_ID,n,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            else startForeground(NOTIF_ID,n);
            foregroundStarted=true;
        }catch(Exception e){Log.e(TAG,"startForeground falhou: "+e.getMessage());}
    }

    private void stopForegroundService(){if(!foregroundStarted)return;stopForeground(true);foregroundStarted=false;}

    private void applyWindowSize(){
        if(getWindow()!=null&&getWindow().getWindow()!=null)
            getWindow().getWindow().setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT,dpToPx(KEYBOARD_HEIGHT_DP));
    }

    private void ensureLifecycleResumed(){
        if(serviceDestroyed)return;
        Lifecycle.State s=lifecycleRegistry.getCurrentState();
        // DESTROYED não pode avançar — só acontece se chamado após onDestroy(), que já seta
        // serviceDestroyed=true, então esse caso nunca deveria chegar aqui. Guard defensivo.
        if(s==Lifecycle.State.DESTROYED)return;
        if(s==Lifecycle.State.INITIALIZED||s==Lifecycle.State.CREATED)lifecycleRegistry.setCurrentState(Lifecycle.State.STARTED);
        if(lifecycleRegistry.getCurrentState()==Lifecycle.State.STARTED)lifecycleRegistry.setCurrentState(Lifecycle.State.RESUMED);
    }

    @SuppressLint("MissingPermission")
    private void triggerHaptic() {
        if (!GestureKeySettings.isHapticEnabled(this)) return;
        if (vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(35,
                        VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(35);
            }
        } catch (Exception ignored) {}
    }

    private void triggerFlash(){
        cancelFlash(); if(flashOverlay==null||serviceDestroyed)return;
        triggerHaptic();
        flashOverlay.setBackgroundColor(0x55FFFFFF);
        runnableFlash=()->{if(!serviceDestroyed&&flashOverlay!=null)flashOverlay.setBackgroundColor(Color.TRANSPARENT);};
        handlerMain.postDelayed(runnableFlash,FLASH_DURATION_MS);
    }
    private void cancelFlash(){if(runnableFlash!=null){handlerMain.removeCallbacks(runnableFlash);runnableFlash=null;}}
    private void updateGestureText(String t){if(tvGesture!=null&&!serviceDestroyed)tvGesture.setText(t);}
    private void updateStatusText(String t){if(tvStatus!=null&&!serviceDestroyed)handlerMain.post(()->{ if(!serviceDestroyed&&tvStatus!=null)tvStatus.setText(t);});}

    private void updateLayerIndicator(GestureBinding.Layer l){
        if(tvShift==null||serviceDestroyed)return;

        int textColor, overlayColor;
        String label;
        switch(l){
            case SHIFT: label="⇧ Shift"; textColor=GkUI.C_LAYER_SHIFT; overlayColor=GkUI.C_LAYER_OVL_SHIFT; break;
            case CAPS:  label="⇪ CAPS";  textColor=GkUI.C_LAYER_CAPS;  overlayColor=GkUI.C_LAYER_OVL_CAPS;  break;
            case NUM:   label="123";      textColor=GkUI.C_LAYER_NUM;   overlayColor=GkUI.C_LAYER_OVL_NUM;   break;
            case SYM:   label="!@#";      textColor=GkUI.C_LAYER_SYM;   overlayColor=GkUI.C_LAYER_OVL_SYM;   break;
            default:    label="";         textColor=GkUI.C_LAYER_SHIFT;  overlayColor=0;                       break;
        }
        tvShift.setText(label);
        tvShift.setTextColor(textColor);

        if(statusBarOuter!=null){
            statusBarOuter.setBackgroundColor(overlayColor == 0 ? GkUI.C_KB_BG
                    : blendColors(GkUI.C_KB_BG, overlayColor));
        }
    }

    private static int blendColors(int base, int overlay) {
        float a = (overlay >>> 24) / 255f;
        int r = (int)(((base >> 16) & 0xFF) * (1-a) + ((overlay >> 16) & 0xFF) * a);
        int g = (int)(((base >>  8) & 0xFF) * (1-a) + ((overlay >>  8) & 0xFF) * a);
        int b = (int)((base & 0xFF) * (1-a) + (overlay & 0xFF) * a);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void updateDwellBar(float progress){
        if(dwellBarFill==null||serviceDestroyed)return;

        if(runnableDwellBar!=null){dwellBarFill.removeCallbacks(runnableDwellBar);}
        runnableDwellBar=()->{
            runnableDwellBar=null;
            if(serviceDestroyed)return;
            android.view.ViewGroup parent=(android.view.ViewGroup)dwellBarFill.getParent();
            if(parent==null)return;
            int totalW=parent.getWidth(); if(totalW==0)return;
            int fillW; int color;
            if(progress<=0f){fillW=0;color=0xFF00E676;}
            else if(progress<0){fillW=(int)(totalW*Math.abs(progress));color=0xFFFF4B6E;}
            else if(progress<1f){
                fillW=(int)(totalW*progress);
                int r=(int)(0xFF*(1f-progress)),g=(int)(0xD7*(1f-progress)+0xE6*progress),b=(int)(0x40*(1f-progress)+0x76*progress);
                color=0xFF000000|(r<<16)|(g<<8)|b;}
            else{fillW=totalW;color=0xFF00E676;}
            android.view.ViewGroup.LayoutParams lp=dwellBarFill.getLayoutParams();
            lp.width=fillW; dwellBarFill.setLayoutParams(lp); dwellBarFill.setBackgroundColor(color);
        };
        dwellBarFill.post(runnableDwellBar);
    }

    private int dpToPx(int dp){DisplayMetrics dm=getResources().getDisplayMetrics();return Math.round(dp*dm.density);}
}
