package com.dismal.kowearplus;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.OnApplyWindowInsetsListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import java.io.File;
import java.io.IOException;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class MainActivity extends Activity {
    private static final String HAVE_BATTERY = "have_battery";
    private static final String FACE_STYLE = "face_style";
    private static final String LAUNCHER_MODE = "launcher_mode";
    private static final int PICK_BADGE = 402;
    private static final Page[] TOOL_PAGES = {Page.BATTERY, Page.TIMER, Page.CALENDAR};
    private Dialog appActions;
    private WearAppList appDrawer;
    private List<AppEntry> appEntries;
    private int appLoadVersion;
    private final ExecutorService appLoader;
    private boolean appsLoaded;
    private BadgeBackdrop badgeBackdrop;
    private BadgeCatalog badgeCatalog;
    private Future<?> badgeJob;
    private boolean badgeLoading;
    private BadgeMedia badgeMedia;
    private boolean badgePicking;
    private BadgeImportPage badgeProgress;
    private ClockFace clock;
    private View currentView;
    private int direction;
    private float downX;
    private float downY;
    private boolean drawerDirty;
    private String drawerMoveTarget;
    private final Runnable drawerRefresh;
    private Dialog faceChooser;
    private boolean haveBattery;
    private Page incomingPage;
    private View incomingView;
    private final ContentObserver launcherModeObserver;
    private Dialog launcherSettings;
    private int mediaRequest;
    private final BroadcastReceiver packageChanges;
    private final Runnable packageReload;
    private Page page;
    private final Runnable preloadToolPage;
    private float progress;
    private boolean resumed;
    private FrameLayout root;
    private ValueAnimator settle;
    private boolean shadeFallback;
    private ScreenShape shape;
    private long started;
    private int swipeAxis;
    private final Runnable tick;
    private final EnumMap<Page, View> toolPages;
    private boolean tracking;
    private final Handler ui;
    private WearViewport viewport;
    private final ExecutorService mediaLoader = Executors.newSingleThreadExecutor();
    private final ExecutorService posterLoader = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> badgePosters = new LruCache<String, Bitmap>(2097152) {

        @Override
        public int sizeOf(String key, Bitmap bitmap) {
            return bitmap.getAllocationByteCount();
        }
    };
    private String badgeReplace = "";

    private enum Page {
        FACE,
        APPS,
        BATTERY,
        TIMER,
        CALENDAR
    }

    public MainActivity() {
        Handler handler = new Handler(Looper.getMainLooper());
        this.ui = handler;
        this.toolPages = new EnumMap<>(Page.class);
        this.preloadToolPage = new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.preloadNextToolPage();
            }
        };
        this.launcherModeObserver = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                MainActivity.this.applyLayoutSettings();
            }
        };
        this.page = Page.FACE;
        this.appLoader = Executors.newSingleThreadExecutor();
        this.appEntries = Collections.EMPTY_LIST;
        this.tick = new Runnable() {
            @Override
            public void run() {
                MainActivity.this.updateFace();
                MainActivity.this.ui.postDelayed(this, 60000 - (System.currentTimeMillis() % 60000));
            }
        };
        this.packageReload = new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.loadApps();
            }
        };
        this.packageChanges = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if ("android.intent.action.PACKAGE_REMOVED".equals(intent.getAction()) && intent.getBooleanExtra("android.intent.extra.REPLACING", false)) {
                    return;
                }
                MainActivity.this.ui.removeCallbacks(MainActivity.this.packageReload);
                MainActivity.this.ui.postDelayed(MainActivity.this.packageReload, 140L);
            }
        };
        this.drawerRefresh = new DrawerRefreshTask(this);
    }


    static final class AppEntry {
        final ComponentName component;
        final Drawable icon;
        final CharSequence label;
        final boolean uninstallable;

        AppEntry(ComponentName componentName, CharSequence labelText, Drawable iconDrawable, boolean uninstallableValue) {
            this.component = componentName;
            this.label = labelText;
            this.icon = iconDrawable;
            this.uninstallable = uninstallableValue;
        }
    }

    @Override
    public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT < 30) {
            getWindow().addFlags(33554432);
        }
        FrameLayout frameLayout = new FrameLayout(this);
        this.root = frameLayout;
        frameLayout.setBackgroundColor(WearStyle.BACKGROUND);
        this.shape = readLauncherMode();
        this.haveBattery = readHaveBattery();
        WearViewport rootViewport = new WearViewport(this).withWatermark();
        this.viewport = rootViewport;
        rootViewport.setShape(this.shape);
        this.viewport.setBackgroundColor(WearStyle.BACKGROUND);
        this.root.addView(this.viewport, new FrameLayout.LayoutParams(-1, -1));
        this.root.setClickable(true);
        ViewCompat.setOnApplyWindowInsetsListener(this.root, new OnApplyWindowInsetsListener() {
            @Override
            public final WindowInsetsCompat onApplyWindowInsets(View view, WindowInsetsCompat windowInsetsCompat) {
                return MainActivity.applySystemBarInsets(view, windowInsetsCompat);
            }
        });
        setContentView(this.root);
        if (savedState != null) {
            String savedPage = savedState.getString("page");
            if (!getIntent().hasCategory("android.intent.category.HOME") && "APPS".equals(savedPage)) {
                this.page = Page.APPS;
            }
            this.badgePicking = savedState.getBoolean("badgePicking");
            this.badgeReplace = savedState.getString("badgeReplace", "");
        }
        BadgeCatalog badgeCatalog = new BadgeCatalog(getPreferences(0));
        this.badgeCatalog = badgeCatalog;
        if (!badgeCatalog.active().isEmpty()) {
            loadBadge(this.badgeCatalog.active(), null);
        }
        render(false);
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction("android.intent.action.PACKAGE_ADDED");
        intentFilter.addAction("android.intent.action.PACKAGE_REMOVED");
        intentFilter.addAction("android.intent.action.PACKAGE_CHANGED");
        intentFilter.addAction("android.intent.action.PACKAGE_REPLACED");
        intentFilter.addDataScheme("package");
        ContextCompat.registerReceiver(this, this.packageChanges, intentFilter, 2);
        loadApps();
    }

    static WindowInsetsCompat applySystemBarInsets(View targetView, WindowInsetsCompat appliedInsets) {
        Insets insets = appliedInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
        targetView.setPadding(insets.left, insets.top, insets.right, insets.bottom);
        return appliedInsets;
    }

    @Override
    protected void onSaveInstanceState(Bundle savedState) {
        savedState.putString("page", this.page.name());
        savedState.putBoolean("badgePicking", this.badgePicking);
        savedState.putString("badgeReplace", this.badgeReplace);
        super.onSaveInstanceState(savedState);
    }

    @Override
    protected void onNewIntent(Intent newIntent) {
        super.onNewIntent(newIntent);
        setIntent(newIntent);
        if ("android.intent.action.MAIN".equals(newIntent.getAction())) {
            returnHome();
        }
    }

    private void returnHome() {
        Dialog launcherSettingsDialog = this.launcherSettings;
        if (launcherSettingsDialog != null) {
            launcherSettingsDialog.dismiss();
        }
        Dialog faceChooserDialog = this.faceChooser;
        if (faceChooserDialog != null) {
            faceChooserDialog.dismiss();
        }
        Dialog appActionsDialog = this.appActions;
        if (appActionsDialog != null) {
            appActionsDialog.dismiss();
        }
        if (this.badgeProgress != null) {
            cancelBadgeImport();
        }
        this.badgePicking = false;
        this.badgeReplace = "";
        finishInterrupted();
        long startTime = this.started;
        if (startTime != 0 && this.swipeAxis == 0) {
            MotionEvent motionEventObtain = MotionEvent.obtain(startTime, SystemClock.uptimeMillis(), 3, this.downX, this.downY, 0);
            super.dispatchTouchEvent(motionEventObtain);
            motionEventObtain.recycle();
        }
        this.tracking = false;
        this.started = 0L;
        this.swipeAxis = 0;
        this.progress = 0.0f;
        if (this.page != Page.FACE) {
            show(Page.FACE);
        } else {
            clearPreview();
            syncBadgePlayback();
        }
    }

    private ScreenShape readLauncherMode() {
        String launcherMode = getPreferences(0).getString("launcher_mode_override", "");
        if (launcherMode.isEmpty()) {
            launcherMode = Settings.Global.getString(getContentResolver(), LAUNCHER_MODE);
        }
        Point point = new Point();
        getWindowManager().getDefaultDisplay().getRealSize(point);
        return ScreenShape.fromLauncherMode(launcherMode, point.x, point.y);
    }

    private boolean readHaveBattery() {
        return Settings.Global.getInt(getContentResolver(), HAVE_BATTERY, 1) != 0;
    }

    private ClockStyle readClockStyle() {
        return ClockStyle.fromId(getPreferences(0).getString(FACE_STYLE, ""));
    }

    private void saveClockStyle(ClockStyle clockStyle) {
        getPreferences(0).edit().putString(FACE_STYLE, clockStyle.id()).apply();
    }

    public void applyLayoutSettings() {
        View batteryPage;
        ScreenShape launcherMode = readLauncherMode();
        boolean haveBattery = readHaveBattery();
        boolean shapeChanged = launcherMode != this.shape;
        if (shapeChanged || haveBattery != this.haveBattery) {
            finishInterrupted();
            if (this.tracking) {
                MotionEvent motionEventObtain = MotionEvent.obtain(this.started, SystemClock.uptimeMillis(), 3, this.downX, this.downY, 0);
                super.dispatchTouchEvent(motionEventObtain);
                motionEventObtain.recycle();
            }
            this.tracking = false;
            this.started = 0L;
            this.swipeAxis = 0;
            this.progress = 0.0f;
            this.haveBattery = haveBattery;
            Dialog dialog = this.faceChooser;
            if (dialog != null) {
                dialog.dismiss();
            }
            if (!this.haveBattery && this.page == Page.BATTERY) {
                this.page = Page.FACE;
            }
            if (shapeChanged) {
                this.shape = launcherMode;
                this.viewport.setShape(launcherMode);
                Iterator<View> pageIterator = this.toolPages.values().iterator();
                while (pageIterator.hasNext()) {
                    this.viewport.removeView(pageIterator.next());
                }
                this.toolPages.clear();
                this.drawerDirty = true;
            } else if (!this.haveBattery && (batteryPage = this.toolPages.remove(Page.BATTERY)) != null) {
                this.viewport.removeView(batteryPage);
            }
            render(false);
            scheduleToolPreload();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(Settings.Global.getUriFor(LAUNCHER_MODE), false, this.launcherModeObserver);
        getContentResolver().registerContentObserver(Settings.Global.getUriFor(HAVE_BATTERY), false, this.launcherModeObserver);
        applyLayoutSettings();
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(this.launcherModeObserver);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        this.resumed = true;
        syncBadgePlayback();
        scheduleToolPreload();
        updateFace();
        this.ui.removeCallbacks(this.tick);
        this.ui.post(this.tick);
    }

    @Override
    protected void onPause() {
        this.resumed = false;
        syncBadgePlayback();
        this.ui.removeCallbacks(this.preloadToolPage);
        this.ui.removeCallbacks(this.tick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(this.packageChanges);
        this.ui.removeCallbacks(this.packageReload);
        this.ui.removeCallbacks(this.drawerRefresh);
        this.appLoadVersion++;
        this.appLoader.shutdownNow();
        this.mediaRequest++;
        Future<?> future = this.badgeJob;
        if (future != null) {
            future.cancel(true);
        }
        dismissBadgeProgress();
        this.mediaLoader.shutdownNow();
        this.posterLoader.shutdownNow();
        Dialog dialog = this.faceChooser;
        if (dialog != null) {
            dialog.dismiss();
        }
        Dialog dialog2 = this.appActions;
        if (dialog2 != null) {
            dialog2.dismiss();
        }
        Dialog dialog3 = this.launcherSettings;
        if (dialog3 != null) {
            dialog3.dismiss();
        }
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            this.shadeFallback = false;
        }
        syncBadgePlayback();
        if (!hasFocus || this.shadeFallback) {
            return;
        }
        WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(getWindow(), this.root);
        insetsController.setSystemBarsBehavior(2);
        insetsController.hide(WindowInsetsCompat.Type.systemBars());
    }

    @Override
    public void onBackPressed() {
        navigateFromButton();
    }

    private void navigateFromButton() {
        if (this.badgeProgress != null) {
            cancelBadgeImport();
            return;
        }
        finishInterrupted();
        if (this.swipeAxis == 0 && this.started != 0) {
            MotionEvent motionEventObtain = MotionEvent.obtain(this.started, SystemClock.uptimeMillis(), 3, this.downX, this.downY, 0);
            super.dispatchTouchEvent(motionEventObtain);
            motionEventObtain.recycle();
        }
        this.tracking = false;
        this.started = 0L;
        this.swipeAxis = 1;
        previewPage(this.page == Page.FACE ? Page.APPS : Page.FACE, this.page == Page.APPS ? -1 : 1);
        position(0.0f);
        settle(true);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent keyEvent) {
        if (isCrown(keyCode) && !keyEvent.isCanceled()) {
            navigateFromButton();
            return true;
        }
        return super.onKeyUp(keyCode, keyEvent);
    }

    private boolean isCrown(int keyCode) {
        return Build.VERSION.SDK_INT >= 24 && keyCode == 264;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent keyEvent) {
        return isCrown(keyCode) || super.onKeyDown(keyCode, keyEvent);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent motionEvent) {
        int axisSnapshot;
        float currentCoordinate;
        float downCoordinate;
        float totalDelta;
        boolean isShortTap;
        boolean shouldSnapForward;
        if (this.badgeProgress != null) {
            return super.dispatchTouchEvent(motionEvent);
        }
        int actionMasked = motionEvent.getActionMasked();
        if (actionMasked != 0 && this.started == 0) {
            return true;
        }
        if (actionMasked == 0) {
            finishInterrupted();
            this.downX = motionEvent.getX();
            this.downY = motionEvent.getY();
            this.tracking = this.viewport.contains((this.downX - this.root.getLeft()) - this.viewport.getLeft(), (this.downY - this.root.getTop()) - this.viewport.getTop());
            this.swipeAxis = 0;
            this.started = motionEvent.getEventTime();
        } else if (actionMasked == 1) {
            axisSnapshot = this.swipeAxis;
            if (axisSnapshot != 0) {
                if (axisSnapshot == 1) {
                    currentCoordinate = motionEvent.getX();
                    downCoordinate = this.downX;
                } else {
                    currentCoordinate = motionEvent.getY();
                    downCoordinate = this.downY;
                }
                totalDelta = currentCoordinate - downCoordinate;
                if (this.tracking && motionEvent.getActionMasked() == 1) {
                    drag(totalDelta);
                }
                if (Math.abs(totalDelta) > dp(34.0f) || motionEvent.getEventTime() - this.started >= 260) {
                    isShortTap = false;
                } else {
                    isShortTap = true;
                }
                // Finish the swipe only when the finger moved far enough across the page.
                shouldSnapForward = this.tracking && this.incomingView != null && !isShortTap && this.progress >= 0.27f;
                if (!shouldSnapForward && this.page == Page.FACE && this.swipeAxis == 2 && totalDelta > 0.0f) {
                    clearPreview();
                    this.swipeAxis = 0;
                    this.progress = 0.0f;
                    openSystemShade();
                } else {
                    settle(shouldSnapForward);
                }
                this.tracking = false;
                this.started = 0L;
                syncBadgePlayback();
                return true;
            }
            this.tracking = false;
            this.started = 0L;
            this.ui.post(new DrawerRefreshTask(this));
        } else if (actionMasked != 2) {
            if (actionMasked == 3) {
                axisSnapshot = this.swipeAxis;
                if (axisSnapshot != 0) {
                    if (axisSnapshot == 1) {
                        currentCoordinate = motionEvent.getX();
                        downCoordinate = this.downX;
                    } else {
                        currentCoordinate = motionEvent.getY();
                        downCoordinate = this.downY;
                    }
                    totalDelta = currentCoordinate - downCoordinate;
                    if (this.tracking) {
                        drag(totalDelta);
                    }
                    if (Math.abs(totalDelta) > dp(34.0f)) {
                        isShortTap = false;
                    } else {
                        isShortTap = false;
                    }
                    if (this.tracking) {
                        shouldSnapForward = false;
                    } else {
                        shouldSnapForward = false;
                    }
                    if (!shouldSnapForward) {
                        settle(shouldSnapForward);
                    } else {
                        settle(shouldSnapForward);
                    }
                    this.tracking = false;
                    this.started = 0L;
                    syncBadgePlayback();
                    return true;
                }
                this.tracking = false;
                this.started = 0L;
                this.ui.post(new DrawerRefreshTask(this));
            } else if (actionMasked == 5) {
                if (this.swipeAxis != 0) {
                    this.tracking = false;
                    return true;
                }
                this.tracking = false;
            }
        } else {
            if (!this.tracking) {
                return this.swipeAxis != 0 || super.dispatchTouchEvent(motionEvent);
            }
            float deltaX = motionEvent.getX() - this.downX;
            float deltaY = motionEvent.getY() - this.downY;
            if (this.swipeAxis == 0) {
                float touchSlop = Math.max(dp(8.0f), ViewConfiguration.get(this).getScaledTouchSlop());
                if (Math.abs(deltaX) > touchSlop && Math.abs(deltaX) > Math.abs(deltaY) * 1.22f) {
                    this.swipeAxis = 1;
                } else if (Math.abs(deltaY) > touchSlop && Math.abs(deltaY) > Math.abs(deltaX) * 1.22f) {
                    if (this.page == Page.FACE) {
                        this.swipeAxis = 2;
                    } else {
                        this.tracking = false;
                    }
                }
                if (this.swipeAxis != 0) {
                    MotionEvent motionEventObtain = MotionEvent.obtain(motionEvent);
                    motionEventObtain.setAction(3);
                    super.dispatchTouchEvent(motionEventObtain);
                    motionEventObtain.recycle();
                }
            }
            int axis = this.swipeAxis;
            if (axis != 0) {
                if (axis != 1) {
                    deltaX = deltaY;
                }
                drag(deltaX);
                return true;
            }
        }
        return super.dispatchTouchEvent(motionEvent);
    }

    private Page destination(int axis, int direction) {
        if (this.page == Page.FACE) {
            if (axis == 2) {
                return null;
            }
            if (direction > 0) {
                return Page.APPS;
            }
            return this.haveBattery ? Page.BATTERY : Page.TIMER;
        }
        if (axis != 1) {
            return null;
        }
        if (this.page == Page.APPS) {
            if (direction < 0) {
                return Page.FACE;
            }
            return null;
        }
        if (this.page == Page.BATTERY) {
            return direction > 0 ? Page.FACE : Page.TIMER;
        }
        if (this.page == Page.TIMER) {
            if (direction > 0) {
                return this.haveBattery ? Page.BATTERY : Page.FACE;
            }
            return Page.CALENDAR;
        }
        if (this.page != Page.CALENDAR || direction <= 0) {
            return null;
        }
        return Page.TIMER;
    }

    private void openSystemShade() {
        if (Build.VERSION.SDK_INT < 29) {
            try {
                Object systemService = getSystemService("statusbar");
                if (systemService != null) {
                    systemService.getClass().getMethod("expandNotificationsPanel", null).invoke(systemService, null);
                    return;
                }
            } catch (ReflectiveOperationException | RuntimeException unused) {
            }
        }
        this.shadeFallback = true;
        syncBadgePlayback();
        getWindow().clearFlags(1024);
        WindowCompat.getInsetsController(getWindow(), this.root).show(WindowInsetsCompat.Type.statusBars());
        Toast.makeText(this, R.string.toast_pull_down_again, 0).show();
    }

    private void scheduleToolPreload() {
        this.ui.removeCallbacks(this.preloadToolPage);
        if (!this.resumed || this.toolPages.size() >= TOOL_PAGES.length - (!this.haveBattery ? 1 : 0)) {
            return;
        }
        this.ui.postDelayed(this.preloadToolPage, 80L);
    }

    public void preloadNextToolPage() {
        if (this.resumed) {
            if (this.started == 0 && this.swipeAxis == 0 && this.settle == null && this.viewport.isLaidOut() && !this.viewport.isLayoutRequested()) {
                for (Page page : TOOL_PAGES) {
                    if ((page != Page.BATTERY || this.haveBattery) && !this.toolPages.containsKey(page)) {
                        toolPage(page);
                        break;
                    }
                }
            }
            scheduleToolPreload();
        }
    }

    private View toolPage(Page page) {
        View toolPageView;
        View existingPageView = this.toolPages.get(page);
        if (existingPageView != null) {
            return existingPageView;
        }
        WatchToolPages watchToolPages = new WatchToolPages(this, this.shape);
        int pageOrdinal = page.ordinal();
        if (pageOrdinal == 2) {
            toolPageView = watchToolPages.battery();
        } else if (pageOrdinal == 3) {
            toolPageView = watchToolPages.timer();
        } else if (pageOrdinal == 4) {
            toolPageView = watchToolPages.calendar();
        } else {
            throw new IllegalArgumentException(page.name());
        }
        this.toolPages.put(page, toolPageView);
        parkPage(toolPageView);
        this.viewport.addView(toolPageView, new FrameLayout.LayoutParams(-1, -1));
        return toolPageView;
    }

    private View buildPage(Page page) {
        int pageOrdinal = page.ordinal();
        if (pageOrdinal == 0) {
            return face();
        }
        if (pageOrdinal == 1) {
            return this.appDrawer;
        }
        return toolPage(page);
    }

    private void drag(float delta) {
        int direction = delta < 0.0f ? -1 : 1;
        Page pageDestination = destination(this.swipeAxis, direction);
        if (pageDestination != this.incomingPage || direction != this.direction) {
            previewPage(pageDestination, direction);
        }
        position((this.page == Page.FACE && this.swipeAxis == 2 && direction < 0) ? 0.0f : Math.min(1.0f, Math.abs(delta) / span()));
    }

    private void previewPage(Page page, int direction) {
        clearPreview();
        this.direction = direction;
        if (page == null) {
            syncBadgePlayback();
            return;
        }
        this.incomingPage = page;
        this.currentView.animate().cancel();
        View viewBuildPage = buildPage(page);
        this.incomingView = viewBuildPage;
        viewBuildPage.setImportantForAccessibility(4);
        attachPage(this.incomingView);
        (isRevealingUnderlay() ? this.currentView : this.incomingView).bringToFront();
        syncBadgePlayback();
        updateFace();
    }

    private float span() {
        int width = (this.viewport.getWidth() - this.viewport.getPaddingLeft()) - this.viewport.getPaddingRight();
        int height = (this.viewport.getHeight() - this.viewport.getPaddingTop()) - this.viewport.getPaddingBottom();
        if (this.swipeAxis != 1) {
            width = height;
        }
        return Math.max(1, width);
    }

    private void position(float progressFraction) {
        this.progress = progressFraction;
        syncBadgePlayback();
        this.viewport.setEdgeGlow((this.swipeAxis == 1 && this.incomingView == null) ? progressFraction : 0.0f);
        float spanPx = span() * this.direction;
        if (this.incomingView == null || this.swipeAxis != 1) {
            View currentPageView = this.currentView;
            int axis = this.swipeAxis;
            transformPage(currentPageView, axis == 1 ? spanPx * progressFraction * 0.12f : 0.0f, axis == 2 ? spanPx * progressFraction * 0.12f : 0.0f, 1.0f, 1.0f);
        } else if (isRevealingUnderlay()) {
            positionBehindOverlay(this.incomingView, 1.0f - progressFraction);
            transformPage(this.currentView, spanPx * progressFraction, 0.0f, 1.0f, 1.0f);
        } else {
            positionBehindOverlay(this.currentView, progressFraction);
            transformPage(this.incomingView, (-spanPx) * (1.0f - progressFraction), 0.0f, 1.0f, 1.0f);
        }
    }

    private boolean isRevealingUnderlay() {
        if (this.incomingPage != null && this.page != Page.FACE) {
            if (this.page == Page.APPS) {
                return this.incomingPage == Page.FACE;
            }
            if (this.direction > 0) {
                return true;
            }
        }
        return false;
    }

    private static void positionBehindOverlay(View pageView, float overlayProgress) {
        transformPage(pageView, 0.0f, 0.0f, 1.0f - (((2.0f - overlayProgress) * overlayProgress) * 0.24f), 1.0f - overlayProgress);
    }

    private static void transformPage(View pageView, float translationX, float translationY, float scale, float alpha) {
        if (pageView == null) {
            return;
        }
        pageView.setTranslationX(translationX);
        pageView.setTranslationY(translationY);
        pageView.setScaleX(scale);
        pageView.setScaleY(scale);
        pageView.setAlpha(alpha);
    }

    private void attachPage(View pageView) {
        if (pageView.getBackground() == null) {
            pageView.setBackgroundColor(WearStyle.BACKGROUND);
        }
        if (pageView.getParent() == null) {
            this.viewport.addView(pageView, new FrameLayout.LayoutParams(-1, -1));
        }
        pageView.setVisibility(0);
    }

    public void parkPage(View pageView) {
        if (pageView == this.appDrawer || this.toolPages.containsValue(pageView)) {
            pageView.setVisibility(4);
            transformPage(pageView, 0.0f, 0.0f, 1.0f, 1.0f);
            pageView.setImportantForAccessibility(4);
            return;
        }
        this.viewport.removeView(pageView);
    }

    public void clearPreview() {
        this.viewport.setEdgeGlow(0.0f);
        View incomingPageView = this.incomingView;
        if (incomingPageView != null) {
            parkPage(incomingPageView);
        }
        this.incomingView = null;
        this.incomingPage = null;
        transformPage(this.currentView, 0.0f, 0.0f, 1.0f, 1.0f);
    }

    private void finishInterrupted() {
        ValueAnimator valueAnimator = this.settle;
        if (valueAnimator != null) {
            valueAnimator.end();
        }
    }

    private void settle(boolean shouldAdvance) {
        final boolean completesTransition = shouldAdvance && this.incomingView != null;
        ValueAnimator valueAnimatorOfFloat = ValueAnimator.ofFloat(this.progress, completesTransition ? 1.0f : 0.0f);
        this.settle = valueAnimatorOfFloat;
        float remainingFraction = this.progress;
        if (completesTransition) {
            remainingFraction = 1.0f - remainingFraction;
        }
        valueAnimatorOfFloat.setDuration(Math.round(remainingFraction * 150.0f) + 135);
        this.settle.setInterpolator(new DecelerateInterpolator(1.35f));
        this.settle.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                MainActivity.this.updateSettlePosition(valueAnimator);
            }
        });
        this.settle.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animator) {
                MainActivity.this.settle = null;
                if (completesTransition) {
                    MainActivity activity = MainActivity.this;
                    activity.parkPage(activity.currentView);
                    MainActivity.this.currentView = MainActivity.this.incomingView;
                    MainActivity.this.page = MainActivity.this.incomingPage;
                    MainActivity.this.currentView.setImportantForAccessibility(0);
                    MainActivity.this.incomingView = null;
                    MainActivity.this.incomingPage = null;
                    if (MainActivity.this.page != Page.FACE) {
                        MainActivity.this.clock = null;
                    }
                }
                MainActivity.this.clearPreview();
                if (MainActivity.this.page != Page.FACE) {
                    MainActivity.this.clock = null;
                }
                MainActivity.this.swipeAxis = 0;
                MainActivity.this.progress = 0.0f;
                MainActivity.this.syncBadgePlayback();
                MainActivity.this.refreshDrawerIfIdle();
            }
        });
        this.settle.start();
    }

    void updateSettlePosition(ValueAnimator valueAnimator) {
        position(((Float) valueAnimator.getAnimatedValue()).floatValue());
    }

    private void show(Page page) {
        finishInterrupted();
        if (page == this.page) {
            return;
        }
        this.page = page;
        render(true);
    }

    private void render(boolean animateIn) {
        finishInterrupted();
        clearPreview();
        this.clock = null;
        View previousPageView = this.currentView;
        if (previousPageView != null) {
            parkPage(previousPageView);
        }
        if (this.appDrawer == null || this.drawerDirty) {
            replaceDrawer(false);
        }
        View pageView = buildPage(this.page);
        this.currentView = pageView;
        attachPage(pageView);
        this.currentView.setImportantForAccessibility(0);
        if (animateIn) {
            this.currentView.setAlpha(0.65f);
            this.currentView.animate().alpha(1.0f).setDuration(140L).start();
        }
        syncBadgePlayback();
        updateFace();
    }

    private View face() {
        FrameLayout frameLayout = new FrameLayout(this);
        BadgeMedia badgeMedia = this.badgeMedia;
        boolean hasBadge = badgeMedia != null && badgeMedia.file.getName().equals(this.badgeCatalog.active());
        BadgeBackdrop badgeBackdrop = hasBadge ? new BadgeBackdrop(this, this.badgeMedia) : null;
        this.badgeBackdrop = badgeBackdrop;
        if (hasBadge) {
            frameLayout.addView(badgeBackdrop, new FrameLayout.LayoutParams(-1, -1));
        }
        ClockFace clockFace = new ClockFace(this, this.shape, hasBadge ? ClockStyle.PLAIN : readClockStyle(), hasBadge, this.haveBattery);
        this.clock = clockFace;
        clockFace.setImportantForAccessibility(1);
        this.clock.setHapticFeedbackEnabled(false);
        this.clock.setOnLongClickListener(new View.OnLongClickListener() {
            @Override // android.view.View.OnLongClickListener
            public final boolean onLongClick(View view) {
                return MainActivity.this.openFaceChooserFromClock(view);
            }
        });
        frameLayout.addView(this.clock, new FrameLayout.LayoutParams(-1, -1));
        return frameLayout;
    }

    boolean openFaceChooserFromClock(View view) {
        return showFaceChooser();
    }

    public void syncBadgePlayback() {
        BadgeBackdrop badgeBackdrop = this.badgeBackdrop;
        if (badgeBackdrop != null) {
            badgeBackdrop.setPlaying(this.resumed && hasWindowFocus() && this.faceChooser == null && this.badgeProgress == null && this.page == Page.FACE && this.incomingView == null && !this.shadeFallback && (this.swipeAxis == 0 || this.progress == 0.0f));
        }
    }

    private void loadBadge(final String badgeName, final Uri mediaUri) {
        this.badgeLoading = true;
        final int requestId = this.mediaRequest + 1;
        this.mediaRequest = requestId;
        if (mediaUri != null) {
            finishInterrupted();
            this.tracking = false;
            this.started = 0L;
            this.badgeProgress = new BadgeImportPage(this, this.shape, new Runnable() {
                @Override
                public final void run() {
                    MainActivity.this.cancelBadgeImport();
                }
            });
            this.viewport.setVisibility(4);
            this.viewport.setImportantForAccessibility(4);
            this.root.addView(this.badgeProgress, new FrameLayout.LayoutParams(-1, -1));
            syncBadgePlayback();
        }
        this.badgeJob = this.mediaLoader.submit(new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.loadBadgeMediaInBackground(mediaUri, badgeName, requestId);
            }
        });
    }

    void loadBadgeMediaInBackground(final Uri mediaUri, final String badgeName, final int requestId) {
        BadgeMedia loadedMedia = null;
        boolean needsCompression = false;
        try {
            loadedMedia = mediaUri == null ? BadgeMedia.openSaved(this, badgeName) : BadgeMedia.importDocument(this, mediaUri, new BadgeMedia.ImportStatus() {
                @Override
                public final void checking() {
                    MainActivity.this.postBadgeImportChecking(requestId);
                }
            });
        } catch (BadgeMedia.VideoNeedsCompression unused) {
            needsCompression = true;
        } catch (IOException ioError) {
            if (!Thread.currentThread().isInterrupted()) {
                Log.w("SquareWear", "Unable to load badge media", ioError);
            }
        } catch (RuntimeException runtimeError) {
            if (!Thread.currentThread().isInterrupted()) {
                Log.w("SquareWear", "Unable to load badge media", runtimeError);
            }
        }
        final BadgeMedia mediaToPublish = loadedMedia;
        final boolean videoTooLarge = needsCompression;
        this.ui.post(new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.publishLoadedBadge(requestId, mediaUri, mediaToPublish, badgeName, videoTooLarge);
            }
        });
    }

    void postBadgeImportChecking(final int requestId) {
        this.ui.post(new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.showBadgeImportChecking(requestId);
            }
        });
    }

    void showBadgeImportChecking(int requestId) {
        BadgeImportPage badgeImportPage;
        if (requestId != this.mediaRequest || (badgeImportPage = this.badgeProgress) == null) {
            return;
        }
        badgeImportPage.checking();
    }

    void publishLoadedBadge(int requestId, Uri mediaUri, BadgeMedia loadedMedia, String badgeName, boolean videoTooLarge) {
        String message;
        if (requestId != this.mediaRequest) {
            if (mediaUri == null || loadedMedia == null) {
                return;
            }
            loadedMedia.file.delete();
            return;
        }
        this.badgeLoading = false;
        this.badgeJob = null;
        dismissBadgeProgress();
        if (loadedMedia == null) {
            if (mediaUri == null && badgeName.equals(this.badgeCatalog.active())) {
                this.badgeCatalog.select("");
            }
            if (mediaUri != null) {
                if (videoTooLarge) {
                    message = getString(R.string.toast_badge_video_too_large);
                } else {
                    message = getString(R.string.toast_badge_file_unsupported);
                }
                Toast.makeText(this, message, 1).show();
                return;
            }
            return;
        }
        if (mediaUri != null || badgeName.equals(this.badgeCatalog.active())) {
            this.badgeMedia = loadedMedia;
            if (mediaUri != null) {
                boolean alreadyStored = this.badgeCatalog.contains(badgeName);
                this.badgeCatalog.importAndSelect(badgeName, loadedMedia.file.getName());
                if (alreadyStored) {
                    removeBadgeFile(badgeName);
                }
            }
            if (this.page == Page.FACE && this.started == 0 && this.settle == null) {
                render(mediaUri != null);
            }
        }
    }

    public void cancelBadgeImport() {
        if (this.badgeProgress == null) {
            return;
        }
        this.mediaRequest++;
        this.badgeLoading = false;
        Future<?> future = this.badgeJob;
        if (future != null) {
            future.cancel(true);
        }
        this.badgeJob = null;
        dismissBadgeProgress();
    }

    private void dismissBadgeProgress() {
        BadgeImportPage badgeImportPage = this.badgeProgress;
        if (badgeImportPage == null) {
            return;
        }
        this.root.removeView(badgeImportPage);
        this.badgeProgress = null;
        this.viewport.setVisibility(0);
        this.viewport.setImportantForAccessibility(0);
        syncBadgePlayback();
    }


    public void pickBadge(String badgeName) {
        if (this.badgeLoading || this.badgePicking) {
            Toast.makeText(this, R.string.toast_media_loading, 0).show();
            return;
        }
        this.badgePicking = true;
        this.badgeReplace = badgeName;
        try {
            startActivityForResult(new Intent("android.intent.action.OPEN_DOCUMENT").addCategory("android.intent.category.OPENABLE").setType("*/*").putExtra("android.intent.extra.MIME_TYPES", new String[]{"image/*", "video/*"}), 402);
        } catch (ActivityNotFoundException unused) {
            try {
                startActivityForResult(new Intent("android.intent.action.GET_CONTENT").addCategory("android.intent.category.OPENABLE").setType("*/*").putExtra("android.intent.extra.MIME_TYPES", new String[]{"image/*", "video/*"}), 402);
            } catch (ActivityNotFoundException unused2) {
                this.badgePicking = false;
                this.badgeReplace = "";
                Toast.makeText(this, R.string.toast_no_file_picker, 1).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent resultIntent) {
        super.onActivityResult(requestCode, resultCode, resultIntent);
        if (requestCode == 402 && this.badgePicking) {
            this.badgePicking = false;
            String badgeName = this.badgeReplace;
            this.badgeReplace = "";
            if (resultCode != -1 || resultIntent == null || resultIntent.getData() == null) {
                return;
            }
            loadBadge(badgeName, resultIntent.getData());
        }
    }


    public void selectFace(String faceName) {
        BadgeMedia currentMedia;
        Future<?> future = this.badgeJob;
        if (future != null) {
            this.mediaRequest++;
            future.cancel(true);
            this.badgeJob = null;
            this.badgeLoading = false;
        }
        ClockStyle clockStyle = ClockStyle.fromId(faceName);
        String badgeName;
        if (clockStyle.id().equals(faceName)) {
            saveClockStyle(clockStyle);
            badgeName = "";
        } else {
            badgeName = faceName;
        }
        this.badgeCatalog.select(badgeName);
        if (badgeName.isEmpty()) {
            this.badgeMedia = null;
        }
        if (!badgeName.isEmpty() && ((currentMedia = this.badgeMedia) == null || !currentMedia.file.getName().equals(badgeName))) {
            loadBadge(badgeName, null);
        }
        if (this.page == Page.FACE) {
            render(this.faceChooser == null);
        } else {
            show(Page.FACE);
        }
    }

    private void removeBadgeFile(String badgeName) {
        this.badgePosters.remove(badgeName);
        if (BadgeCatalog.validName(badgeName)) {
            new File(getFilesDir(), badgeName).delete();
        }
    }


    public void deleteBadge(String badgeName) {
        if (this.badgeCatalog.contains(badgeName)) {
            final int iIndexOf = ClockStyle.values().length + this.badgeCatalog.snapshot().indexOf(badgeName);
            boolean isActiveBadge = this.badgeCatalog.active().equals(badgeName);
            this.badgeCatalog.delete(badgeName);
            if (isActiveBadge) {
                selectFace("");
            }
            removeBadgeFile(badgeName);
            if (this.page == Page.FACE) {
                this.ui.post(new Runnable() {
                    @Override
                    public final void run() {
                        MainActivity.this.reopenFaceChooserAfterDelete(iIndexOf);
                    }
                });
            }
        }
    }

    void reopenFaceChooserAfterDelete(int removedIndex) {
        openFaceChooser(Math.min(ClockStyle.values().length + this.badgeCatalog.snapshot().size(), removedIndex), false);
    }


    public void loadBadgePoster(final String badgeName, final FaceChooser.Posters.Result result) {
        BadgeMedia badgeMedia;
        Bitmap bitmap = this.badgePosters.get(badgeName);
        if (bitmap == null && (badgeMedia = this.badgeMedia) != null && badgeMedia.file.getName().equals(badgeName)) {
            bitmap = this.badgeMedia.poster;
        }
        if (bitmap != null) {
            result.ready(bitmap);
        } else {
            this.posterLoader.execute(new Runnable() {
                @Override
                public final void run() {
                    MainActivity.this.loadBadgePosterInBackground(badgeName, result);
                }
            });
        }
    }

    void loadBadgePosterInBackground(final String badgeName, final FaceChooser.Posters.Result result) {
        Bitmap posterBitmap = this.badgePosters.get(badgeName);
        if (posterBitmap == null) {
            try {
                posterBitmap = BadgeMedia.openPoster(this, badgeName);
            } catch (IOException | RuntimeException unused) {
            }
        }
        final Bitmap readyPoster = posterBitmap;
        this.ui.post(new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.deliverBadgePoster(badgeName, readyPoster, result);
            }
        });
    }

    void deliverBadgePoster(String badgeName, Bitmap poster, FaceChooser.Posters.Result result) {
        if (isDestroyed() || !this.badgeCatalog.contains(badgeName)) {
            return;
        }
        if (poster != null) {
            this.badgePosters.put(badgeName, poster);
        }
        result.ready(poster);
    }

    private void tickFaceChooser() {
        Vibrator vibrator;
        if (Settings.System.getInt(getContentResolver(), "haptic_feedback_enabled", 1) == 0 || (vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE)) == null || !vibrator.hasVibrator()) {
            return;
        }
        AudioAttributes audioAttributesBuild = new AudioAttributes.Builder().setUsage(13).build();
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(28L, -1), audioAttributesBuild);
        } else {
            vibrator.vibrate(28L, audioAttributesBuild);
        }
    }

    private boolean showFaceChooser() {
        return openFaceChooser(currentFaceIndex(), true);
    }

    /** The card of the face that is on screen: a built-in face or an imported badge. */
    private int currentFaceIndex() {
        int badgeIndex = this.badgeCatalog.snapshot().indexOf(this.badgeCatalog.active());
        if (badgeIndex >= 0) {
            return ClockStyle.values().length + badgeIndex;
        }
        return readClockStyle().ordinal();
    }

    private boolean openFaceChooser(int selectedIndex, boolean hapticFeedback) {
        if (this.faceChooser != null || this.page != Page.FACE || this.swipeAxis != 0 || this.badgeProgress != null || this.badgePicking) {
            return false;
        }
        FaceChooser faceChooser = new FaceChooser(this, this.shape, this.haveBattery, Arrays.asList(ClockStyle.values()), this.badgeCatalog.snapshot(), selectedIndex, new FaceChooser.Action() {
            @Override
            public final void run(String faceName) {
                MainActivity.this.selectFace(faceName);
            }
        }, new FaceChooser.Action() {
            @Override
            public final void run(String faceName) {
                MainActivity.this.deleteBadge(faceName);
            }
        }, new FaceChooser.Action() {
            @Override
            public final void run(String faceName) {
                MainActivity.this.pickBadge(faceName);
            }
        }, new FaceChooser.Posters() {
            @Override
            public final void load(String faceName, FaceChooser.Posters.Result result) {
                MainActivity.this.loadBadgePoster(faceName, result);
            }
        }, new FaceChooser.FillClock() {
            @Override
            public final void fill(ClockFace clockFace) {
                MainActivity.this.writeClock(clockFace);
            }
        });
        this.faceChooser = faceChooser;
        faceChooser.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public final void onDismiss(DialogInterface dialogInterface) {
                MainActivity.this.onFaceChooserDismissed(dialogInterface);
            }
        });
        syncBadgePlayback();
        faceChooser.open(hapticFeedback);
        if (!hapticFeedback) {
            return true;
        }
        tickFaceChooser();
        return true;
    }

    void onFaceChooserDismissed(DialogInterface dialogInterface) {
        this.faceChooser = null;
        syncBadgePlayback();
    }


    public void updateFace() {
        ClockFace clockFace = this.clock;
        if (clockFace != null) {
            writeClock(clockFace);
        }
    }


    public void writeClock(ClockFace clockFace) {
        Date date = new Date();
        boolean zIs24HourFormat = DateFormat.is24HourFormat(this);
        clockFace.setFace(DateFormat.format(zIs24HourFormat ? "HH" : "h", date).toString(), DateFormat.format("mm", date).toString(), clockFace.isBadge() ? "" : DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EMMMd"), date).toString(), this.haveBattery ? batteryPercent() : -1, zIs24HourFormat ? "" : DateFormat.format("a", date).toString());
    }


    public void loadApps() {
        final int loadVersion = this.appLoadVersion + 1;
        this.appLoadVersion = loadVersion;
        this.appLoader.execute(new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.loadInstalledAppsInBackground(loadVersion);
            }
        });
    }

    void loadInstalledAppsInBackground(final int loadVersion) {
        Intent intentAddCategory = new Intent("android.intent.action.MAIN").addCategory("android.intent.category.LAUNCHER");
        PackageManager packageManager = getPackageManager();
        LinkedHashMap appsByComponent = new LinkedHashMap();
        for (ResolveInfo resolveInfo : packageManager.queryIntentActivities(intentAddCategory, 0)) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            ActivityInfo activityInfo = resolveInfo.activityInfo;
            if (activityInfo != null && activityInfo.exported && !activityInfo.packageName.equals(getPackageName())) {
                ComponentName componentName = new ComponentName(activityInfo.packageName, activityInfo.name);
                if (!appsByComponent.containsKey(componentName)) {
                    appsByComponent.put(componentName, new AppEntry(componentName, resolveInfo.loadLabel(packageManager), resolveInfo.loadIcon(packageManager), (activityInfo.applicationInfo.flags & 1) == 0));
                }
            }
        }
        final ArrayList appList = new ArrayList(appsByComponent.values());
        final Collator collator = Collator.getInstance();
        Collections.sort(appList, new Comparator() {
            @Override
            public final int compare(Object first, Object second) {
                return MainActivity.compareAppEntries(collator, (MainActivity.AppEntry) first, (MainActivity.AppEntry) second);
            }
        });
        this.ui.post(new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.publishAppList(loadVersion, appList);
            }
        });
    }

    static int compareAppEntries(Collator collator, AppEntry appEntry, AppEntry appEntry2) {
        int iCompare = collator.compare(appEntry.label.toString(), appEntry2.label.toString());
        return iCompare != 0 ? iCompare : appEntry.component.flattenToString().compareTo(appEntry2.component.flattenToString());
    }

    void publishAppList(int loadVersion, List loadedApps) {
        if (loadVersion != this.appLoadVersion) {
            return;
        }
        this.appEntries = loadedApps;
        this.appsLoaded = true;
        this.drawerDirty = true;
        refreshDrawerIfIdle();
    }

    public void refreshDrawerIfIdle() {
        if (this.drawerDirty && !this.tracking && this.swipeAxis == 0 && this.settle == null) {
            WearAppList wearAppList = this.appDrawer;
            if (wearAppList != null && wearAppList.isScrolling() && this.drawerMoveTarget == null) {
                this.ui.removeCallbacks(this.drawerRefresh);
                this.ui.postDelayed(this.drawerRefresh, 100L);
            } else {
                replaceDrawer(this.page == Page.APPS && (this.drawerMoveTarget != null || hasWindowFocus()));
            }
        }
    }

    private void replaceDrawer(boolean animate) {
        WearAppList previousDrawer = this.appDrawer;
        WearAppList.ViewportState viewportState = previousDrawer == null ? null : previousDrawer.captureViewport();
        boolean drawerWasVisible = this.currentView == previousDrawer && previousDrawer != null && previousDrawer.getVisibility() == 0;
        if (previousDrawer != null) {
            this.viewport.removeView(previousDrawer);
        }
        WearAppList newDrawer = apps();
        this.appDrawer = newDrawer;
        newDrawer.restoreViewport(viewportState, this.drawerMoveTarget, animate);
        this.drawerMoveTarget = null;
        this.drawerDirty = false;
        attachPage(this.appDrawer);
        if (drawerWasVisible) {
            this.currentView = newDrawer;
            newDrawer.setImportantForAccessibility(0);
        } else {
            parkPage(newDrawer);
        }
    }

    private WearAppList apps() {
        int insertIndex;
        LinearLayout contentColumn = column();
        ArrayList appList = new ArrayList(this.appEntries);
        String pinnedComponent = getPreferences(0).getString("pinned", "");
        int scanIndex = 0;
        while (true) {
            if (scanIndex >= appList.size()) {
                insertIndex = 0;
                break;
            }
            if (((AppEntry) appList.get(scanIndex)).component.flattenToString().equals(pinnedComponent)) {
                appList.add(0, (AppEntry) appList.remove(scanIndex));
                insertIndex = 1;
                break;
            }
            scanIndex++;
        }
        String settingsLabel = getString(R.string.launcher_settings_title);
        Collator collator = Collator.getInstance();
        while (insertIndex < appList.size() && collator.compare(((AppEntry) appList.get(insertIndex)).label.toString(), settingsLabel) <= 0) {
            insertIndex++;
        }
        for (int rowIndex = 0; rowIndex <= appList.size(); rowIndex++) {
            if (rowIndex == insertIndex) {
                LinearLayout settingsRow = appRow(settingsLabel, getDrawable(R.drawable.ic_launcher_settings), false, new Runnable() {
                    @Override
                    public final void run() {
                        MainActivity.this.showLauncherSettings();
                    }
                });
                settingsRow.setTag("launcher-settings");
                addCard(contentColumn, settingsRow);
            }
            if (rowIndex == appList.size()) {
                break;
            }
            final AppEntry appEntry = (AppEntry) appList.get(rowIndex);
            final ComponentName componentName = appEntry.component;
            final boolean isPinnedEntry = componentName.flattenToString().equals(pinnedComponent);
            LinearLayout appRowView = appRow(appEntry.label, appEntry.icon, isPinnedEntry, new Runnable() {
                @Override
                public final void run() {
                    MainActivity.this.openApp(componentName);
                }
            });
            appRowView.setTag(componentName.flattenToString());
            appRowView.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public final boolean onLongClick(View view) {
                    return MainActivity.this.onAppRowLongPress(appEntry, isPinnedEntry, view);
                }
            });
            addCard(contentColumn, appRowView);
        }
        if (appList.isEmpty()) {
            int emptyLabel = this.appsLoaded ? R.string.apps_empty : R.string.apps_loading;
            addCard(contentColumn, info(getString(emptyLabel), null));
        }
        TextView creditsView = text(getString(R.string.credit_note), 11, WearStyle.TEXT_SECONDARY, false);
        creditsView.setGravity(17);
        creditsView.setLineSpacing(dp(2.0f), 1.0f);
        contentColumn.addView(creditsView, new LinearLayout.LayoutParams(-1, dp(38.0f)));
        return new WearAppList(this, contentColumn, this.shape, getString(R.string.apps_title), creditsView);
    }

    void openApp(ComponentName componentName) {
        if (tryOpen(Intent.makeMainActivity(componentName))) {
            show(Page.FACE);
        } else {
            unavailable();
        }
    }

    boolean onAppRowLongPress(AppEntry appEntry, boolean isPinned, View view) {
        showAppActions(appEntry, isPinned);
        return true;
    }


    public void showLauncherSettings() {
        if (this.launcherSettings != null) {
            return;
        }
        WearViewport dialogViewport = new WearViewport(this).withWatermark();
        dialogViewport.setShape(this.shape);
        dialogViewport.setBackgroundColor(WearStyle.BACKGROUND);
        final AppActionsDialog appActionsDialog = new AppActionsDialog(this, dialogViewport);
        this.launcherSettings = appActionsDialog;
        appActionsDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public final void onDismiss(DialogInterface dialogInterface) {
                MainActivity.this.onLauncherSettingsDismissed(appActionsDialog, dialogInterface);
            }
        });
        LinearLayout contentColumn = column();
        CharSequence[] shapeLabels = {getString(R.string.screen_shape_square), getString(R.string.screen_shape_round)};
        int[] shapeIconResIds = {R.drawable.ic_layout_square, R.drawable.ic_layout_round};
        String currentShapeId = this.shape == ScreenShape.SQUARE ? "1" : "2";
        int index = 0;
        while (index < 2) {
            int shapeNumber = index + 1;
            final String shapeNumberText = Integer.toString(shapeNumber);
            boolean isSelected = currentShapeId.equals(shapeNumberText);
            LinearLayout shapeRow = appRow(shapeLabels[index], getDrawable(shapeIconResIds[index]), false, new Runnable() {
                @Override
                public final void run() {
                    MainActivity.this.applyScreenShapeChoice(shapeNumberText, appActionsDialog);
                }
            });
            shapeRow.setTag(shapeNumberText);
            shapeRow.setSelected(isSelected);
            if (isSelected) {
                ImageView checkView = new ImageView(this);
                checkView.setImageResource(R.drawable.ic_ms_check_rounded);
                checkView.setImageTintList(ColorStateList.valueOf(WearStyle.ACCENT));
                checkView.setImportantForAccessibility(2);
                shapeRow.addView(checkView, new LinearLayout.LayoutParams(dp(24.0f), dp(24.0f)));
            }
            addCard(contentColumn, shapeRow);
            index = shapeNumber;
        }
        TextView creditsView = text("Made By KoCleo", 12, WearStyle.TEXT_SECONDARY, false);
        creditsView.setGravity(17);
        contentColumn.addView(creditsView, new LinearLayout.LayoutParams(-1, dp(24.0f)));
        WearAppList wearAppList = new WearAppList(this, contentColumn, this.shape, getString(R.string.screen_layout_title), creditsView);
        wearAppList.restoreViewport(null, currentShapeId, false);
        dialogViewport.addView(wearAppList, new FrameLayout.LayoutParams(-1, -1));
        Window window = appActionsDialog.getWindow();
        if (window != null) {
            window.setWindowAnimations(R.style.Animation_SquareWear_AppActions);
            WindowCompat.setDecorFitsSystemWindows(window, false);
            if (Build.VERSION.SDK_INT < 30) {
                window.addFlags(33554432);
            }
        }
        appActionsDialog.show();
        if (window != null) {
            window.setLayout(-1, -1);
            WindowCompat.getInsetsController(window, dialogViewport).hide(WindowInsetsCompat.Type.systemBars());
        }
    }

    void onLauncherSettingsDismissed(AppActionsDialog appActionsDialog, DialogInterface dialogInterface) {
        if (this.launcherSettings == appActionsDialog) {
            this.launcherSettings = null;
        }
    }

    void applyScreenShapeChoice(String shapeId, AppActionsDialog actionDialog) {
        getPreferences(0).edit().putString("launcher_mode_override", shapeId).apply();
        actionDialog.dismiss();
        applyLayoutSettings();
    }

    private LinearLayout appRow(CharSequence title, Drawable icon, boolean starred, Runnable clickAction) {
        float rowHeightDp;
        LinearLayout actionRow = row();
        if (this.shape == ScreenShape.TRAPEZOID) {
            rowHeightDp = WearStyle.ROW_HEIGHT_DP;
        } else {
            rowHeightDp = compact() ? WearStyle.ROW_HEIGHT_COMPACT_DP : WearStyle.ROW_HEIGHT_DP;
        }
        actionRow.setMinimumHeight(dp(rowHeightDp));
        actionRow.setPaddingRelative(dp(18.0f), dp(4.0f), dp(14.0f), dp(4.0f));
        boolean hasIcon = (icon == null && clickAction == null) ? false : true;
        if (hasIcon) {
            ImageView iconView = new ImageView(this);
            if (icon != null) {
                Drawable.ConstantState constantState = icon.getConstantState();
                if (constantState != null) {
                    icon = constantState.newDrawable(getResources());
                }
                iconView.setImageDrawable(icon);
            }
            iconView.setImportantForAccessibility(2);
            actionRow.addView(iconView, new LinearLayout.LayoutParams(dp(WearStyle.ROW_ICON_DP), dp(WearStyle.ROW_ICON_DP)));
        }
        TextView labelView = text(title, WearStyle.ROW_LABEL_SP, WearStyle.TEXT_PRIMARY, true);
        labelView.setMaxLines(2);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1.0f);
        if (hasIcon) {
            labelParams.setMarginStart(dp(10.0f));
        } else {
            actionRow.setPaddingRelative(dp(14.0f), dp(4.0f), dp(14.0f), dp(4.0f));
            labelView.setGravity(17);
        }
        actionRow.addView(labelView, labelParams);
        if (starred) {
            actionRow.addView(text("★", 20, WearStyle.ACCENT, true));
        }
        int backgroundColor = starred ? WearStyle.SURFACE_SELECTED : WearStyle.SURFACE;
        if (clickAction == null) {
            actionRow.setBackground(shape(backgroundColor, WearStyle.ROW_RADIUS_DP));
            return actionRow;
        }
        action(actionRow, backgroundColor, WearStyle.ROW_RADIUS_DP, clickAction);
        return actionRow;
    }

    private void showAppActions(final AppEntry appEntry, final boolean isPinned) {
        WearViewport dialogViewport = new WearViewport(this).withWatermark();
        dialogViewport.setShape(this.shape);
        dialogViewport.setBackgroundColor(WearStyle.BACKGROUND);
        final AppActionsDialog appActionsDialog = new AppActionsDialog(this, dialogViewport);
        this.appActions = appActionsDialog;
        appActionsDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public final void onDismiss(DialogInterface dialogInterface) {
                MainActivity.this.onAppActionsDismissed(appActionsDialog, dialogInterface);
            }
        });
        LinearLayout contentColumn = column();
        contentColumn.setGravity(17);
        ImageView iconView = new ImageView(this);
        Drawable.ConstantState iconState = appEntry.icon == null ? null : appEntry.icon.getConstantState();
        if (iconState != null) {
            iconView.setImageDrawable(iconState.newDrawable(getResources()));
        } else if (appEntry.icon != null) {
            iconView.setImageDrawable(appEntry.icon);
        }
        int iconSize = Math.min(dp(68.0f), Math.max(dp(42.0f), ((this.viewport.getHeight() - this.viewport.getPaddingTop()) - this.viewport.getPaddingBottom()) / 3));
        contentColumn.addView(iconView, new LinearLayout.LayoutParams(iconSize, iconSize));
        TextView labelView = text(appEntry.label, 17, WearStyle.TEXT_PRIMARY, true);
        labelView.setGravity(17);
        labelView.setMaxLines(2);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-1, -2);
        labelParams.topMargin = dp(6.0f);
        contentColumn.addView(labelView, labelParams);
        int rowWidth = Math.min(dp(230.0f), Math.max(1, ((this.viewport.getWidth() - this.viewport.getPaddingLeft()) - this.viewport.getPaddingRight()) - dp(22.0f)));
        int actionRowWidth = Math.min(dp(180.0f), rowWidth);
        int actionGap = dp(8.0f);
        int actionSize = Math.min(dp(78.0f), Math.max(1, (actionRowWidth - actionGap) / 2));
        LinearLayout actionRow = row();
        actionRow.setGravity(17);
        int pinLabel = isPinned ? R.string.app_action_unpin : R.string.app_action_pin;
        actionRow.addView(popupAction(getString(pinLabel), AppActionIcon.Kind.PIN, isPinned, true, actionSize, new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.toggleAppPin(appEntry, isPinned, appActionsDialog);
            }
        }), new LinearLayout.LayoutParams(0, -2, 1.0f));
        View uninstallView = popupAction(getString(R.string.app_action_uninstall), AppActionIcon.Kind.DELETE, false, appEntry.uninstallable, actionSize, new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.uninstallApp(appActionsDialog, appEntry);
            }
        });
        LinearLayout.LayoutParams uninstallParams = new LinearLayout.LayoutParams(0, -2, 1.0f);
        uninstallParams.setMarginStart(actionGap);
        actionRow.addView(uninstallView, uninstallParams);
        LinearLayout.LayoutParams actionRowParams = new LinearLayout.LayoutParams(actionRowWidth, -2);
        actionRowParams.topMargin = dp(17.0f);
        contentColumn.addView(actionRow, actionRowParams);
        dialogViewport.addView(contentColumn, new FrameLayout.LayoutParams(rowWidth, -2, 17));
        appActionsDialog.setTitle(appEntry.label);
        appActionsDialog.setCanceledOnTouchOutside(false);
        Window window = appActionsDialog.getWindow();
        if (window != null) {
            window.setWindowAnimations(R.style.Animation_SquareWear_AppActions);
            WindowCompat.setDecorFitsSystemWindows(window, false);
            if (Build.VERSION.SDK_INT < 30) {
                window.addFlags(33554432);
            }
        }
        appActionsDialog.show();
        if (window != null) {
            window.setLayout(-1, -1);
            WindowCompat.getInsetsController(window, dialogViewport).hide(WindowInsetsCompat.Type.systemBars());
        }
    }

    void onAppActionsDismissed(AppActionsDialog appActionsDialog, DialogInterface dialogInterface) {
        if (this.appActions == appActionsDialog) {
            this.appActions = null;
        }
    }

    void toggleAppPin(AppEntry appEntry, boolean isPinned, AppActionsDialog appActionsDialog) {
        String strFlattenToString = appEntry.component.flattenToString();
        getPreferences(0).edit().putString("pinned", isPinned ? "" : strFlattenToString).apply();
        this.drawerMoveTarget = strFlattenToString;
        this.drawerDirty = true;
        appActionsDialog.dismiss();
        this.ui.removeCallbacks(this.drawerRefresh);
        this.ui.postDelayed(this.drawerRefresh, 165L);
    }

    void uninstallApp(AppActionsDialog appActionsDialog, AppEntry appEntry) {
        appActionsDialog.dismiss();
        if (tryOpen(new Intent("android.intent.action.DELETE", Uri.fromParts("package", appEntry.component.getPackageName(), null)))) {
            return;
        }
        unavailable();
    }

    private View popupAction(String label, AppActionIcon.Kind kind, boolean selected, boolean enabled, int iconSize, Runnable clickAction) {
        int iconColor;
        LinearLayout column = column();
        column.setGravity(17);
        boolean isDelete = kind == AppActionIcon.Kind.DELETE;
        if (isDelete) {
            iconColor = enabled ? -12113881 : WearStyle.TEXT_SECONDARY;
        } else {
            iconColor = WearStyle.ON_ACCENT;
        }
        AppActionIcon iconView = new AppActionIcon(this, kind, iconColor, selected);
        if (enabled) {
            action(iconView, isDelete ? -606023 : WearStyle.ACCENT, isDelete ? 27 : 40, clickAction);
        } else {
            iconView.setBackground(shape(WearStyle.SURFACE_RAISED, 27));
        }
        iconView.setContentDescription(label);
        iconView.setEnabled(enabled);
        column.addView(iconView, new LinearLayout.LayoutParams(iconSize, Math.min(dp(72.0f), iconSize)));
        TextView labelView = text(label, 12, enabled ? WearStyle.TEXT_PRIMARY : WearStyle.TEXT_SECONDARY, false);
        labelView.setGravity(17);
        labelView.setImportantForAccessibility(2);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-1, dp(20.0f));
        labelParams.topMargin = dp(2.0f);
        column.addView(labelView, labelParams);
        return column;
    }

    private LinearLayout info(CharSequence title, CharSequence subtitle) {
        LinearLayout container = column();
        container.setPadding(dp(12.0f), dp(10.0f), dp(12.0f), dp(10.0f));
        container.setBackground(shape(WearStyle.SURFACE, 17));
        TextView titleView = text(title, 16, WearStyle.ACCENT, true);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        container.addView(titleView);
        if (!TextUtils.isEmpty(subtitle)) {
            TextView subtitleView = text(subtitle, 14, WearStyle.TEXT_PRIMARY, false);
            subtitleView.setPadding(0, dp(4.0f), 0, 0);
            subtitleView.setMaxLines(4);
            subtitleView.setEllipsize(TextUtils.TruncateAt.END);
            container.addView(subtitleView);
        }
        return container;
    }

    private void addCard(LinearLayout container, View cardView) {
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(this.shape == ScreenShape.TRAPEZOID ? 13.0f : 11.0f);
        container.addView(cardView, cardParams);
    }

    private TextView chip(String label, String contentDescription, Runnable clickAction) {
        TextView chipView = text(label, compact() ? 13 : 15, WearStyle.TEXT_PRIMARY, true);
        chipView.setGravity(17);
        chipView.setPadding(dp(4.0f), dp(3.0f), dp(4.0f), dp(3.0f));
        chipView.setMinHeight(dp(44.0f));
        chipView.setMaxLines(2);
        chipView.setContentDescription(contentDescription);
        action(chipView, WearStyle.SURFACE_SELECTED, clickAction);
        return chipView;
    }

    private void action(View targetView, int fillColor, Runnable clickAction) {
        action(targetView, fillColor, 40, clickAction);
    }

    private void action(View targetView, int fillColor, int cornerRadiusDp, final Runnable clickAction) {
        targetView.setBackground(new RippleDrawable(ColorStateList.valueOf(WearStyle.RIPPLE), shape(fillColor, cornerRadiusDp), null));
        targetView.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View clickedView) {
                clickAction.run();
            }
        });
        targetView.setFocusable(true);
    }

    private GradientDrawable shape(int fillColor, int cornerRadiusDp) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fillColor);
        background.setCornerRadius(dp(cornerRadiusDp));
        return background;
    }

    private TextView text(CharSequence content, int textSizeSp, int textColor, boolean bold) {
        TextView labelView = new TextView(this);
        labelView.setText(content);
        labelView.setTextSize(textSizeSp);
        labelView.setTextColor(textColor);
        labelView.setIncludeFontPadding(false);
        if (bold) {
            labelView.setTypeface(Typeface.create("sans-serif-medium", 0));
        }
        return labelView;
    }

    private LinearLayout column() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(1);
        return linearLayout;
    }

    private LinearLayout row() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setGravity(16);
        return linearLayout;
    }

    private boolean compact() {
        return getResources().getConfiguration().screenWidthDp < 270;
    }

    private int dp(float valueDp) {
        return Math.round(getResources().getDisplayMetrics().density * valueDp);
    }

    private int batteryPercent() {
        Intent batteryIntent = registerReceiver(null, new IntentFilter("android.intent.action.BATTERY_CHANGED"));
        if (batteryIntent == null) {
            return -1;
        }
        int level = batteryIntent.getIntExtra("level", -1);
        int scale = batteryIntent.getIntExtra("scale", -1);
        if (level < 0 || scale <= 0) {
            return -1;
        }
        return Math.min(100, Math.round((level * 100.0f) / scale));
    }

    private void settings(String actionName) {
        if (tryOpen(new Intent(actionName)) || tryOpen(new Intent("android.settings.SETTINGS"))) {
            return;
        }
        unavailable();
    }

    private boolean tryOpen(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException unused) {
            return false;
        }
    }

    private void unavailable() {
        Toast.makeText(this, R.string.toast_feature_unavailable, 0).show();
    }
}
