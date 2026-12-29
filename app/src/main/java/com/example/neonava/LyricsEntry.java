package com.example.neonava;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class LyricsEntry {

    // زمان شروع این خط به میلی‌ثانیه؛ اگر متن ساده (غیر LRC) باشد -1 می‌ماند
    private final long timestampMs;

    // متن خودِ خط
    @NonNull
    private final String text;

    public LyricsEntry(long timestampMs, @NonNull String text) {
        this.timestampMs = Math.max(-1L, timestampMs);
        this.text = text.trim();
    }

    // سازنده کمکی برای متن ساده بدون زمان‌بندی
    public static LyricsEntry plainLine(@NonNull String text) {
        return new LyricsEntry(-1L, text);
    }

    public long getTimestampMs() {
        return timestampMs;
    }

    @NonNull
    public String getText() {
        return text;
    }

    public boolean isTimed() {
        return timestampMs >= 0L;
    }

    // ساخت متن جستجوی تمیز برای گوگل بر اساس نام آهنگ و خواننده
    @NonNull
    public static String buildGoogleSearchQuery(@Nullable String title, @Nullable String artist) {
        StringBuilder builder = new StringBuilder();

        if (title != null && !title.trim().isEmpty()) {
            builder.append(title.trim());
        }
        if (artist != null && !artist.trim().isEmpty() && !"<unknown>".equalsIgnoreCase(artist.trim())) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(artist.trim());
        }

        if (builder.length() > 0) {
            builder.append(' ');
        }
        builder.append("lyrics");
        return builder.toString();
    }

    // ساخت Uri آماده برای باز کردن مستقیم جستجوی گوگل با Intent.ACTION_VIEW
    @NonNull
    public static Uri buildGoogleSearchUri(@Nullable String title, @Nullable String artist) {
        String query = buildGoogleSearchQuery(title, artist);
        return Uri.parse("https://www.google.com/search?q=" + Uri.encode(query));
    }
}
