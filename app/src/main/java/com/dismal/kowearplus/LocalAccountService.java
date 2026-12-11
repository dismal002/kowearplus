package com.dismal.kowearplus;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Binds the local account authenticator to the system. */
public final class LocalAccountService extends Service {

    private LocalAccountAuthenticator authenticator;

    @Override
    public void onCreate() {
        super.onCreate();
        this.authenticator = new LocalAccountAuthenticator(this);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return this.authenticator.getIBinder();
    }
}
