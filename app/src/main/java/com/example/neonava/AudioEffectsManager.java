
package com.example.neonava;

import android.media.AudioManager;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Virtualizer;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class AudioEffectsManager {

    private static final String TAG = "AudioEffectsManager";

    private static final int EFFECT_PRIORITY = 0;

    @Nullable
    private Equalizer equalizer;

    @Nullable
    private BassBoost bassBoost;

    @Nullable
    private Virtualizer virtualizer;

    private int currentSessionId = AudioManager.ERROR;
    private boolean initializationAttempted = false;

    // --------------------------------------------------
    // Attach effects to audio session
    // --------------------------------------------------

    public void attachToSession(
            int audioSessionId,
            @NonNull AudioSettings settings
    ) {
        if (audioSessionId == AudioManager.ERROR ||
                audioSessionId <= 0) {
            return;
        }

        if (currentSessionId != audioSessionId ||
                !initializationAttempted) {

            releaseEffects();

            currentSessionId = audioSessionId;

            initEffects(audioSessionId);

            initializationAttempted = true;
        }

        applySettings(settings);
    }

    // --------------------------------------------------
    // Initialize effects
    // --------------------------------------------------

    private void initEffects(int audioSessionId) {

        try {

            equalizer = new Equalizer(
                    EFFECT_PRIORITY,
                    audioSessionId
            );

        } catch (RuntimeException e) {

            equalizer = null;

            Log.w(TAG, "Equalizer initialization failed", e);
        }

        try {

            bassBoost = new BassBoost(
                    EFFECT_PRIORITY,
                    audioSessionId
            );

        } catch (RuntimeException e) {

            bassBoost = null;

            Log.w(TAG, "BassBoost initialization failed", e);
        }

        try {

            virtualizer = new Virtualizer(
                    EFFECT_PRIORITY,
                    audioSessionId
            );

        } catch (RuntimeException e) {

            virtualizer = null;

            Log.w(TAG, "Virtualizer initialization failed", e);
        }
    }

    // --------------------------------------------------
    // Apply all settings
    // --------------------------------------------------

    public void applySettings(
            @NonNull AudioSettings settings
    ) {

        applyEqualizer(settings);

        applyBassBoost(settings);

        applyVirtualizer(settings);
    }

    // --------------------------------------------------
    // Equalizer
    // --------------------------------------------------

    private void applyEqualizer(
            @NonNull AudioSettings settings
    ) {

        if (equalizer == null) {
            return;
        }

        short numberOfBands = 0;

        short[] levelRange = new short[]{0, 0};

        try {

            numberOfBands = equalizer.getNumberOfBands();

            levelRange = equalizer.getBandLevelRange();

        } catch (RuntimeException e) {

            Log.w(TAG, "Cannot read Equalizer capabilities", e);
        }

        boolean presetApplied = false;

        int presetIndex = settings.getPresetIndex();

        // ابتدا تلاش برای اعمال Preset
        if (presetIndex >= 0) {

            try {

                short numberOfPresets =
                        equalizer.getNumberOfPresets();

                if (presetIndex < numberOfPresets) {

                    equalizer.usePreset((short) presetIndex);

                    presetApplied = true;
                }

            } catch (RuntimeException e) {

                Log.w(TAG, "Equalizer preset failed", e);
            }
        }

        // اگر Preset وجود نداشت یا قابل اعمال نبود،
        // تنظیمات دستی اعمال می‌شوند.
        if (!presetApplied &&
                levelRange != null &&
                levelRange.length >= 2 &&
                numberOfBands >= 0) {

            short minLevel = levelRange[0];

            short maxLevel = levelRange[1];

            short[] savedBands = settings.getBandLevelsMb();

            for (int i = 0; i < numberOfBands; i++) {

                // باندهای ذخیره‌نشده روی صفر قرار می‌گیرند.
                short requestedLevel =
                        i < savedBands.length
                                ? savedBands[i]
                                : 0;

                short safeLevel = clampToRange(
                        requestedLevel,
                        minLevel,
                        maxLevel
                );

                try {

                    equalizer.setBandLevel(
                            (short) i,
                            safeLevel
                    );

                } catch (RuntimeException e) {

                    Log.w(
                            TAG,
                            "Could not set EQ band " + i,
                            e
                    );
                }
            }
        }

        // در نهایت وضعیت روشن یا خاموش بودن EQ اعمال می‌شود.
        try {

            equalizer.setEnabled(
                    settings.isEqualizerEnabled()
            );

        } catch (RuntimeException e) {

            Log.w(TAG, "Could not change Equalizer state", e);
        }
    }

    // --------------------------------------------------
    // Bass Boost
    // --------------------------------------------------

    private void applyBassBoost(
            @NonNull AudioSettings settings
    ) {

        if (bassBoost == null) {
            return;
        }

        try {

            if (bassBoost.getStrengthSupported()) {

                bassBoost.setStrength(
                        settings.getBassBoostStrength()
                );
            }

        } catch (RuntimeException e) {

            Log.w(TAG, "Could not set BassBoost strength", e);
        }

        try {

            bassBoost.setEnabled(
                    settings.isBassBoostEnabled()
            );

        } catch (RuntimeException e) {

            Log.w(TAG, "Could not change BassBoost state", e);
        }
    }

    // --------------------------------------------------
    // Virtualizer
    // --------------------------------------------------

    private void applyVirtualizer(
            @NonNull AudioSettings settings
    ) {

        if (virtualizer == null) {
            return;
        }

        try {

            if (virtualizer.getStrengthSupported()) {

                virtualizer.setStrength(
                        settings.getVirtualizerStrength()
                );
            }

        } catch (RuntimeException e) {

            Log.w(TAG, "Could not set Virtualizer strength", e);
        }

        try {

            virtualizer.setEnabled(
                    settings.isVirtualizerEnabled()
            );

        } catch (RuntimeException e) {

            Log.w(TAG, "Could not change Virtualizer state", e);
        }
    }

    // --------------------------------------------------
    // Equalizer information
    // --------------------------------------------------

    public boolean isEqualizerAvailable() {
        return equalizer != null;
    }

    public boolean isBassBoostAvailable() {
        return bassBoost != null;
    }

    public boolean isVirtualizerAvailable() {
        return virtualizer != null;
    }

    public short getNumberOfBands() {

        if (equalizer == null) {
            return 0;
        }

        try {

            return equalizer.getNumberOfBands();

        } catch (RuntimeException e) {

            Log.w(TAG, "Cannot read EQ band count", e);

            return 0;
        }
    }

    @NonNull
    public short[] getBandLevelRange() {

        if (equalizer == null) {
            return new short[]{0, 0};
        }

        try {

            short[] range = equalizer.getBandLevelRange();

            if (range != null && range.length >= 2) {
                return range;
            }

        } catch (RuntimeException e) {

            Log.w(TAG, "Cannot read EQ level range", e);
        }

        return new short[]{0, 0};
    }

    public int getCenterFreqHz(short band) {

        if (equalizer == null || band < 0) {
            return 0;
        }

        try {

            return equalizer.getCenterFreq(band) / 1000;

        } catch (RuntimeException e) {

            Log.w(TAG, "Cannot read EQ center frequency", e);

            return 0;
        }
    }

    // --------------------------------------------------
    // Release resources
    // --------------------------------------------------

    private void releaseEffects() {

        if (equalizer != null) {

            try {

                equalizer.release();

            } catch (RuntimeException e) {

                Log.w(TAG, "Equalizer release failed", e);
            }

            equalizer = null;
        }

        if (bassBoost != null) {

            try {

                bassBoost.release();

            } catch (RuntimeException e) {

                Log.w(TAG, "BassBoost release failed", e);
            }

            bassBoost = null;
        }

        if (virtualizer != null) {

            try {

                virtualizer.release();

            } catch (RuntimeException e) {

                Log.w(TAG, "Virtualizer release failed", e);
            }

            virtualizer = null;
        }
    }

    public void release() {

        releaseEffects();

        currentSessionId = AudioManager.ERROR;
    }

    // --------------------------------------------------
    // Helpers
    // --------------------------------------------------

    private static short clampToRange(
            short value,
            short min,
            short max
    ) {

        if (value < min) {
            return min;
        }

        if (value > max) {
            return max;
        }

        return value;
    }

    public short getNumberOfPresets() {
        if (equalizer == null) return 0;

        try {
            return equalizer.getNumberOfPresets();
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot read preset count", e);
            return 0;
        }
    }

    @NonNull
    public String getPresetName(short index) {
        if (equalizer == null) return "";

        try {
            return equalizer.getPresetName(index);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot read preset name", e);
            return "";
        }
    }

    public short getBandLevel(short band) {
        if (equalizer == null || band < 0 ||
                band >= getNumberOfBands()) {
            return 0;
        }

        try {
            return equalizer.getBandLevel(band);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot read band level", e);
            return 0;
        }
    }

    public boolean isBassBoostStrengthSupported() {
        if (bassBoost == null) return false;

        try {
            return bassBoost.getStrengthSupported();
        } catch (RuntimeException e) {
            return false;
        }
    }

    public boolean isVirtualizerStrengthSupported() {
        if (virtualizer == null) return false;

        try {
            return virtualizer.getStrengthSupported();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
