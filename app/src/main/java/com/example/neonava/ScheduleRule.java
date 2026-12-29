package com.example.neonava;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

public class ScheduleRule {

    public enum PlaybackMode {
        SINGLE_SONG,
        SELECTED_SONGS,
        RANDOM_FROM_LIBRARY
    }

    public enum RecurrenceType {
        ONE_TIME,
        DAILY,
        WEEKLY
    }

    private final String id;
    private final int timeOfDayMinutes;
    private final int endTimeOfDayMinutes; // -1 = بدون ساعت پایان

    @NonNull
    private final RecurrenceType recurrenceType;

    @NonNull
    private final PlaybackMode playbackMode;

    private final int year;
    private final int month;
    private final int dayOfMonth;

    private final List<Integer> daysOfWeek;
    private final List<Long> targetSongIds;

    private boolean enabled;

    private ScheduleRule(
            @NonNull String id,
            int hour,
            int minute,
            int endHour,
            int endMinute,
            @NonNull RecurrenceType recurrenceType,
            @Nullable List<Integer> daysOfWeek,
            int year,
            int month,
            int dayOfMonth,
            @NonNull PlaybackMode playbackMode,
            @Nullable List<Long> targetSongIds,
            boolean enabled
    ) {
        if (id.trim().isEmpty()) {
            throw new IllegalArgumentException("Schedule ID cannot be empty.");
        }
        validateTime(hour, minute);

        if (endHour >= 0 || endMinute >= 0) {
            validateTime(endHour, endMinute);
            this.endTimeOfDayMinutes = endHour * 60 + endMinute;
        } else {
            this.endTimeOfDayMinutes = -1;
        }

        if (recurrenceType == null || playbackMode == null) {
            throw new IllegalArgumentException("Recurrence type and playback mode are required.");
        }

        this.id = id.trim();
        this.timeOfDayMinutes = hour * 60 + minute;
        this.recurrenceType = recurrenceType;
        this.playbackMode = playbackMode;
        this.year = year;
        this.month = month;
        this.dayOfMonth = dayOfMonth;
        this.daysOfWeek = validateWeekdays(recurrenceType, daysOfWeek);

        if (recurrenceType == RecurrenceType.ONE_TIME) {
            validateDate(year, month, dayOfMonth);
        }

        this.targetSongIds = validateSongIds(playbackMode, targetSongIds);
        this.enabled = enabled;
    }

    // --------------------------------------------------
    // Factory methods
    // --------------------------------------------------

    public static ScheduleRule oneTime(
            @NonNull String id,
            int year,
            int month,
            int day,
            int hour,
            int minute,
            @NonNull PlaybackMode mode,
            @Nullable List<Long> songIds
    ) {
        return new ScheduleRule(
                id, hour, minute, -1, -1,
                RecurrenceType.ONE_TIME, null, year, month, day, mode, songIds, true
        );
    }

    public static ScheduleRule oneTimeWithEnd(
            @NonNull String id,
            int year,
            int month,
            int day,
            int hour,
            int minute,
            int endHour,
            int endMinute,
            @NonNull PlaybackMode mode,
            @Nullable List<Long> songIds
    ) {
        return new ScheduleRule(
                id, hour, minute, endHour, endMinute,
                RecurrenceType.ONE_TIME, null, year, month, day, mode, songIds, true
        );
    }

    public static ScheduleRule daily(
            @NonNull String id,
            int hour,
            int minute,
            @NonNull PlaybackMode mode,
            @Nullable List<Long> songIds
    ) {
        return new ScheduleRule(
                id, hour, minute, -1, -1,
                RecurrenceType.DAILY, null, 0, 0, 0, mode, songIds, true
        );
    }

    public static ScheduleRule dailyWithEnd(
            @NonNull String id,
            int hour,
            int minute,
            int endHour,
            int endMinute,
            @NonNull PlaybackMode mode,
            @Nullable List<Long> songIds
    ) {
        return new ScheduleRule(
                id, hour, minute, endHour, endMinute,
                RecurrenceType.DAILY, null, 0, 0, 0, mode, songIds, true
        );
    }

    public static ScheduleRule weekly(
            @NonNull String id,
            int hour,
            int minute,
            @NonNull List<Integer> daysOfWeek,
            @NonNull PlaybackMode mode,
            @Nullable List<Long> songIds
    ) {
        return new ScheduleRule(
                id, hour, minute, -1, -1,
                RecurrenceType.WEEKLY, daysOfWeek, 0, 0, 0, mode, songIds, true
        );
    }

    public static ScheduleRule weeklyWithEnd(
            @NonNull String id,
            int hour,
            int minute,
            int endHour,
            int endMinute,
            @NonNull List<Integer> daysOfWeek,
            @NonNull PlaybackMode mode,
            @Nullable List<Long> songIds
    ) {
        return new ScheduleRule(
                id, hour, minute, endHour, endMinute,
                RecurrenceType.WEEKLY, daysOfWeek, 0, 0, 0, mode, songIds, true
        );
    }

    // --------------------------------------------------
    // Validation
    // --------------------------------------------------

    private static void validateTime(int hour, int minute) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new IllegalArgumentException("Invalid schedule time.");
        }
    }

    private static void validateDate(int year, int month, int day) {
        if (year < 1970 || month < 1 || month > 12 || day < 1 || day > 31) {
            throw new IllegalArgumentException("Invalid schedule date.");
        }
        GregorianCalendar calendar = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        calendar.setLenient(false);
        calendar.clear();
        calendar.set(year, month - 1, day, 12, 0, 0);
        try {
            calendar.getTimeInMillis();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("The selected calendar date does not exist.", e);
        }
    }

    @NonNull
    private static List<Integer> validateWeekdays(RecurrenceType type, @Nullable List<Integer> days) {
        Set<Integer> uniqueDays = new LinkedHashSet<>();
        if (days != null) {
            for (Integer day : days) {
                if (day == null || day < Calendar.SUNDAY || day > Calendar.SATURDAY) {
                    throw new IllegalArgumentException("Invalid day of week.");
                }
                uniqueDays.add(day);
            }
        }
        if (type == RecurrenceType.WEEKLY && uniqueDays.isEmpty()) {
            throw new IllegalArgumentException("A weekly schedule needs at least one weekday.");
        }
        return new ArrayList<>(uniqueDays);
    }

    @NonNull
    private static List<Long> validateSongIds(PlaybackMode mode, @Nullable List<Long> ids) {
        Set<Long> uniqueIds = new LinkedHashSet<>();
        if (ids != null) {
            for (Long songId : ids) {
                if (songId != null && songId > 0) {
                    uniqueIds.add(songId);
                }
            }
        }
        if (mode == PlaybackMode.SINGLE_SONG && uniqueIds.size() != 1) {
            throw new IllegalArgumentException("Single song mode requires exactly one song.");
        }
        if (mode == PlaybackMode.SELECTED_SONGS && uniqueIds.isEmpty()) {
            throw new IllegalArgumentException("Selected songs mode requires at least one song.");
        }
        return new ArrayList<>(uniqueIds);
    }

    // --------------------------------------------------
    // Getters
    // --------------------------------------------------

    @NonNull public String getId() { return id; }
    public int getTimeOfDayMinutes() { return timeOfDayMinutes; }
    public int getHour() { return timeOfDayMinutes / 60; }
    public int getMinute() { return timeOfDayMinutes % 60; }

    public boolean hasEndTime() { return endTimeOfDayMinutes >= 0; }
    public int getEndTimeOfDayMinutes() { return endTimeOfDayMinutes; }
    public int getEndHour() { return hasEndTime() ? endTimeOfDayMinutes / 60 : -1; }
    public int getEndMinute() { return hasEndTime() ? endTimeOfDayMinutes % 60 : -1; }

    @NonNull public RecurrenceType getRecurrenceType() { return recurrenceType; }
    @NonNull public PlaybackMode getPlaybackMode() { return playbackMode; }
    public int getYear() { return year; }
    public int getMonth() { return month; }
    public int getDayOfMonth() { return dayOfMonth; }

    @NonNull public List<Integer> getDaysOfWeek() { return Collections.unmodifiableList(daysOfWeek); }
    @NonNull public List<Long> getTargetSongIds() { return Collections.unmodifiableList(targetSongIds); }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    // --------------------------------------------------
    // Date & duration matching
    // --------------------------------------------------

    public long computeEndTimeMillis(long startTimeMillis) {
        if (!hasEndTime()) return -1L;

        Calendar startCal = Calendar.getInstance();
        startCal.setTimeInMillis(startTimeMillis);

        Calendar endCal = (Calendar) startCal.clone();
        endCal.set(Calendar.HOUR_OF_DAY, getEndHour());
        endCal.set(Calendar.MINUTE, getEndMinute());
        endCal.set(Calendar.SECOND, 0);
        endCal.set(Calendar.MILLISECOND, 0);

        if (!endCal.after(startCal)) {
            endCal.add(Calendar.DAY_OF_MONTH, 1);
        }
        return endCal.getTimeInMillis();
    }

    public boolean matchesDate(@NonNull Calendar calendar) {
        if (!enabled) return false;
        switch (recurrenceType) {
            case ONE_TIME:
                return calendar.get(Calendar.YEAR) == year
                        && calendar.get(Calendar.MONTH) + 1 == month
                        && calendar.get(Calendar.DAY_OF_MONTH) == dayOfMonth;
            case DAILY:
                return true;
            case WEEKLY:
                return daysOfWeek.contains(calendar.get(Calendar.DAY_OF_WEEK));
            default:
                return false;
        }
    }

    public boolean matchesDateTime(@NonNull Calendar calendar) {
        if (!matchesDate(calendar)) return false;
        return calendar.get(Calendar.HOUR_OF_DAY) == getHour()
                && calendar.get(Calendar.MINUTE) == getMinute();
    }
}
