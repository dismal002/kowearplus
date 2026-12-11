package com.dismal.kowearplus;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * Full screen duration picker for a custom timer. The user turns a dial around the edge of the
 * screen to choose a length between one and sixty minutes and then confirms it.
 */
final class TimerPickerDialog extends Dialog {

    interface Listener {
        void onMinutesChosen(int minutes);
    }

    private static final int MAX_MINUTES = 60;
    private static final int MIN_MINUTES = 1;

    private final DialView dial;
    private final Listener listener;
    private int minutes;

    TimerPickerDialog(Context context, Listener listener) {
        super(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        this.listener = listener;
        this.minutes = 5;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout content = new FrameLayout(context);
        content.setBackgroundColor(WearStyle.SURFACE);
        this.dial = new DialView(context);
        content.addView(this.dial, new FrameLayout.LayoutParams(-1, -1));
        ConfirmButton confirmButton = new ConfirmButton(context);
        int screenSide = Math.min(context.getResources().getDisplayMetrics().widthPixels, context.getResources().getDisplayMetrics().heightPixels);
        int buttonSide = Math.round(screenSide * 0.15f);
        FrameLayout.LayoutParams buttonParams = new FrameLayout.LayoutParams(buttonSide, buttonSide, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        buttonParams.bottomMargin = Math.round(screenSide * 0.03f);
        confirmButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View clickedView) {
                TimerPickerDialog.this.confirm();
            }
        });
        confirmButton.setFocusable(true);
        confirmButton.setContentDescription(context.getString(R.string.timer_done));
        content.addView(confirmButton, buttonParams);
        setContentView(content);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(WearStyle.SURFACE));
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        setCanceledOnTouchOutside(false);
    }

    private void confirm() {
        if (this.listener != null) {
            this.listener.onMinutesChosen(this.minutes);
        }
        dismiss();
    }

    private void setMinutes(int newMinutes) {
        int clamped = Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, newMinutes));
        if (this.minutes == clamped) {
            return;
        }
        this.minutes = clamped;
        this.dial.setMinutes(clamped);
    }

    @Override
    public void onBackPressed() {
        cancel();
    }

    private final class DialView extends View {
        private final Paint arcPaint;
        private final float centerYFraction;
        private boolean dragging;
        private final Paint handlePaint;
        private int shownMinutes;
        private float startAngle;
        private int startMinutes;
        private final Paint textPaint;
        private final Paint trackPaint;

        DialView(Context context) {
            super(context);
            Paint track = new Paint(1);
            this.trackPaint = track;
            Paint arc = new Paint(1);
            this.arcPaint = arc;
            Paint handle = new Paint(1);
            this.handlePaint = handle;
            Paint text = new Paint(1);
            this.textPaint = text;
            this.centerYFraction = 0.45f;
            this.shownMinutes = 5;
            track.setStyle(Paint.Style.STROKE);
            track.setColor(WearStyle.SURFACE_RAISED);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(WearStyle.ACCENT);
            handle.setStyle(Paint.Style.FILL);
            handle.setColor(WearStyle.ACCENT);
            text.setColor(WearStyle.TEXT_PRIMARY);
            text.setTextAlign(Paint.Align.CENTER);
            updateDescription();
        }

        void setMinutes(int value) {
            this.shownMinutes = value;
            updateDescription();
            invalidate();
        }

        private void updateDescription() {
            setContentDescription(getContext().getString(R.string.timer_row_minutes, Integer.valueOf(this.shownMinutes)));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float minSide = Math.min(getWidth(), getHeight());
            float centerX = getWidth() / 2.0f;
            float centerY = getHeight() * this.centerYFraction;
            float radius = minSide * 0.33f;
            float stroke = minSide * 0.05f;
            this.trackPaint.setStrokeWidth(stroke);
            this.arcPaint.setStrokeWidth(stroke);
            canvas.drawCircle(centerX, centerY, radius, this.trackPaint);
            float sweep = 360.0f * (this.shownMinutes / (float) MAX_MINUTES);
            canvas.drawArc(centerX - radius, centerY - radius, centerX + radius, centerY + radius, -90.0f, sweep, false, this.arcPaint);
            double angle = Math.toRadians(-90.0f + sweep);
            float handleX = centerX + (radius * (float) Math.cos(angle));
            float handleY = centerY + (radius * (float) Math.sin(angle));
            canvas.drawCircle(handleX, handleY, minSide * 0.042f, this.handlePaint);
            this.textPaint.setTextSize(minSide * 0.16f);
            String label = getContext().getString(R.string.timer_row_minutes, Integer.valueOf(this.shownMinutes));
            float baseline = centerY - ((this.textPaint.ascent() + this.textPaint.descent()) / 2.0f);
            canvas.drawText(label, centerX, baseline, this.textPaint);
        }

        private float angleOf(MotionEvent motionEvent) {
            float centerX = getWidth() / 2.0f;
            float centerY = getHeight() * this.centerYFraction;
            return (float) Math.toDegrees(Math.atan2(motionEvent.getY() - centerY, motionEvent.getX() - centerX));
        }

        @Override
        public boolean onTouchEvent(MotionEvent motionEvent) {
            int action = motionEvent.getActionMasked();
            if (action == 0) {
                float deltaX = motionEvent.getX() - (getWidth() / 2.0f);
                float deltaY = motionEvent.getY() - (getHeight() * this.centerYFraction);
                float radius = (float) Math.sqrt((deltaX * deltaX) + (deltaY * deltaY));
                if (radius < Math.min(getWidth(), getHeight()) * 0.17f) {
                    return false;
                }
                this.dragging = true;
                this.startAngle = angleOf(motionEvent);
                this.startMinutes = this.shownMinutes;
                ViewGroup parent = (ViewGroup) getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }
            if (action == 2) {
                if (!this.dragging) {
                    return false;
                }
                float delta = angleOf(motionEvent) - this.startAngle;
                while (delta > 180.0f) {
                    delta -= 360.0f;
                }
                while (delta < -180.0f) {
                    delta += 360.0f;
                }
                TimerPickerDialog.this.setMinutes(this.startMinutes + Math.round(delta / (360.0f / MAX_MINUTES)));
                return true;
            }
            if (action == 1 || action == 3) {
                this.dragging = false;
                return true;
            }
            return false;
        }
    }

    private final class ConfirmButton extends View {
        private final Path check;
        private final Paint fillPaint;
        private final Paint paint;

        ConfirmButton(Context context) {
            super(context);
            setBackground(new ColorDrawable(Color.TRANSPARENT));
            Paint paint = new Paint(1);
            this.paint = paint;
            Paint fill = new Paint(1);
            this.fillPaint = fill;
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(WearStyle.ACCENT);
            Path path = new Path();
            this.check = path;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.6f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(WearStyle.ON_ACCENT);
            path.moveTo(5.5f, 12.5f);
            path.lineTo(10.0f, 17.0f);
            path.lineTo(19.0f, 8.0f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float minSide = Math.min(getWidth(), getHeight());
            canvas.drawCircle(getWidth() / 2.0f, getHeight() / 2.0f, minSide / 2.0f, this.fillPaint);
            float scale = (minSide * 0.62f) / 24.0f;
            int saveCount = canvas.save();
            canvas.translate(getWidth() / 2.0f, getHeight() / 2.0f);
            canvas.scale(scale, scale);
            canvas.translate(-12.25f, -12.5f);
            canvas.drawPath(this.check, this.paint);
            canvas.restoreToCount(saveCount);
        }
    }
}
