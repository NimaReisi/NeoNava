package com.example.neonava;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import androidx.core.content.ContextCompat;

public class ScheduleAlarmReceiver extends BroadcastReceiver {

    private static final String TAG = "ScheduleAlarmReceiver";

    private static final String ACTION_TIME_SET =
            "android.intent.action.TIME_SET";

    private static final String ACTION_TIMEZONE_CHANGED =
            "android.intent.action.TIMEZONE_CHANGED";

    private static final String ACTION_EXACT_ALARM_PERMISSION_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED";

    @Override
    public void onReceive(
            Context context,
            Intent intent
    ) {

        if (intent == null || intent.getAction() == null) {
            return;
        }

        String action = intent.getAction();

        // --------------------------------------------------
        // Scheduled playback
        // --------------------------------------------------

        if (AlarmScheduler.ACTION_SCHEDULE_TRIGGER.equals(action)) {

            long scheduledAt = intent.getLongExtra(
                    AlarmScheduler.EXTRA_SCHEDULED_AT,
                    -1L
            );

            if (scheduledAt <= 0L) {
                Log.w(TAG, "Invalid scheduled time.");
                return;
            }

            Intent serviceIntent = new Intent(
                    context,
                    MusicService.class
            );

            serviceIntent.setAction(
                    MusicService.ACTION_PLAY_SCHEDULED
            );

            serviceIntent.putExtra(
                    AlarmScheduler.EXTRA_SCHEDULED_AT,
                    scheduledAt
            );

            try {

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

                    ContextCompat.startForegroundService(
                            context,
                            serviceIntent
                    );

                } else {

                    context.startService(serviceIntent);
                }

            } catch (RuntimeException e) {

                Log.e(TAG, "Unable to start music service.", e);

                reschedule(context);
            }

            return;
        }

        // --------------------------------------------------
        // Restore alarms after system changes
        // --------------------------------------------------

        if (Intent.ACTION_BOOT_COMPLETED.equals(action) ||
                Intent.ACTION_MY_PACKAGE_REPLACED.equals(action) ||
                ACTION_TIME_SET.equals(action) ||
                ACTION_TIMEZONE_CHANGED.equals(action) ||
                ACTION_EXACT_ALARM_PERMISSION_CHANGED.equals(action)) {

            reschedule(context);
        }
    }

    // --------------------------------------------------
    // Reschedule
    // --------------------------------------------------

    private void reschedule(Context context) {

        ScheduleStorage storage =
                new ScheduleStorage(context);

        AlarmScheduler scheduler =
                new AlarmScheduler(context, storage);

        scheduler.scheduleNext();
    }
}