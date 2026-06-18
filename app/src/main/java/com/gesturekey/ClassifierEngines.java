package com.gesturekey;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.util.Log;

import org.tensorflow.lite.Interpreter;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;

class KeypointClassifierEngine {
    private static final String TAG               = "KeypointClassifier";
    private static final String MODEL_ASSET       = "keypoint_classifier.tflite";
    private static final String MODEL_RICH_ASSET  = "keypoint_classifier_rich.tflite";

    private static final int INPUT_LEGACY  = 42;

    private static final int INPUT_RICH    = 78;

    public  static final int N_CLASSES     = 35;

    private static final float FACING_HIGH           = 0.65f, FACING_LOW = 0.35f;
    public  static final float FUSION_THRESHOLD_HIGH = 0.88f;
    private static final float FUSION_THRESHOLD_SIDE = 0.82f;
    public  static final float FUSION_THRESHOLD      = FUSION_THRESHOLD_HIGH;
    private static final float Z_CONFIDENCE_GATE     = 0.72f;

    private static final float FUSION_THRESHOLD_SMOOTH = 0.48f;

    private static final float SOFTMAX_TEMPERATURE = 1.5f;

    private static final int HOOK_INDEX=25, POINT_INDEX=4, BUNNY=26, PEACE_V=5;

    private static final int     TEMPORAL_WINDOW  = 8;
    private static final float[] TEMPORAL_WEIGHTS = {0.30f,0.20f,0.15f,0.12f,0.10f,0.07f,0.04f,0.02f};

    private float[][] inputBuffer   = new float[1][INPUT_LEGACY];
    private final float[][] outputBuffer = new float[1][N_CLASSES];
    private final float[] rawProbBuffer  = new float[N_CLASSES];
    private final float[][] probHistory  = new float[TEMPORAL_WINDOW][N_CLASSES];
    private int histHead = 0, histCount = 0;
    private final float[] smoothedProbs  = new float[N_CLASSES];

    private float[] attentionWeights;
    private int inputSize = INPUT_LEGACY;
    private float[][] featureSum, featureSum2;
    private int[] classCount;
    private int totalObsForAttn = 0;
    private static final int ATTN_UPDATE_INTERVAL = 50;

    private Interpreter interpreter;
    private boolean available = false, richModel = false;

    public static class ClassifierResult {
        public final int     gestureId;
        public final float   confidence;
        public final boolean valid;
        public final Source  source;

        public enum Source { NEURAL, NEURAL_TEMPORAL, GEOMETRIC_Z, GEOMETRIC_XY, FALLBACK }

        ClassifierResult(int id, float conf, boolean valid, Source src) {
            this.gestureId=id; this.confidence=conf; this.valid=valid; this.source=src;
        }
        ClassifierResult(int id, float conf, boolean valid) { this(id, conf, valid, Source.NEURAL); }

        public static ClassifierResult invalid() {
            return new ClassifierResult(-1, 0f, false, Source.FALLBACK);
        }
    }

    public boolean initialize(Context context) {
        if (tryLoad(context, MODEL_RICH_ASSET, INPUT_RICH)) {
            richModel = true; inputSize = INPUT_RICH;
            Log.i(TAG, "Modelo RICO carregado (" + INPUT_RICH + " features).");
        } else if (tryLoad(context, MODEL_ASSET, INPUT_LEGACY)) {
            richModel = false; inputSize = INPUT_LEGACY;
            Log.i(TAG, "Modelo LEGADO carregado (" + INPUT_LEGACY + " features).");
        } else {
            Log.d(TAG, "Nenhum modelo TFLite — modo geométrico ativo.");
            available = false; return false;
        }
        inputBuffer      = new float[1][inputSize];
        attentionWeights = initAttentionPriors(inputSize);
        featureSum       = new float[N_CLASSES][inputSize];
        featureSum2      = new float[N_CLASSES][inputSize];
        classCount       = new int[N_CLASSES];
        available        = true;
        return true;
    }

    private boolean tryLoad(Context context, String asset, int expectedInput) {
        try {
            AssetFileDescriptor fd = context.getAssets().openFd(asset);
            MappedByteBuffer buf = new FileInputStream(fd.getFileDescriptor()).getChannel()
                .map(FileChannel.MapMode.READ_ONLY, fd.getStartOffset(), fd.getDeclaredLength());
            Interpreter interp = new Interpreter(buf, new Interpreter.Options().setNumThreads(2));
            if (interp.getInputTensor(0).shape()[1] != expectedInput) { interp.close(); return false; }
            if (interpreter != null) interpreter.close();
            interpreter = interp; return true;
        } catch (Exception e) { return false; }
    }

    private static float[] initAttentionPriors(int size) {
        float[] w = new float[size]; java.util.Arrays.fill(w, 1.0f);
        for (int i=4;  i<Math.min(22,  size); i++) w[i] = 1.5f;
        for (int i=42; i<Math.min(63,  size); i++) w[i] = 1.2f;
        for (int i=63; i<Math.min(100, size); i++) w[i] = 1.4f;
        return w;
    }

    public ClassifierResult classifyWithContext(float[][] lm, float palmFacing) {
        if (lm == null || lm.length < 21) return ClassifierResult.invalid();
        extractFeatures(lm, inputBuffer[0]);
        applyAttention(inputBuffer[0]);
        NeuralOutput neural = runNeural();
        System.arraycopy(outputBuffer[0], 0, probHistory[histHead % TEMPORAL_WINDOW], 0, N_CLASSES);
        histHead++; if (histCount < TEMPORAL_WINDOW) histCount++;
        computeSmoothedProbs();
        NeuralOutput neuralSmooth = bestFromProbs(smoothedProbs);
        updateAttentionStats(inputBuffer[0], neuralSmooth.gestureId);
        float threshold = adaptiveThreshold(palmFacing);

        if (palmFacing > FACING_HIGH) {
            if (neuralSmooth.valid)
                return new ClassifierResult(neuralSmooth.gestureId, neuralSmooth.confidence, true, ClassifierResult.Source.NEURAL_TEMPORAL);
            if (neural.valid)
                return new ClassifierResult(neural.gestureId, neural.confidence, true, ClassifierResult.Source.NEURAL);
            return ClassifierResult.invalid();
        }
        if (palmFacing <= FACING_LOW) return resolveFromZ(lm, neuralSmooth);
        return resolveMixed(lm, neuralSmooth, palmFacing, threshold);
    }

    public ClassifierResult classify(float[][] landmarks) {
        if (!available || interpreter == null || landmarks == null || landmarks.length < 21)
            return ClassifierResult.invalid();
        return classifyWithContext(landmarks, 1.0f);
    }

    private void extractFeatures(float[][] lm, float[] out) {
        if (richModel) extractRich(lm, out); else palmFrameNormalize(lm, out);
    }

    private static void extractRich(float[][] lm, float[] out) {
        palmFrameNormalize(lm, out);

        float[] rich = GestureDataCollector.extractRichFeatures(lm);
        System.arraycopy(rich, 0, out, GestureDataCollector.FEATURES_PALM_FRAME,
                         GestureDataCollector.FEATURES_RICH);
    }

    static void palmFrameNormalize(float[][] lm, float[] out) {
        float ox=lm[0][0], oy=lm[0][1], dx=lm[9][0]-ox, dy=lm[9][1]-oy;
        float scale = (float)Math.sqrt(dx*dx+dy*dy); if (scale<1e-6f) scale=1e-6f;
        float axX=dx/scale, axY=dy/scale, ayX=-axY, ayY=axX;
        for (int i=0;i<21;i++) {
            float ex=lm[i][0]-ox, ey=lm[i][1]-oy;
            out[i*2]   = (ex*axX+ey*axY)/scale;
            out[i*2+1] = (ex*ayX+ey*ayY)/scale;
        }
    }

    public static void palmFrameNormalizeExtended(float[][] lm, float[] out) {
        extractRich(lm, out);
    }

    private void applyAttention(float[] features) {
        for (int i=0;i<Math.min(features.length, attentionWeights.length);i++) features[i]*=attentionWeights[i];
    }

    private void updateAttentionStats(float[] features, int classId) {
        if (classId<0||classId>=N_CLASSES) return;
        for (int f=0;f<Math.min(features.length,inputSize);f++) {
            featureSum[classId][f]+=features[f]; featureSum2[classId][f]+=features[f]*features[f];
        }
        classCount[classId]++; totalObsForAttn++;
        if (totalObsForAttn%ATTN_UPDATE_INTERVAL==0) recomputeAttentionWeights();
    }

    private void recomputeAttentionWeights() {
        float[] globalMean=new float[inputSize], interVar=new float[inputSize], intraVar=new float[inputSize];
        int validClasses=0;
        for (int c=0;c<N_CLASSES;c++) {
            if (classCount[c]<5) continue; validClasses++;
            float n=classCount[c];
            for (int f=0;f<inputSize;f++) {
                float mean=featureSum[c][f]/n; globalMean[f]+=mean;
                intraVar[f]+=Math.max(0f, featureSum2[c][f]/n-mean*mean);
            }
        }
        if (validClasses<2) return;
        for (int f=0;f<inputSize;f++) globalMean[f]/=validClasses;
        for (int c=0;c<N_CLASSES;c++) {
            if (classCount[c]<5) continue; float n=classCount[c];
            for (int f=0;f<inputSize;f++) { float d=featureSum[c][f]/n-globalMean[f]; interVar[f]+=d*d; }
        }
        for (int f=0;f<inputSize;f++) {
            float nw = Math.max(0.1f, Math.min(3.0f,
                (interVar[f]/validClasses)/(intraVar[f]/validClasses+1e-8f)/0.5f));
            attentionWeights[f] = 0.85f*attentionWeights[f]+0.15f*nw;
        }
    }

    private void computeSmoothedProbs() {
        java.util.Arrays.fill(smoothedProbs, 0f);
        for (int t=0;t<histCount;t++) {
            int ri = (histHead-1-t+TEMPORAL_WINDOW*100)%TEMPORAL_WINDOW;
            float w = t<TEMPORAL_WEIGHTS.length ? TEMPORAL_WEIGHTS[t] : 0.01f;
            for (int c=0;c<N_CLASSES;c++) smoothedProbs[c]+=w*probHistory[ri][c];
        }
        float sum=0f; for (float p:smoothedProbs) sum+=p;
        if (sum>1e-9f) for (int c=0;c<N_CLASSES;c++) smoothedProbs[c]/=sum;
    }

    private NeuralOutput bestFromProbs(float[] probs) {
        int best=0; float bestP=probs[0];
        for (int i=1;i<N_CLASSES;i++) if(probs[i]>bestP){bestP=probs[i];best=i;}

        return new NeuralOutput(best, bestP, bestP >= FUSION_THRESHOLD_SMOOTH);
    }

    private static final class NeuralOutput {
        final int gestureId; final float confidence; final boolean valid;
        NeuralOutput(int id, float c, boolean v){gestureId=id;confidence=c;valid=v;}
        static final NeuralOutput NONE = new NeuralOutput(-1,0f,false);
    }

    private NeuralOutput runNeural() {
        if (!available||interpreter==null) return NeuralOutput.NONE;
        try { interpreter.run(inputBuffer, outputBuffer); }
        catch (Exception e) { Log.w(TAG,"Inferência: "+e.getMessage()); return NeuralOutput.NONE; }
        float[] p = outputBuffer[0];

        int rawBest = 0; float rawBestP = p[0];
        for (int i = 1; i < N_CLASSES; i++) if (p[i] > rawBestP) { rawBestP = p[i]; rawBest = i; }
        System.arraycopy(p, 0, rawProbBuffer, 0, N_CLASSES);

        if (SOFTMAX_TEMPERATURE > 1.001f) {
            float invT = 1f / SOFTMAX_TEMPERATURE;
            float sum  = 0f;
            for (int i = 0; i < N_CLASSES; i++) {
                p[i] = (float) Math.pow(Math.max(p[i], 1e-10f), invT);
                sum += p[i];
            }
            if (sum > 1e-9f) for (int i = 0; i < N_CLASSES; i++) p[i] /= sum;
        }

        return new NeuralOutput(rawBest, rawBestP, rawBestP >= FUSION_THRESHOLD_HIGH);
    }

    public float[] getLastSmoothedProbs() {
        return smoothedProbs.clone();
    }

    private ClassifierResult resolveMixed(float[][] lm, NeuralOutput n, float facing, float thresh) {
        ZResult zr = computeZConfidence(lm, n.gestureId);
        if (zr.confidence>=Z_CONFIDENCE_GATE) {
            float bl = zr.confidence;
            if (n.valid&&n.gestureId==zr.gestureId) bl=Math.min(1f,zr.confidence*0.7f+n.confidence*0.3f);
            return new ClassifierResult(zr.gestureId,bl,true,ClassifierResult.Source.GEOMETRIC_Z);
        }

        if (n.valid)
            return new ClassifierResult(n.gestureId,n.confidence,true,ClassifierResult.Source.NEURAL_TEMPORAL);
        return ClassifierResult.invalid();
    }

    private ClassifierResult resolveFromZ(float[][] lm, NeuralOutput n) {
        ZResult zr = computeZConfidence(lm, n.gestureId);
        if (zr.confidence>=Z_CONFIDENCE_GATE)
            return new ClassifierResult(zr.gestureId,zr.confidence,true,ClassifierResult.Source.GEOMETRIC_Z);
        if (n.valid&&n.confidence>=FUSION_THRESHOLD_SIDE)
            return new ClassifierResult(n.gestureId,n.confidence,true,ClassifierResult.Source.NEURAL);
        return ClassifierResult.invalid();
    }

    private static float adaptiveThreshold(float pf) {
        if (pf>=FACING_HIGH) return FUSION_THRESHOLD_HIGH;
        if (pf<=FACING_LOW)  return FUSION_THRESHOLD_SIDE;
        float t=(pf-FACING_LOW)/(FACING_HIGH-FACING_LOW);
        return FUSION_THRESHOLD_SIDE+t*(FUSION_THRESHOLD_HIGH-FUSION_THRESHOLD_SIDE);
    }

    private static final class ZResult { final int gestureId; final float confidence;
        ZResult(int id,float c){gestureId=id;confidence=c;}}

    private ZResult computeZConfidence(float[][] lm, int hint) {
        if (hint==POINT_INDEX||hint==HOOK_INDEX) return computePointVsHook(lm);
        if (hint==PEACE_V||hint==BUNNY)          return computePeaceVsBunnyZ(lm);
        return new ZResult(hint>=0?hint:-1, 0f);
    }

    private ZResult computePointVsHook(float[][] lm) {
        float hookScore     = HandFeatureExtractor.indexHookScore(lm);
        float straightScore = HandFeatureExtractor.indexStraightness(lm);

        float confidence;
        int   winner;
        if (hookScore > straightScore) {
            winner     = HOOK_INDEX;
            confidence = Math.min(1f, hookScore + 0.10f * (1f - straightScore));
        } else {
            winner     = POINT_INDEX;
            confidence = Math.min(1f, straightScore + 0.10f * (1f - hookScore));
        }
        return new ZResult(winner, confidence);
    }

    private ZResult computePeaceVsBunnyZ(float[][] lm) {
        float rel=HandFeatureExtractor.thumbZRelativeToIndexMiddle(lm), spr=HandFeatureExtractor.fingerZSpreadNorm(lm);
        float prox=HandFeatureExtractor.thumbTipPalmProximity(lm);
        float zC=Math.min(1f,Math.abs(rel)/0.25f), sp=Math.min(1f,spr/0.25f), pb=Math.max(0f,Math.min(1f,-prox/0.30f));
        return new ZResult(rel>0.08f?BUNNY:PEACE_V, zC*0.60f+sp*0.15f+pb*0.25f);
    }

    public boolean isAvailable() { return available; }
    public boolean isRichModel()  { return richModel; }
    public int     inputSize()    { return inputSize; }

    public void close() { if(interpreter!=null){interpreter.close();interpreter=null;} available=false; }
}

class ThumbClassifierEngine {
    private static final String TAG         = "ThumbClassifier";
    private static final String MODEL_ASSET = "thumb_classifier.tflite";

    public static final int   N_CLASSES     = 5;
    public static final int   INPUT_SIZE    = 8;
    public static final float CONFIDENCE_MIN = 0.80f;

    public static final String[] CLASS_NAMES = {"TUCKED","UP","DOWN","LEFT","RIGHT"};

    private Interpreter interpreter;
    private boolean     available = false;

    private final float[][] inputBuf  = new float[1][INPUT_SIZE];
    private final float[][] outputBuf = new float[1][N_CLASSES];

    public static class ThumbResult {
        public final int   thumbClass;
        public final float confidence;
        public final boolean valid;
        ThumbResult(int cls, float conf) {
            this.thumbClass=cls; this.confidence=conf; this.valid=conf>=CONFIDENCE_MIN;
        }
        public static ThumbResult invalid() { return new ThumbResult(-1, 0f); }
    }

    public boolean initialize(Context context) {
        try {
            AssetFileDescriptor fd = context.getAssets().openFd(MODEL_ASSET);
            MappedByteBuffer buf = new FileInputStream(fd.getFileDescriptor()).getChannel()
                .map(FileChannel.MapMode.READ_ONLY, fd.getStartOffset(), fd.getDeclaredLength());
            interpreter = new Interpreter(buf, new Interpreter.Options().setNumThreads(1));
            int[] inShape=interpreter.getInputTensor(0).shape(), outShape=interpreter.getOutputTensor(0).shape();
            if (inShape[1]!=INPUT_SIZE||outShape[1]!=N_CLASSES) {
                Log.e(TAG,"Shape inesperado"); interpreter.close(); interpreter=null; available=false; return false;
            }
            available = true;
            Log.i(TAG, "ThumbClassifier carregado.");
            return true;
        } catch (IOException e) {
            Log.d(TAG, MODEL_ASSET + " não encontrado — fallback geométrico para polegar");
            available = false; return false;
        } catch (Exception e) {
            Log.e(TAG, "Erro ao carregar: " + e.getMessage()); available=false; return false;
        }
    }

    public ThumbResult classify(float[] features) {
        if (!available||interpreter==null||features==null||features.length<INPUT_SIZE)
            return ThumbResult.invalid();
        System.arraycopy(features, 0, inputBuf[0], 0, INPUT_SIZE);
        try { interpreter.run(inputBuf, outputBuf); }
        catch (Exception e) { Log.w(TAG,"Inferência: "+e.getMessage()); return ThumbResult.invalid(); }
        float[] p=outputBuf[0]; int bc=0; float bp=p[0];
        for (int i=1;i<N_CLASSES;i++) if(p[i]>bp){bp=p[i];bc=i;}
        return new ThumbResult(bc, bp);
    }

    public boolean isAvailable() { return available; }

    public void close() { if(interpreter!=null){interpreter.close();interpreter=null;} available=false; }
}
