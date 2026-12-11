package com.dismal.kowearplus;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public final class WatchNotifications extends NotificationListenerService {
    private static volatile WatchNotifications active;

    @Override
    public void onListenerConnected() {
        active = this;
    }

    @Override
    public void onListenerDisconnected() {
        if (active == this) {
            active = null;
        }
    }

    @Override
    public void onDestroy() {
        if (active == this) {
            active = null;
        }
        super.onDestroy();
    }

    static StatusBarNotification[] snapshot() {
        WatchNotifications watchNotifications = active;
        if (watchNotifications == null) {
            return null;
        }
        try {
            return watchNotifications.getActiveNotifications();
        } catch (IllegalStateException | SecurityException unused) {
            return null;
        }
    }
}
