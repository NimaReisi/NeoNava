
package com.example.neonava;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class AudioSettingsStorage {

    private static final String PREFS_NAME =
            "audio_settings_prefs";

    private static final String KEY_EQ_ENABLED =
            "eq_enabled";

    private static final String KEY_PRESET_INDEX =
            "preset_index";

    private static final String KEY_BAND_LEVELS_MB =
            "band_levels_mb";

    private static final String KEY_BASS_ENABLED =
            "bass_enabled";

    private static final String KEY_BASS_STRENGTH =
            "bass_strength";

    private static final String KEY_VIRTUALIZER_ENABLED =
            "virtualizer_enabled";

    private static final String KEY_VIRTUALIZER_STRENGTH =
            "virtualizer_strength";

    private static final String KEY_VISUALIZER_ENABLED =
            "visualizer_enabled";

    private static final int MAX_STRENGTH = 1000;

    private final SharedPreferences prefs;

    public AudioSettingsStorage(@NonNull Context context) {

        this.prefs = context.getApplicationContext()
                .getSharedPreferences(
                        PREFS_NAME,
                        Context.MODE_PRIVATE
                );
    }

    // --------------------------------------------------
    // Save settings
    // --------------------------------------------------

    public void save(@NonNull AudioSettings settings) {

        prefs.edit()

                .putBoolean(
                        KEY_EQ_ENABLED,
                        settings.isEqualizerEnabled()
                )

                .putInt(
                        KEY_PRESET_INDEX,
                        settings.getPresetIndex()
                )

                .putString(
                        KEY_BAND_LEVELS_MB,
                        encodeBandLevels(
                                settings.getBandLevelsMb()
                        )
                )

                .putBoolean(
                        KEY_BASS_ENABLED,
                        settings.isBassBoostEnabled()
                )

                .putInt(
                        KEY_BASS_STRENGTH,
                        settings.getBassBoostStrength()
                )

                .putBoolean(
                        KEY_VIRTUALIZER_ENABLED,
                        settings.isVirtualizerEnabled()
                )

                .putInt(
                        KEY_VIRTUALIZER_STRENGTH,
                        settings.getVirtualizerStrength()
                )

                .putBoolean(
                        KEY_VISUALIZER_ENABLED,
                        settings.isVisualizerEnabled()
                )

                .apply();
    }

    // --------------------------------------------------
    // Load settings
    // --------------------------------------------------

    @NonNull
    public AudioSettings load() {

        boolean eqEnabled =
                prefs.getBoolean(KEY_EQ_ENABLED, false);

        int presetIndex =
                prefs.getInt(KEY_PRESET_INDEX, -1);

        short[] bandLevels =
                decodeBandLevels(
                        prefs.getString(KEY_BAND_LEVELS_MB, null)
                );

        boolean bassEnabled =
                prefs.getBoolean(KEY_BASS_ENABLED, false);

        short bassStrength =
                readStrength(KEY_BASS_STRENGTH);

        boolean virtualizerEnabled =
                prefs.getBoolean(
                        KEY_VIRTUALIZER_ENABLED,
                        false
                );

        short virtualizerStrength =
                readStrength(KEY_VIRTUALIZER_STRENGTH);

        boolean visualizerEnabled =
                prefs.getBoolean(
                        KEY_VISUALIZER_ENABLED,
                        false
                );

        return new AudioSettings(
                eqEnabled,
                presetIndex,
                bandLevels,
                bassEnabled,
                bassStrength,
                virtualizerEnabled,
                virtualizerStrength,
                visualizerEnabled
        );
    }

    // --------------------------------------------------
    // Strength validation
    // --------------------------------------------------

    private short readStrength(@NonNull String key) {

        int value = prefs.getInt(key, 0);

        int safeValue = Math.max(
                0,
                Math.min(MAX_STRENGTH, value)
        );

        return (short) safeValue;
    }

    // --------------------------------------------------
    // Clear settings
    // --------------------------------------------------

    public void clear() {

        prefs.edit()
                .clear()
                .apply();
    }

    // --------------------------------------------------
    // Encode band levels
    // --------------------------------------------------

    @NonNull
    private static String encodeBandLevels(
            @Nullable short[] bands
    ) {

        if (bands == null || bands.length == 0) {
            return "";
        }

        StringBuilder builder = new StringBuilder();

        for (int i = 0; i < bands.length; i++) {

            if (i > 0) {
                builder.append(',');
            }

            builder.append(bands[i]);
        }

        return builder.toString();
    }

    // --------------------------------------------------
    // Decode band levels
    // --------------------------------------------------

    @NonNull
    private static short[] decodeBandLevels(
            @Nullable String encoded
    ) {

        if (encoded == null || encoded.trim().isEmpty()) {
            return new short[0];
        }

        String[] parts = encoded.split(",", -1);

        short[] result = new short[parts.length];

        for (int i = 0; i < parts.length; i++) {

            try {

                result[i] = Short.parseShort(
                        parts[i].trim()
                );

            } catch (NumberFormatException e) {

                // اگر داده‌ای خراب باشد، کل آرایه رد می‌شود.
                return new short[0];
            }
        }

        return result;
    }
}
