package com.lorrey.proteinguardian;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

final class GuardianSheet extends BottomSheetDialog {
    final LinearLayout content;
    final LinearLayout actions;
    private final Activity activity;
    private final LinearLayout panel;
    private final ScrollView scroll;
    private final TextView title;
    private final GuardianTheme.Palette palette;
    private Runnable cancelRequest;

    GuardianSheet(Activity activity, String name) {
        super(activity, R.style.ThemeOverlay_Guardian_Sheet);
        this.activity = activity;
        palette = GuardianTheme.Palette.from(activity);
        GuardianButtons buttons = new GuardianButtons(getContext(), palette);
        panel = column();
        panel.setPadding(dp(20), dp(10), dp(20), dp(8));
        panel.setFocusableInTouchMode(true);

        View handle = new View(getContext());
        GradientDrawable grip = new GradientDrawable();
        grip.setColor(palette.outline());
        grip.setCornerRadius(dp(2));
        handle.setBackground(grip);
        LinearLayout.LayoutParams handleSpace = new LinearLayout.LayoutParams(dp(36), dp(4));
        handleSpace.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(handle, handleSpace);

        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(header, new LinearLayout.LayoutParams(-1, -2));
        title = new TextView(getContext());
        title.setTextColor(palette.ink());
        GuardianTypography.apply(title, 20, true);
        ViewCompat.setAccessibilityHeading(title, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton close = buttons.arrow(header, "关闭", false, this::cancel);
        close.setIconResource(R.drawable.ic_close);
        close.setIconSize(dp(20));

        scroll = new ScrollView(getContext());
        scroll.setFillViewport(false);
        content = column();
        content.setPadding(0, 0, 0, dp(8));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        actions = column();
        panel.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        heading(name);
        setContentView(panel);
        setCanceledOnTouchOutside(true);
        getBehavior().setSkipCollapsed(true);
    }

    void frame(int minHeight, int bottomPadding) {
        panel.setMinimumHeight(dp(minHeight));
        panel.setPadding(dp(20), dp(10), dp(20), dp(bottomPadding));
    }

    void heading(String name) {
        title.setText(name);
        ViewCompat.setAccessibilityPaneTitle(panel, name);
    }

    void scrollToTop() {
        scroll.scrollTo(0, 0);
    }

    void onCancelRequest(Runnable action) {
        cancelRequest = action;
    }

    @Override public void cancel() {
        if (cancelRequest == null) {
            super.cancel();
            return;
        }
        getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        cancelRequest.run();
    }

    @Override public void show() {
        Rect available = new Rect();
        activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(available);
        if (available.height() > dp(120)) getBehavior().setMaxHeight(available.height() - dp(12));
        if (getWindow() != null) {
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            getWindow().setDimAmount(Color.alpha(palette.scrim()) / 255f);
        }
        getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        super.show();
        View outside = findViewById(com.google.android.material.R.id.touch_outside);
        if (outside != null && getWindow() != null) {
            outside.setBackgroundColor(palette.scrim());
            getWindow().setDimAmount(0f);
        }
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private int dp(int size) {
        return Math.round(size * getContext().getResources().getDisplayMetrics().density);
    }
}
