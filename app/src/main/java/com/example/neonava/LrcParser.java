package com.example.neonava;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LrcParser {

    // الگوی تشخیص برچسب زمانی مثل [01:23.45] یا [01:23.456] یا [01:23:45]
    private static final Pattern TIMESTAMP_PATTERN =
            Pattern.compile("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]");

    // الگوی تشخیص تگ‌های متادیتای فایل LRC مثل [ti:Song] یا [ar:Artist]
    private static final Pattern METADATA_TAG_PATTERN =
            Pattern.compile("^\\s*\\[(ti|ar|al|by|offset|re|ve):.*]\\s*$", Pattern.CASE_INSENSITIVE);

    private LrcParser() {
        // کلاس کمکی است؛ نیازی به ساخت نمونه نیست
    }

    @NonNull
    public static List<LyricsEntry> parse(@Nullable String rawLrc) {
        List<LyricsEntry> result = new ArrayList<>();
        if (rawLrc == null || rawLrc.trim().isEmpty()) {
            return result;
        }

        // یکسان‌سازی پایان خط‌های ویندوز/لینوکس/مک
        String normalized = rawLrc.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n");

        for (String line : lines) {
            String trimmedLine = line.trim();
            if (trimmedLine.isEmpty()) {
                continue;
            }

            // رد کردن خطوط متادیتای LRC تا وارد متن شعر نشوند
            if (METADATA_TAG_PATTERN.matcher(trimmedLine).matches()) {
                continue;
            }

            Matcher matcher = TIMESTAMP_PATTERN.matcher(trimmedLine);
            List<Long> timestampsMs = new ArrayList<>();
            int lastMatchEnd = 0;

            // جمع‌آوری همه زمان‌های این خط (مثلاً [00:12.00][00:45.00])
            while (matcher.find()) {
                long timestampMs = toMillis(
                        matcher.group(1),
                        matcher.group(2),
                        matcher.group(3)
                );
                timestampsMs.add(timestampMs);
                lastMatchEnd = matcher.end();
            }

            // استخراج متن باقی‌مانده بعد از آخرین برچسب زمانی
            String lyricText = trimmedLine.substring(lastMatchEnd).trim();
            if (lyricText.isEmpty()) {
                continue;
            }

            if (timestampsMs.isEmpty()) {
                // اگر خط اصلاً زمان نداشت، به‌عنوان خط ساده ثبت می‌شود
                result.add(LyricsEntry.plainLine(lyricText));
            } else {
                for (Long ts : timestampsMs) {
                    result.add(new LyricsEntry(ts, lyricText));
                }
            }
        }

        // در فایل زمان‌دار، خط‌های بدون زمان (مثل [length:..]) حذف می‌شوند تا همگام‌سازی خاموش نشود
        for (LyricsEntry entry : result) {
            if (entry.isTimed()) {
                result.removeIf(e -> !e.isTimed());
                break;
            }
        }

        // مرتب‌سازی صعودی بر اساس زمان شروع هر خط
        Collections.sort(result, Comparator.comparingLong(LyricsEntry::getTimestampMs));
        return result;
    }

    private static long toMillis(
            @Nullable String minutesStr,
            @Nullable String secondsStr,
            @Nullable String fractionStr
    ) {
        long minutes = minutesStr != null ? Long.parseLong(minutesStr) : 0L;
        long seconds = secondsStr != null ? Long.parseLong(secondsStr) : 0L;

        long millis = 0L;
        if (fractionStr != null && !fractionStr.isEmpty()) {
            if (fractionStr.length() == 1) {
                millis = Long.parseLong(fractionStr) * 100L;
            } else if (fractionStr.length() == 2) {
                millis = Long.parseLong(fractionStr) * 10L;
            } else {
                millis = Long.parseLong(fractionStr.substring(0, 3));
            }
        }

        return (minutes * 60_000L) + (seconds * 1_000L) + millis;
    }

    // برگرداندن ایندکس آخرین خط زمان‌دار که timestampMs آن <= positionMs است؛
// اگر لیست خالی باشد یا متن غیرزمان‌بندی (LRC ساده) باشد، -1 برمی‌گرداند.
    public static int findActiveLineIndex(@NonNull List<LyricsEntry> entries, long positionMs) {
        if (entries.isEmpty()) {
            return -1;
        }

        // اگر هیچ خطی زمان‌بندی ندارد، همگام‌سازی زمانی معنا ندارد
        if (!entries.get(0).isTimed()) {
            return -1;
        }

        long safePosition = Math.max(0L, positionMs);
        int low = 0;
        int high = entries.size() - 1;
        int activeIndex = -1;

        while (low <= high) {
            int mid = low + ((high - low) / 2);
            LyricsEntry entry = entries.get(mid);

            if (!entry.isTimed()) {
                high = mid - 1;
                continue;
            }

            if (entry.getTimestampMs() <= safePosition) {
                activeIndex = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }

        return activeIndex;
    }

}