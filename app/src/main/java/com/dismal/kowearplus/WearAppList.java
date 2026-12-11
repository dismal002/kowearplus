package com.dismal.kowearplus;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.OverScroller;
import android.widget.ScrollView;
import androidx.core.view.ViewCompat;
import java.util.LinkedHashMap;
import java.util.Map;

final class WearAppList extends ScrollView {
    private boolean animateRestore;
    private final float density;
    private boolean[] entering;
    private boolean flung;
    private final View footer;
    private final Paint indicator;
    private final OverScroller inertia;
    private int movingRow;
    private String pendingMove;
    private boolean pendingRestore;
    private ViewportState pendingViewport;
    private ValueAnimator reflow;
    private float[] reflowOffsets;
    private float reflowProgress;
    private final boolean round;
    private final LinearLayout rows;
    private final ScreenShape screenShape;
    private ValueAnimator snap;
    private final Path track;
    private final boolean trapezoid;

    static final class ViewportState {
        final Map<String, Float> offsets = new LinkedHashMap();
        final int rawScroll;

        ViewportState(int scrollY) {
            this.rawScroll = scrollY;
        }
    }

    private static String keyOf(View row) {
        if (row.getTag() instanceof String) {
            return (String) row.getTag();
        }
        return null;
    }

    ViewportState captureViewport() {
        ViewportState pending;
        if (this.pendingRestore && (pending = this.pendingViewport) != null) {
            return pending;
        }
        if (getHeight() == 0) {
            return null;
        }
        ViewportState state = new ViewportState(getScrollY());
        for (int index = 0; index < this.rows.getChildCount(); index++) {
            View row = this.rows.getChildAt(index);
            String key = keyOf(row);
            if (key != null) {
                Map<String, Float> offsets = state.offsets;
                float rowOffset = scrollForRow(row) - getScrollY();
                float[] pendingOffsets = this.reflowOffsets;
                offsets.put(key, Float.valueOf(rowOffset + (pendingOffsets == null ? 0.0f : pendingOffsets[index] * (1.0f - this.reflowProgress))));
            }
        }
        return state;
    }

    void restoreViewport(ViewportState state, String moveTarget, boolean animate) {
        this.pendingViewport = state;
        this.pendingMove = moveTarget;
        this.animateRestore = animate;
        this.pendingRestore = (state == null && moveTarget == null) ? false : true;
    }

    boolean isScrolling() {
        if (this.flung || this.reflow != null) {
            return true;
        }
        ValueAnimator snapAnimator = this.snap;
        return snapAnimator != null && snapAnimator.isRunning();
    }

    private int clampScroll(int scroll) {
        return Math.max(0, Math.min(scroll, ((this.rows.getHeight() + getPaddingTop()) + getPaddingBottom()) - getHeight()));
    }

    private void applyViewport() {
        if (!this.pendingRestore || getHeight() == 0) {
            return;
        }
        this.pendingRestore = false;
        ViewportState state = this.pendingViewport;
        String moveTarget = this.pendingMove;
        this.pendingViewport = null;
        this.pendingMove = null;
        int targetScroll = state == null ? 0 : state.rawScroll;
        float closestOffset = Float.MAX_VALUE;
        int movingRowIndex = -1;
        for (int index = 0; index < this.rows.getChildCount(); index++) {
            View row = this.rows.getChildAt(index);
            String key = keyOf(row);
            if (key != null) {
                if (key.equals(moveTarget)) {
                    movingRowIndex = index;
                } else {
                    Float savedOffset = state == null ? null : state.offsets.get(key);
                    if (savedOffset != null && Math.abs(savedOffset.floatValue()) < closestOffset) {
                        closestOffset = Math.abs(savedOffset.floatValue());
                        targetScroll = Math.round(scrollForRow(row) - savedOffset.floatValue());
                    }
                }
            }
        }
        final int startScroll = clampScroll(targetScroll);
        final int endScroll = movingRowIndex >= 0 ? clampScroll(scrollForRow(this.rows.getChildAt(movingRowIndex))) : startScroll;
        if (!this.animateRestore || state == null || state.offsets.isEmpty() || getVisibility() != 0) {
            scrollTo(0, endScroll);
            return;
        }
        cancelReflow();
        int childCount = this.rows.getChildCount();
        this.reflowOffsets = new float[childCount];
        this.entering = new boolean[childCount];
        this.movingRow = movingRowIndex;
        float maxShift = getHeight() * 1.15f;
        boolean animate = startScroll != endScroll || movingRowIndex >= 0;
        for (int index = 0; index < childCount; index++) {
            View row = this.rows.getChildAt(index);
            String key = keyOf(row);
            if (key != null) {
                Float savedOffset = state.offsets.get(key);
                if (savedOffset == null) {
                    this.entering[index] = true;
                    this.reflowOffsets[index] = this.density * 12.0f;
                } else {
                    float delta = savedOffset.floatValue() - (scrollForRow(row) - startScroll);
                    float[] offsets = this.reflowOffsets;
                    if (index != movingRowIndex) {
                        delta = Math.max(-maxShift, Math.min(maxShift, delta));
                    }
                    offsets[index] = delta;
                }
                animate = (Math.abs(this.reflowOffsets[index]) > 1.0f) | animate;
            }
        }
        if (!animate) {
            this.reflowOffsets = null;
            this.entering = null;
            this.movingRow = -1;
            scrollTo(0, startScroll);
            return;
        }
        this.reflowProgress = 0.0f;
        scrollTo(0, startScroll);
        this.reflow = ValueAnimator.ofFloat(0.0f, 1.0f);
        this.reflow.setDuration(movingRowIndex >= 0 ? Math.min(230, Math.abs(endScroll - startScroll) / 3) + 310 : 230L);
        this.reflow.setInterpolator(new PathInterpolator(0.16f, 0.68f, 0.18f, 1.0f));
        this.reflow.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                WearAppList.this.animateReflowScroll(startScroll, endScroll, valueAnimator);
            }
        });
        this.reflow.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animator) {
                WearAppList.this.reflow = null;
                WearAppList.this.reflowOffsets = null;
                WearAppList.this.entering = null;
                WearAppList.this.movingRow = -1;
                WearAppList.this.updateRows();
            }
        });
        this.reflow.start();
    }


    /* synthetic */ void animateReflowScroll(int startScroll, int endScroll, ValueAnimator valueAnimator) {
        float fraction = ((Float) valueAnimator.getAnimatedValue()).floatValue();
        this.reflowProgress = fraction;
        int scroll = Math.round(startScroll + ((endScroll - startScroll) * fraction));
        if (scroll != getScrollY()) {
            scrollTo(0, scroll);
        } else {
            updateRows();
        }
    }

    private void cancelReflow() {
        ValueAnimator reflowAnimator = this.reflow;
        if (reflowAnimator != null) {
            reflowAnimator.cancel();
        }
    }

    WearAppList(Context context, LinearLayout rowContainer, ScreenShape screenShape, String paneTitle) {
        this(context, rowContainer, screenShape, paneTitle, null);
    }

    WearAppList(Context context, LinearLayout rowContainer, ScreenShape screenShape, String paneTitle, View footerView) {
        super(context);
        Paint indicatorPaint = new Paint(1);
        this.indicator = indicatorPaint;
        this.track = new Path();
        this.movingRow = -1;
        this.footer = footerView;
        this.inertia = new OverScroller(context);
        this.rows = rowContainer;
        ViewCompat.setAccessibilityPaneTitle(this, paneTitle);
        this.screenShape = screenShape;
        this.round = screenShape == ScreenShape.ROUND;
        boolean trapezoidShape = screenShape == ScreenShape.TRAPEZOID;
        this.trapezoid = trapezoidShape;
        float displayDensity = getResources().getDisplayMetrics().density;
        this.density = displayDensity;
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(2);
        setClipToPadding(false);
        rowContainer.setClipChildren(false);
        addView(rowContainer, new FrameLayout.LayoutParams(-1, -2));
        indicatorPaint.setStrokeWidth((trapezoidShape ? 7 : 6) * displayDensity);
        indicatorPaint.setStrokeCap(Paint.Cap.ROUND);
        indicatorPaint.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float sideFactor;
        int width = View.MeasureSpec.getSize(widthSpec);
        int height = View.MeasureSpec.getSize(heightSpec);
        float widthF = width;
        if (this.round) {
            sideFactor = 0.085f;
        } else {
            sideFactor = this.trapezoid ? 0.073f : 0.084f;
        }
        int sidePadding = Math.round(widthF * sideFactor);
        if (sidePadding != getPaddingLeft()) {
            setPadding(sidePadding, getPaddingTop(), sidePadding, getPaddingBottom());
        }
        super.onMeasure(widthSpec, heightSpec);
        int lastRowIndex = this.rows.getChildCount() - (this.footer == null ? 0 : 1);
        if (lastRowIndex == 0) {
            return;
        }
        int firstRowHeight = this.rows.getChildAt(0).getMeasuredHeight();
        View lastRow = this.rows.getChildAt(lastRowIndex - 1);
        int bottomMargin = ((LinearLayout.LayoutParams) lastRow.getLayoutParams()).bottomMargin;
        View footerRow = this.footer;
        if (footerRow != null) {
            bottomMargin += footerRow.getMeasuredHeight();
        }
        int topPadding = Math.max(0, (height - firstRowHeight) / 2);
        int bottomPadding = Math.max(0, ((height - lastRow.getMeasuredHeight()) / 2) - bottomMargin);
        if (topPadding == getPaddingTop() && bottomPadding == getPaddingBottom()) {
            return;
        }
        setPadding(sidePadding, topPadding, sidePadding, bottomPadding);
        super.onMeasure(widthSpec, heightSpec);
    }

    private int scrollForRow(View row) {
        return ((this.rows.getTop() + row.getTop()) + (row.getHeight() / 2)) - (getHeight() / 2);
    }

    private void cancelSnap() {
        ValueAnimator snapAnimator = this.snap;
        if (snapAnimator != null) {
            snapAnimator.cancel();
            this.snap = null;
        }
    }

    private void snapToNearest(float referenceY) {
        if (this.rows.getChildCount() == 0 || getHeight() == 0) {
            return;
        }
        int targetScroll = getScrollY();
        float closestDistance = Float.MAX_VALUE;
        for (int index = 0; index < this.rows.getChildCount(); index++) {
            View row = this.rows.getChildAt(index);
            if (row != this.footer) {
                int rowScroll = scrollForRow(row);
                float distance = Math.abs(rowScroll - referenceY);
                if (distance < closestDistance) {
                    targetScroll = rowScroll;
                    closestDistance = distance;
                }
            }
        }
        cancelSnap();
        int clampedScroll = Math.max(0, targetScroll);
        if (clampedScroll == getScrollY()) {
            return;
        }
        ValueAnimator snapAnimator = ValueAnimator.ofInt(getScrollY(), clampedScroll);
        this.snap = snapAnimator;
        snapAnimator.setDuration(Math.min(140, Math.abs(clampedScroll - getScrollY()) / 2) + 190);
        this.snap.setInterpolator(new DecelerateInterpolator(2.15f));
        this.snap.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                WearAppList.this.applySnapScroll(valueAnimator);
            }
        });
        this.snap.start();
    }

    /* synthetic */ void applySnapScroll(ValueAnimator valueAnimator) {
        scrollTo(0, ((Integer) valueAnimator.getAnimatedValue()).intValue());
    }

    @Override
    public void fling(int velocityY) {
        this.flung = true;
        cancelSnap();
        this.inertia.fling(0, getScrollY(), 0, Math.round(velocityY * 1.32f), 0, 0, 0, Math.max(0, ((this.rows.getHeight() + getPaddingTop()) + getPaddingBottom()) - getHeight()));
        postInvalidateOnAnimation();
    }

    @Override
    public void computeScroll() {
        super.computeScroll();
        if (this.flung) {
            if (this.inertia.computeScrollOffset()) {
                scrollTo(0, this.inertia.getCurrY());
            }
            if (this.inertia.isFinished()) {
                this.flung = false;
                snapToNearest(getScrollY());
            } else {
                postInvalidateOnAnimation();
            }
        }
    }

    private void stopMotion() {
        cancelSnap();
        cancelReflow();
        this.inertia.forceFinished(true);
        this.flung = false;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent motionEvent) {
        int actionMasked = motionEvent.getActionMasked();
        if (actionMasked == 0) {
            stopMotion();
        }
        boolean handled = super.dispatchTouchEvent(motionEvent);
        if ((actionMasked == 1 || actionMasked == 3) && !this.flung) {
            snapToNearest(getScrollY());
        }
        return handled;
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == 0 || this.inertia == null) {
            return;
        }
        stopMotion();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopMotion();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        applyViewport();
        updateRows();
    }

    @Override
    protected void onScrollChanged(int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
        super.onScrollChanged(scrollX, scrollY, oldScrollX, oldScrollY);
        updateRows();
    }


    public void updateRows() {
        float halfSizeFactor = 2.0f;
        float halfHeight = getHeight() / 2.0f;
        float zero = 0.0f;
        if (halfHeight <= 0.0f) {
            return;
        }
        int index = 0;
        while (index < this.rows.getChildCount()) {
            View row = this.rows.getChildAt(index);
            if (row != this.footer) {
                float[] offsets = this.reflowOffsets;
                float offset = offsets == null ? zero : offsets[index] * (1.0f - this.reflowProgress);
                float centerOffset = ((((this.rows.getTop() + row.getTop()) + (row.getHeight() / halfSizeFactor)) - getScrollY()) - halfHeight) + offset;
                if (Math.abs(centerOffset) > (row.getHeight() * 1.4f) + halfHeight && offset == zero && index != this.movingRow) {
                    row.setTranslationY(zero);
                    row.setTranslationX(zero);
                    row.setTranslationZ(zero);
                    row.setAlpha(1.0f);
                } else {
                    float distance = Math.min(1.0f, Math.abs(centerOffset) / halfHeight);
                    float curve = distance * distance * (3.0f - (distance * halfSizeFactor));
                    float scale = 1.0f - ((this.screenShape == ScreenShape.SQUARE ? 0.12f : 0.16f) * curve);
                    float shift = (-Math.max(-halfHeight, Math.min(halfHeight, centerOffset))) * 0.045f * curve;
                    if (this.screenShape != ScreenShape.SQUARE && row.getWidth() > 0) {
                        scale = Math.min(scale, Math.max(0.74f, (((getWidth() * this.screenShape.halfWidthAt(Math.max(0.06f, Math.min(0.96f, ((halfHeight + centerOffset) + shift) / getHeight())))) * halfSizeFactor) - (this.density * 12.0f)) / row.getWidth()));
                    }
                    float baseScale = scale;
                    float insetScale = 1.0f - (Math.min(1.0f, 1.55f * distance) * 0.095f);
                    float rowScale = baseScale * insetScale;
                    float arc = index == this.movingRow ? (float) Math.sin(((double) this.reflowProgress) * 3.141592653589793d) : zero;
                    float liftX = this.density * 6.0f * arc;
                    row.setScaleX(rowScale);
                    if (row instanceof LinearLayout) {
                        LinearLayout rowLayout = (LinearLayout) row;
                        int leadingIconIndex = (rowLayout.getChildCount() <= 0 || !(rowLayout.getChildAt(0) instanceof ImageView)) ? 0 : 1;
                        for (int childIndex = 0; childIndex < rowLayout.getChildCount(); childIndex++) {
                            rowLayout.getChildAt(childIndex).setScaleX(1.0f / insetScale);
                        }
                        if (leadingIconIndex != 0) {
                            View leadingIcon = rowLayout.getChildAt(0);
                            float rowCenterY = halfHeight + centerOffset + shift;
                            float iconShift = fitLeadingIcon(rowLayout, leadingIcon, rowCenterY, baseScale, rowScale, distance, liftX);
                            if (rowLayout.getChildCount() > 1) {
                                View label = rowLayout.getChildAt(1);
                                boolean rightToLeft = rowLayout.getLayoutDirection() == 1;
                                label.setPivotX(rightToLeft ? label.getWidth() : 0.0f);
                                label.setTranslationX(iconShift);
                                float reveal = smoothReveal(rowCenterY, getHeight() * 0.12f, getHeight() * 0.22f);
                                float iconCenter = leadingIcon.getLeft() + (leadingIcon.getWidth() / halfSizeFactor) + leadingIcon.getTranslationX();
                                float labelEdge = (rightToLeft ? label.getRight() : label.getLeft()) + iconShift;
                                float gap = ((rightToLeft ? iconCenter - labelEdge : labelEdge - iconCenter) - ((leadingIcon.getWidth() * leadingIcon.getScaleX()) / halfSizeFactor)) * rowScale;
                                float gapUnit = this.density;
                                label.setAlpha(Math.min(reveal, smoothReveal(gap, gapUnit * 1.0f, gapUnit * 6.0f)));
                            }
                        }
                    }
                    row.setScaleY(baseScale);
                    row.setTranslationY(shift + offset);
                    float rowAlpha = 1.0f - (0.14f * curve);
                    boolean[] enterStates = this.entering;
                    row.setAlpha(rowAlpha * ((enterStates == null || !enterStates[index]) ? 1.0f : 0.25f + (this.reflowProgress * 0.75f)));
                    row.setTranslationX(liftX);
                    row.setTranslationZ(this.density * 3.0f * arc);
                    if (!this.trapezoid && (row.getBackground() instanceof RippleDrawable)) {
                        RippleDrawable ripple = (RippleDrawable) row.getBackground();
                        if (ripple.getDrawable(0) instanceof GradientDrawable) {
                            ((GradientDrawable) ripple.getDrawable(0)).setCornerRadius(this.density * (WearStyle.ROW_HEIGHT_DP / 2.0f));
                        }
                    }
                }
            }
            index++;
        }
        invalidate();
    }

    private static float smoothReveal(float value, float start, float end) {
        float clamped = Math.max(0.0f, Math.min(1.0f, (value - start) / (end - start)));
        return clamped * clamped * (3.0f - (clamped * 2.0f));
    }

    private float fitLeadingIcon(LinearLayout rowLayout, View icon, float rowCenterY, float baseScale, float rowScale, float distance, float liftX) {
        float iconScale;
        int width = getWidth();
        int height = getHeight();
        float maxShift = 0.0f;
        if (icon.getWidth() == 0) {
            return 0.0f;
        }
        int iteration = 0;
        boolean rightToLeft = rowLayout.getLayoutDirection() == 1;
        float one = 1.0f;
        if (this.screenShape != ScreenShape.SQUARE) {
            float iconCenterY = rowCenterY + (((icon.getTop() + (icon.getHeight() / 2.0f)) - (rowLayout.getHeight() / 2.0f)) * baseScale);
            float halfIconWidth = (icon.getWidth() * baseScale) / 2.0f;
            float halfIconHeight = (icon.getHeight() * baseScale) / 2.0f;
            if (iconCenterY + halfIconHeight > 0.0f) {
                float heightF = height;
                if (iconCenterY - halfIconHeight < heightF) {
                    float left = this.rows.getLeft() + rowLayout.getLeft() + liftX + ((rowLayout.getWidth() * (1.0f - rowScale)) / 2.0f) + ((icon.getLeft() + (icon.getWidth() / 2.0f)) * rowScale);
                    if (rightToLeft) {
                        left = width - left;
                    }
                    float maxLeft = (this.density * 7.0f * distance) + left;
                    float widthF = width;
                    float centerX = widthF / 2.0f;
                    float scale = 1.0f;
                    while (iteration < 3) {
                        float halfIconHeightScaled = halfIconHeight * scale;
                        float halfWidth = (Math.min(this.screenShape.halfWidthAt(Math.max(0.0f, Math.min(one, (iconCenterY - halfIconHeightScaled) / heightF))), this.screenShape.halfWidthAt(Math.max(0.0f, Math.min(one, (halfIconHeightScaled + iconCenterY) / heightF)))) * widthF) - (((distance * 4.0f) + 4.0f) * this.density);
                        scale = Math.max(0.5f, Math.min(scale, halfWidth / halfIconWidth));
                        maxLeft = Math.max(maxLeft, Math.min((centerX - halfWidth) + (halfIconWidth * scale), centerX));
                        iteration++;
                        one = 1.0f;
                    }
                    maxShift = Math.max(0.0f, Math.min(centerX, maxLeft) - left);
                    iconScale = scale;
                } else {
                    iconScale = 1.0f;
                }
            } else {
                iconScale = 1.0f;
            }
        } else {
            iconScale = 1.0f;
        }
        icon.setScaleX((baseScale / rowScale) * iconScale);
        icon.setScaleY(iconScale);
        if (rightToLeft) {
            maxShift = -maxShift;
        }
        float translation = maxShift / rowScale;
        icon.setTranslationX(translation);
        return Math.copySign(Math.min(Math.abs(translation), this.density * 24.0f), translation);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        int scrollRange = computeVerticalScrollRange() - computeVerticalScrollExtent();
        if (scrollRange <= 0 || this.rows.getChildCount() < 2) {
            return;
        }
        float progress = Math.max(0.0f, Math.min(1.0f, getScrollY() / scrollRange));
        float scrollOffset = getScrollY();
        float width = getWidth();
        float height = getHeight();
        float strokeInset = (this.indicator.getStrokeWidth() / 2.0f) + (this.density * 2.0f);
        if (this.round) {
            this.indicator.setColor(WearStyle.TRACK);
            float arcTop = scrollOffset + strokeInset;
            float arcRight = width - strokeInset;
            float arcBottom = (scrollOffset + height) - strokeInset;
            canvas.drawArc(strokeInset, arcTop, arcRight, arcBottom, -29.0f, 58.0f, false, this.indicator);
            this.indicator.setColor(WearStyle.KNOB);
            canvas.drawArc(strokeInset, arcTop, arcRight, arcBottom, (progress * 40.0f) - 29.0f, 18.0f, false, this.indicator);
            return;
        }
        Paint paint = this.indicator;
        if (this.trapezoid) {
            paint.setColor(WearStyle.TRACK);
            drawFlatEdge(canvas, width, height, scrollOffset, strokeInset, 0.34f, 0.71f);
            this.indicator.setColor(WearStyle.KNOB);
            float highlightStart = (progress * 0.24f) + 0.34f;
            drawFlatEdge(canvas, width, height, scrollOffset, strokeInset, highlightStart, highlightStart + 0.13f);
            return;
        }
        float trackX = width - strokeInset;
        float trackTop = scrollOffset + (0.28f * height);
        float trackLength = height * 0.44f;
        paint.setColor(WearStyle.TRACK);
        canvas.drawLine(trackX, trackTop, trackX, trackTop + trackLength, this.indicator);
        this.indicator.setColor(WearStyle.KNOB);
        float knobTop = trackTop + (0.7f * trackLength * progress);
        canvas.drawLine(trackX, knobTop, trackX, knobTop + (trackLength * 0.3f), this.indicator);
    }

    private void drawFlatEdge(Canvas canvas, float width, float height, float scrollOffset, float strokeInset, float startY, float endY) {
        this.track.reset();
        for (int step = 0; step <= 12; step++) {
            float fraction = (((endY - startY) * step) / 12.0f) + startY;
            float edgeX = ((this.screenShape.halfWidthAt(fraction) + 0.5f) * width) - strokeInset;
            float pointY = (fraction * height) + scrollOffset;
            Path path = this.track;
            if (step == 0) {
                path.moveTo(edgeX, pointY);
            } else {
                path.lineTo(edgeX, pointY);
            }
        }
        canvas.drawPath(this.track, this.indicator);
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent motionEvent) {
        if (Build.VERSION.SDK_INT >= 26 && motionEvent.getActionMasked() == 8 && motionEvent.isFromSource(4194304)) {
            float axisValue = motionEvent.getAxisValue(26);
            if (axisValue != 0.0f) {
                stopMotion();
                snapToNearest(getScrollY() - ((axisValue * 58.0f) * this.density));
                return true;
            }
        }
        return super.onGenericMotionEvent(motionEvent);
    }
}
