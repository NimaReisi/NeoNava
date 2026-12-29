
package com.example.neonava;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

public final class AudioVisualizerManager {

    private static final String TAG = "AudioVisualizerManager";

    private static final int PREFERRED_CAPTURE_SIZE = 1024;
    private static final int MAX_CAPTURE_RATE = 20000;

    public interface OnWaveformListener {
        void onWaveformData(@NonNull byte[] waveform);
    }

    private final Context appContext;

    @Nullable
    private Visualizer visualizer;

    @Nullable
    private OnWaveformListener listener;

    private int currentSessionId = -1;

    private boolean requestedEnabled = false;
    private boolean captureStarted = false;

    public AudioVisualizerManager(@NonNull Context context) {
        appContext = context.getApplicationContext();
    }

    // --------------------------------------------------
    // Session management
    // --------------------------------------------------

    public synchronized void attachToSession(
            int sessionId,
            boolean enabled
    ) {

        if (sessionId <= 0) {
            releaseVisualizer();
            currentSessionId = -1;
            requestedEnabled = enabled;
            return;
        }

        if (currentSessionId != sessionId) {
            releaseVisualizer();
            currentSessionId = sessionId;
        }

        requestedEnabled = enabled;

        updateEngine();
    }

    // --------------------------------------------------
    // Listener
    // --------------------------------------------------

    public synchronized void setOnWaveformListener(
            @Nullable OnWaveformListener listener
    ) {

        this.listener = listener;

        updateEngine();
    }

    // --------------------------------------------------
    // Engine
    // --------------------------------------------------

    private synchronized void updateEngine() {

        if (!requestedEnabled) {
            releaseVisualizer();
            return;
        }

        // تا زمانی که UI به داده نیاز ندارد،
        // Capture را اجرا نمی‌کنیم.
        if (listener == null) {
            stopCapture();
            return;
        }

        if (currentSessionId <= 0) {
            return;
        }

        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
        ) != PackageManager.PERMISSION_GRANTED) {

            Log.w(TAG, "RECORD_AUDIO permission is not granted");

            releaseVisualizer();

            return;
        }

        if (visualizer == null) {

            if (!createVisualizer()) {
                return;
            }
        }

        if (captureStarted) {
            return;
        }

        startCapture();
    }

    private boolean createVisualizer() {

        try {

            visualizer = new Visualizer(currentSessionId);

            int[] range = Visualizer.getCaptureSizeRange();

            if (range == null ||
                    range.length < 2 ||
                    range[1] < range[0]) {

                releaseVisualizer();

                return false;
            }

            int captureSize = Math.max(
                    range[0],
                    Math.min(
                            PREFERRED_CAPTURE_SIZE,
                            range[1]
                    )
            );

            int result = visualizer.setCaptureSize(captureSize);

            if (result != Visualizer.SUCCESS) {

                Log.w(TAG, "Unable to set capture size: " + result);

                releaseVisualizer();

                return false;
            }

            return true;

        } catch (RuntimeException e) {

            Log.w(TAG, "Visualizer creation failed", e);

            releaseVisualizer();

            return false;
        }
    }

    // --------------------------------------------------
    // Start capture
    // --------------------------------------------------

    private synchronized void startCapture() {

        if (visualizer == null || captureStarted) {
            return;
        }

        try {

            int rate = Visualizer.getMaxCaptureRate();

            if (rate <= 0) {
                rate = 10000;
            }

            rate = Math.min(rate, MAX_CAPTURE_RATE);

            int result = visualizer.setDataCaptureListener(
                    new Visualizer.OnDataCaptureListener() {

                        @Override
                        public void onWaveFormDataCapture(
                                Visualizer source,
                                byte[] waveform,
                                int samplingRate
                        ) {

                            dispatchWaveform(source, waveform);
                        }

                        @Override
                        public void onFftDataCapture(
                                Visualizer source,
                                byte[] fft,
                                int samplingRate
                        ) {
                            // فعلاً فقط Waveform استفاده می‌شود.
                        }
                    },
                    rate,
                    true,
                    false
            );

            if (result != Visualizer.SUCCESS) {

                Log.w(TAG, "Cannot register capture listener: " + result);

                releaseVisualizer();

                return;
            }

            result = visualizer.setEnabled(true);

            if (result != Visualizer.SUCCESS) {

                Log.w(TAG, "Cannot enable Visualizer: " + result);

                releaseVisualizer();

                return;
            }

            captureStarted = true;

        } catch (RuntimeException e) {

            Log.w(TAG, "Starting capture failed", e);

            releaseVisualizer();
        }
    }

    // --------------------------------------------------
    // Waveform callback
    // --------------------------------------------------

    private void dispatchWaveform(
            @NonNull Visualizer source,
            @NonNull byte[] waveform
    ) {

        final OnWaveformListener target;

        synchronized (this) {

            if (source != visualizer || !captureStarted) {
                return;
            }

            target = listener;
        }

        if (target != null) {

            try {

                target.onWaveformData(waveform.clone());

            } catch (RuntimeException e) {

                Log.w(TAG, "Waveform callback failed", e);
            }
        }
    }

    // --------------------------------------------------
    // Stop capture
    // --------------------------------------------------

    private synchronized void stopCapture() {

        if (visualizer == null) {
            captureStarted = false;
            return;
        }

        try {

            visualizer.setDataCaptureListener(
                    null,
                    0,
                    false,
                    false
            );

            visualizer.setEnabled(false);

        } catch (RuntimeException e) {

            Log.w(TAG, "Stopping capture failed", e);
        }

        captureStarted = false;
    }

    // --------------------------------------------------
    // Release
    // --------------------------------------------------

    private synchronized void releaseVisualizer() {

        if (visualizer != null) {

            stopCapture();

            try {

                visualizer.release();

            } catch (RuntimeException e) {

                Log.w(TAG, "Visualizer release failed", e);
            }

            visualizer = null;
        }

        captureStarted = false;
    }

    public synchronized void release() {

        resetSession();

        listener = null;
    }

    public synchronized void resetSession() {

        releaseVisualizer();

        currentSessionId = -1;

        requestedEnabled = false;

        // Listener حفظ می‌شود.
    }
}
