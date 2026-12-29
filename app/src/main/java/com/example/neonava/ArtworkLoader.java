package com.example.neonava;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ArtworkLoader {

    private static final int CACHE_SIZE_KB = 16 * 1024; // 16 MB کش سبک
    private static final int MAX_COVER_SIZE = 512;
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2);

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(CACHE_SIZE_KB) {
        @Override
        protected int sizeOf(@NonNull String key, @NonNull Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private ArtworkLoader() {
    }

    public static void loadInto(
            @NonNull Context context,
            @NonNull Song song,
            long albumId,
            @NonNull ImageView target
    ) {
        String cacheKey = song.getId() + "_" + albumId;
        target.setTag(cacheKey);

        Bitmap cached = CACHE.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            return;
        }

        target.setImageResource(R.drawable.bg_album_placeholder);
        Context appContext = context.getApplicationContext();

        EXECUTOR.execute(() -> {
            Bitmap bitmap = decodeCustomCover(appContext, song.getId());
            if (bitmap == null && albumId > 0) {
                bitmap = decodeAlbumArt(appContext.getContentResolver(), albumId);
            }
            if (bitmap != null && !bitmap.isRecycled()) {
                CACHE.put(cacheKey, bitmap);
            }
            Bitmap finalBitmap = bitmap;
            target.post(() -> {
                if (!cacheKey.equals(target.getTag())) {
                    return;
                }
                if (finalBitmap != null && !finalBitmap.isRecycled()) {
                    target.setImageBitmap(finalBitmap);
                } else {
                    target.setImageResource(R.drawable.bg_album_placeholder);
                }
            });
        });
    }

    @Nullable
    public static Bitmap getCached(@NonNull Song song) {
        return CACHE.get(song.getId() + "_" + song.getAlbumId());
    }

    public static void preload(@NonNull Context context, @NonNull Song song, @NonNull Runnable onLoaded) {
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            Bitmap bitmap = decodeCustomCover(appContext, song.getId());
            if (bitmap == null && song.getAlbumId() > 0) {
                bitmap = decodeAlbumArt(appContext.getContentResolver(), song.getAlbumId());
            }
            if (bitmap != null) {
                CACHE.put(song.getId() + "_" + song.getAlbumId(), bitmap);
                onLoaded.run();
            }
        });
    }

    public static boolean saveCustomCover(@NonNull Context context, long songId, @NonNull Uri sourceUri) {
        Context appContext = context.getApplicationContext();
        File dir = new File(appContext.getFilesDir(), "covers");
        if (!dir.exists() && !dir.mkdirs()) {
            return false;
        }
        File outFile = new File(dir, songId + ".jpg");

        Bitmap decoded = null;
        Bitmap scaled = null;
        try (InputStream in = appContext.getContentResolver().openInputStream(sourceUri)) {
            if (in == null) return false;
            decoded = BitmapFactory.decodeStream(in);
            if (decoded == null) return false;

            scaled = Bitmap.createScaledBitmap(decoded, MAX_COVER_SIZE, MAX_COVER_SIZE, true);
            if (scaled != decoded && !decoded.isRecycled()) {
                decoded.recycle();
                decoded = null;
            }

            try (FileOutputStream out = new FileOutputStream(outFile)) {
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out);
                out.flush();
            }
            evictSongCache(songId);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        } finally {
            if (scaled != null && !scaled.isRecycled()) {
                scaled.recycle();
            }
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
        }
    }

    public static void evictSongCache(long songId) {
        String prefix = songId + "_";
        for (String key : CACHE.snapshot().keySet()) {
            if (key.startsWith(prefix)) {
                CACHE.remove(key);
            }
        }
    }

    @Nullable
    private static Bitmap decodeCustomCover(@NonNull Context context, long songId) {
        File file = new File(new File(context.getFilesDir(), "covers"), songId + ".jpg");
        if (!file.exists()) return null;
        return BitmapFactory.decodeFile(file.getAbsolutePath());
    }

    @Nullable
    private static Bitmap decodeAlbumArt(@NonNull ContentResolver resolver, long albumId) {
        Uri albumArtUri = ContentUris.withAppendedId(
                Uri.parse("content://media/external/audio/albumart"),
                albumId
        );
        try (InputStream in = resolver.openInputStream(albumArtUri)) {
            if (in == null) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 2;
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
