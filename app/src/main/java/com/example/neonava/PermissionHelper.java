
package com.example.neonava;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

public final class PermissionHelper {

    private PermissionHelper() {
        // Utility class
    }

    // انتخاب مجوز متناسب با نسخه اندروید و Target SDK برنامه
    @NonNull
    public static String getAudioReadPermission(
            @NonNull Context context
    ) {

        int deviceSdk = Build.VERSION.SDK_INT;

        int targetSdk = context.getApplicationInfo().targetSdkVersion;

        if (deviceSdk >= Build.VERSION_CODES.TIRAMISU
                && targetSdk >= Build.VERSION_CODES.TIRAMISU) {

            return Manifest.permission.READ_MEDIA_AUDIO;
        }

        return Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    // بررسی مجوز فعلی
    public static boolean hasAudioReadPermission(
            @NonNull Context context
    ) {

        String permission = getAudioReadPermission(context);

        return ContextCompat.checkSelfPermission(
                context.getApplicationContext(),
                permission
        ) == PackageManager.PERMISSION_GRANTED;
    }
}