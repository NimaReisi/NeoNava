
package com.example.neonava;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public class ScheduleManager {

    public static final long NO_TRIGGER = -1L;

    // --------------------------------------------------
    // Schedule decision
    // --------------------------------------------------

    public static final class ScheduleDecision {

        @NonNull
        private final ScheduleRule matchedRule;

        @NonNull
        private final List<Song> songsToPlay;

        private final int startIndex;

        public ScheduleDecision(
                @NonNull ScheduleRule matchedRule,
                @NonNull List<Song> songsToPlay,
                int startIndex
        ) {

            if (matchedRule == null ||
                    songsToPlay == null ||
                    songsToPlay.isEmpty()) {

                throw new IllegalArgumentException(
                        "Invalid schedule decision."
                );
            }

            if (startIndex < 0 ||
                    startIndex >= songsToPlay.size()) {

                throw new IllegalArgumentException(
                        "Invalid start index."
                );
            }

            this.matchedRule = matchedRule;

            this.songsToPlay = Collections.unmodifiableList(
                    new ArrayList<>(songsToPlay)
            );

            this.startIndex = startIndex;
        }

        @NonNull
        public ScheduleRule getMatchedRule() {
            return matchedRule;
        }

        @NonNull
        public List<Song> getSongsToPlay() {
            return songsToPlay;
        }

        public int getStartIndex() {
            return startIndex;
        }
    }

    // --------------------------------------------------
    // Properties
    // --------------------------------------------------

    private final List<ScheduleRule> rules =
            new ArrayList<>();

    private final Random random;

    public ScheduleManager() {
        this(new Random());
    }

    public ScheduleManager(@NonNull Random random) {

        if (random == null) {
            throw new IllegalArgumentException(
                    "Random cannot be null."
            );
        }

        this.random = random;
    }

    // --------------------------------------------------
    // Rule management
    // --------------------------------------------------

    public void setRules(
            @Nullable List<ScheduleRule> newRules
    ) {

        List<ScheduleRule> validated =
                new ArrayList<>();

        Set<String> ids = new HashSet<>();

        if (newRules != null) {

            for (ScheduleRule rule : newRules) {

                if (rule == null) {
                    continue;
                }

                if (!ids.add(rule.getId())) {

                    throw new IllegalArgumentException(
                            "Duplicate schedule ID: " + rule.getId()
                    );
                }

                validated.add(rule);
            }
        }

        // جایگزینی تنها پس از اعتبارسنجی کامل
        rules.clear();

        rules.addAll(validated);
    }

    public void addRule(@NonNull ScheduleRule rule) {

        if (rule == null) {
            throw new IllegalArgumentException(
                    "Schedule rule cannot be null."
            );
        }

        if (findRuleById(rule.getId()) != null) {

            throw new IllegalArgumentException(
                    "Schedule ID already exists: " + rule.getId()
            );
        }

        rules.add(rule);
    }

    public void removeRule(@NonNull String ruleId) {

        if (ruleId == null || ruleId.trim().isEmpty()) {
            return;
        }

        rules.removeIf(
                rule -> ruleId.equals(rule.getId())
        );
    }

    @Nullable
    public ScheduleRule findRuleById(@NonNull String ruleId) {

        for (ScheduleRule rule : rules) {

            if (rule.getId().equals(ruleId)) {
                return rule;
            }
        }

        return null;
    }

    @NonNull
    public List<ScheduleRule> getRules() {

        return Collections.unmodifiableList(
                new ArrayList<>(rules)
        );
    }

    // --------------------------------------------------
    // Calculate next execution time
    // --------------------------------------------------

    public long getNextTriggerAtMillis(
            @NonNull ScheduleRule rule,
            long nowMillis
    ) {

        if (rule == null || !rule.isEnabled()) {
            return NO_TRIGGER;
        }

        Calendar now = Calendar.getInstance();

        now.setTimeInMillis(nowMillis);

        switch (rule.getRecurrenceType()) {

            case ONE_TIME:

                return calculateOneTime(rule, now);

            case DAILY:

                return calculateDaily(rule, now);

            case WEEKLY:

                return calculateWeekly(rule, now);

            default:

                return NO_TRIGGER;
        }
    }

    private long calculateOneTime(
            @NonNull ScheduleRule rule,
            @NonNull Calendar now
    ) {

        Calendar candidate = (Calendar) now.clone();

        candidate.clear();

        candidate.set(
                rule.getYear(),
                rule.getMonth() - 1,
                rule.getDayOfMonth(),
                rule.getHour(),
                rule.getMinute(),
                0
        );

        candidate.set(Calendar.MILLISECOND, 0);

        long triggerTime = candidate.getTimeInMillis();

        return triggerTime > now.getTimeInMillis()
                ? triggerTime
                : NO_TRIGGER;
    }

    private long calculateDaily(
            @NonNull ScheduleRule rule,
            @NonNull Calendar now
    ) {

        Calendar candidate = (Calendar) now.clone();

        setTimeOfDay(candidate, rule);

        // اگر ساعت امروز گذشته باشد، نوبت فردا است.
        if (candidate.getTimeInMillis() <= now.getTimeInMillis()) {

            candidate.add(Calendar.DAY_OF_MONTH, 1);
        }

        return candidate.getTimeInMillis();
    }

    private long calculateWeekly(
            @NonNull ScheduleRule rule,
            @NonNull Calendar now
    ) {

        // بررسی امروز و شش روز آینده
        for (int offset = 0; offset <= 7; offset++) {

            Calendar candidate = (Calendar) now.clone();

            candidate.set(Calendar.HOUR_OF_DAY, 0);
            candidate.set(Calendar.MINUTE, 0);
            candidate.set(Calendar.SECOND, 0);
            candidate.set(Calendar.MILLISECOND, 0);

            candidate.add(
                    Calendar.DAY_OF_MONTH,
                    offset
            );

            setTimeOfDay(candidate, rule);

            if (rule.matchesDate(candidate) &&
                    candidate.getTimeInMillis() > now.getTimeInMillis()) {

                return candidate.getTimeInMillis();
            }
        }

        return NO_TRIGGER;
    }

    private void setTimeOfDay(
            @NonNull Calendar calendar,
            @NonNull ScheduleRule rule
    ) {

        calendar.set(Calendar.HOUR_OF_DAY, rule.getHour());
        calendar.set(Calendar.MINUTE, rule.getMinute());
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
    }

    // --------------------------------------------------
    // Match rule at scheduled time
    // --------------------------------------------------

    @Nullable
    public ScheduleRule findHighestPriorityRuleAt(
            long scheduledAtMillis
    ) {

        Calendar scheduledTime = Calendar.getInstance();

        scheduledTime.setTimeInMillis(scheduledAtMillis);

        // اولویت با اولین قانون ثبت‌شده است.
        // اگر چند قانون هم‌زمان باشند، فقط همین قانون اجرا می‌شود.
        for (ScheduleRule rule : rules) {

            if (rule.matchesDateTime(scheduledTime)) {
                return rule;
            }
        }

        return null;
    }

    // --------------------------------------------------
    // Resolve playback
    // --------------------------------------------------

    @Nullable
    public ScheduleDecision resolvePlayback(
            @NonNull ScheduleRule rule,
            @NonNull List<Song> librarySongs
    ) {

        if (rule == null ||
                librarySongs == null ||
                librarySongs.isEmpty() ||
                !rule.isEnabled()) {
            return null;
        }

        Map<Long, Song> songById =
                indexSongsById(librarySongs);

        switch (rule.getPlaybackMode()) {

            case SINGLE_SONG:

                return resolveSingleSong(rule, songById);

            case SELECTED_SONGS:

                return resolveSelectedSongs(rule, songById);

            case RANDOM_FROM_LIBRARY:

                return resolveRandomSongs(rule, librarySongs);

            default:

                return null;
        }
    }

    // --------------------------------------------------
    // Single song
    // --------------------------------------------------

    @Nullable
    private ScheduleDecision resolveSingleSong(
            @NonNull ScheduleRule rule,
            @NonNull Map<Long, Song> songById
    ) {

        List<Long> ids = rule.getTargetSongIds();

        if (ids.isEmpty()) {
            return null;
        }

        Song target = songById.get(ids.get(0));

        if (target == null) {
            return null;
        }

        List<Song> result = new ArrayList<>();

        result.add(target);

        return new ScheduleDecision(rule, result, 0);
    }

    // --------------------------------------------------
    // Selected songs
    // --------------------------------------------------

    @Nullable
    private ScheduleDecision resolveSelectedSongs(
            @NonNull ScheduleRule rule,
            @NonNull Map<Long, Song> songById
    ) {

        List<Song> selected = new ArrayList<>();

        for (Long songId : rule.getTargetSongIds()) {

            Song song = songById.get(songId);

            if (song != null) {
                selected.add(song);
            }
        }

        if (selected.isEmpty()) {
            return null;
        }

        return new ScheduleDecision(
                rule,
                selected,
                0
        );
    }

    // --------------------------------------------------
    // Random library
    // --------------------------------------------------

    @Nullable
    private ScheduleDecision resolveRandomSongs(
            @NonNull ScheduleRule rule,
            @NonNull List<Song> librarySongs
    ) {

        List<Song> shuffledCopy =
                new ArrayList<>();

        for (Song song : librarySongs) {

            if (song != null) {
                shuffledCopy.add(song);
            }
        }

        if (shuffledCopy.isEmpty()) {
            return null;
        }

        Collections.shuffle(shuffledCopy, random);

        int startIndex =
                random.nextInt(shuffledCopy.size());

        return new ScheduleDecision(
                rule,
                shuffledCopy,
                startIndex
        );
    }

    // --------------------------------------------------
    // Song indexing
    // --------------------------------------------------

    @NonNull
    private static Map<Long, Song> indexSongsById(
            @NonNull List<Song> songs
    ) {

        Map<Long, Song> map =
                new HashMap<>(songs.size());

        for (Song song : songs) {

            if (song != null &&
                    !map.containsKey(song.getId())) {

                map.put(song.getId(), song);
            }
        }

        return map;
    }

    // --------------------------------------------------
    // Time helpers
    // --------------------------------------------------

    public static int toMinutesFromMidnight(
            int hour,
            int minute
    ) {

        if (hour < 0 || hour > 23 ||
                minute < 0 || minute > 59) {

            throw new IllegalArgumentException("Invalid time.");
        }

        return hour * 60 + minute;
    }

    public static int currentMinuteOfDay(
            @NonNull Calendar calendar
    ) {

        return toMinutesFromMidnight(
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE)
        );
    }
}
