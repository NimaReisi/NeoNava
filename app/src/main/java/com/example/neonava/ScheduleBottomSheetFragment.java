package com.example.neonava;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class ScheduleBottomSheetFragment extends BottomSheetDialogFragment {

    private final List<Long> selectedSongIds = new ArrayList<>();
    private final List<Song> availableSongs = new ArrayList<>();

    private ScheduleStorage scheduleStorage;
    private AlarmScheduler alarmScheduler;

    private int selectedHour = 8;
    private int selectedMinute = 0;
    private int selectedYear;
    private int selectedMonth;
    private int selectedDay;

    private Spinner recurrenceSpinner;
    private Spinner playbackModeSpinner;
    private Button pickTimeButton;
    private Button pickDateButton;
    private Button pickSongsButton;
    private Button pickDaysButton;
    private Button pickEndButton;

    // -1 یعنی بدون ساعت پایان
    private int endHour = -1;
    private int endMinute = -1;

    // ترتیب هفته‌ی ایرانی
    private static final int[] WEEK_DAYS = {
            Calendar.SATURDAY, Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY,
            Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY
    };
    private static final String[] WEEK_DAY_NAMES = {
            "شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه"
    };
    private final boolean[] selectedDays = new boolean[7];
    private TextView alarmPermissionText;
    private LinearLayout rulesContainer;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Calendar now = Calendar.getInstance();
        selectedYear = now.get(Calendar.YEAR);
        selectedMonth = now.get(Calendar.MONTH) + 1;
        selectedDay = now.get(Calendar.DAY_OF_MONTH);
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.bottom_sheet_schedule, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        scheduleStorage = new ScheduleStorage(requireContext());
        alarmScheduler = new AlarmScheduler(requireContext(), scheduleStorage);

        recurrenceSpinner = view.findViewById(R.id.sp_recurrence_type);
        playbackModeSpinner = view.findViewById(R.id.sp_playback_mode);
        pickTimeButton = view.findViewById(R.id.btn_pick_time);
        pickDateButton = view.findViewById(R.id.btn_pick_date);
        pickSongsButton = view.findViewById(R.id.btn_pick_songs);
        pickDaysButton = view.findViewById(R.id.btn_pick_days);
        pickEndButton = view.findViewById(R.id.btn_pick_end);

        alarmPermissionText = view.findViewById(R.id.tv_alarm_permission_status);
        rulesContainer = view.findViewById(R.id.container_rules);
        Button addRuleButton = view.findViewById(R.id.btn_add_rule);

        setupSpinners();
        updateDateTimeLabels();
        updateSongsLabel();
        updatePermissionStatus();

        pickTimeButton.setOnClickListener(v -> showTimePicker());
        pickDateButton.setOnClickListener(v -> showDatePicker());
        pickSongsButton.setOnClickListener(v -> {
            // لیست آهنگ‌ها مستقیم از اکتیویتی گرفته می‌شود، نه از Bundle
            availableSongs.clear();
            availableSongs.addAll(((MainActivity) requireActivity()).getLibrarySongs());
            showSongPickerDialog(availableSongs);
        });
        addRuleButton.setOnClickListener(v -> createAndSaveRule());

        renderRulesList();

        pickDaysButton.setOnClickListener(v -> showDaysPicker());
        pickEndButton.setOnClickListener(v -> showEndPicker());
        updateDaysLabel();
        updateEndLabel();
    }

    private void showDaysPicker() {
        new AlertDialog.Builder(requireContext())
                .setTitle("روزهای هفته")
                .setMultiChoiceItems(WEEK_DAY_NAMES, selectedDays,
                        (d, which, checked) -> selectedDays[which] = checked)
                .setPositiveButton("تایید", null)
                .setOnDismissListener(d -> updateDaysLabel())
                .show();
    }

    private void showEndPicker() {
        TimePickerDialog dialog = new TimePickerDialog(
                requireContext(),
                (view, hourOfDay, minute) -> {
                    endHour = hourOfDay;
                    endMinute = minute;
                    updateEndLabel();
                },
                endHour >= 0 ? endHour : selectedHour,
                endMinute >= 0 ? endMinute : selectedMinute,
                true
        );
        dialog.setButton(TimePickerDialog.BUTTON_NEUTRAL, "بدون پایان", (d, which) -> {
            endHour = -1;
            endMinute = -1;
            updateEndLabel();
        });
        dialog.show();
    }

    private void updateDaysLabel() {
        String names = dayNames(selectedDayValues());
        pickDaysButton.setText(names.isEmpty() ? "انتخاب روزهای هفته" : names);
    }

    private void updateEndLabel() {
        pickEndButton.setText(endHour < 0
                ? "ساعت پایان: ندارد"
                : String.format(Locale.US, "ساعت پایان: %02d:%02d", endHour, endMinute));
    }

    @NonNull
    private List<Integer> selectedDayValues() {
        List<Integer> days = new ArrayList<>();
        for (int i = 0; i < WEEK_DAYS.length; i++) {
            if (selectedDays[i]) days.add(WEEK_DAYS[i]);
        }
        return days;
    }

    @NonNull
    private static String dayNames(@NonNull List<Integer> days) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < WEEK_DAYS.length; i++) {
            if (!days.contains(WEEK_DAYS[i])) continue;
            if (builder.length() > 0) builder.append("، ");
            builder.append(WEEK_DAY_NAMES[i]);
        }
        return builder.toString();
    }

    private void setupSpinners() {
        ArrayAdapter<String> recurrenceAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                Arrays.asList("تک‌بار (ONE_TIME)", "روزانه (DAILY)", "هفتگی (WEEKLY)")
        );
        recurrenceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        recurrenceSpinner.setAdapter(recurrenceAdapter);

        recurrenceSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                pickDateButton.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
                pickDaysButton.setVisibility(position == 2 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        ArrayAdapter<String> modeAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                Arrays.asList("یک آهنگ", "آهنگ‌های انتخابی", "تصادفی از آرشیو")
        );
        modeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        playbackModeSpinner.setAdapter(modeAdapter);

        playbackModeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                pickSongsButton.setVisibility(position == 2 ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void showTimePicker() {
        new TimePickerDialog(
                requireContext(),
                (view, hourOfDay, minute) -> {
                    selectedHour = hourOfDay;
                    selectedMinute = minute;
                    updateDateTimeLabels();
                },
                selectedHour,
                selectedMinute,
                true
        ).show();
    }

    private void showDatePicker() {
        new DatePickerDialog(
                requireContext(),
                (view, year, month, dayOfMonth) -> {
                    selectedYear = year;
                    selectedMonth = month + 1;
                    selectedDay = dayOfMonth;
                    updateDateTimeLabels();
                },
                selectedYear,
                selectedMonth - 1,
                selectedDay
        ).show();
    }

    private void showSongPickerDialog(@NonNull List<Song> allSongs) {
        if (allSongs.isEmpty()) {
            Toast.makeText(requireContext(), "آهنگی برای انتخاب موجود نیست.", Toast.LENGTH_SHORT).show();
            return;
        }

        Context ctx = requireContext();
        boolean multiSelect = getSelectedPlaybackMode() == ScheduleRule.PlaybackMode.SELECTED_SONGS;

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        EditText search = new EditText(ctx);
        search.setHint("جستجوی آهنگ یا خواننده...");
        search.setSingleLine(true);

        ListView listView = new ListView(ctx);
        List<Song> filtered = new ArrayList<>(allSongs);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                ctx,
                android.R.layout.simple_list_item_1,
                buildSongLabels(filtered)
        );
        listView.setAdapter(adapter);

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx)
                .setTitle(multiSelect ? "انتخاب چند آهنگ (لمس برای افزودن/حذف)" : "انتخاب آهنگ زمان‌بندی")
                .setView(root)
                .setNegativeButton("بستن", null);

        if (multiSelect) {
            builder.setPositiveButton("تایید", (d, w) -> updateSongsLabel());
        }

        AlertDialog dialog = builder.create();

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void afterTextChanged(Editable s) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                filtered.clear();
                for (Song song : allSongs) {
                    String t = song.getTitle() != null ? song.getTitle().toLowerCase(Locale.ROOT) : "";
                    String a = song.getArtist() != null ? song.getArtist().toLowerCase(Locale.ROOT) : "";
                    if (q.isEmpty() || t.contains(q) || a.contains(q)) {
                        filtered.add(song);
                    }
                }
                adapter.clear();
                adapter.addAll(buildSongLabels(filtered));
                adapter.notifyDataSetChanged();
            }
        });

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= filtered.size()) return;
            Song picked = filtered.get(position);
            long songId = picked.getId();

            if (multiSelect) {
                if (selectedSongIds.contains(songId)) {
                    selectedSongIds.remove(songId);
                    Toast.makeText(ctx, "حذف شد: " + picked.getTitle(), Toast.LENGTH_SHORT).show();
                } else {
                    selectedSongIds.add(songId);
                    Toast.makeText(ctx, "اضافه شد: " + picked.getTitle(), Toast.LENGTH_SHORT).show();
                }
                updateSongsLabel();
            } else {
                selectedSongIds.clear();
                selectedSongIds.add(songId);
                updateSongsLabel();
                dialog.dismiss();
            }
        });

        LinearLayout.LayoutParams lvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (320 * getResources().getDisplayMetrics().density)
        );
        root.addView(search);
        root.addView(listView, lvLp);
        dialog.show();
    }

    @NonNull
    private List<String> buildSongLabels(@NonNull List<Song> list) {
        List<String> labels = new ArrayList<>(list.size());
        for (Song s : list) {
            boolean checked = selectedSongIds.contains(s.getId());
            String prefix = checked ? "[✓] " : "";
            labels.add(prefix + s.getTitle() + " — " + s.getArtist());
        }
        return labels;
    }

    private void createAndSaveRule() {
        ScheduleRule.RecurrenceType recurrence = getSelectedRecurrenceType();
        ScheduleRule.PlaybackMode mode = getSelectedPlaybackMode();
        String id = UUID.randomUUID().toString();

        ScheduleRule rule;
        try {
            if (recurrence == ScheduleRule.RecurrenceType.ONE_TIME) {
                rule = endHour < 0
                        ? ScheduleRule.oneTime(id, selectedYear, selectedMonth, selectedDay,
                        selectedHour, selectedMinute, mode, new ArrayList<>(selectedSongIds))
                        : ScheduleRule.oneTimeWithEnd(id, selectedYear, selectedMonth, selectedDay,
                        selectedHour, selectedMinute, endHour, endMinute, mode,
                        new ArrayList<>(selectedSongIds));
            } else if (recurrence == ScheduleRule.RecurrenceType.DAILY) {
                rule = endHour < 0
                        ? ScheduleRule.daily(id, selectedHour, selectedMinute, mode,
                        new ArrayList<>(selectedSongIds))
                        : ScheduleRule.dailyWithEnd(id, selectedHour, selectedMinute,
                        endHour, endMinute, mode, new ArrayList<>(selectedSongIds));
            } else {
                List<Integer> weekdays = selectedDayValues();
                if (weekdays.isEmpty()) {
                    Toast.makeText(requireContext(), "حداقل یک روز را انتخاب کنید.", Toast.LENGTH_SHORT).show();
                    return;
                }
                rule = endHour < 0
                        ? ScheduleRule.weekly(id, selectedHour, selectedMinute, weekdays, mode,
                        new ArrayList<>(selectedSongIds))
                        : ScheduleRule.weeklyWithEnd(id, selectedHour, selectedMinute,
                        endHour, endMinute, weekdays, mode, new ArrayList<>(selectedSongIds));
            }
        } catch (IllegalArgumentException e) {
            Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
            return;
        }

        if (new ScheduleManager().getNextTriggerAtMillis(rule, System.currentTimeMillis())
                == ScheduleManager.NO_TRIGGER) {
            Toast.makeText(requireContext(), "این زمان گذشته است.", Toast.LENGTH_SHORT).show();
            return;
        }

        List<ScheduleRule> rules = new ArrayList<>(scheduleStorage.loadRules());
        rules.add(0, rule);
        scheduleStorage.saveRules(rules);

        boolean scheduled = alarmScheduler.scheduleNext();
        updatePermissionStatus();
        renderRulesList();

        if (!scheduled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Toast.makeText(
                    requireContext(),
                    "قانون ذخیره شد؛ مجوز Exact Alarm را از تنظیمات فعال کنید.",
                    Toast.LENGTH_LONG
            ).show();
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM));
            } catch (RuntimeException ignored) {
            }
        } else {
            Toast.makeText(requireContext(), "قانون زمان‌بندی ثبت شد.", Toast.LENGTH_SHORT).show();
        }
    }

    private void renderRulesList() {
        rulesContainer.removeAllViews();
        List<ScheduleRule> rules = scheduleStorage.loadRules();

        if (rules.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("هنوز قانونی ثبت نشده است.");
            empty.setTextColor(Color.parseColor("#94A3B8"));
            empty.setTextSize(13f);
            rulesContainer.addView(empty);
            return;
        }

        for (ScheduleRule rule : rules) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_song_item);
            row.setPadding(24, 18, 24, 18);

            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            rowParams.topMargin = 10;
            row.setLayoutParams(rowParams);

            TextView info = new TextView(requireContext());
            String timeText = String.format(Locale.US, "%02d:%02d", rule.getHour(), rule.getMinute());
            String summary = timeText + " • " + rule.getRecurrenceType().name() + " • " + rule.getPlaybackMode().name();
            if (rule.getRecurrenceType() == ScheduleRule.RecurrenceType.ONE_TIME) {
                summary += String.format(Locale.US, " (%04d/%02d/%02d)", rule.getYear(), rule.getMonth(), rule.getDayOfMonth());
            }
            if (rule.getRecurrenceType() == ScheduleRule.RecurrenceType.WEEKLY) {
                summary += "\n" + dayNames(rule.getDaysOfWeek());
            }
            if (rule.hasEndTime()) {
                summary += String.format(Locale.US, "\nپایان: %02d:%02d", rule.getEndHour(), rule.getEndMinute());
            }
            info.setText(summary);
            info.setTextColor(Color.parseColor("#FFFFFF"));
            info.setTextSize(12f);

            MaterialSwitch toggle = new MaterialSwitch(requireContext());
            toggle.setChecked(rule.isEnabled());
            toggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
                rule.setEnabled(isChecked);
                scheduleStorage.saveRules(rules);
                alarmScheduler.scheduleNext();
            });

            Button deleteBtn = new Button(requireContext());
            deleteBtn.setText("🗑 حذف");
            deleteBtn.setBackgroundResource(R.drawable.bg_neon_delete);
            deleteBtn.setTextSize(11f);
            deleteBtn.setOnClickListener(v -> {
                rules.remove(rule);
                scheduleStorage.saveRules(rules);
                alarmScheduler.scheduleNext();
                renderRulesList();
            });

            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(toggle);
            row.addView(deleteBtn);
            rulesContainer.addView(row);
        }
    }

    private ScheduleRule.RecurrenceType getSelectedRecurrenceType() {
        int pos = recurrenceSpinner.getSelectedItemPosition();
        if (pos == 1) return ScheduleRule.RecurrenceType.DAILY;
        if (pos == 2) return ScheduleRule.RecurrenceType.WEEKLY;
        return ScheduleRule.RecurrenceType.ONE_TIME;
    }

    private ScheduleRule.PlaybackMode getSelectedPlaybackMode() {
        int pos = playbackModeSpinner.getSelectedItemPosition();
        if (pos == 1) return ScheduleRule.PlaybackMode.SELECTED_SONGS;
        if (pos == 2) return ScheduleRule.PlaybackMode.RANDOM_FROM_LIBRARY;
        return ScheduleRule.PlaybackMode.SINGLE_SONG;
    }

    private void updateDateTimeLabels() {
        pickTimeButton.setText(String.format(Locale.US, "ساعت: %02d:%02d", selectedHour, selectedMinute));
        pickDateButton.setText(String.format(Locale.US, "تاریخ: %04d/%02d/%02d", selectedYear, selectedMonth, selectedDay));
    }

    private void updateSongsLabel() {
        pickSongsButton.setText("انتخاب آهنگ‌ها (" + selectedSongIds.size() + " انتخاب شده)");
    }

    private void updatePermissionStatus() {
        boolean canExact = alarmScheduler.canScheduleExactAlarms();
        alarmPermissionText.setText(
                canExact
                        ? "وضعیت آلارم دقیق: فعال"
                        : "وضعیت آلارم دقیق: نیاز به مجوز در تنظیمات"
        );
    }
}