package com.dismal.kowearplus;

import android.accounts.Account;
import android.content.AbstractThreadedSyncAdapter;
import android.content.ContentProviderClient;
import android.content.Context;
import android.content.SyncResult;
import android.os.Bundle;

/**
 * Sync adapter for the local watch calendar.
 *
 * <p>All events stay on the watch, so there is nothing to upload or download. The adapter only
 * has to exist, because the calendar provider lets a sync adapter own a calendar.
 */
final class CalendarSyncAdapter extends AbstractThreadedSyncAdapter {

    CalendarSyncAdapter(Context context) {
        super(context, true);
    }

    @Override
    public void onPerformSync(Account account, Bundle extras, String authority, ContentProviderClient provider, SyncResult syncResult) {
        // Local calendar: no network, nothing to sync.
    }
}
