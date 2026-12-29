package com.example.neonava;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

// ویرایش‌های کاربر داخل خود اپ نگه داشته می‌شود، چون اندروید ۱۱ به بالا
// تغییر مستقیم عنوان و خواننده در MediaStore را نادیده می‌گیرد.
public final class MetadataOverrides {

    private final SharedPreferences prefs;

    public MetadataOverrides(@NonNull Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences("metadata_overrides", Context.MODE_PRIVATE);
    }

    public void save(long songId, @NonNull String title, @NonNull String artist, @NonNull String album) {
        try {
            JSONObject json = new JSONObject();
            json.put("title", title);
            json.put("artist", artist);
            json.put("album", album);
            prefs.edit().putString(String.valueOf(songId), json.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public void remove(long songId) {
        prefs.edit().remove(String.valueOf(songId)).apply();
    }

    @NonNull
    public String get(long songId, @NonNull String key, @NonNull String fallback) {
        String raw = prefs.getString(String.valueOf(songId), null);
        if (raw == null) return fallback;
        try {
            String value = new JSONObject(raw).optString(key, "");
            return value.isEmpty() ? fallback : value;
        } catch (JSONException e) {
            return fallback;
        }
    }
}