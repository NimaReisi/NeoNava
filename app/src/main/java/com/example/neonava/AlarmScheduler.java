
package com.example.neonava;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

public final class AlarmScheduler {

    public static final String ACTION_SCHEDULE_TRIGGER =
            "com.example.musicplayer.ACTION_SCHEDULE_TRIGGER";

    public static final String EXTRA_SCHEDULED_AT =
            "com.example.musicplayer.EXTRA_SCHEDULED_AT";

    private static final int REQUEST_CODE = 7101;

    private final Context appContext;

    private final AlarmManager alarmManager;

    private final ScheduleStorage scheduleStorage;

    private final ScheduleManager scheduleManager;

    public AlarmScheduler(
            @NonNull Context context,
            @NonNull ScheduleStorage storage
    ) {

        appContext = context.getApplicationContext();

        scheduleStorage = storage;

        scheduleManager = new ScheduleManager();

        alarmManager = (AlarmManager)
                appContext.getSystemService(
                        Context.ALARM_SERVICE
                );

        if (alarmManager == null) {
            throw new IllegalStateException(
                    "AlarmManager is unavailable."
            );
        }
    }

    // --------------------------------------------------
    // Exact alarm permission
    // --------------------------------------------------

    public boolean canScheduleExactAlarms() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return alarmManager.canScheduleExactAlarms();
        }

        return true;
    }

    // --------------------------------------------------
    // Find and schedule next trigger
    // --------------------------------------------------

    public boolean scheduleNext() {

        List<ScheduleRule> rules =
                scheduleStorage.loadRules();

        scheduleManager.setRules(rules);

        long now = System.currentTimeMillis();

        long nextTrigger = ScheduleManager.NO_TRIGGER;

        // پیدا کردن نزدیک‌ترین زمان اجرای معتبر
        for (ScheduleRule rule : rules) {

            long candidate =
                    scheduleManager.getNextTriggerAtMillis(
                            rule,
                            now
                    );

            if (candidate != ScheduleManager.NO_TRIGGER &&
                    (nextTrigger == ScheduleManager.NO_TRIGGER ||
                            candidate < nextTrigger)) {

                nextTrigger = candidate;
            }
        }

        // هیچ قانون فعالی برای اجرا وجود ندارد.
        if (nextTrigger == ScheduleManager.NO_TRIGGER) {

            cancel();

            return true;
        }

        // بررسی دسترسی زمان‌بندی دقیق
        if (!canScheduleExactAlarms()) {
            return false;
        }

        try {

            PendingIntent operation =
                    getAlarmPendingIntent(nextTrigger, true);

            if (operation == null) {
                return false;
            }

            // Alarm دقیق حتی در حالت Doze
            alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextTrigger,
                    operation
            );

            return true;

        } catch (SecurityException e) {

            // ممکن است دسترسی دقیق در همین فاصله لغو شده باشد.
            return false;
        }
    }

    // --------------------------------------------------
    // Cancel scheduled alarm
    // --------------------------------------------------

    public void cancel() {

        PendingIntent operation =
                getAlarmPendingIntent(0L, false);

        if (operation != null) {
            alarmManager.cancel(operation);
        }
    }

    // --------------------------------------------------
    // PendingIntent
    // --------------------------------------------------

    @Nullable
    private PendingIntent getAlarmPendingIntent(
            long triggerAtMillis,
            boolean create
    ) {

        Intent intent = new Intent(
                appContext,
                ScheduleAlarmReceiver.class
        );

        intent.setAction(ACTION_SCHEDULE_TRIGGER);

        if (create) {
            intent.putExtra(
                    EXTRA_SCHEDULED_AT,
                    triggerAtMillis
            );
        }

        int flags = create
                ? PendingIntent.FLAG_UPDATE_CURRENT
                : PendingIntent.FLAG_NO_CREATE;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }

        return PendingIntent.getBroadcast(
                appContext,
                REQUEST_CODE,
                intent,
                flags
        );
    }
}
