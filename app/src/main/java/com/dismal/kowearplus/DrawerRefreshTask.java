package com.dismal.kowearplus;

final class DrawerRefreshTask implements Runnable {
    private final MainActivity activity;

    DrawerRefreshTask(MainActivity activity) {
        this.activity = activity;
    }

    @Override
    public void run() {
        this.activity.refreshDrawerIfIdle();
    }
}
