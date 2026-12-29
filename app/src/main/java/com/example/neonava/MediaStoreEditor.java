package com.example.neonava;

import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.IntentSender;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class MediaStoreEditor {

    public enum Status {
        SUCCESS,
        NEEDS_USER_PERMISSION,
        ERROR
    }

    public static final class OperationResult {
        @NonNull
        private final Status status;
        @Nullable
        private final IntentSender resolutionIntentSender;
        @Nullable
        private final String errorMessage;

        private OperationResult(
                @NonNull Status status,
                @Nullable IntentSender resolutionIntentSender,
                @Nullable String errorMessage
        ) {
            this.status = status;
            this.resolutionIntentSender = resolutionIntentSender;
            this.errorMessage = errorMessage;
        }

        public static OperationResult success() {
            return new OperationResult(Status.SUCCESS, null, null);
        }

        public static OperationResult needsUserPermission(@NonNull IntentSender sender) {
            return new OperationResult(Status.NEEDS_USER_PERMISSION, sender, null);
        }

        public static OperationResult error(@NonNull String message) {
            return new OperationResult(Status.ERROR, null, message);
        }

        @NonNull
        public Status getStatus() {
            return status;
        }

        @Nullable
        public IntentSender getResolutionIntentSender() {
            return resolutionIntentSender;
        }

        @Nullable
        public String getErrorMessage() {
            return errorMessage;
        }
    }

    private final ContentResolver contentResolver;

    public MediaStoreEditor(@NonNull Context context) {
        this.contentResolver = context.getApplicationContext().getContentResolver();
    }

    // ویرایش عنوان، خواننده و آلبوم در رکورد MediaStore
    @NonNull
    public OperationResult updateMetadata(
            @NonNull Uri contentUri,
            @Nullable String newTitle,
            @Nullable String newArtist,
            @Nullable String newAlbum
    ) {
        ContentValues values = new ContentValues();

        if (newTitle != null && !newTitle.trim().isEmpty()) {
            values.put(MediaStore.Audio.Media.TITLE, newTitle.trim());
        }
        if (newArtist != null && !newArtist.trim().isEmpty()) {
            values.put(MediaStore.Audio.Media.ARTIST, newArtist.trim());
        }
        if (newAlbum != null && !newAlbum.trim().isEmpty()) {
            values.put(MediaStore.Audio.Media.ALBUM, newAlbum.trim());
        }

        if (values.size() == 0) {
            return OperationResult.error("هیچ مقداری برای ویرایش وارد نشده است.");
        }

        try {
            int updatedRows = contentResolver.update(contentUri, values, null, null);
            if (updatedRows > 0) {
                return OperationResult.success();
            }
            return OperationResult.error("رکورد آهنگ در MediaStore یافت نشد یا تغییر نکرد.");
        } catch (SecurityException e) {
            return handleSecurityException(e, "اجازه ویرایش متادیتای این فایل وجود ندارد.");
        } catch (RuntimeException e) {
            return OperationResult.error("خطا در ویرایش متادیتا: " + e.getMessage());
        }
    }

    // حذف امن آهنگ از MediaStore (در اندروید 11+ با createDeleteRequest سازگار است)
    @NonNull
    public OperationResult deleteSong(@NonNull Uri contentUri) {
        try {
            int deletedRows = contentResolver.delete(contentUri, null, null);
            if (deletedRows > 0) {
                return OperationResult.success();
            }
            return OperationResult.error("فایل آهنگ حذف نشد.");
        } catch (SecurityException e) {
            return handleSecurityException(e, "اجازه حذف این فایل وجود ندارد.");
        } catch (RuntimeException e) {
            return OperationResult.error("خطا در حذف آهنگ: " + e.getMessage());
        }
    }

    @NonNull
    private OperationResult handleSecurityException(
            @NonNull SecurityException exception,
            @NonNull String fallbackMessage
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && exception instanceof RecoverableSecurityException) {
            RecoverableSecurityException recoverable = (RecoverableSecurityException) exception;
            IntentSender sender = recoverable.getUserAction().getActionIntent().getIntentSender();
            return OperationResult.needsUserPermission(sender);
        }
        return OperationResult.error(fallbackMessage);
    }
}
