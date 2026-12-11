package com.dismal.kowearplus;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.core.view.ViewCompat;


final class BadgeImportPage extends FrameLayout {
    private final TextView detail;

    BadgeImportPage(Context context, ScreenShape screenShape, final Runnable runnable) {
        super(context);
        setBackgroundColor(ViewCompat.MEASURED_STATE_MASK);
        setClickable(true);
        ViewCompat.setAccessibilityPaneTitle(this, getContext().getString(R.string.badge_import_title));
        WearViewport wearViewportWithWatermark = new WearViewport(context).withWatermark();
        wearViewportWithWatermark.setShape(screenShape);
        addView(wearViewportWithWatermark, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(1);
        linearLayout.setGravity(17);
        wearViewportWithWatermark.addView(linearLayout, new FrameLayout.LayoutParams(-1, -1));
        TextView textViewLabel = label(context, 20, WearStyle.TEXT_PRIMARY);
        textViewLabel.setText(getContext().getString(R.string.badge_import_importing));
        textViewLabel.setTypeface(Typeface.DEFAULT_BOLD);
        linearLayout.addView(textViewLabel, space(-1, dp(30), 0));
        TextView textViewLabel2 = label(context, 13, WearStyle.TEXT_SECONDARY);
        this.detail = textViewLabel2;
        linearLayout.addView(textViewLabel2, space(-1, dp(22), 0));
        ProgressBar progressBar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setIndeterminateTintList(ColorStateList.valueOf(WearStyle.ACCENT));
        progressBar.setIndeterminate(true);
        linearLayout.addView(progressBar, space(dp(146), dp(12), dp(5)));
        Button button = new Button(context, null, android.R.attr.borderlessButtonStyle);
        button.setText(getContext().getString(R.string.action_cancel));
        button.setTextSize(15.0f);
        button.setTextColor(WearStyle.ACCENT);
        button.setGravity(17);
        button.setPadding(0, 0, 0, 0);
        GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setColor(WearStyle.SURFACE);
        gradientDrawable.setCornerRadius(dp(22));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(1153755040), gradientDrawable, null));
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View view) {
                runnable.run();
            }
        });
        linearLayout.addView(button, space(dp(112), dp(42), dp(17)));
        textViewLabel2.setText(getContext().getString(R.string.badge_import_reading));
    }

    void checking() {
        this.detail.setText(getContext().getString(R.string.badge_import_checking));
    }

    private TextView label(Context context, int textSize, int textColor) {
        TextView textView = new TextView(context);
        textView.setTextSize(textSize);
        textView.setTextColor(textColor);
        textView.setGravity(17);
        textView.setSingleLine(true);
        return textView;
    }

    private LinearLayout.LayoutParams space(int width, int height, int topMargin) {
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(width, height);
        layoutParams.topMargin = topMargin;
        return layoutParams;
    }

    private int dp(int dpValue) {
        return Math.round(dpValue * getResources().getDisplayMetrics().density);
    }
}
