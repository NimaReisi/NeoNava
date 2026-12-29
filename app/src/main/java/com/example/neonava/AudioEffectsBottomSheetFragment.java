
package com.example.neonava;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AudioEffectsBottomSheetFragment
        extends BottomSheetDialogFragment {

    public static final String RESULT_REQUEST_KEY =
            "audio_settings_result";

    private static final String KEY_EQ_ENABLED = "eq_enabled";
    private static final String KEY_PRESET = "preset";
    private static final String KEY_BANDS = "bands";
    private static final String KEY_BASS_ENABLED = "bass_enabled";
    private static final String KEY_BASS_STRENGTH = "bass_strength";
    private static final String KEY_VIRTUALIZER_ENABLED = "virtualizer_enabled";
    private static final String KEY_VIRTUALIZER_STRENGTH = "virtualizer_strength";
    private static final String KEY_VISUALIZER_ENABLED = "visualizer_enabled";

    private AudioSettings workingSettings;

    @Nullable
    private MusicService musicService;

    private MaterialSwitch eqSwitch;
    private MaterialSwitch bassSwitch;
    private MaterialSwitch virtualizerSwitch;

    private SeekBar bassSeek;
    private SeekBar virtualizerSeek;

    private TextView bassValueText;
    private TextView virtualizerValueText;

    private Spinner presetSpinner;

    private LinearLayout bandsContainer;

    private Button closeButton;

    private TextView unavailableText;

    private final List<SeekBar> bandSeekBars =
            new ArrayList<>();

    private final List<TextView> bandValueTexts =
            new ArrayList<>();

    private short[] levelRange = new short[]{0, 0};

    private int bandCount = 0;

    private int selectedPresetIndex = -1;

    private boolean initializing = true;

    private boolean updatingPresetSpinner = false;

    private MaterialSwitch visualizerSwitch;

    // --------------------------------------------------
    // Instance
    // --------------------------------------------------

    public static AudioEffectsBottomSheetFragment newInstance(
            @NonNull AudioSettings initialSettings
    ) {

        AudioEffectsBottomSheetFragment fragment =
                new AudioEffectsBottomSheetFragment();

        fragment.setArguments(settingsToBundle(initialSettings));

        return fragment;
    }

    // --------------------------------------------------
    // Settings serialization
    // --------------------------------------------------

    private static Bundle settingsToBundle(
            @NonNull AudioSettings settings
    ) {

        Bundle bundle = new Bundle();

        bundle.putBoolean(
                KEY_EQ_ENABLED,
                settings.isEqualizerEnabled()
        );

        bundle.putInt(
                KEY_PRESET,
                settings.getPresetIndex()
        );

        bundle.putShortArray(
                KEY_BANDS,
                settings.getBandLevelsMb()
        );

        bundle.putBoolean(
                KEY_BASS_ENABLED,
                settings.isBassBoostEnabled()
        );

        bundle.putShort(
                KEY_BASS_STRENGTH,
                settings.getBassBoostStrength()
        );

        bundle.putBoolean(
                KEY_VIRTUALIZER_ENABLED,
                settings.isVirtualizerEnabled()
        );

        bundle.putShort(
                KEY_VIRTUALIZER_STRENGTH,
                settings.getVirtualizerStrength()
        );

        bundle.putBoolean(
                KEY_VISUALIZER_ENABLED,
                settings.isVisualizerEnabled()
        );

        return bundle;
    }

    @NonNull
    public static AudioSettings settingsFromBundle(
            @NonNull Bundle bundle
    ) {

        return new AudioSettings(
                bundle.getBoolean(KEY_EQ_ENABLED, false),
                bundle.getInt(KEY_PRESET, -1),
                bundle.getShortArray(KEY_BANDS),
                bundle.getBoolean(KEY_BASS_ENABLED, false),
                bundle.getShort(KEY_BASS_STRENGTH, (short) 0),
                bundle.getBoolean(KEY_VIRTUALIZER_ENABLED, false),
                bundle.getShort(KEY_VIRTUALIZER_STRENGTH, (short) 0),
                bundle.getBoolean(KEY_VISUALIZER_ENABLED, false)
        );
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        if (savedInstanceState != null) {

            workingSettings =
                    settingsFromBundle(savedInstanceState);

        } else if (getArguments() != null) {

            workingSettings =
                    settingsFromBundle(getArguments());

        } else {

            workingSettings = new AudioSettings();
        }
    }

    @Override
    public void onSaveInstanceState(
            @NonNull Bundle outState
    ) {

        super.onSaveInstanceState(outState);

        if (workingSettings != null) {

            Bundle settingsBundle =
                    settingsToBundle(workingSettings);

            outState.putAll(settingsBundle);
        }
    }

    // --------------------------------------------------
    // View
    // --------------------------------------------------

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {

        return inflater.inflate(
                R.layout.bottom_sheet_audio_effects,
                container,
                false
        );
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState
    ) {

        super.onViewCreated(view, savedInstanceState);

        bindViews(view);

        musicService =
                ((MainActivity) requireActivity())
                        .getMusicServiceForEffects();

        setupEqualizer();

        setupBassBoost();

        setupVisualizer();

        setupVirtualizer();

        closeButton.setOnClickListener(v -> dismiss());

        initializing = false;
    }

    private void bindViews(@NonNull View view) {

        eqSwitch = view.findViewById(R.id.switch_eq);

        bassSwitch = view.findViewById(R.id.switch_bass);

        virtualizerSwitch =
                view.findViewById(R.id.switch_virtualizer);

        visualizerSwitch =
                view.findViewById(R.id.switch_visualizer);

        bassSeek = view.findViewById(R.id.seek_bass_strength);

        virtualizerSeek =
                view.findViewById(R.id.seek_virtualizer_strength);

        bassValueText =
                view.findViewById(R.id.tv_bass_strength);

        virtualizerValueText =
                view.findViewById(R.id.tv_virtualizer_strength);

        presetSpinner =
                view.findViewById(R.id.sp_eq_preset);

        bandsContainer =
                view.findViewById(R.id.container_eq_bands);

        unavailableText =
                view.findViewById(R.id.tv_eq_unavailable);

        closeButton =
                view.findViewById(R.id.btn_apply_effects);
    }

    // --------------------------------------------------
    // Equalizer
    // --------------------------------------------------

    private void setupEqualizer() {
        unavailableText.setVisibility(View.GONE);
        presetSpinner.setEnabled(true);
        bandsContainer.setVisibility(View.VISIBLE);

        eqSwitch.setChecked(
                workingSettings.isEqualizerEnabled()
        );

        eqSwitch.setOnCheckedChangeListener(
                (buttonView, checked) -> {

                    if (initializing) return;

                    workingSettings.setEqualizerEnabled(checked);

                    notifySettingsChanged();
                }
        );

        if (musicService == null ||
                !musicService.isEqualizerAvailable()) {

            showEqualizerUnavailable();

            return;
        }

        bandCount =
                musicService.getEqualizerNumberOfBands();

        levelRange =
                musicService.getEqualizerBandLevelRange();

        if (bandCount <= 0 ||
                levelRange == null ||
                levelRange.length < 2 ||
                levelRange[1] <= levelRange[0]) {

            showEqualizerUnavailable();

            return;
        }

        short numberOfPresets =
                musicService.getEqualizerNumberOfPresets();

        List<String> presets = new ArrayList<>();

        presets.add("تنظیم دستی");

        for (short i = 0; i < numberOfPresets; i++) {

            String name =
                    musicService.getEqualizerPresetName(i);

            if (name == null || name.trim().isEmpty()) {
                name = "Preset " + (i + 1);
            }

            presets.add(name);
        }

        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(
                        requireContext(),
                        android.R.layout.simple_spinner_item,
                        presets
                );

        adapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
        );

        presetSpinner.setAdapter(adapter);

        int savedPreset = workingSettings.getPresetIndex();

        if (savedPreset >= numberOfPresets) {
            savedPreset = -1;
            workingSettings.setPresetIndex(-1);
        }

        selectedPresetIndex = savedPreset;

        short[] savedBands =
                workingSettings.getBandLevelsMb();

        if (savedPreset == -1 &&
                savedBands.length != bandCount) {

            savedBands = readCurrentBandLevels();

            workingSettings.setBandLevelsMb(savedBands);

            workingSettings.setPresetIndex(-1);
        }

        if (savedPreset >= 0) {

            // در حالت Preset، مقادیر فعلی دستگاه فقط نمایش داده می‌شوند.
            savedBands = readCurrentBandLevels();
        }

        buildBandControls(savedBands);

        initializing = true;

        presetSpinner.setSelection(savedPreset + 1);

        initializing = false;

        presetSpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {

                    @Override
                    public void onItemSelected(
                            android.widget.AdapterView<?> parent,
                            View view,
                            int position,
                            long id
                    ) {

                        if (initializing ||
                                updatingPresetSpinner) {
                            return;
                        }

                        int newPreset =
                                position - 1;

                        if (newPreset == selectedPresetIndex) {
                            return;
                        }

                        if (newPreset == -1) {

                            // قبل از خروج از Preset، مقادیر فعلی آن خوانده می‌شوند.
                            short[] currentLevels =
                                    readCurrentBandLevels();

                            workingSettings.setBandLevelsMb(
                                    currentLevels
                            );

                            workingSettings.setPresetIndex(-1);

                            selectedPresetIndex = -1;

                            buildBandControls(currentLevels);

                        } else {

                            workingSettings.setPresetIndex(newPreset);

                            selectedPresetIndex = newPreset;

                            setBandControlsEnabled(false);
                        }

                        notifySettingsChanged();
                    }

                    @Override
                    public void onNothingSelected(
                            android.widget.AdapterView<?> parent
                    ) {
                    }
                });

        setBandControlsEnabled(savedPreset == -1);
    }

    private void showEqualizerUnavailable() {

        unavailableText.setVisibility(View.VISIBLE);

        presetSpinner.setEnabled(false);

        bandsContainer.setVisibility(View.GONE);

        eqSwitch.setEnabled(false);
    }

    private short[] readCurrentBandLevels() {

        short[] values = new short[bandCount];

        if (musicService == null) {
            return values;
        }

        for (short i = 0; i < bandCount; i++) {

            values[i] =
                    musicService.getEqualizerBandLevel(i);
        }

        return values;
    }

    // --------------------------------------------------
    // Dynamic EQ band controls
    // --------------------------------------------------

    private void buildBandControls(
            @NonNull short[] initialLevels
    ) {

        bandsContainer.removeAllViews();

        bandSeekBars.clear();

        bandValueTexts.clear();

        short minLevel = levelRange[0];

        short maxLevel = levelRange[1];

        for (short band = 0; band < bandCount; band++) {

            final short currentBand = band;

            int centerFrequency =
                    musicService.getEqualizerCenterFreqHz(band);

            short initialLevel =
                    band < initialLevels.length
                            ? initialLevels[band]
                            : 0;

            initialLevel = clamp(
                    initialLevel,
                    minLevel,
                    maxLevel
            );

            LinearLayout row =
                    new LinearLayout(requireContext());

            row.setOrientation(LinearLayout.VERTICAL);

            LinearLayout.LayoutParams rowParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                    );

            rowParams.topMargin = dp(8);

            row.setLayoutParams(rowParams);

            LinearLayout header =
                    new LinearLayout(requireContext());

            header.setGravity(Gravity.CENTER_VERTICAL);

            TextView frequencyText =
                    new TextView(requireContext());

            frequencyText.setText(
                    formatFrequency(centerFrequency)
            );

            frequencyText.setTextSize(14);

            TextView valueText =
                    new TextView(requireContext());

            valueText.setText(
                    formatGain(initialLevel)
            );

            valueText.setTextSize(14);

            LinearLayout.LayoutParams labelParams =
                    new LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1
                    );

            header.addView(frequencyText, labelParams);

            header.addView(valueText);

            SeekBar seekBar =
                    new SeekBar(requireContext());

            int seekMax = maxLevel - minLevel;

            seekBar.setMax(seekMax);

            seekBar.setProgress(
                    initialLevel - minLevel
            );

            seekBar.setContentDescription(
                    "Equalizer band " + currentBand
            );

            row.addView(header);

            row.addView(seekBar);

            bandsContainer.addView(row);

            bandSeekBars.add(seekBar);

            bandValueTexts.add(valueText);

            seekBar.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {

                        @Override
                        public void onProgressChanged(
                                SeekBar seekBar,
                                int progress,
                                boolean fromUser
                        ) {

                            short newLevel =
                                    (short) (minLevel + progress);

                            valueText.setText(
                                    formatGain(newLevel)
                            );

                            if (!fromUser || initializing) {
                                return;
                            }

                            short[] levels =
                                    workingSettings.getBandLevelsMb();

                            if (levels.length != bandCount) {
                                levels = readCurrentBandLevels();
                            }

                            levels[currentBand] = newLevel;

                            workingSettings.setBandLevelsMb(levels);

                            workingSettings.setPresetIndex(-1);

                            selectedPresetIndex = -1;

                            selectManualPreset();

                            setBandControlsEnabled(true);

                            notifySettingsChanged();
                        }

                        @Override
                        public void onStartTrackingTouch(SeekBar seekBar) {
                        }

                        @Override
                        public void onStopTrackingTouch(SeekBar seekBar) {
                        }
                    });
        }
    }

    private void selectManualPreset() {

        updatingPresetSpinner = true;

        presetSpinner.setSelection(0);

        updatingPresetSpinner = false;
    }

    private void setBandControlsEnabled(boolean enabled) {

        for (SeekBar seekBar : bandSeekBars) {
            seekBar.setEnabled(enabled);
        }
    }

    // --------------------------------------------------
    // Bass Boost
    // --------------------------------------------------

    private void setupBassBoost() {

        boolean available =
                musicService != null &&
                        musicService.isBassBoostAvailable();

        boolean strengthSupported =
                available &&
                        musicService.isBassBoostStrengthSupported();

        bassSwitch.setChecked(
                workingSettings.isBassBoostEnabled()
        );

        bassSeek.setProgress(
                workingSettings.getBassBoostStrength()
        );

        updateStrengthLabel(
                bassValueText,
                workingSettings.getBassBoostStrength()
        );

        bassSwitch.setEnabled(available);

        bassSeek.setEnabled(strengthSupported);

        bassSwitch.setOnCheckedChangeListener(
                (buttonView, checked) -> {

                    if (initializing) return;

                    workingSettings.setBassBoostEnabled(checked);

                    notifySettingsChanged();
                }
        );

        bassSeek.setOnSeekBarChangeListener(
                new SimpleSeekBarListener() {

                    @Override
                    public void onProgressChanged(
                            SeekBar seekBar,
                            int progress,
                            boolean fromUser
                    ) {

                        updateStrengthLabel(
                                bassValueText,
                                (short) progress
                        );

                        if (!fromUser || initializing) {
                            return;
                        }

                        workingSettings.setBassBoostStrength(
                                (short) progress
                        );

                        notifySettingsChanged();
                    }
                });
    }

    // --------------------------------------------------
    // Virtualizer
    // --------------------------------------------------

    private void setupVirtualizer() {

        boolean available =
                musicService != null &&
                        musicService.isVirtualizerAvailable();

        boolean strengthSupported =
                available &&
                        musicService.isVirtualizerStrengthSupported();

        virtualizerSwitch.setChecked(
                workingSettings.isVirtualizerEnabled()
        );

        virtualizerSeek.setProgress(
                workingSettings.getVirtualizerStrength()
        );

        updateStrengthLabel(
                virtualizerValueText,
                workingSettings.getVirtualizerStrength()
        );

        virtualizerSwitch.setEnabled(available);

        virtualizerSeek.setEnabled(strengthSupported);

        virtualizerSwitch.setOnCheckedChangeListener(
                (buttonView, checked) -> {

                    if (initializing) return;

                    workingSettings.setVirtualizerEnabled(checked);

                    notifySettingsChanged();
                }
        );

        virtualizerSeek.setOnSeekBarChangeListener(
                new SimpleSeekBarListener() {

                    @Override
                    public void onProgressChanged(
                            SeekBar seekBar,
                            int progress,
                            boolean fromUser
                    ) {

                        updateStrengthLabel(
                                virtualizerValueText,
                                (short) progress
                        );

                        if (!fromUser || initializing) {
                            return;
                        }

                        workingSettings.setVirtualizerStrength(
                                (short) progress
                        );

                        notifySettingsChanged();
                    }
                });
    }

    // --------------------------------------------------
    // Settings updates
    // --------------------------------------------------

    private void notifySettingsChanged() {

        Bundle result =
                settingsToBundle(workingSettings);

        getParentFragmentManager().setFragmentResult(
                RESULT_REQUEST_KEY,
                result
        );
    }

    // --------------------------------------------------
    // Formatting
    // --------------------------------------------------

    private static String formatFrequency(int hz) {

        if (hz >= 1000) {

            return String.format(
                    Locale.US,
                    "%.1f kHz",
                    hz / 1000.0
            );
        }

        return hz + " Hz";
    }

    private static String formatGain(short millibels) {

        return String.format(
                Locale.US,
                "%+.1f dB",
                millibels / 100.0
        );
    }

    private static void updateStrengthLabel(
            @NonNull TextView textView,
            short strength
    ) {

        textView.setText(
                "شدت: " + strength + " / 1000"
        );
    }

    private static short clamp(
            short value,
            short min,
            short max
    ) {

        return (short) Math.max(
                min,
                Math.min(max, value)
        );
    }

    private int dp(int value) {

        return (int) (
                value *
                        getResources().getDisplayMetrics().density
        );
    }

    // --------------------------------------------------
    // SeekBar helper
    // --------------------------------------------------

    private abstract static class SimpleSeekBarListener
            implements SeekBar.OnSeekBarChangeListener {

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    }

    public void onMusicServiceConnected(
            @NonNull MusicService service
    ) {

        musicService = service;

        if (getView() == null) {
            return;
        }

        initializing = true;

        setupEqualizer();
        setupBassBoost();
        setupVirtualizer();

        initializing = false;
    }

    private void setupVisualizer() {

        visualizerSwitch.setChecked(
                workingSettings.isVisualizerEnabled()
        );

        visualizerSwitch.setOnCheckedChangeListener(
                (buttonView, checked) -> {

                    if (initializing) {
                        return;
                    }

                    workingSettings.setVisualizerEnabled(checked);

                    notifySettingsChanged();
                }
        );
    }

    public void setVisualizerEnabledFromHost(boolean enabled) {

        workingSettings.setVisualizerEnabled(enabled);

        if (visualizerSwitch == null) {
            return;
        }

        boolean previousState = initializing;

        initializing = true;

        visualizerSwitch.setChecked(enabled);

        initializing = previousState;
    }
}
