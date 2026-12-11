package com.dismal.kowearplus;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.constraintlayout.core.motion.utils.TypedValues;
import androidx.constraintlayout.core.widgets.analyzer.BasicMeasure;
import androidx.core.app.NotificationCompat;
import java.util.Calendar;
import java.util.Locale;

final class WatchToolPages {
    private final Activity activity;
    private final ScreenShape shape;
    private final boolean square;

    WatchToolPages(Activity activity, ScreenShape screenShape) {
        this.activity = activity;
        this.shape = screenShape;
        this.square = screenShape == ScreenShape.SQUARE;
    }

    View battery() {
        BatteryPage batteryPage = new BatteryPage();
        batteryPage.readBatteryState(this.activity.registerReceiver(null, batteryPage.batteryFilter));
        return batteryPage;
    }

    View timer() {
        final TimerPage timerPage = new TimerPage();
        int minSide = screenSide();
        LinearLayout presetList = new LinearLayout(this.activity);
        presetList.setOrientation(LinearLayout.VERTICAL);
        int horizontalPadding = Math.round(minSide * (this.square ? 0.08f : 0.12f));
        int verticalPadding = Math.round(minSide * 0.1f);
        presetList.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);
        Glyph badge = new Glyph(false);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(Math.round(minSide * 0.1f), Math.round(minSide * 0.1f));
        badgeParams.gravity = 1;
        badgeParams.bottomMargin = Math.round(minSide * 0.035f);
        presetList.addView(badge, badgeParams);
        int[] presetMinutes = {2, 3, 5, 10};
        int presetIndex = 0;
        while (presetIndex < presetMinutes.length) {
            int minutes = presetMinutes[presetIndex];
            addTimerRow(presetList, activity.getString(R.string.timer_row_minutes, Integer.valueOf(minutes)), activity.getString(R.string.timer_row_start), false, new Runnable() {
                @Override
                public final void run() {
                    WatchToolPages.this.startPresetTimer(minutes, timerPage);
                }
            }, minutes);
            presetIndex++;
        }
        addTimerRow(presetList, activity.getString(R.string.timer_custom), null, true, new Runnable() {
            @Override
            public final void run() {
                WatchToolPages.this.openCustomTimer(timerPage);
            }
        }, -1);
        ScrollView presetScroller = new ScrollView(this.activity);
        presetScroller.setVerticalScrollBarEnabled(false);
        presetScroller.setOverScrollMode(2);
        presetScroller.addView(presetList, new FrameLayout.LayoutParams(-1, -2));
        timerPage.setPresets(presetScroller);
        return timerPage;
    }


    private void addTimerRow(LinearLayout list, CharSequence title, CharSequence trailing, boolean showPlus, final Runnable action, int minutes) {
        int minSide = screenSide();
        int rowHeight = Math.round(minSide * 0.15f);
        LinearLayout row = new LinearLayout(this.activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(16);
        int rowPadding = Math.round(minSide * 0.09f);
        row.setPadding(rowPadding, 0, rowPadding, 0);
        GradientDrawable background = shape(WearStyle.SURFACE_RAISED, rowHeight / 2.0f);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(WearStyle.RIPPLE), background, null));
        if (showPlus) {
            TextView plusView = label("+", WearStyle.ACCENT, true);
            plusView.setTextSize(TypedValue.COMPLEX_UNIT_PX, minSide * 0.075f);
            LinearLayout.LayoutParams plusParams = new LinearLayout.LayoutParams(-2, -2);
            plusParams.rightMargin = Math.round(minSide * 0.03f);
            row.addView(plusView, plusParams);
        }
        TextView titleView = label(title, WearStyle.TEXT_PRIMARY, false);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, minSide * 0.072f);
        titleView.setGravity(19);
        row.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1.0f));
        if (trailing != null) {
            TextView trailingView = label(trailing, WearStyle.ACCENT, true);
            trailingView.setTextSize(TypedValue.COMPLEX_UNIT_PX, minSide * 0.058f);
            row.addView(trailingView, new LinearLayout.LayoutParams(-2, -2));
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View clickedView) {
                action.run();
            }
        });
        row.setFocusable(true);
        row.setContentDescription(minutes > 0 ? this.activity.getString(R.string.timer_minutes, Integer.valueOf(minutes)) : title);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, rowHeight);
        rowParams.bottomMargin = Math.round(minSide * 0.022f);
        list.addView(row, rowParams);
    }

    private int screenSide() {
        android.util.DisplayMetrics metrics = this.activity.getResources().getDisplayMetrics();
        return Math.min(metrics.widthPixels, metrics.heightPixels);
    }


    /* synthetic */ void startPresetTimer(int minutes, TimerPage timerPage) {
        TimerAlarm.start(this.activity, minutes);
        timerPage.refresh();
        if (Build.VERSION.SDK_INT < 33 || this.activity.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == 0 || this.activity.getPreferences(0).getBoolean("timer_notification_asked", false)) {
            return;
        }
        this.activity.getPreferences(0).edit().putBoolean("timer_notification_asked", true).apply();
        this.activity.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, TypedValues.CycleType.TYPE_CURVE_FIT);
    }


    

    final class TimerPage extends FrameLayout {
        private final Grid active;
        private final RoundGlyph cancel;
        private final TextView digits;
        private final View done;
        private View presets;
        private int previousMode;
        private long previousSeconds;
        private final ProgressRing ring;
        private final Runnable ticker;
        private final TextView title;
        private final RoundGlyph toggle;

        TimerPage() {
            super(WatchToolPages.this.activity);
            this.ticker = new Runnable() {
                @Override
                public final void run() {
                    TimerPage.this.refresh();
                }
            };
            this.previousMode = -1;
            this.previousSeconds = -1L;
            Grid grid = WatchToolPages.this.new Grid();
            this.active = grid;
            grid.addBadge(false);
            TextView titleView = WatchToolPages.this.label("", WearStyle.ACCENT, true);
            this.title = titleView;
            TextView digitsView = WatchToolPages.this.label("00:00", WearStyle.TEXT_PRIMARY, true);
            this.digits = digitsView;
            digitsView.setFontFeatureSettings("tnum");
            ProgressRing progressRing = new ProgressRing();
            this.ring = progressRing;
            RoundGlyph glyphButton = new RoundGlyph(WatchToolPages.this.activity, RoundGlyph.PAUSE, WearStyle.ON_ACCENT);
            this.toggle = glyphButton;
            glyphButton.setBackground(WatchToolPages.this.circularBackground(WearStyle.ACCENT));
            glyphButton.setContentDescription(WatchToolPages.this.activity.getString(R.string.timer_pause));
            RoundGlyph closeButton = new RoundGlyph(WatchToolPages.this.activity, RoundGlyph.CLOSE, WearStyle.TEXT_PRIMARY);
            this.cancel = closeButton;
            closeButton.setBackground(WatchToolPages.this.circularBackground(WearStyle.SURFACE_RAISED));
            closeButton.setContentDescription(WatchToolPages.this.activity.getString(R.string.action_cancel));
            DoneCheck doneCheck = WatchToolPages.this.new DoneCheck();
            this.done = doneCheck;
            doneCheck.setContentDescription(WatchToolPages.this.activity.getString(R.string.timer_done));
            doneCheck.setVisibility(8);
            grid.add(titleView, 0.5f, 0.276f, 0.67f, 0.13f, 17);
            grid.add(digitsView, 0.5f, 0.5f, 0.82f, 0.31f, 57);
            grid.add(glyphButton, 0.34f, 0.792f, 0.2f, 0.2f, 0, true);
            grid.add(closeButton, 0.66f, 0.792f, 0.2f, 0.2f, 0, true);
            glyphButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public final void onClick(View clickedView) {
                    TimerPage.this.toggleTimer();
                }
            });
            glyphButton.setFocusable(true);
            closeButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public final void onClick(View clickedView) {
                    TimerPage.this.clearTimer();
                }
            });
            closeButton.setFocusable(true);
            grid.add(doneCheck, 0.5f, 0.792f, 0.29f, 0.235f, 0, true);
            WatchToolPages.this.style(doneCheck, WearStyle.ACCENT, new Runnable() {
                @Override
                public final void run() {
                    TimerPage.this.clearTimer();
                }
            });
            addView(progressRing, new FrameLayout.LayoutParams(-1, -1));
            addView(grid, new FrameLayout.LayoutParams(-1, -1));
        }


        /* synthetic */ void toggleTimer() {
            TimerAlarm.toggle(WatchToolPages.this.activity);
            refresh();
        }


        /* synthetic */ void clearTimer() {
            TimerAlarm.clear(WatchToolPages.this.activity);
            refresh();
        }

        void setPresets(View view) {
            this.presets = view;
            addView(view, 0, new FrameLayout.LayoutParams(-1, -1));
            refresh();
        }

        void refresh() {
            removeCallbacks(this.ticker);
            if (this.presets == null) {
                return;
            }
            TimerAlarm.State timerState = TimerAlarm.current(WatchToolPages.this.activity);
            int mode = timerState.mode;
            if (mode != this.previousMode) {
                this.presets.setVisibility(mode == 0 ? 0 : 8);
                this.active.setVisibility(mode == 0 ? 8 : 0);
                if (mode != 0) {
                    boolean finished = mode == 3;
                    int titleRes = finished ? R.string.timer_finished : (mode == 2 ? R.string.timer_paused : R.string.timer_countdown);
                    this.title.setText(WatchToolPages.this.activity.getString(titleRes));
                    this.toggle.setVisibility(finished ? 8 : 0);
                    this.cancel.setVisibility(finished ? 8 : 0);
                    this.done.setVisibility(finished ? 0 : 8);
                    this.toggle.setGlyph(mode == 2 ? RoundGlyph.PLAY : RoundGlyph.PAUSE);
                    this.toggle.setContentDescription(WatchToolPages.this.activity.getString(mode == 2 ? R.string.timer_resume : R.string.timer_pause));
                }
                this.previousMode = mode;
            }
            if (mode == 0) {
                this.ring.setProgress(0.0f, false);
                return;
            }
            float progress = timerState.total > 0 ? ((float) timerState.remaining) / timerState.total : 0.0f;
            this.ring.setProgress(mode == 3 ? 1.0f : Math.max(0.0f, Math.min(1.0f, progress)), true);
            long remainingSeconds = (timerState.remaining + 999) / 1000;
            if (remainingSeconds != this.previousSeconds) {
                this.digits.setText(String.format(Locale.getDefault(), "%02d:%02d", Long.valueOf(remainingSeconds / 60), Long.valueOf(remainingSeconds % 60)));
                this.previousSeconds = remainingSeconds;
            }
            if (mode == 1 && isAttachedToWindow() && isShown() && getWindowVisibility() == 0) {
                postDelayed(this.ticker, Math.max(16L, ((timerState.remaining - 1) % 1000) + 1));
            }
        }

        private void syncTicker() {
            if (isAttachedToWindow() && isShown() && getWindowVisibility() == 0) {
                refresh();
            } else {
                removeCallbacks(this.ticker);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            syncTicker();
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            syncTicker();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            syncTicker();
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(this.ticker);
            super.onDetachedFromWindow();
        }
    }

    private final class DoneCheck extends View {
        private final Path check;
        private final Paint paint;

        DoneCheck() {
            super(WatchToolPages.this.activity);
            Paint paint = new Paint(1);
            this.paint = paint;
            Path path = new Path();
            this.check = path;
            paint.setColor(WearStyle.ON_ACCENT);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            path.moveTo(5.5f, 12.5f);
            path.lineTo(10.0f, 17.0f);
            path.lineTo(19.0f, 8.0f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float scale = (Math.min(getWidth(), getHeight()) * 0.61f) / 24.0f;
            int saveCount = canvas.save();
            canvas.translate(getWidth() / 2.0f, getHeight() / 2.0f);
            canvas.scale(scale, scale);
            canvas.translate(-12.25f, -12.5f);
            canvas.drawPath(this.check, this.paint);
            canvas.restoreToCount(saveCount);
        }
    }

    private RippleDrawable circularBackground(int color) {
        GradientDrawable base = new GradientDrawable();
        base.setShape(GradientDrawable.OVAL);
        base.setColor(color);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(-1);
        return new RippleDrawable(ColorStateList.valueOf(WearStyle.RIPPLE), base, mask);
    }

    private void openCustomTimer(final TimerPage timerPage) {
        TimerPickerDialog dialog = new TimerPickerDialog(this.activity, new TimerPickerDialog.Listener() {
            @Override
            public void onMinutesChosen(int minutes) {
                WatchToolPages.this.startPresetTimer(minutes, timerPage);
            }
        });
        dialog.show();
    }

    View calendar() {
        return new CalendarPage(this.activity, this.square);
    }

    private final class BatteryPage extends View {
        private final IntentFilter batteryFilter;
        private final BroadcastReceiver batteryReceiver;
        private int captionRes;
        private final Path filled;
        private int level;
        private boolean listening;
        private final PathMeasure measure;
        private final Runnable minuteTick;
        private final Paint paint;
        private String percent;
        private final Path track;

        BatteryPage() {
            super(WatchToolPages.this.activity);
            this.batteryFilter = new IntentFilter("android.intent.action.BATTERY_CHANGED");
            this.batteryReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    BatteryPage.this.readBatteryState(intent);
                }
            };
            Paint paint = new Paint(1);
            this.paint = paint;
            this.track = new Path();
            this.filled = new Path();
            this.measure = new PathMeasure();
            this.level = -1;
            this.percent = "—";
            this.captionRes = R.string.battery_not_charging;
            paint.setTextAlign(Paint.Align.CENTER);
            this.minuteTick = new Runnable() {
                @Override
                public final void run() {
                    BatteryPage.this.invalidate();
                    BatteryPage.this.postDelayed(this, 60000L - (System.currentTimeMillis() % 60000L));
                }
            };
        }


        public void readBatteryState(Intent intent) {
            String percentText;
            if (intent == null) {
                return;
            }
            boolean chargingWithoutBattery = false;
            int scale = intent.getIntExtra("scale", 0);
            int percent = -1;
            int level = intent.getIntExtra("level", -1);
            if (scale > 0 && level >= 0) {
                percent = Math.min(100, Math.round((level * 100.0f) / scale));
            }
            int status = intent.getIntExtra(NotificationCompat.CATEGORY_STATUS, 1);
            if (!intent.getBooleanExtra("present", true) && intent.getIntExtra("plugged", 0) != 0) {
                chargingWithoutBattery = true;
            }
            int caption;
            if (status != 2 && !chargingWithoutBattery) {
                caption = R.string.battery_not_charging;
            } else if (percent == 100) {
                caption = R.string.battery_fully_charged;
            } else {
                caption = R.string.battery_charging;
            }
            if (percent == this.level && caption == this.captionRes && getContentDescription() != null) {
                return;
            }
            this.level = percent;
            if (percent < 0) {
                percentText = "—";
            } else {
                percentText = this.level + "%";
            }
            this.percent = percentText;
            this.captionRes = caption;
            setContentDescription(getContext().getString(caption) + ", " + this.percent);
            invalidate();
        }

        private void syncBatteryReceiver() {
            if (isAttachedToWindow() && isShown() && getWindowVisibility() == 0) {
                if (this.listening) {
                    return;
                }
                Intent intentRegisterReceiver = WatchToolPages.this.activity.registerReceiver(this.batteryReceiver, this.batteryFilter);
                this.listening = true;
                readBatteryState(intentRegisterReceiver);
                return;
            }
            stopBatteryReceiver();
        }

        private void stopBatteryReceiver() {
            if (this.listening) {
                WatchToolPages.this.activity.unregisterReceiver(this.batteryReceiver);
                this.listening = false;
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            syncBatteryReceiver();
            post(this.minuteTick);
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            syncBatteryReceiver();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            syncBatteryReceiver();
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(this.minuteTick);
            stopBatteryReceiver();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            this.track.reset();
            if (WatchToolPages.this.square) {
                float inset = Math.min(width, height) * 0.025f;
                this.track.moveTo(width / 2.0f, inset);
                float rightEdge = width - inset;
                this.track.lineTo(rightEdge, inset);
                float bottomEdge = height - inset;
                this.track.lineTo(rightEdge, bottomEdge);
                this.track.lineTo(width * 0.095f, bottomEdge);
            } else {
                float arcInset = Math.min(width, height) * 0.039f;
                this.track.addArc(arcInset, arcInset, width - arcInset, ((height * (WatchToolPages.this.shape == ScreenShape.TRAPEZOID ? 0.59f : 0.5f)) * 2.0f) - arcInset, -90.0f, 305.0f);
            }
            this.measure.setPath(this.track, false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float width = getWidth();
            float height = getHeight();
            float minSide = Math.min(width, height);
            this.paint.setStrokeWidth((WatchToolPages.this.square ? 0.045f : 0.078f) * minSide);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeJoin(Paint.Join.ROUND);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setColor(WearStyle.SURFACE_RAISED);
            canvas.drawPath(this.track, this.paint);
            if (this.level > 0) {
                this.filled.reset();
                PathMeasure pathMeasure = this.measure;
                pathMeasure.getSegment(0.0f, (pathMeasure.getLength() * this.level) / 100.0f, this.filled, true);
                this.paint.setColor(WearStyle.ACCENT);
                canvas.drawPath(this.filled, this.paint);
            }
            float verticalShift = WatchToolPages.this.shape == ScreenShape.TRAPEZOID ? 0.089999974f : 0.0f;
            float centerX = width / 2.0f;
            String timeText = DateFormat.format(DateFormat.is24HourFormat(getContext()) ? "HH:mm" : "h:mm", System.currentTimeMillis()).toString();
            WatchToolPages.drawText(canvas, this.paint, timeText, centerX, (0.19f + verticalShift) * height, 0.1f * minSide, WearStyle.TEXT_SECONDARY);
            WatchToolPages.drawText(canvas, this.paint, this.percent, centerX, height * (0.52f + verticalShift), minSide * 0.235f, WearStyle.TEXT_PRIMARY);
            int captionColor = this.captionRes == R.string.battery_not_charging ? WearStyle.TEXT_SECONDARY : WearStyle.ACCENT;
            WatchToolPages.drawText(canvas, this.paint, getContext().getString(this.captionRes), centerX, height * (verticalShift + 0.78f), minSide * 0.085f, captionColor);
        }
    }

    private final class ProgressRing extends View {
        private final RectF bounds;
        private float fraction;
        private final Paint paint;
        private boolean visible;

        ProgressRing() {
            super(WatchToolPages.this.activity);
            Paint paint = new Paint(1);
            this.paint = paint;
            this.bounds = new RectF();
            this.fraction = 1.0f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setProgress(float progress, boolean shouldShow) {
            if (this.fraction == progress && this.visible == shouldShow) {
                return;
            }
            this.fraction = progress;
            this.visible = shouldShow;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!this.visible) {
                return;
            }
            float minSide = Math.min(getWidth(), getHeight());
            float inset = minSide * 0.055f;
            this.paint.setStrokeWidth(minSide * 0.045f);
            this.bounds.set(((getWidth() - minSide) / 2.0f) + inset, ((getHeight() - minSide) / 2.0f) + inset, ((getWidth() + minSide) / 2.0f) - inset, ((getHeight() + minSide) / 2.0f) - inset);
            this.paint.setColor(WearStyle.SURFACE_RAISED);
            canvas.drawArc(this.bounds, -90.0f, 359.9f, false, this.paint);
            if (this.fraction > 0.0f) {
                this.paint.setColor(WearStyle.ACCENT);
                canvas.drawArc(this.bounds, -90.0f, Math.max(1.0f, 360.0f * this.fraction), false, this.paint);
            }
        }
    }

    private static final class RoundGlyph extends View {
        static final int CLOSE = 2;
        static final int PAUSE = 1;
        static final int PLAY = 0;
        private final int glyphColor;
        private int glyph;
        private final Paint paint;
        private final Path triangle;

        RoundGlyph(Context context, int glyphKind, int color) {
            super(context);
            this.paint = new Paint(1);
            this.triangle = new Path();
            this.glyph = glyphKind;
            this.glyphColor = color;
            this.paint.setColor(color);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setGlyph(int glyphKind) {
            if (this.glyph == glyphKind) {
                return;
            }
            this.glyph = glyphKind;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float minSide = Math.min(getWidth(), getHeight());
            float centerX = getWidth() / 2.0f;
            float centerY = getHeight() / 2.0f;
            this.paint.setColor(this.glyphColor);
            this.paint.setStrokeWidth(minSide * 0.085f);
            if (this.glyph == PAUSE) {
                float barHalf = minSide * 0.15f;
                float barWidth = minSide * 0.075f;
                float gap = minSide * 0.075f;
                this.paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(centerX - gap - barWidth, centerY - barHalf, centerX - gap, centerY + barHalf, barWidth / 2.0f, barWidth / 2.0f, this.paint);
                canvas.drawRoundRect(centerX + gap, centerY - barHalf, centerX + gap + barWidth, centerY + barHalf, barWidth / 2.0f, barWidth / 2.0f, this.paint);
                return;
            }
            if (this.glyph == PLAY) {
                float arm = minSide * 0.17f;
                float shift = minSide * 0.03f;
                this.triangle.reset();
                this.triangle.moveTo(centerX - (arm * 0.62f) + shift, centerY - arm);
                this.triangle.lineTo(centerX + (arm * 0.86f) + shift, centerY);
                this.triangle.lineTo(centerX - (arm * 0.62f) + shift, centerY + arm);
                this.triangle.close();
                this.paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(this.triangle, this.paint);
                return;
            }
            float arm = minSide * 0.16f;
            this.paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(centerX - arm, centerY - arm, centerX + arm, centerY + arm, this.paint);
            canvas.drawLine(centerX + arm, centerY - arm, centerX - arm, centerY + arm, this.paint);
        }
    }

    private final class Glyph extends View {
        private final boolean calendar;
        private final Paint paint;
        private final Path sand;

        Glyph(boolean calendarGlyph) {
            super(WatchToolPages.this.activity);
            this.paint = new Paint(1);
            Path path = new Path();
            this.sand = path;
            this.calendar = calendarGlyph;
            path.moveTo(9.1f, 16.2f);
            path.quadTo(12.0f, 12.6f, 14.9f, 16.2f);
            path.lineTo(14.9f, 18.0f);
            path.lineTo(9.1f, 18.0f);
            path.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float minSide = Math.min(getWidth(), getHeight());
            int saveCount = canvas.save();
            canvas.translate((getWidth() - minSide) / 2.0f, (getHeight() - minSide) / 2.0f);
            float scale = minSide / 24.0f;
            canvas.scale(scale, scale);
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(WearStyle.ACCENT);
            canvas.drawCircle(12.0f, 12.0f, 11.5f, this.paint);
            this.paint.setColor(WearStyle.ON_ACCENT);
            this.paint.setStrokeWidth(1.7f);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStyle(Paint.Style.STROKE);
            boolean showCalendar = this.calendar;
            Paint strokePaint = this.paint;
            if (showCalendar) {
                canvas.drawRoundRect(7.0f, 7.0f, 17.0f, 17.0f, 1.0f, 1.0f, strokePaint);
                canvas.drawLine(7.0f, 10.0f, 17.0f, 10.0f, this.paint);
                canvas.drawLine(9.0f, 6.0f, 9.0f, 8.0f, this.paint);
                canvas.drawLine(15.0f, 6.0f, 15.0f, 8.0f, this.paint);
            } else {
                canvas.drawLine(8.0f, 6.0f, 16.0f, 6.0f, strokePaint);
                canvas.drawLine(8.0f, 18.0f, 16.0f, 18.0f, this.paint);
                canvas.drawLine(9.0f, 6.0f, 9.0f, 8.0f, this.paint);
                canvas.drawLine(15.0f, 6.0f, 15.0f, 8.0f, this.paint);
                canvas.drawLine(9.0f, 8.0f, 15.0f, 16.0f, this.paint);
                canvas.drawLine(15.0f, 8.0f, 9.0f, 16.0f, this.paint);
                canvas.drawLine(9.0f, 16.0f, 9.0f, 18.0f, this.paint);
                canvas.drawLine(15.0f, 16.0f, 15.0f, 18.0f, this.paint);
                this.paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(this.sand, this.paint);
            }
            canvas.restoreToCount(saveCount);
        }
    }

    private final class Grid extends FrameLayout {
        private int minimumContentHeight;
        private Runnable onShown;
        private int viewportHeight;

        Grid() {
            super(WatchToolPages.this.activity);
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (visibility == 0 && this.onShown != null && isShown()) {
                this.onShown.run();
            }
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == 0 && this.onShown != null && isShown()) {
                this.onShown.run();
            }
        }

        void addBadge(boolean calendarGlyph) {
            add(WatchToolPages.this.new Glyph(calendarGlyph), 0.5f, 0.091f, 0.12f, 0.12f, 0, true);
        }

        void add(View child, float xFraction, float yFraction, float widthFraction, float heightFraction, int textSize) {
            add(child, xFraction, yFraction, widthFraction, heightFraction, textSize, child instanceof Glyph);
        }

        void add(View child, float xFraction, float yFraction, float widthFraction, float heightFraction, int textSize, boolean squareSlot) {
            addView(child, new Slot(xFraction, yFraction, widthFraction, heightFraction, textSize, squareSlot));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int contentHeight;
            int width = View.MeasureSpec.getSize(widthMeasureSpec);
            int measuredHeight = Math.max(View.MeasureSpec.getSize(heightMeasureSpec), this.minimumContentHeight);
            for (int index = 0; index < getChildCount(); index++) {
                View child = getChildAt(index);
                Slot slot = (Slot) child.getLayoutParams();
                if (!(child instanceof Glyph) || (contentHeight = this.viewportHeight) <= 0) {
                    contentHeight = measuredHeight;
                }
                int slotWidth = Math.round(slot.widthFraction * width);
                int slotHeight = Math.round(slot.heightFraction * contentHeight);
                if (slot.squareSlot) {
                    slotWidth = Math.min(slotWidth, slotHeight);
                    slotHeight = slotWidth;
                }
                if (slot.textSize > 0) {
                    TextView labelView = (TextView) child;
                    int textViewportHeight = this.viewportHeight;
                    if (textViewportHeight <= 0) {
                        textViewportHeight = measuredHeight;
                    }
                    float textSize = (Math.min(width, textViewportHeight) * slot.textSize) / 225.0f;
                    if (labelView.getTextSize() != textSize) {
                        labelView.setTextSize(0, textSize);
                    }
                }
                child.measure(View.MeasureSpec.makeMeasureSpec(slotWidth, BasicMeasure.EXACTLY), View.MeasureSpec.makeMeasureSpec(slotHeight, BasicMeasure.EXACTLY));
            }
            setMeasuredDimension(width, measuredHeight);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int contentHeight;
            for (int index = 0; index < getChildCount(); index++) {
                View child = getChildAt(index);
                Slot slot = (Slot) child.getLayoutParams();
                int measuredWidth = child.getMeasuredWidth();
                int measuredHeight = child.getMeasuredHeight();
                if (!(child instanceof Glyph) || (contentHeight = this.viewportHeight) <= 0) {
                    contentHeight = bottom - top;
                }
                int childLeft = Math.round((slot.xFraction * (right - left)) - (measuredWidth / 2.0f));
                int childTop = Math.round((slot.yFraction * contentHeight) - (measuredHeight / 2.0f));
                child.layout(childLeft, childTop, measuredWidth + childLeft, measuredHeight + childTop);
            }
        }
    }

    private static final class Slot extends FrameLayout.LayoutParams {
        final float heightFraction;
        final boolean squareSlot;
        final int textSize;
        final float widthFraction;
        final float xFraction;
        final float yFraction;

        Slot(float xFraction, float yFraction, float widthFraction, float heightFraction, int textSize, boolean squareSlot) {
            super(0, 0);
            this.xFraction = xFraction;
            this.yFraction = yFraction;
            this.widthFraction = widthFraction;
            this.heightFraction = heightFraction;
            this.textSize = textSize;
            this.squareSlot = squareSlot;
        }
    }


    public static void drawText(Canvas canvas, Paint paint, String text, float centerX, float centerY, float textSize, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setColor(color);
        paint.setTextSize(textSize);
        canvas.drawText(text, centerX, centerY - ((paint.ascent() + paint.descent()) / 2.0f), paint);
    }


    public TextView label(CharSequence text, int color, boolean bold) {
        TextView labelView = new TextView(this.activity);
        labelView.setText(text);
        labelView.setTextColor(color);
        labelView.setGravity(17);
        labelView.setIncludeFontPadding(false);
        labelView.setSingleLine(true);
        if (bold) {
            labelView.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return labelView;
    }


    public void style(View target, int color, final Runnable action) {
        target.setBackground(new RippleDrawable(ColorStateList.valueOf(905969664), shape(color), null));
        target.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View clickedView) {
                action.run();
            }
        });
        target.setFocusable(true);
    }

    private GradientDrawable shape(int color) {
        return shape(color, 1000.0f);
    }

    private GradientDrawable shape(int color, float cornerRadius) {
        GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setColor(color);
        gradientDrawable.setCornerRadius(cornerRadius);
        return gradientDrawable;
    }

    private float dp(float value) {
        return value * this.activity.getResources().getDisplayMetrics().density;
    }

 }
