package com.dismal.kowearplus;

import android.app.Dialog;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;


final class AppActionsDialog extends Dialog {
    private float downX;
    private float downY;
    private boolean dragging;
    private final float minFlingDistance;
    private final float minFlingSpeed;
    private final View panel;
    private boolean settling;
    private final float slop;
    private VelocityTracker velocity;

    AppActionsDialog(Context context, WearViewport wearViewport) {
        super(context, R.style.Theme_SquareWear_FullScreenPicker);
        this.panel = wearViewport;
        float density = context.getResources().getDisplayMetrics().density;
        this.slop = Math.max(8.0f * density, ViewConfiguration.get(context).getScaledTouchSlop());
        this.minFlingDistance = 22.0f * density;
        this.minFlingSpeed = density * 600.0f;
        FrameLayout frameLayout = new FrameLayout(context);
        frameLayout.addView(wearViewport, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frameLayout);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent motionEvent) {
        if (this.settling) {
            return true;
        }
        int actionMasked = motionEvent.getActionMasked();
        if (actionMasked == 0) {
            clearGesture();
            this.downX = motionEvent.getX();
            this.downY = motionEvent.getY();
            this.velocity = VelocityTracker.obtain();
        }
        VelocityTracker velocityTracker = this.velocity;
        if (velocityTracker == null) {
            return super.dispatchTouchEvent(motionEvent);
        }
        velocityTracker.addMovement(motionEvent);
        float deltaX = motionEvent.getX() - this.downX;
        boolean shouldDismiss = false;
        if (actionMasked != 1) {
            if (actionMasked == 2) {
                if (!this.dragging) {
                    float verticalDistance = Math.abs(motionEvent.getY() - this.downY);
                    float touchSlop = this.slop;
                    if (deltaX > touchSlop && deltaX > verticalDistance * 1.35f) {
                        this.dragging = true;
                        MotionEvent motionEventObtain = MotionEvent.obtain(motionEvent);
                        motionEventObtain.setAction(3);
                        super.dispatchTouchEvent(motionEventObtain);
                        motionEventObtain.recycle();
                    } else if (verticalDistance > touchSlop && verticalDistance > Math.abs(deltaX) * 1.35f) {
                        clearGesture();
                    }
                }
                if (this.dragging) {
                    follow(deltaX);
                    return true;
                }
            } else if (actionMasked == 3 || actionMasked == 5) {
                if (this.dragging) {
                    finishDrag(false);
                    return true;
                }
                clearGesture();
            }
        } else {
            if (this.dragging) {
                follow(deltaX);
                this.velocity.computeCurrentVelocity(1000);
                float xVelocity = this.velocity.getXVelocity();
                float translationX = this.panel.getTranslationX();
                if ((translationX >= this.panel.getWidth() * 0.3f && xVelocity > (-this.minFlingSpeed)) || (translationX >= this.minFlingDistance && xVelocity >= this.minFlingSpeed)) {
                    shouldDismiss = true;
                }
                finishDrag(shouldDismiss);
                return true;
            }
            clearGesture();
        }
        return super.dispatchTouchEvent(motionEvent) || actionMasked == 0;
    }

    private void follow(float deltaX) {
        View panelView = this.panel;
        panelView.setTranslationX(Math.min(panelView.getWidth(), Math.max(0.0f, deltaX - this.slop)));
    }

    private void finishDrag(final boolean shouldDismiss) {
        clearGesture();
        this.settling = true;
        float targetTranslationX = shouldDismiss ? this.panel.getWidth() : 0.0f;
        this.panel.animate().translationX(targetTranslationX).setDuration(Math.round((Math.abs(targetTranslationX - this.panel.getTranslationX()) / Math.max(1, this.panel.getWidth())) * 95.0f) + 115).setInterpolator(new DecelerateInterpolator(1.5f)).withEndAction(new Runnable() {
            @Override // java.lang.Runnable
            public final void run() {
                AppActionsDialog.this.onDragSettled(shouldDismiss);
            }
        }).start();
    }


    /* synthetic */ void onDragSettled(boolean shouldDismiss) {
        this.settling = false;
        if (shouldDismiss) {
            Window window = getWindow();
            if (window != null) {
                window.setWindowAnimations(0);
            }
            dismiss();
        }
    }

    private void clearGesture() {
        this.dragging = false;
        VelocityTracker velocityTracker = this.velocity;
        if (velocityTracker != null) {
            velocityTracker.recycle();
            this.velocity = null;
        }
    }

    @Override
    protected void onStop() {
        this.panel.animate().cancel();
        clearGesture();
        super.onStop();
    }
}
