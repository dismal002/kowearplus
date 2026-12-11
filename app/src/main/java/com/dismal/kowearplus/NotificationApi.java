package com.dismal.kowearplus;

import android.app.Notification;
import android.app.NotificationChannel;
import android.content.Context;

/** Wraps the notification APIs that need Android 8.0 (API 26). */
final class NotificationApi {
    private NotificationApi() {
    }

    static Notification.Builder newBuilder(Context context, String channelId) {
        return new Notification.Builder(context, channelId);
    }

    static NotificationChannel newChannel(String channelId, CharSequence name, int importance) {
        return new NotificationChannel(channelId, name, importance);
    }
}
