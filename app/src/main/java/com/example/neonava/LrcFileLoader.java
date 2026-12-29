package com.example.neonava;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

public final class LrcFileLoader {

    private LrcFileLoader() {
        // کلاس کمکی است؛ نیازی به ساخت نمونه نیست
    }

    // پیدا کردن فایل .lrc هم‌نام کنار آهنگ و پارس کردن آن به لیست LyricsEntry
    @NonNull
    public static List<LyricsEntry> loadLyricsForSong(
            @NonNull Context context,
            @NonNull Song song
    ) {
        Context appContext = context.getApplicationContext();

        // ۱. تلاش برای پیدا کردن فایل .lrc در همان پوشه فایل صوتی از طریق MediaStore
        File sidecarLrc = findSidecarLrcFile(appContext.getContentResolver(), song.getContentUri());
        if (sidecarLrc != null && sidecarLrc.exists() && sidecarLrc.canRead()) {
            String raw = readFileUtf8(sidecarLrc);
            if (raw != null && !raw.trim().isEmpty()) {
                return LrcParser.parse(raw);
            }
        }

        // ۲. مسیر جایگزین: فایل .lrc ذخیره شده در پوشه اختصاصی اپ بر اساس شناسه آهنگ
        File appLyricsFile = new File(
                new File(appContext.getFilesDir(), "lyrics"),
                song.getId() + ".lrc"
        );
        if (appLyricsFile.exists() && appLyricsFile.canRead()) {
            String raw = readFileUtf8(appLyricsFile);
            if (raw != null && !raw.trim().isEmpty()) {
                return LrcParser.parse(raw);
            }
        }

        // ۳. جستجو در پوشه‌ای که کاربر یک بار دسترسی آن را داده (اندروید ۱۱ به بالا)
        String raw = readFromLyricsFolder(appContext, song);
        if (raw != null && !raw.trim().isEmpty()) {
            return LrcParser.parse(raw);
        }

        return Collections.emptyList();
    }

    public static void saveLyricsFolder(@NonNull Context context, @NonNull Uri treeUri) {
        context.getSharedPreferences("lyrics_folder", Context.MODE_PRIVATE)
                .edit().putString("uri", treeUri.toString()).apply();
    }

    @Nullable
    private static String readFromLyricsFolder(@NonNull Context context, @NonNull Song song) {
        String saved = context.getSharedPreferences("lyrics_folder", Context.MODE_PRIVATE)
                .getString("uri", null);
        if (saved == null) return null;

        ContentResolver resolver = context.getContentResolver();
        try (Cursor cursor = resolver.query(song.getContentUri(),
                new String[]{MediaStore.Audio.Media.DISPLAY_NAME}, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst() || cursor.getString(0) == null) return null;
            String name = cursor.getString(0);
            int dot = name.lastIndexOf('.');
            String target = (dot > 0 ? name.substring(0, dot) : name) + ".lrc";

            Uri tree = Uri.parse(saved);
            Uri found = findInTree(resolver, tree, DocumentsContract.getTreeDocumentId(tree), target, 0);
            if (found == null) return null;
            try (InputStream in = resolver.openInputStream(found)) {
                return in == null ? null : readStreamUtf8(in);
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    // تا سه لایه زیرپوشه را می‌گردد
    @Nullable
    private static Uri findInTree(ContentResolver resolver, Uri tree, String parentId,
                                  String target, int depth) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        try (Cursor c = resolver.query(children, projection, null, null, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                String id = c.getString(0);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                    if (depth < 3) {
                        Uri found = findInTree(resolver, tree, id, target, depth + 1);
                        if (found != null) return found;
                    }
                } else if (target.equalsIgnoreCase(c.getString(1))) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, id);
                }
            }
        }
        return null;
    }

    // خواندن متن خام .lrc از یک Uri انتخاب‌شده توسط کاربر (مثلاً با SAF / OpenDocument)
    @NonNull
    public static List<LyricsEntry> loadFromUri(
            @NonNull Context context,
            @NonNull Uri lrcUri
    ) {
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        try (InputStream inputStream = resolver.openInputStream(lrcUri)) {
            if (inputStream == null) {
                return Collections.emptyList();
            }
            String raw = readStreamUtf8(inputStream);
            return LrcParser.parse(raw);
        } catch (IOException | SecurityException e) {
            return Collections.emptyList();
        }
    }

    @Nullable
    private static File findSidecarLrcFile(
            @NonNull ContentResolver resolver,
            @NonNull Uri audioContentUri
    ) {
        String[] projection = new String[]{MediaStore.Audio.Media.DATA};
        try (Cursor cursor = resolver.query(audioContentUri, projection, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) {
                return null;
            }
            int dataIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
            if (dataIndex < 0) {
                return null;
            }
            String audioPath = cursor.getString(dataIndex);
            if (audioPath == null || audioPath.trim().isEmpty()) {
                return null;
            }

            File audioFile = new File(audioPath);
            String fileName = audioFile.getName();
            int dotIndex = fileName.lastIndexOf('.');
            String baseName = dotIndex > 0 ? fileName.substring(0, dotIndex) : fileName;

            File candidate = new File(audioFile.getParentFile(), baseName + ".lrc");
            if (candidate.exists()) {
                return candidate;
            }

            // بررسی حالت حروف بزرگ مثل .LRC
            File upperCandidate = new File(audioFile.getParentFile(), baseName + ".LRC");
            return upperCandidate.exists() ? upperCandidate : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Nullable
    private static String readFileUtf8(@NonNull File file) {
        try (InputStream inputStream = new FileInputStream(file)) {
            return readStreamUtf8(inputStream);
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    @NonNull
    private static String readStreamUtf8(@NonNull InputStream inputStream) throws IOException {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.UTF_8)
        )) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (builder.length() > 0) {
                    builder.append('\n');
                }
                builder.append(line);
            }
        }
        return builder.toString();
    }

    // متد کمکی برای کپی کردن فایل .lrc انتخابی کاربر به کش/فضای اختصاصی اپ
    public static boolean saveSidecarCopy(
            @NonNull Context context,
            @NonNull Song song,
            @NonNull Uri sourceLrcUri
    ) {
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        File lyricsDir = new File(context.getApplicationContext().getFilesDir(), "lyrics");
        if (!lyricsDir.exists() && !lyricsDir.mkdirs()) {
            return false;
        }
        File target = new File(lyricsDir, song.getId() + ".lrc");

        try (InputStream in = resolver.openInputStream(sourceLrcUri)) {
            if (in == null) {
                return false;
            }
            String content = readStreamUtf8(in);
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            return true;
        } catch (IOException | SecurityException e) {
            return false;
        }
    }
}