package com.dismal.kowearplus;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import androidx.core.app.NotificationCompat;

public final class TimerAlarm extends BroadcastReceiver {
    private static final String CHANNEL = "launcher-timer";
    static final int FINISHED = 3;
    private static final int ALARM_ID = 401;
    static final int IDLE = 0;
    static final int PAUSED = 2;
    static final int RUNNING = 1;
    private static final long MINUTE_MILLIS = 60000L;

    static final class State {
        final int mode;
        final long remaining;
        final long total;

        State(int mode, long remaining, long total) {
            this.mode = mode;
            this.remaining = remaining;
            this.total = total;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("launcher_timer", 0);
    }

    private static PendingIntent alarm(Context context) {
        return PendingIntent.getBroadcast(context, ALARM_ID, new Intent(context, (Class<?>) TimerAlarm.class), 67108864);
    }

    private static void run(Context context, long durationMillis) {
        long now = SystemClock.elapsedRealtime();
        long endTime = durationMillis + now;
        prefs(context).edit().putInt("mode", 1).putLong("end", endTime).putLong("start", now).apply();
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        PendingIntent pendingAlarm = alarm(context);
        try {
            if (Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(2, endTime, pendingAlarm);
                return;
            }
        } catch (SecurityException unused) {
        }
        alarmManager.setAndAllowWhileIdle(2, endTime, pendingAlarm);
    }

    static void start(Context context, int minutes) {
        clear(context);
        run(context, ((long) minutes) * MINUTE_MILLIS);
    }

    static void toggle(Context context) {
        State state = current(context);
        if (state.mode == 2) {
            run(context, state.remaining);
        } else if (state.mode == 1) {
            prefs(context).edit().putInt("mode", 2).putLong("remaining", state.remaining).apply();
            cancelAlarm(context);
        }
    }

    private static void cancelAlarm(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            alarmManager.cancel(alarm(context));
        }
    }

    static void clear(Context context) {
        prefs(context).edit().clear().apply();
        cancelAlarm(context);
        NotificationManager notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.cancel(ALARM_ID);
        }
    }

    static State current(Context context) {
        SharedPreferences sharedPreferences = prefs(context);
        int mode = sharedPreferences.getInt("mode", 0);
        long totalMillis = Math.max(0L, sharedPreferences.getLong("end", 0L) - sharedPreferences.getLong("start", 0L));
        if (mode == 2) {
            return new State(mode, sharedPreferences.getLong("remaining", 0L), totalMillis);
        }
        if (mode != 1) {
            return new State(mode, 0L, totalMillis);
        }
        long now = SystemClock.elapsedRealtime();
        if (now < sharedPreferences.getLong("start", now)) {
            clear(context);
            return new State(0, 0L, 0L);
        }
        long remaining = sharedPreferences.getLong("end", 0L) - now;
        if (remaining <= 0) {
            sharedPreferences.edit().putInt("mode", 3).apply();
            notifyDone(context);
            return new State(3, 0L, totalMillis);
        }
        return new State(1, remaining, totalMillis);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        current(context);
    }

    private static void notifyDone(Context context) {
        NotificationManager notificationManager;
        Notification.Builder builder;
        if ((Build.VERSION.SDK_INT < 33 || context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == 0) && (notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE)) != null) {
            Uri defaultUri = RingtoneManager.getDefaultUri(4);
            if (defaultUri == null) {
                defaultUri = RingtoneManager.getDefaultUri(2);
            }
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel channel = NotificationApi.newChannel(CHANNEL, context.getString(R.string.timer_countdown), 4);
                channel.setSound(defaultUri, new AudioAttributes.Builder().setUsage(4).build());
                notificationManager.createNotificationChannel(channel);
                builder = NotificationApi.newBuilder(context, CHANNEL);
            } else {
                builder = new Notification.Builder(context).setSound(defaultUri).setPriority(1);
            }
            try {
                notificationManager.notify(ALARM_ID, builder.setSmallIcon(R.drawable.ic_timer_notification).setCategory(NotificationCompat.CATEGORY_ALARM).setContentTitle(context.getString(R.string.timer_finished)).setAutoCancel(true).build());
            } catch (SecurityException unused) {
            }
        }
    }
}
