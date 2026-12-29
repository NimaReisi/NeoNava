package com.example.neonava;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;

public class MusicRepository {

    private static final long MIN_DURATION_MS = 15_000L;

    private final Context appContext;
    private final ContentResolver contentResolver;

    public static class MissingAudioPermissionException extends SecurityException {
        public MissingAudioPermissionException(String message, Throwable cause) {
            super(message);
            if (cause != null) {
                initCause(cause);
            }
        }
    }

    public MusicRepository(Context context) {
        this.appContext = context.getApplicationContext();
        this.contentResolver = this.appContext.getContentResolver();
    }

    public List<Song> loadAllSongs() {
        if (!PermissionHelper.hasAudioReadPermission(appContext)) {
            throw new MissingAudioPermissionException(
                    "مجوز خواندن فایل‌های صوتی صادر نشده است.",
                    null
            );
        }

        List<Song> songs = new ArrayList<>();

        Uri collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        String[] projection = new String[]{
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.ALBUM_ID
        };

        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0 AND "
                + MediaStore.Audio.Media.DURATION + " >= ?";
        String[] selectionArgs = new String[]{String.valueOf(MIN_DURATION_MS)};
        String sortOrder = MediaStore.Audio.Media.TITLE + " ASC";

        try (Cursor cursor = contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
        )) {
            if (cursor == null) {
                return songs;
            }

            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
            int titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
            int artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
            int albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM);
            int durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
            int albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID);

            MetadataOverrides overrides = new MetadataOverrides(appContext);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                String title = cursor.getString(titleCol);
                String artist = cursor.getString(artistCol);
                String album = cursor.getString(albumCol);
                long durationMs = cursor.getLong(durationCol);
                long albumId = cursor.getLong(albumIdCol);

                Uri contentUri = ContentUris.withAppendedId(collection, id);

                String safeTitle = (title == null || title.trim().isEmpty()) ? "Unknown Title" : title.trim();
                String safeArtist = (artist == null || artist.trim().isEmpty() || "<unknown>".equalsIgnoreCase(artist.trim()))
                        ? "Unknown Artist" : artist.trim();
                String safeAlbum = (album == null || album.trim().isEmpty()) ? "Unknown Album" : album.trim();

                safeTitle = overrides.get(id, "title", safeTitle);
                safeArtist = overrides.get(id, "artist", safeArtist);
                safeAlbum = overrides.get(id, "album", safeAlbum);

                songs.add(new Song(id, safeTitle, safeArtist, safeAlbum, durationMs, contentUri, albumId));
            }
        } catch (SecurityException e) {
            throw new MissingAudioPermissionException(
                    "دسترسی به MediaStore به دلیل نبود مجوز رد شد.",
                    e
            );
        }

        return songs;
    }
}