package com.dismal.kowearplus;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.List;

final class FaceChooser extends Dialog {
    private final Activity activity;
    private final Action apply;
    private int cardHeight;
    private int cardWidth;
    private final FrameLayout[] cards;
    private Dots dots;
    private float downX;
    private float downY;
    private float dragStart;
    private boolean enterPending;
    private final FillClock fill;
    private final boolean haveBattery;
    private boolean horizontal;
    private final List<String> names;
    private boolean opening;
    private final Action pick;
    private float position;
    private final Posters posters;
    private final WearViewport[] previews;
    private final Action remove;
    private final boolean[] requested;
    private int selected;
    private ValueAnimator settle;
    private final ScreenShape shape;
    private float span;
    private final List<ClockStyle> styles;
    private final ImageView[] thumbnails;
    private final int touchSlop;
    private VelocityTracker velocity;
    private final WearViewport viewport;

    interface Action {
        void run(String faceName);
    }

    interface FillClock {
        void fill(ClockFace clockFace);
    }

    interface Posters {

        public interface Result {
            void ready(Bitmap bitmap);
        }

        void load(String faceName, Result result);
    }

    FaceChooser(Activity activity, ScreenShape screenShape, boolean haveBattery, List<ClockStyle> styles, List<String> names, int initialSelection, Action applyAction, Action removeAction, Action pickAction, Posters posters, FillClock fillClock) {
        super(activity, R.style.Theme_SquareWear_FullScreenPicker);
        this.activity = activity;
        this.names = names;
        this.styles = styles;
        FrameLayout[] newCards = new FrameLayout[styles.size() + names.size() + 1];
        this.cards = newCards;
        this.thumbnails = new ImageView[newCards.length];
        this.previews = new WearViewport[newCards.length];
        this.requested = new boolean[newCards.length];
        this.selected = Math.max(0, Math.min(newCards.length - 1, initialSelection));
        this.shape = screenShape;
        this.haveBattery = haveBattery;
        this.touchSlop = Math.max(dp(7), ViewConfiguration.get(activity).getScaledTouchSlop());
        this.apply = applyAction;
        this.remove = removeAction;
        this.pick = pickAction;
        this.posters = posters;
        this.fill = fillClock;
        WearViewport wearViewportWithWatermark = new WearViewport(activity).withWatermark();
        this.viewport = wearViewportWithWatermark;
        wearViewportWithWatermark.setShape(screenShape);
        wearViewportWithWatermark.setBackgroundColor(WearStyle.BACKGROUND);
        setContentView(wearViewportWithWatermark);
        setCanceledOnTouchOutside(false);
        wearViewportWithWatermark.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public final void onLayoutChange(View changedView, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight, int oldBottom) {
                FaceChooser.this.rebuildCardsOnSizeChange(changedView, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom);
            }
        });
    }

    /* synthetic */ void rebuildCardsOnSizeChange(View changedView, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight, int oldBottom) {
        if (this.dots != null && right - left == oldRight - oldLeft && bottom - top == oldBottom - oldTop) {
            return;
        }
        this.viewport.post(new Runnable() {
            @Override
            public final void run() {
                FaceChooser.this.buildCardsWhenShown();
            }
        });
    }


    /* synthetic */ void buildCardsWhenShown() {
        if (!isShowing() || this.opening) {
            return;
        }
        buildCards();
    }


    void open(boolean animateIn) {
        boolean hasNextFace = false;
        if (animateIn) {
            hasNextFace = this.selected < this.cards.length - 1;
        }
        this.enterPending = hasNextFace;
        if (hasNextFace) {
            this.viewport.setBackgroundColor(0);
        }
        Window window = getWindow();
        if (window != null) {
            window.setWindowAnimations(this.enterPending ? 0 : R.style.Animation_SquareWear_AppActions);
            WindowCompat.setDecorFitsSystemWindows(window, false);
            if (Build.VERSION.SDK_INT < 30) {
                window.addFlags(33554432);
            }
        }
        show();
        if (window != null) {
            window.setLayout(-1, -1);
            WindowCompat.getInsetsController(window, this.viewport).hide(WindowInsetsCompat.Type.systemBars());
        }
        // Safety net: whatever the animation does, the chooser must take touch again soon.
        this.viewport.postDelayed(new Runnable() {
            @Override
            public void run() {
                FaceChooser.this.opening = false;
            }
        }, 600L);
    }

    private void buildCards() {
        int width = (this.viewport.getWidth() - this.viewport.getPaddingLeft()) - this.viewport.getPaddingRight();
        int height = (this.viewport.getHeight() - this.viewport.getPaddingTop()) - this.viewport.getPaddingBottom();
        if (width <= 0 || height <= 0) {
            return;
        }
        stopSettle();
        this.viewport.removeAllViews();
        this.cardWidth = width;
        float widthPx = width;
        this.span = widthPx;
        this.cardHeight = height;
        int cardIndex = 0;
        while (true) {
            FrameLayout[] existingCards = this.cards;
            if (cardIndex >= existingCards.length) {
                break;
            }
            existingCards[cardIndex] = null;
            this.previews[cardIndex] = null;
            this.thumbnails[cardIndex] = null;
            this.requested[cardIndex] = false;
            cardIndex++;
        }
        float heightPx = height;
        int dotsHeight = Math.min(dp(24), Math.round(0.105f * heightPx));
        this.dots = new Dots();
        FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(Math.min(Math.round(widthPx * 0.68f), Math.max(dp(44), dp(9) * Math.min(this.cards.length, 9))), dotsHeight, 49);
        layoutParams.topMargin = Math.round((heightPx * 0.948f) - (dotsHeight / 2.0f));
        this.viewport.addView(this.dots, layoutParams);
        positionCards(this.selected);
        updateSelection();
        // The face picker must never stay deaf to touch, whatever the animation does.
        this.viewport.postDelayed(new Runnable() {
            @Override
            public void run() {
                FaceChooser.this.opening = false;
                FaceChooser.this.enterPending = false;
            }
        }, 700L);
        if (this.enterPending) {
            this.enterPending = false;
            this.opening = true;
            OneShotPreDrawListener.add(this.viewport, new Runnable() {
                @Override
                public final void run() {
                    FaceChooser.this.animateFaceOnFirstDraw();
                }
            });
        }
    }


    /* synthetic */ void animateFaceOnFirstDraw() {
        if (isShowing()) {
            this.viewport.setBackgroundColor(WearStyle.BACKGROUND);
            WearViewport wearViewport = this.previews[this.selected];
            if (wearViewport == null || wearViewport.getWidth() == 0) {
                this.opening = false;
            } else {
                int faceIndex = this.selected;
                animateFace(wearViewport, faceIndex, mediaNameAt(faceIndex), true);
            }
        }
    }

    /** The built-in face on this card, or null when the card shows an imported badge. */
    private ClockStyle styleAt(int cardIndex) {
        if (cardIndex < 0 || cardIndex >= this.styles.size()) {
            return null;
        }
        return this.styles.get(cardIndex);
    }

    /** The imported badge on this card, or an empty string for built-in and new-face cards. */
    private String mediaNameAt(int cardIndex) {
        int mediaIndex = cardIndex - this.styles.size();
        if (mediaIndex < 0 || mediaIndex >= this.names.size()) {
            return "";
        }
        return this.names.get(mediaIndex);
    }

    private void keepNearby(int centerIndex) {
        FrameLayout nearbyCard;
        for (int cardIndex = 0; cardIndex < this.cards.length; cardIndex++) {
            if (Math.abs(cardIndex - centerIndex) > 1 && (nearbyCard = this.cards[cardIndex]) != null) {
                this.viewport.removeView(nearbyCard);
                this.cards[cardIndex] = null;
                this.previews[cardIndex] = null;
                this.thumbnails[cardIndex] = null;
                this.requested[cardIndex] = false;
            }
        }
        for (int nearbyIndex = Math.max(0, centerIndex - 1); nearbyIndex <= Math.min(this.cards.length - 1, centerIndex + 1); nearbyIndex++) {
            if (this.cards[nearbyIndex] == null) {
                FrameLayout frameLayoutBuildCard = buildCard(nearbyIndex, this.cardWidth, this.cardHeight);
                this.cards[nearbyIndex] = frameLayoutBuildCard;
                this.viewport.addView(frameLayoutBuildCard, 0, new FrameLayout.LayoutParams(-1, -1));
            }
        }
    }

    private FrameLayout buildCard(final int cardIndex, int cardWidth, int cardHeight) {
        int faceWidth;
        String labelText;
        final boolean isNewFace = cardIndex == this.cards.length - 1;
        final ClockStyle style = isNewFace ? null : styleAt(cardIndex);
        final String faceName = mediaNameAt(cardIndex);
        boolean zIsEmpty = faceName.isEmpty();
        boolean hasMedia = !zIsEmpty;
        float cardHeightPx = cardHeight;
        int faceHeight = Math.round(0.5f * cardHeightPx);
        if (this.shape == ScreenShape.ROUND) {
            faceWidth = faceHeight;
        } else {
            float cardWidthPx = cardWidth;
            faceWidth = Math.min(Math.round(0.65f * cardWidthPx), Math.round((faceHeight * cardWidthPx) / cardHeightPx));
        }
        FrameLayout frameLayout = new FrameLayout(this.activity);
        final WearViewport wearViewport = new WearViewport(this.activity);
        this.previews[cardIndex] = wearViewport;
        wearViewport.setShape(this.shape);
        int cardColor = isNewFace ? WearStyle.SURFACE_SELECTED : ViewCompat.MEASURED_STATE_MASK;
        FrameLayout frameLayout2 = new FrameLayout(this.activity);
        frameLayout2.setBackgroundColor(cardColor);
        wearViewport.addView(frameLayout2, new FrameLayout.LayoutParams(-1, -1));
        if (this.shape == ScreenShape.SQUARE) {
            wearViewport.setBackground(surface(cardColor, dp(18)));
            wearViewport.setClipToOutline(true);
        }
        if (isNewFace) {
            frameLayout2.addView(text("+", 43, WearStyle.ACCENT, false), new FrameLayout.LayoutParams(-1, -1));
        } else {
            if (!zIsEmpty) {
                ImageView imageViewNewPoster = newPoster();
                this.thumbnails[cardIndex] = imageViewNewPoster;
                frameLayout2.addView(imageViewNewPoster, new FrameLayout.LayoutParams(-1, -1));
            }
            ClockFace clockFace = new ClockFace(this.activity, this.shape, style != null ? style : ClockStyle.PLAIN, hasMedia, this.haveBattery);
            clockFace.setImportantForAccessibility(2);
            this.fill.fill(clockFace);
            frameLayout2.addView(clockFace, new FrameLayout.LayoutParams(-1, -1));
        }
        if (isNewFace) {
            labelText = getContext().getString(R.string.face_new);
        } else if (style != null) {
            labelText = getContext().getString(style.labelRes);
        } else {
            labelText = getContext().getString(R.string.face_electronic_badge);
        }
        wearViewport.setContentDescription(isNewFace ? getContext().getString(R.string.face_choose_media) : labelText);
        wearViewport.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View view) {
                FaceChooser.this.onCardClicked(isNewFace, wearViewport, cardIndex, faceName, view);
            }
        });
        float cardWidthPx = cardWidth;
        add(frameLayout, text(labelText, 18, WearStyle.TEXT_PRIMARY, true), Math.round(0.67f * cardWidthPx), Math.min(dp(27), Math.round(0.14f * cardHeightPx)), cardHeightPx * 0.108f);
        add(frameLayout, wearViewport, faceWidth, faceHeight, cardHeightPx * 0.453f);
        if (!zIsEmpty || isNewFace) {
            add(frameLayout, text(getContext().getString(R.string.face_media_hint), 11, WearStyle.TEXT_SECONDARY, false), Math.round(0.8f * cardWidthPx), Math.min(dp(21), Math.round(0.082f * cardHeightPx)), 0.742f * cardHeightPx);
        }
        if (zIsEmpty) {
            return frameLayout;
        }
        LinearLayout linearLayout = new LinearLayout(this.activity);
        int actionHeight = Math.min(dp(39), Math.round(0.132f * cardHeightPx));
        View appActionIcon = new AppActionIcon(this.activity, AppActionIcon.Kind.DELETE, -10998231, false);
        styleAction(appActionIcon, getContext().getString(R.string.face_delete), -606023, true, new Runnable() {
            @Override
            public final void run() {
                FaceChooser.this.askDeleteFace(faceName);
            }
        });
        linearLayout.addView(appActionIcon, new LinearLayout.LayoutParams(0, -1, 1.0f));
        ImageView changeBadgeIcon = new ImageView(this.activity);
        changeBadgeIcon.setImageResource(R.drawable.ic_badge_change);
        changeBadgeIcon.setScaleType(ImageView.ScaleType.CENTER);
        styleAction(changeBadgeIcon, getContext().getString(R.string.face_change_media), WearStyle.ACCENT, false, new Runnable() {
            @Override
            public final void run() {
                FaceChooser.this.pickReplacementMedia(faceName);
            }
        });
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(0, -1, 1.0f);
        layoutParams.setMarginStart(dp(7));
        linearLayout.addView(changeBadgeIcon, layoutParams);
        add(frameLayout, linearLayout, Math.round(cardWidthPx * 0.48f), actionHeight, cardHeightPx * 0.856f);
        return frameLayout;
    }


    /* synthetic */ void onCardClicked(boolean isNewFace, WearViewport preview, int faceIndex, String faceName, View clickedView) {
        if (this.opening) {
            return;
        }
        if (isNewFace) {
            dismiss();
            this.pick.run("");
        } else {
            openFace(preview, faceIndex, faceName);
        }
    }

    /* synthetic */ void pickReplacementMedia(String faceName) {
        dismiss();
        this.pick.run(faceName);
    }

    private ImageView newPoster() {
        ImageView imageView = new ImageView(this.activity);
        imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        imageView.setImportantForAccessibility(2);
        return imageView;
    }

    private void styleAction(View actionView, String description, int backgroundColor, boolean alignStart, final Runnable action) {
        float largeRadius = dp(24);
        float smallRadius = dp(6);
        float leftRadius = alignStart ? largeRadius : smallRadius;
        float rightRadius = alignStart ? smallRadius : largeRadius;
        GradientDrawable gradientDrawableSurface = surface(backgroundColor, 0.0f);
        gradientDrawableSurface.setCornerRadii(new float[]{leftRadius, leftRadius, rightRadius, rightRadius, rightRadius, rightRadius, leftRadius, leftRadius});
        actionView.setBackground(new RippleDrawable(ColorStateList.valueOf(1140850688), gradientDrawableSurface, null));
        actionView.setContentDescription(description);
        actionView.setFocusable(true);
        actionView.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View clickedView) {
                FaceChooser.this.runActionUnlessOpening(action, clickedView);
            }
        });
    }

    /* synthetic */ void runActionUnlessOpening(Runnable action, View clickedView) {
        if (this.opening) {
            return;
        }
        action.run();
    }
 
    public void askDeleteFace(final String faceName) {
        new AlertDialog.Builder(this.activity).setTitle(getContext().getString(R.string.face_delete_title)).setNegativeButton(getContext().getString(R.string.action_cancel), (DialogInterface.OnClickListener) null).setPositiveButton(getContext().getString(R.string.action_delete), new DialogInterface.OnClickListener() {
            @Override
            public final void onClick(DialogInterface dialog, int which) {
                FaceChooser.this.onDeleteConfirmed(faceName, dialog, which);
            }
        }).show();
    }


    /* synthetic */ void onDeleteConfirmed(String faceName, DialogInterface dialog, int which) {
        dismiss();
        this.remove.run(faceName);
    }

    private void requestPoster(final int cardIndex) {
        final ImageView thumbnail = this.thumbnails[cardIndex];
        if (thumbnail != null) {
            boolean[] alreadyRequested = this.requested;
            if (alreadyRequested[cardIndex]) {
                return;
            }
            String mediaName = mediaNameAt(cardIndex);
            if (mediaName.isEmpty()) {
                return;
            }
            alreadyRequested[cardIndex] = true;
            this.posters.load(mediaName, new Posters.Result() {
                @Override
                public final void ready(Bitmap poster) {
                    FaceChooser.this.showPosterThumbnail(cardIndex, thumbnail, poster);
                }
            });
        }
    }

    /* synthetic */ void showPosterThumbnail(int cardIndex, ImageView thumbnail, Bitmap poster) {
        if (isShowing() && this.thumbnails[cardIndex] == thumbnail && poster != null) {
            thumbnail.setImageBitmap(poster);
        }
    }

    private void openFace(View preview, int faceIndex, String faceName) {
        if (this.opening || this.enterPending) {
            return;
        }
        animateFace(preview, faceIndex, faceName, false);
    }

    private void animateFace(final View sourcePreview, int faceIndex, final String faceName, final boolean animateIn) {
        boolean zIsEmpty = faceName.isEmpty();
        boolean hasMedia = !zIsEmpty;
        this.opening = true;
        stopSettle();
        int[] sourceLocation = new int[2];
        int[] viewportLocation = new int[2];
        sourcePreview.getLocationInWindow(sourceLocation);
        this.viewport.getLocationInWindow(viewportLocation);
        int width = (this.viewport.getWidth() - this.viewport.getPaddingLeft()) - this.viewport.getPaddingRight();
        int height = (this.viewport.getHeight() - this.viewport.getPaddingTop()) - this.viewport.getPaddingBottom();
        FrameLayout card = this.cards[faceIndex];
        float widthPx = width;
        final float startScaleX = (sourcePreview.getWidth() * card.getScaleX()) / widthPx;
        float scaledHeight = sourcePreview.getHeight() * card.getScaleY();
        float heightPx = height;
        final float startScaleY = scaledHeight / heightPx;
        final float startOffsetX = ((sourceLocation[0] - viewportLocation[0]) - this.viewport.getPaddingLeft()) + ((widthPx * (startScaleX - 1.0f)) / 2.0f);
        final float startOffsetY = ((sourceLocation[1] - viewportLocation[1]) - this.viewport.getPaddingTop()) + ((heightPx * (startScaleY - 1.0f)) / 2.0f);
        final WearViewport facePreview = new WearViewport(this.activity);
        facePreview.setShape(this.shape);
        FrameLayout previewContent = new FrameLayout(this.activity);
        previewContent.setBackgroundColor(ViewCompat.MEASURED_STATE_MASK);
        if (!zIsEmpty) {
            final ImageView posterView = newPoster();
            posterView.setImageDrawable(this.thumbnails[faceIndex].getDrawable());
            previewContent.addView(posterView, new FrameLayout.LayoutParams(-1, -1));
            if (posterView.getDrawable() == null) {
                this.posters.load(faceName, new Posters.Result() {
                    @Override
                    public final void ready(Bitmap poster) {
                        posterView.setImageBitmap(poster);
                    }
                });
            }
        }
        ClockStyle previewStyle = styleAt(faceIndex);
        ClockFace clockFace = new ClockFace(this.activity, this.shape, previewStyle != null ? previewStyle : ClockStyle.PLAIN, hasMedia, this.haveBattery);
        this.fill.fill(clockFace);
        previewContent.addView(clockFace, new FrameLayout.LayoutParams(-1, -1));
        facePreview.addView(previewContent, new FrameLayout.LayoutParams(-1, -1));
        facePreview.setImportantForAccessibility(4);
        if (this.shape == ScreenShape.SQUARE) {
            facePreview.setBackground(surface(ViewCompat.MEASURED_STATE_MASK, dp(18) / Math.max(0.01f, startScaleX)));
            facePreview.setClipToOutline(true);
        }
        this.viewport.addView(facePreview, new FrameLayout.LayoutParams(width, height, 17));
        sourcePreview.setVisibility(4);
        float animationStart = animateIn ? 1.0f : 0.0f;
        positionZoom(facePreview, startScaleX, startScaleY, startOffsetX, startOffsetY, animationStart);
        if (animateIn) {
            setChooserChrome(0.0f);
        }
        ValueAnimator valueAnimatorOfFloat = ValueAnimator.ofFloat(animationStart, 1.0f - animationStart);
        this.settle = valueAnimatorOfFloat;
        valueAnimatorOfFloat.setDuration(290L);
        this.settle.setInterpolator(new DecelerateInterpolator(1.5f));
        this.settle.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                FaceChooser.this.updateFaceAnimation(facePreview, startScaleX, startScaleY, startOffsetX, startOffsetY, valueAnimator);
            }
        });
        this.settle.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animator) {
                this.cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animator) {
                if (!FaceChooser.this.isShowing()) {
                    FaceChooser.this.opening = false;
                    return;
                }
                if (this.cancelled) {
                    // A cancelled opening animation must not leave the chooser deaf to touch.
                    FaceChooser.this.opening = false;
                    FaceChooser.this.setChooserChrome(1.0f);
                    return;
                }
                FaceChooser.this.settle = null;
                FaceChooser faceChooser = FaceChooser.this;
                if (animateIn) {
                    faceChooser.viewport.removeView(facePreview);
                    sourcePreview.setVisibility(0);
                    FaceChooser faceChooser2 = FaceChooser.this;
                    faceChooser2.positionCards(faceChooser2.selected);
                    FaceChooser.this.setChooserChrome(1.0f);
                    FaceChooser.this.opening = false;
                    return;
                }
                ClockStyle appliedStyle = FaceChooser.this.styleAt(faceIndex);
                faceChooser.apply.run(appliedStyle != null ? appliedStyle.id() : faceName);
                Window window = FaceChooser.this.getWindow();
                if (window != null) {
                    window.setWindowAnimations(0);
                }
                FaceChooser.this.dismiss();
            }
        });
        this.settle.start();
    }

    /* synthetic */ void updateFaceAnimation(WearViewport facePreview, float startScaleX, float startScaleY, float startOffsetX, float startOffsetY, ValueAnimator valueAnimator) {
        float progress = ((Float) valueAnimator.getAnimatedValue()).floatValue();
        positionZoom(facePreview, startScaleX, startScaleY, startOffsetX, startOffsetY, progress);
        if (facePreview.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) facePreview.getBackground()).setCornerRadius((dp(18) * (1.0f - progress)) / Math.max(0.01f, startScaleX));
        }
        setChooserChrome(1.0f - progress);
    }


    public void setChooserChrome(float alpha) {
        for (FrameLayout frameLayout : this.cards) {
            if (frameLayout != null) {
                frameLayout.setAlpha(alpha);
            }
        }
        this.dots.setAlpha(alpha);
    }

    private static void positionZoom(View preview, float startScaleX, float startScaleY, float startOffsetX, float startOffsetY, float progress) {
        preview.setScaleX(startScaleX + ((1.0f - startScaleX) * progress));
        preview.setScaleY(startScaleY + ((1.0f - startScaleY) * progress));
        float remaining = 1.0f - progress;
        preview.setTranslationX(startOffsetX * remaining);
        preview.setTranslationY(startOffsetY * remaining);
    }


    public void positionCards(float cardPosition) {
        this.position = cardPosition;
        keepNearby(Math.max(0, Math.min(this.cards.length - 1, Math.round(cardPosition))));
        int cardIndex = 0;
        while (true) {
            FrameLayout[] allCards = this.cards;
            if (cardIndex < allCards.length) {
                FrameLayout card = allCards[cardIndex];
                if (card != null) {
                    float offset = cardIndex - cardPosition;
                    card.setVisibility(Math.abs(offset) < 1.0f ? 0 : 4);
                    card.setImportantForAccessibility(cardIndex == this.selected ? 0 : 4);
                    card.setTranslationX(this.span * offset);
                    float distance = Math.min(1.0f, Math.abs(offset));
                    float scale = 1.0f - (0.08f * distance);
                    card.setScaleX(scale);
                    card.setScaleY(scale);
                    card.setAlpha(1.0f - (distance * 0.3f));
                    requestPoster(cardIndex);
                }
                cardIndex++;
            } else {
                this.dots.invalidate();
                return;
            }
        }
    }

    private void updateSelection() {
        this.dots.setContentDescription(getContext().getString(R.string.face_position_description, this.selected + 1, this.cards.length));
    }

    private final class Dots extends View {
        private final Paint paint;

        Dots() {
            super(FaceChooser.this.activity);
            this.paint = new Paint(1);
            setImportantForAccessibility(1);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int visibleDots = Math.min(FaceChooser.this.cards.length, 9);
            int currentDot = Math.max(0, Math.min(FaceChooser.this.cards.length - 1, Math.round(FaceChooser.this.position)));
            int firstVisibleDot = Math.min(FaceChooser.this.cards.length - visibleDots, Math.max(0, currentDot - (visibleDots / 2)));
            float dotSpacing = Math.min(FaceChooser.this.dp(9), getWidth() / visibleDots);
            for (int dotIndex = 0; dotIndex < visibleDots; dotIndex++) {
                this.paint.setColor(dotIndex + firstVisibleDot == currentDot ? WearStyle.ACCENT : WearStyle.TRACK);
                canvas.drawCircle((getWidth() / 2.0f) + ((dotIndex - ((visibleDots - 1) / 2.0f)) * dotSpacing), getHeight() / 2.0f, Math.min(FaceChooser.this.dp(2), 0.28f * dotSpacing), this.paint);
            }
        }
    }

    private void stopSettle() {
        ValueAnimator valueAnimator = this.settle;
        if (valueAnimator == null) {
            return;
        }
        valueAnimator.cancel();
        this.settle = null;
    }

    private void settleTo(int targetIndex) {
        stopSettle();
        this.selected = targetIndex;
        updateSelection();
        float targetPosition = targetIndex;
        ValueAnimator valueAnimatorOfFloat = ValueAnimator.ofFloat(this.position, targetPosition);
        this.settle = valueAnimatorOfFloat;
        valueAnimatorOfFloat.setDuration(Math.round(Math.min(1.0f, Math.abs(targetPosition - this.position)) * 105.0f) + 135);
        this.settle.setInterpolator(new DecelerateInterpolator(1.5f));
        this.settle.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                FaceChooser.this.updateCardPositions(valueAnimator);
            }
        });
        this.settle.start();
    }

    /* synthetic */ void updateCardPositions(ValueAnimator valueAnimator) {
        positionCards(((Float) valueAnimator.getAnimatedValue()).floatValue());
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent motionEvent) {
        int actionMasked = motionEvent.getActionMasked();
        if (actionMasked == 0) {
            endTouch();
            stopSettle();
            this.opening = false;
            this.downX = motionEvent.getX();
            this.downY = motionEvent.getY();
            this.dragStart = this.position;
            this.velocity = VelocityTracker.obtain();
            if (this.velocity != null) {
                this.velocity.addMovement(motionEvent);
            }
            super.dispatchTouchEvent(motionEvent);
            return true;
        }
        if (this.velocity != null) {
            this.velocity.addMovement(motionEvent);
        }
        if (actionMasked == 2) {
            float deltaX = motionEvent.getX() - this.downX;
            float deltaY = motionEvent.getY() - this.downY;
            // Page on a drag in any direction: a watch is small and both ways feel natural.
            float delta = Math.abs(deltaX) >= Math.abs(deltaY) ? deltaX : deltaY;
            if (!this.horizontal && Math.abs(delta) > this.touchSlop) {
                stopSettle();
                this.horizontal = true;
                MotionEvent motionEventObtain = MotionEvent.obtain(motionEvent);
                motionEventObtain.setAction(3);
                super.dispatchTouchEvent(motionEventObtain);
                motionEventObtain.recycle();
            }
            if (this.horizontal) {
                float draggedPosition = this.dragStart - ((delta - Math.copySign(this.touchSlop, delta)) / Math.max(1.0f, this.span));
                if (draggedPosition < 0.0f) {
                    draggedPosition *= 0.16f;
                }
                float lastCard = this.cards.length - 1;
                if (draggedPosition > lastCard) {
                    draggedPosition = ((draggedPosition - lastCard) * 0.16f) + lastCard;
                }
                positionCards(Math.max(-0.1f, Math.min(lastCard + 0.1f, draggedPosition)));
                return true;
            }
            return super.dispatchTouchEvent(motionEvent);
        }
        if (actionMasked == 1 || actionMasked == 3 || actionMasked == 5) {
            if (this.horizontal) {
                float offset = this.position - this.selected;
                int targetIndex = this.selected;
                if (actionMasked == 1) {
                    float xVelocity = 0.0f;
                    if (this.velocity != null) {
                        this.velocity.computeCurrentVelocity(1000);
                        float xVel = this.velocity.getXVelocity();
                        float yVel = this.velocity.getYVelocity();
                        xVelocity = Math.abs(xVel) >= Math.abs(yVel) ? xVel : yVel;
                    }
                    if (offset > 0.15f || xVelocity < -400.0f) {
                        targetIndex = this.selected + 1;
                    } else if (offset < -0.15f || xVelocity > 400.0f) {
                        targetIndex = this.selected - 1;
                    }
                }
                targetIndex = Math.max(0, Math.min(this.cards.length - 1, targetIndex));
                this.horizontal = false;
                endTouch();
                settleTo(targetIndex);
                return true;
            }
            endTouch();
        }
        return super.dispatchTouchEvent(motionEvent);
    }

    private void endTouch() {
        this.horizontal = false;
        VelocityTracker velocityTracker = this.velocity;
        if (velocityTracker != null) {
            velocityTracker.recycle();
            this.velocity = null;
        }
    }

    @Override
    protected void onStop() {
        stopSettle();
        endTouch();
        super.onStop();
    }

    private void add(FrameLayout parent, View child, int width, int height, float centerY) {
        FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(width, height, 49);
        layoutParams.topMargin = Math.round(centerY - (height / 2.0f));
        parent.addView(child, layoutParams);
    }

    private TextView text(String label, int textSize, int textColor, boolean bold) {
        TextView textView = new TextView(this.activity);
        textView.setText(label);
        textView.setTextSize(textSize);
        textView.setTextColor(textColor);
        textView.setGravity(17);
        textView.setSingleLine(true);
        if (bold) {
            textView.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return textView;
    }

    private static GradientDrawable surface(int color, float cornerRadius) {
        GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setColor(color);
        gradientDrawable.setCornerRadius(cornerRadius);
        return gradientDrawable;
    }


    public int dp(int dpValue) {
        return Math.round(dpValue * this.activity.getResources().getDisplayMetrics().density);
    }

}
