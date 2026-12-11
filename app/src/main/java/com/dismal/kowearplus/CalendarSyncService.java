package com.dismal.kowearplus;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Binds the calendar sync adapter to the system. */
public final class CalendarSyncService extends Service {

    private CalendarSyncAdapter syncAdapter;

    @Override
    public void onCreate() {
        super.onCreate();
        this.syncAdapter = new CalendarSyncAdapter(getApplicationContext());
    }

    @Override
    public IBinder onBind(Intent intent) {
        return this.syncAdapter.getSyncAdapterBinder();
    }
}
