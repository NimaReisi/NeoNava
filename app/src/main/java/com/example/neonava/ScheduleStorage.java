package com.example.neonava;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ScheduleStorage {

    private static final String PREFS_NAME = "schedule_storage";
    private static final String KEY_RULES = "schedule_rules";

    private final SharedPreferences preferences;

    public ScheduleStorage(@NonNull Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public boolean saveRules(@Nullable List<ScheduleRule> rules) {
        JSONArray jsonRules = new JSONArray();

        try {
            if (rules != null) {
                for (ScheduleRule rule : rules) {
                    if (rule == null) continue;

                    JSONObject jsonRule = new JSONObject();
                    jsonRule.put("id", rule.getId());
                    jsonRule.put("hour", rule.getHour());
                    jsonRule.put("minute", rule.getMinute());
                    jsonRule.put("endHour", rule.hasEndTime() ? rule.getEndHour() : -1);
                    jsonRule.put("endMinute", rule.hasEndTime() ? rule.getEndMinute() : -1);
                    jsonRule.put("recurrenceType", rule.getRecurrenceType().name());
                    jsonRule.put("playbackMode", rule.getPlaybackMode().name());
                    jsonRule.put("year", rule.getYear());
                    jsonRule.put("month", rule.getMonth());
                    jsonRule.put("day", rule.getDayOfMonth());
                    jsonRule.put("enabled", rule.isEnabled());

                    JSONArray daysArray = new JSONArray();
                    for (Integer day : rule.getDaysOfWeek()) {
                        daysArray.put(day);
                    }
                    jsonRule.put("daysOfWeek", daysArray);

                    JSONArray songsArray = new JSONArray();
                    for (Long songId : rule.getTargetSongIds()) {
                        songsArray.put(songId);
                    }
                    jsonRule.put("songIds", songsArray);

                    jsonRules.put(jsonRule);
                }
            }
        } catch (JSONException e) {
            return false;
        }

        preferences.edit()
                .putString(KEY_RULES, jsonRules.toString())
                .apply();
        return true;
    }

    @NonNull
    public List<ScheduleRule> loadRules() {
        List<ScheduleRule> rules = new ArrayList<>();

        String encoded = preferences.getString(KEY_RULES, "[]");
        if (encoded == null || encoded.trim().isEmpty()) {
            return rules;
        }

        JSONArray jsonRules;
        try {
            jsonRules = new JSONArray(encoded);
        } catch (JSONException e) {
            return rules;
        }

        Set<String> usedIds = new HashSet<>();
        for (int i = 0; i < jsonRules.length(); i++) {
            try {
                JSONObject jsonRule = jsonRules.getJSONObject(i);
                ScheduleRule rule = decodeRule(jsonRule);
                if (rule != null && usedIds.add(rule.getId())) {
                    rules.add(rule);
                }
            } catch (JSONException | IllegalArgumentException ignored) {
                // قانون خراب یا نامعتبر نادیده گرفته می‌شود.
            }
        }
        return rules;
    }

    @Nullable
    private ScheduleRule decodeRule(@NonNull JSONObject json) throws JSONException {
        String id = json.getString("id");
        int hour = json.getInt("hour");
        int minute = json.getInt("minute");
        int endHour = json.optInt("endHour", -1);
        int endMinute = json.optInt("endMinute", -1);
        boolean hasEndTime = endHour >= 0 && endMinute >= 0;

        ScheduleRule.RecurrenceType recurrenceType =
                ScheduleRule.RecurrenceType.valueOf(json.getString("recurrenceType"));
        ScheduleRule.PlaybackMode playbackMode =
                ScheduleRule.PlaybackMode.valueOf(json.getString("playbackMode"));
        List<Long> songIds = readLongArray(json.optJSONArray("songIds"));

        ScheduleRule rule;
        switch (recurrenceType) {
            case ONE_TIME:
                int year = json.getInt("year");
                int month = json.getInt("month");
                int day = json.getInt("day");
                rule = hasEndTime
                        ? ScheduleRule.oneTimeWithEnd(id, year, month, day, hour, minute, endHour, endMinute, playbackMode, songIds)
                        : ScheduleRule.oneTime(id, year, month, day, hour, minute, playbackMode, songIds);
                break;

            case DAILY:
                rule = hasEndTime
                        ? ScheduleRule.dailyWithEnd(id, hour, minute, endHour, endMinute, playbackMode, songIds)
                        : ScheduleRule.daily(id, hour, minute, playbackMode, songIds);
                break;

            case WEEKLY:
                List<Integer> days = readIntegerArray(json.optJSONArray("daysOfWeek"));
                rule = hasEndTime
                        ? ScheduleRule.weeklyWithEnd(id, hour, minute, endHour, endMinute, days, playbackMode, songIds)
                        : ScheduleRule.weekly(id, hour, minute, days, playbackMode, songIds);
                break;

            default:
                return null;
        }

        rule.setEnabled(json.optBoolean("enabled", true));
        return rule;
    }

    @NonNull
    private List<Long> readLongArray(@Nullable JSONArray array) throws JSONException {
        List<Long> result = new ArrayList<>();
        if (array == null) return result;
        for (int i = 0; i < array.length(); i++) {
            result.add(array.getLong(i));
        }
        return result;
    }

    @NonNull
    private List<Integer> readIntegerArray(@Nullable JSONArray array) throws JSONException {
        List<Integer> result = new ArrayList<>();
        if (array == null) return result;
        for (int i = 0; i < array.length(); i++) {
            result.add(array.getInt(i));
        }
        return result;
    }

    public void clear() {
        preferences.edit().remove(KEY_RULES).apply();
    }
}
