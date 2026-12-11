package com.dismal.kowearplus;

import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import androidx.core.view.ViewCompat;

final class WearViewport extends FrameLayout {
    private static final String WATERMARK_SETTING = "have_water_mark";
    private int edgeGlowAlpha;
    private final Path outline;
    private ScreenShape shape;
    private Paint watermark;
    private ContentObserver watermarkObserver;
    private boolean watermarkVisible;

    void setEdgeGlow(float amount) {
        int alpha = Math.round((48.0f * amount) / (amount + 0.32f));
        if (alpha == this.edgeGlowAlpha) {
            return;
        }
        this.edgeGlowAlpha = alpha;
        invalidate();
    }

    WearViewport(Context context) {
        super(context);
        this.outline = new Path();
        this.shape = ScreenShape.SQUARE;
    }

    WearViewport withWatermark() {
        Paint watermarkPaint = new Paint(1);
        this.watermark = watermarkPaint;
        watermarkPaint.setColor(1307377632);
        this.watermark.setTypeface(Typeface.create("sans-serif-medium", 1));
        this.watermark.setTextAlign(Paint.Align.CENTER);
        return this;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (this.watermark == null) {
            return;
        }
        this.watermarkObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                WearViewport.this.refreshWatermark();
            }
        };
        getContext().getContentResolver().registerContentObserver(Settings.Global.getUriFor(WATERMARK_SETTING), false, this.watermarkObserver);
        refreshWatermark();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (this.watermarkObserver != null) {
            getContext().getContentResolver().unregisterContentObserver(this.watermarkObserver);
            this.watermarkObserver = null;
        }
        super.onDetachedFromWindow();
    }

    public void refreshWatermark() {
        boolean visible = Settings.Global.getInt(getContext().getContentResolver(), WATERMARK_SETTING, 0) == 1;
        if (visible == this.watermarkVisible) {
            return;
        }
        this.watermarkVisible = visible;
        invalidate();
    }

    private void drawWatermark(Canvas canvas) {
        float centerX = getWidth() / 2.0f;
        float centerY = getHeight() / 2.0f;
        this.watermark.setTextSize(Math.min(getWidth(), getHeight()) * 0.23f);
        canvas.drawText("KoCleo", centerX, centerY - ((this.watermark.ascent() + this.watermark.descent()) / 2.0f), this.watermark);
    }

    void setShape(ScreenShape screenShape) {
        this.shape = screenShape;
        updateOutline(getWidth(), getHeight());
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = View.MeasureSpec.getSize(widthSpec);
        int height = View.MeasureSpec.getSize(heightSpec);
        int horizontalPadding = this.shape == ScreenShape.ROUND ? Math.max(0, (width - height) / 2) : 0;
        int verticalPadding = this.shape == ScreenShape.ROUND ? Math.max(0, (height - width) / 2) : 0;
        if (getPaddingLeft() != horizontalPadding || getPaddingTop() != verticalPadding) {
            setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        updateOutline(width, height);
    }

    private void updateOutline(int width, int height) {
        this.outline.reset();
        if (width == 0 || height == 0) {
            return;
        }
        if (this.shape == ScreenShape.ROUND) {
            this.outline.addCircle(width / 2.0f, height / 2.0f, Math.min(width, height) / 2.0f, Path.Direction.CW);
            return;
        }
        if (this.shape == ScreenShape.TRAPEZOID) {
            float heightF = height;
            float arcHeight = 0.59f * heightF;
            float degrees = (float) Math.toDegrees(Math.asin((heightF - arcHeight) / arcHeight));
            this.outline.addArc(new RectF(0.0f, 0.0f, width, arcHeight * 2.0f), 180.0f - degrees, (degrees * 2.0f) + 180.0f);
            this.outline.close();
        }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        int saveCount = canvas.save();
        if (this.shape != ScreenShape.SQUARE) {
            canvas.clipPath(this.outline);
        }
        super.dispatchDraw(canvas);
        if (this.watermarkVisible) {
            drawWatermark(canvas);
        }
        int glowAlpha = this.edgeGlowAlpha;
        if (glowAlpha != 0) {
            canvas.drawColor((glowAlpha << 24) | ViewCompat.MEASURED_SIZE_MASK);
        }
        canvas.restoreToCount(saveCount);
    }

    boolean contains(float touchX, float touchY) {
        int width = getWidth();
        int height = getHeight();
        if (touchX >= 0.0f && touchY >= 0.0f) {
            float widthF = width;
            if (touchX < widthF) {
                float heightF = height;
                if (touchY < heightF) {
                    float offsetX = touchX - (widthF / 2.0f);
                    if (this.shape != ScreenShape.ROUND) {
                        return this.shape != ScreenShape.TRAPEZOID || Math.abs(offsetX) <= widthF * ScreenShape.trapezoidHalfWidth(touchY / heightF);
                    }
                    float offsetY = touchY - (heightF / 2.0f);
                    float radius = Math.min(width, height) / 2.0f;
                    return (offsetX * offsetX) + (offsetY * offsetY) <= radius * radius;
                }
            }
        }
        return false;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent motionEvent) {
        if (motionEvent.getActionMasked() != 0 || contains(motionEvent.getX(), motionEvent.getY())) {
            return super.dispatchTouchEvent(motionEvent);
        }
        return false;
    }
}
