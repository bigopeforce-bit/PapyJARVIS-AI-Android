package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class LocalWakeEngine {
    private static final String TAG = "PapyWake";
    private static final String PREF = "papy_wake_model";
    private static final String KEY_LABEL = "label";
    private static final String KEY_DATA = "data"; // "featDim|frameCount|v0,v1,..."
    private static final String KEY_THRESH = "threshold";
    private static final int SR = 16000;
    private static final int FRAME = 512; // 32ms
    private static final int HOP = 256;   // 16ms
    private static final int BANDS = 16;
    private static final int FEAT_DIM = BANDS + 1; // band log-energies + total log-energy
    private static final double DEFAULT_THRESH = 0.38;
    private static final double ENERGY_GATE = 1e-4; // min avg frame energy to consider
    private static final int MAX_TEMPLATE_FRAMES = 250; // ~4s

    private static final Object LOCK = new Object();

    // Live training feedback support
    private static volatile Runnable trainingListener = null;
    private static volatile double lastTrainingAmplitude = 0.0;

    /** Set a listener invoked on each audio read during train() so UIs can show live feedback. */
    public static void setTrainingListener(Runnable r) { trainingListener = r; }

    /** Current RMS amplitude estimate (0..1) from the most recent audio read during training. */
    public static double getLastTrainingAmplitude() { return lastTrainingAmplitude; }
    private static Thread sThread;
    private static volatile boolean sRunning = false;
    private static AudioRecord sRecord;

    private LocalWakeEngine() {}

    public static boolean isAvailable() {
        AudioRecord ar = null;
        try {
            int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) return false;
            ar = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, FRAME * 4));
            return ar.getState() == AudioRecord.STATE_INITIALIZED;
        } catch (Throwable t) {
            Log.w(TAG, "isAvailable: " + t);
            return false;
        } finally {
            if (ar != null) {
                try { ar.release(); } catch (Throwable ignored) {}
            }
        }
    }

    public static boolean train(Context ctx, String label, long captureMs) throws Exception {
        if (ctx == null) throw new IllegalArgumentException("ctx");
        if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("RECORD_AUDIO not granted");
        }
        if (captureMs < 400) captureMs = 400;
        if (captureMs > 8000) captureMs = 8000;
        AudioRecord ar = makeRecord();
        if (ar == null) throw new IllegalStateException("AudioRecord unavailable");
        List<double[]> frames = new ArrayList<double[]>();
        short[] buf = new short[HOP];
        double[] carry = new double[FRAME];
        int carryLen = 0;
        long end = System.currentTimeMillis() + captureMs;
        try {
            ar.startRecording();
            while (System.currentTimeMillis() < end) {
                int n = ar.read(buf, 0, buf.length);
                if (n <= 0) continue;
                for (int i = 0; i < n; i++) {
                    carry[carryLen++] = buf[i] / 32768.0;
                    if (carryLen == FRAME) {
                        frames.add(features(carry, FRAME));
                        int keep = FRAME - HOP;
                        System.arraycopy(carry, HOP, carry, 0, keep);
                        carryLen = keep;
                    }
                }
                if (n > 0) {
                    double sum = 0.0; int cnt = 0;
                    for (int i = 0; i < n; i++) { double v = Math.abs(buf[i] / 32768.0); sum += v * v; cnt++; }
                    if (cnt > 0) lastTrainingAmplitude = Math.sqrt(sum / cnt);
                    Runnable l = trainingListener;
                    if (l != null) l.run();
                }
            }
        } finally {
            try { ar.stop(); } catch (Throwable ignored) {}
            try { ar.release(); } catch (Throwable ignored) {}
        }
        List<double[]> trimmed = trimSilence(frames);
        if (trimmed.size() < 5) throw new IllegalStateException("too quiet or too short");
        if (trimmed.size() > MAX_TEMPLATE_FRAMES) trimmed = resample(trimmed, MAX_TEMPLATE_FRAMES);
        synchronized (LOCK) {
            SharedPreferences sp = sp(ctx);
            double[] existing = decode(sp.getString(KEY_DATA, null));
            int exFrames = sp.getInt("frames", 0);
            int exDim = sp.getInt("dim", 0);
            double[] newTpl;
            if (existing != null && exFrames > 0 && exDim == FEAT_DIM && label != null && label.equals(sp.getString(KEY_LABEL, null))) {
                newTpl = averageTemplates(existing, exFrames, flatten(trimmed), trimmed.size(), FEAT_DIM);
            } else {
                newTpl = flatten(trimmed);
            }
            SharedPreferences.Editor e = sp.edit();
            e.putString(KEY_LABEL, label == null ? "wake" : label);
            e.putString(KEY_DATA, encode(newTpl));
            e.putInt("frames", newTpl.length / FEAT_DIM);
            e.putInt("dim", FEAT_DIM);
            if (!sp.contains(KEY_THRESH)) e.putFloat(KEY_THRESH, (float) DEFAULT_THRESH);
            e.commit();
        }
        Log.i(TAG, "trained label=" + label + " frames=" + trimmed.size());
        return true;
    }

    public static void clear(Context ctx) {
        if (ctx == null) return;
        synchronized (LOCK) {
            sp(ctx).edit().clear().commit();
        }
    }

    public static boolean hasTemplate(Context ctx) {
        if (ctx == null) return false;
        synchronized (LOCK) {
            SharedPreferences sp = sp(ctx);
            return sp.getInt("frames", 0) > 0 && sp.getString(KEY_DATA, null) != null;
        }
    }

    public static String getLabel(Context ctx) {
        if (ctx == null) return null;
        synchronized (LOCK) {
            return sp(ctx).getString(KEY_LABEL, null);
        }
    }

    public static void setThreshold(Context ctx, double threshold) {
        if (ctx == null) return;
        if (threshold < 0.05) threshold = 0.05;
        if (threshold > 2.0) threshold = 2.0;
        synchronized (LOCK) {
            sp(ctx).edit().putFloat(KEY_THRESH, (float) threshold).commit();
        }
    }

    public static double getThreshold(Context ctx) {
        if (ctx == null) return DEFAULT_THRESH;
        synchronized (LOCK) {
            return sp(ctx).getFloat(KEY_THRESH, (float) DEFAULT_THRESH);
        }
    }

    public static void start(Context ctx, Runnable onWake) {
        if (ctx == null || onWake == null) return;
        synchronized (LOCK) {
            if (sRunning) return;
            final Context app = ctx.getApplicationContext();
            sRunning = true;
            sThread = new Thread(new Runnable() {
                @Override public void run() { loop(app, onWake); }
            }, "PapyWake");
            sThread.setDaemon(true);
            sThread.start();
        }
        Log.i(TAG, "start");
    }

    public static void stop() {
        Thread t;
        AudioRecord ar;
        synchronized (LOCK) {
            sRunning = false;
            t = sThread;
            sThread = null;
            ar = sRecord;
            sRecord = null;
        }
        if (ar != null) {
            try { ar.stop(); } catch (Throwable ignored) {}
            try { ar.release(); } catch (Throwable ignored) {}
        }
        if (t != null) {
            t.interrupt();
            try { t.join(500); } catch (Throwable ignored) {}
        }
        Log.i(TAG, "stop");
    }

    public static boolean isRunning() {
        return sRunning;
    }

    private static void loop(Context ctx, Runnable onWake) {
        AudioRecord ar = null;
        try {
            if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "no RECORD_AUDIO");
                return;
            }
            ar = makeRecord();
            if (ar == null) { Log.w(TAG, "AudioRecord unavailable"); return; }
            synchronized (LOCK) { if (sRunning) sRecord = ar; }
            ar.startRecording();
            double[] tmpl;
            int tmplFrames;
            double thresh;
            synchronized (LOCK) {
                SharedPreferences sp = sp(ctx);
                tmpl = decode(sp.getString(KEY_DATA, null));
                tmplFrames = sp.getInt("frames", 0);
                thresh = sp.getFloat(KEY_THRESH, (float) DEFAULT_THRESH);
            }
            if (tmpl == null || tmplFrames < 5) { Log.w(TAG, "no template"); return; }
            final int winFrames = tmplFrames;
            double[][] window = new double[winFrames][];
            int wCount = 0;
            int wIdx = 0;
            double[] frameBuf = new double[FRAME];
            int frameFill = 0;
            short[] readBuf = new short[HOP];
            long lastFire = 0;
            while (sRunning) {
                int n = ar.read(readBuf, 0, readBuf.length);
                if (n <= 0) {
                    try { Thread.sleep(10); } catch (InterruptedException ie) { break; }
                    continue;
                }
                for (int i = 0; i < n; i++) {
                    frameBuf[frameFill++] = readBuf[i] / 32768.0;
                    if (frameFill == FRAME) {
                        double[] feat = features(frameBuf, FRAME);
                        window[wIdx] = feat;
                        wIdx = (wIdx + 1) % winFrames;
                        if (wCount < winFrames) wCount++;
                        int keep = FRAME - HOP;
                        System.arraycopy(frameBuf, HOP, frameBuf, 0, keep);
                        frameFill = keep;

                        if (wCount == winFrames) {
                            double[] seq = flattenWindow(window, wIdx, winFrames); // FEAT_DIM+1 per frame
                            double energy = avgEnergy(seq, winFrames);
                            if (energy >= ENERGY_GATE) {
                                double dist = dtwDistance(seq, tmpl, winFrames, FEAT_DIM);
                                double norm = dist / (winFrames * FEAT_DIM);
                                double limit = Math.max(0.05, 1.5 - thresh); // higher threshold => larger limit
                                if (norm <= limit) {
                                    long now = System.currentTimeMillis();
                                    if (now - lastFire > 2000) {
                                        lastFire = now;
                                        Log.i(TAG, "WAKE norm=" + norm + " limit=" + limit + " energy=" + energy);
                                        try { onWake.run(); } catch (Throwable t) { Log.w(TAG, "callback", t); }
                                        wCount = 0; wIdx = 0; Arrays.fill(window, null);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            if (sRunning) Log.w(TAG, "loop error", t);
        } finally {
            AudioRecord ar2 = ar;
            synchronized (LOCK) {
                if (sRecord == ar2) sRecord = null;
                sRunning = false;
                sThread = null;
            }
            if (ar2 != null) {
                try { ar2.stop(); } catch (Throwable ignored) {}
                try { ar2.release(); } catch (Throwable ignored) {}
            }
            Log.i(TAG, "loop exit");
        }
    }

    private static AudioRecord makeRecord() {
        try {
            int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) min = FRAME * 4;
            int bufSize = Math.max(min, FRAME * 8);
            AudioRecord ar = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize);
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
                ar.release();
                ar = new AudioRecord(MediaRecorder.AudioSource.MIC, SR,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize);
                if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
                    ar.release();
                    return null;
                }
            }
            return ar;
        } catch (Throwable t) {
            Log.w(TAG, "makeRecord", t);
            return null;
        }
    }

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // --- Feature extraction: Hann window + FFT -> log band energies + log total energy ---
    // returns [FEAT_DIM + 1] where last element is raw RMS energy (not normalized)
    private static double[] features(double[] frame, int n) {
        double[] re = new double[n];
        double[] im = new double[n];
        double rms = 0;
        for (int i = 0; i < n; i++) {
            double w = 0.5 * (1.0 - Math.cos(2.0 * Math.PI * i / (n - 1)));
            re[i] = frame[i] * w;
            im[i] = 0.0;
            rms += frame[i] * frame[i];
        }
        rms = Math.sqrt(rms / n);
        fft(re, im);
        int bins = n / 2;
        double[] feat = new double[FEAT_DIM + 1];
        double total = 1e-9;
        for (int b = 0; b < bins; b++) {
            double mag = re[b] * re[b] + im[b] * im[b];
            total += mag;
            int band = b * BANDS / bins;
            if (band >= BANDS) band = BANDS - 1;
            feat[band] += mag;
        }
        for (int i = 0; i < BANDS; i++) {
            feat[i] = Math.log10(feat[i] + 1e-9);
        }
        feat[BANDS] = Math.log10(total);
        double norm = 0;
        for (int i = 0; i < FEAT_DIM; i++) norm += feat[i] * feat[i];
        norm = Math.sqrt(norm) + 1e-9;
        for (int i = 0; i < FEAT_DIM; i++) feat[i] /= norm;
        feat[FEAT_DIM] = rms; // raw energy, index FEAT_DIM
        return feat;
    }

    // In-place radix-2 Cooley-Tukey FFT
    private static void fft(double[] re, double[] im) {
        int n = re.length;
        int j = 0;
        for (int i = 1; i < n; i++) {
            int bit = n >> 1;
            for (; j >= bit; bit >>= 1) j -= bit;
            j += bit;
            if (i < j) {
                double tr = re[i]; re[i] = re[j]; re[j] = tr;
                double ti = im[i]; im[i] = im[j]; im[j] = ti;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2.0 * Math.PI / len;
            double wlenRe = Math.cos(ang);
            double wlenIm = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double wRe = 1.0;
                double wIm = 0.0;
                int half = len >> 1;
                for (int k = 0; k < half; k++) {
                    int u = i + k;
                    int v = u + half;
                    double xRe = re[v] * wRe - im[v] * wIm;
                    double xIm = re[v] * wIm + im[v] * wRe;
                    re[v] = re[u] - xRe;
                    im[v] = im[u] - xIm;
                    re[u] += xRe;
                    im[u] += xIm;
                    double nextWRe = wRe * wlenRe - wIm * wlenIm;
                    double nextWIm = wRe * wlenIm + wIm * wlenRe;
                    wRe = nextWRe;
                    wIm = nextWIm;
                }
            }
        }
    }

    // --- DTW on feature sequences. a has stride aStride, b has stride bStride; compares first dim elements ---
    private static double dtwDistance(double[] a, double[] b, int frames, int dim) {
        return dtwDistance(a, FEAT_DIM + 1, b, FEAT_DIM, frames, dim);
    }

    private static double dtwDistance(double[] a, int aStride, double[] b, int bStride, int frames, int dim) {
        int n = frames;
        int m = frames;
        int band = Math.max(3, n / 5);
        double[] prev = new double[m + 1];
        double[] curr = new double[m + 1];
        Arrays.fill(prev, Double.POSITIVE_INFINITY);
        Arrays.fill(curr, Double.POSITIVE_INFINITY);
        prev[0] = 0.0;
        for (int i = 1; i <= n; i++) {
            Arrays.fill(curr, Double.POSITIVE_INFINITY);
            int jStart = Math.max(1, i - band);
            int jEnd = Math.min(m, i + band);
            for (int j = jStart; j <= jEnd; j++) {
                double cost = frameDist(a, (i - 1) * aStride, b, (j - 1) * bStride, dim);
                double best = prev[j - 1];
                if (prev[j] < best) best = prev[j];
                if (curr[j - 1] < best) best = curr[j - 1];
                curr[j] = cost + best;
            }
            double[] tmp = prev; prev = curr; curr = tmp;
        }
        double d = prev[m];
        if (Double.isInfinite(d) || Double.isNaN(d)) return 1e9;
        return d;
    }

    private static double frameDist(double[] a, int ao, double[] b, int bo, int dim) {
        double s = 0;
        for (int i = 0; i < dim; i++) {
            double d = a[ao + i] - b[bo + i];
            s += d * d;
        }
        return Math.sqrt(s);
    }

    private static double avgEnergy(double[] seq, int frames) {
        // seq layout: frames * (FEAT_DIM+1), raw RMS stored at offset FEAT_DIM
        double s = 0;
        int stride = FEAT_DIM + 1;
        for (int i = 0; i < frames; i++) {
            s += seq[i * stride + FEAT_DIM];
        }
        return s / Math.max(1, frames);
    }

    // --- Helpers: trimming, resampling, flattening, template averaging, encoding ---

    private static List<double[]> trimSilence(List<double[]> frames) {
        if (frames.isEmpty()) return frames;
        // compute raw energy stats
        double maxE = 0;
        for (double[] f : frames) {
            double e = f[FEAT_DIM];
            if (e > maxE) maxE = e;
        }
        double cut = Math.max(0.003, maxE * 0.15);
        int start = 0;
        int end = frames.size() - 1;
        while (start < frames.size() && frames.get(start)[FEAT_DIM] < cut) start++;
        while (end > start && frames.get(end)[FEAT_DIM] < cut) end--;
        List<double[]> out = new ArrayList<double[]>();
        // small padding
        int s = Math.max(0, start - 2);
        int e = Math.min(frames.size() - 1, end + 2);
        for (int i = s; i <= e; i++) out.add(frames.get(i));
        return out;
    }

    private static List<double[]> resample(List<double[]> frames, int target) {
        List<double[]> out = new ArrayList<double[]>(target);
        for (int i = 0; i < target; i++) {
            double src = (double) i * (frames.size() - 1) / Math.max(1, target - 1);
            int idx = (int) Math.round(src);
            if (idx < 0) idx = 0;
            if (idx >= frames.size()) idx = frames.size() - 1;
            out.add(frames.get(idx));
        }
        return out;
    }

    private static double[] flatten(List<double[]> frames) {
        double[] out = new double[frames.size() * FEAT_DIM];
        for (int i = 0; i < frames.size(); i++) {
            double[] f = frames.get(i);
            System.arraycopy(f, 0, out, i * FEAT_DIM, FEAT_DIM);
        }
        return out;
    }

    // window is circular buffer of frames (length FEAT_DIM+1 each), start at wIdx (oldest)
    private static double[] flattenWindow(double[][] window, int wIdx, int count) {
        double[] out = new double[count * (FEAT_DIM + 1)];
        for (int i = 0; i < count; i++) {
            double[] f = window[(wIdx + i) % count];
            if (f == null) f = new double[FEAT_DIM + 1];
            System.arraycopy(f, 0, out, i * (FEAT_DIM + 1), FEAT_DIM + 1);
        }
        return out;
    }

    private static double[] averageTemplates(double[] a, int aFrames, double[] b, int bFrames, int dim) {
        // resample b to aFrames if needed, then average
        double[] bb = b;
        int bf = bFrames;
        if (bFrames != aFrames) {
            bb = resampleFlat(b, bFrames, aFrames, dim);
            bf = aFrames;
        }
        double[] out = new double[aFrames * dim];
        for (int i = 0; i < out.length; i++) {
            out[i] = (a[i] + bb[i]) * 0.5;
        }
        // re-normalize per frame
        for (int f = 0; f < aFrames; f++) {
            double norm = 0;
            int off = f * dim;
            for (int i = 0; i < dim; i++) norm += out[off + i] * out[off + i];
            norm = Math.sqrt(norm) + 1e-9;
            for (int i = 0; i < dim; i++) out[off + i] /= norm;
        }
        return out;
    }

    private static double[] resampleFlat(double[] src, int srcFrames, int targetFrames, int dim) {
        double[] out = new double[targetFrames * dim];
        for (int i = 0; i < targetFrames; i++) {
            double sp = (double) i * (srcFrames - 1) / Math.max(1, targetFrames - 1);
            int idx = (int) Math.round(sp);
            if (idx < 0) idx = 0;
            if (idx >= srcFrames) idx = srcFrames - 1;
            System.arraycopy(src, idx * dim, out, i * dim, dim);
        }
        return out;
    }

    private static String encode(double[] data) {
        if (data == null) return null;
        StringBuilder sb = new StringBuilder(data.length * 8);
        for (int i = 0; i < data.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(Double.toString(data[i]));
        }
        return sb.toString();
    }

    private static double[] decode(String s) {
        if (s == null || s.length() == 0) return null;
        try {
            String[] parts = s.split(",");
            double[] out = new double[parts.length];
            for (int i = 0; i < parts.length; i++) out[i] = Double.parseDouble(parts[i].trim());
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "decode failed", t);
            return null;
        }
    }
}
