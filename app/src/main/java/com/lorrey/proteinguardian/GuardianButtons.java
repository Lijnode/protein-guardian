package com.lorrey.proteinguardian;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import java.util.function.Consumer;
import com.google.android.material.button.MaterialButton;

final class GuardianButtons {
    enum Style {
        PRIMARY, OUTLINE, TEXT, LARGE, TONAL, DESTRUCTIVE;

        boolean isOutlined() { return this == OUTLINE || this == DESTRUCTIVE; }
    }

    private final Context context;
    private final GuardianTheme.Palette palette;

    GuardianButtons(Context context, GuardianTheme.Palette palette) {
        this.context = context;
        this.palette = palette;
    }

    MaterialButton create(String title, Style style) {
        MaterialButton button = new MaterialButton(context);
        boolean filled = style == Style.PRIMARY || style == Style.LARGE;
        int background = switch (style) {
            case PRIMARY, LARGE -> palette.primary();
            case TEXT -> Color.TRANSPARENT;
            case TONAL -> palette.soft();
            default -> palette.surface();
        };
        int foreground = switch (style) {
            case PRIMARY, LARGE -> palette.onPrimary();
            case TONAL -> palette.onSoft();
            case DESTRUCTIVE -> palette.error();
            default -> palette.primary();
        };
        int disabledBackground = filled ? palette.disabledSurface() : background;
        int disabledForeground = palette.disabledText();
        button.setText(title);
        button.setGravity(Gravity.CENTER);
        button.setAllCaps(false);
        GuardianTypography.apply(button, 16, true);
        int height = dimension(style == Style.LARGE ? R.dimen.pg_timer_button_height
                : filled ? R.dimen.pg_button_height : R.dimen.pg_touch_min);
        button.setMinHeight(height);
        button.setMinimumHeight(height);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(dimension(R.dimen.pg_radius_card));
        button.setElevation(0);
        button.setStateListAnimator(null);
        button.setBackgroundTintList(filled
                ? new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {android.R.attr.state_pressed}, {}},
                        new int[]{disabledBackground, palette.primaryPressed(), background})
                : enabledColors(background, disabledBackground));
        button.setRippleColor(ColorStateList.valueOf(filled ? Color.TRANSPARENT : palette.ripple()));
        button.setTextColor(enabledColors(foreground, disabledForeground));
        button.setStrokeColor(ColorStateList.valueOf(palette.outline()));
        button.setStrokeWidth(style.isOutlined() ? dp(1) : 0);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        button.setIconPadding(dp(8));
        button.setIconSize(dp(20));
        button.setIconTint(enabledColors(foreground, disabledForeground));
        return button;
    }

    MaterialButton create(String title, Style style, Runnable click) {
        MaterialButton button = create(title, style);
        button.setOnClickListener(view -> click.run());
        return button;
    }

    MaterialButton full(LinearLayout parent, String title, Style style, Runnable click) {
        MaterialButton button = create(title, style, click);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        if (parent.getChildCount() > 0) params.topMargin = dp(8);
        parent.addView(button, params);
        return button;
    }

    MaterialButton arrow(LinearLayout parent, String description, boolean next, Runnable click) {
        MaterialButton button = create("", Style.TEXT, click);
        button.setContentDescription(description);
        button.setIconResource(R.drawable.ic_chevron_left);
        button.setIconPadding(0);
        button.setIconSize(dimension(R.dimen.pg_icon_size));
        button.setPadding(0, 0, 0, 0);
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        if (next) button.setScaleX(-1);
        int size = dimension(R.dimen.pg_touch_min);
        parent.addView(button, new LinearLayout.LayoutParams(size, size));
        return button;
    }

    static void styleDialogAction(Button button) {
        GuardianTypography.apply(button, 14, true);
        float density = button.getResources().getDisplayMetrics().density;
        int edge = Math.round(6 * density);
        int minWidth = Math.round(48 * density);
        button.setMinWidth(minWidth);
        button.setMinimumWidth(minWidth);
        button.setPaddingRelative(edge, button.getPaddingTop(), edge, button.getPaddingBottom());
    }

    RadioButton choice(String title) {
        RadioButton choice = new RadioButton(context);
        choice.setButtonDrawable((Drawable) null);
        choice.setContentDescription(title);
        choice.setGravity(Gravity.CENTER);
        GuardianTypography.apply(choice, 14, false);
        choice.setTextColor(palette.ink());
        choice.setMinimumHeight(dp(52));
        choice.setPaddingRelative(dp(8), dp(4), dp(8), dp(4));

        ChoiceMark mark = new ChoiceMark(choice, title);
        SpannableString text = new SpannableString("\uFFFC" + title);
        text.setSpan(mark, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        choice.setText(text);
        StateListDrawable borders = new StateListDrawable();
        GradientDrawable highlighted = shape(palette.surface(), 14, Color.TRANSPARENT);
        highlighted.setStroke(dp(2), palette.focus());
        borders.addState(new int[]{android.R.attr.state_checked}, highlighted);
        borders.addState(new int[]{android.R.attr.state_focused}, highlighted.getConstantState().newDrawable());
        borders.addState(new int[0], shape(palette.surface(), 14, palette.outline()));
        choice.setBackground(borders);

        ValueAnimator dot = ValueAnimator.ofFloat(0f, 1f);
        dot.setDuration(150);
        dot.addUpdateListener(frame -> {
            mark.progress = (float) frame.getAnimatedValue();
            choice.invalidate();
        });
        choice.setOnCheckedChangeListener((button, checked) -> {
            dot.cancel();
            mark.progress = checked ? 1f : 0f;
            if (checked && choice.isLaidOut() && choice.isShown()) {
                mark.progress = 0f;
                dot.start();
            }
            choice.invalidate();
        });
        return choice;
    }

    private final class ChoiceMark extends ReplacementSpan {
        private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect glyph = new Rect();
        private final RadioButton choice;
        private final String title;
        private final int size = dp(16);
        private float progress;

        ChoiceMark(RadioButton choice, String title) {
            this.choice = choice;
            this.title = title;
        }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            return size + dp(8);
        }

        @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top,
                                   int baseline, int bottom, Paint paint) {
            paint.getTextBounds(title, 0, title.length(), glyph);
            float cx = x + size / 2f;
            float cy = baseline + glyph.exactCenterY();
            marker.setColor(choice.isChecked() ? palette.primary() : palette.muted());
            marker.setStyle(Paint.Style.STROKE);
            marker.setStrokeWidth(dp(1));
            canvas.drawCircle(cx, cy, (size - marker.getStrokeWidth()) / 2f, marker);
            if (choice.isChecked()) {
                marker.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, dp(4) * progress, marker);
            }
        }
    }

    void segmented(LinearLayout parent, String first, String second, boolean secondSelected,
                   Consumer<Boolean> change) {
        RadioGroup group = new RadioGroup(context);
        group.setOrientation(RadioGroup.HORIZONTAL);
        group.setBackground(shape(palette.soft(), 14, Color.TRANSPARENT));
        RadioButton left = segment(first);
        RadioButton right = segment(second);
        group.addView(left, new RadioGroup.LayoutParams(0, -2, 1));
        group.addView(right, new RadioGroup.LayoutParams(0, -2, 1));
        group.check(secondSelected ? right.getId() : left.getId());
        group.setOnCheckedChangeListener((row, id) -> change.accept(id == right.getId()));
        parent.addView(group, new LinearLayout.LayoutParams(-1, -2));
    }

    private RadioButton segment(String label) {
        RadioButton button = new RadioButton(context);
        button.setId(View.generateViewId());
        button.setText(label);
        button.setButtonDrawable((Drawable) null);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dimension(R.dimen.pg_touch_min));
        button.setPadding(dp(8), dp(4), dp(8), dp(4));
        GuardianTypography.apply(button, 14, true);
        button.setTextColor(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{palette.primary(), palette.onSoft()}));
        button.setTypeface(Typeface.DEFAULT);
        button.setOnCheckedChangeListener((view, checked) ->
                button.setTypeface(checked ? GuardianTypography.EMPHASIS : Typeface.DEFAULT));
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_checked},
                new InsetDrawable(ripple(palette.surface(), 12, Color.TRANSPARENT), dp(4)));
        background.addState(new int[0],
                new InsetDrawable(ripple(Color.TRANSPARENT, 12, Color.TRANSPARENT), dp(4)));
        button.setBackground(background);
        return button;
    }

    RippleDrawable ripple(int fill, int radius, int border) {
        return new RippleDrawable(ColorStateList.valueOf(palette.ripple()),
                shape(fill, radius, border), shape(Color.WHITE, radius, Color.TRANSPARENT));
    }

    private GradientDrawable shape(int fill, int radius, int border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (border != Color.TRANSPARENT) shape.setStroke(dp(1), border);
        return shape;
    }

    private static ColorStateList enabledColors(int enabled, int disabled) {
        return new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
                new int[]{disabled, enabled});
    }

    private int dimension(int id) { return context.getResources().getDimensionPixelSize(id); }

    private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
}
