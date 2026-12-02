package com.lorrey.proteinguardian;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;
import android.widget.LinearLayout;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

final class GuardianFields {
    private final Context context;
    private final GuardianTheme.Palette palette;

    GuardianFields(Context context, GuardianTheme.Palette palette) {
        this.context = context;
        this.palette = palette;
    }

    record NumberField(TextInputLayout layout, TextInputEditText input) {
        String value() { return input.getText() == null ? "" : input.getText().toString(); }

        void error(String message) {
            if (!android.text.TextUtils.equals(message, layout.getError())) layout.setError(message);
        }

        void watch(Runnable change) {
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable text) { change.run(); }
            });
        }
    }

    NumberField number(LinearLayout parent, String label, String preset) {
        TextInputLayout layout = new TextInputLayout(context, null,
                com.google.android.material.R.attr.textInputOutlinedStyle);
        layout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        int radius = context.getResources().getDimensionPixelSize(R.dimen.pg_radius_input);
        layout.setBoxBackgroundColor(palette.surface());
        layout.setBoxCornerRadii(radius, radius, radius, radius);
        layout.setBoxStrokeWidth(dp(1));
        layout.setBoxStrokeWidthFocused(dp(2));
        layout.setBoxStrokeColorStateList(new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {android.R.attr.state_focused}, {}},
                new int[]{palette.disabledText(), palette.focus(), palette.outline()}));
        layout.setHintEnabled(false);
        layout.setErrorTextColor(ColorStateList.valueOf(palette.error()));
        layout.setBoxStrokeErrorColor(ColorStateList.valueOf(palette.error()));
        TextInputEditText field = new TextInputEditText(layout.getContext());
        field.setId(View.generateViewId());
        field.setBackground(null);
        field.setHint("输入数值");
        field.setHintTextColor(palette.disabledText());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        GuardianTypography.apply(field, 16, false);
        field.setTextColor(palette.ink());
        field.setMinHeight(context.getResources().getDimensionPixelSize(R.dimen.pg_input_height));
        field.setPaddingRelative(dp(16), dp(10), dp(16), dp(10));
        field.setText(preset);
        layout.addView(field, new LinearLayout.LayoutParams(-1, -2));
        TextView title = new TextView(context);
        title.setText(label);
        title.setTextColor(palette.muted());
        title.setLabelFor(field.getId());
        GuardianTypography.apply(title, 14, false);
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.topMargin = dp(10);
        spacing.bottomMargin = dp(4);
        parent.addView(title, spacing);
        parent.addView(layout, new LinearLayout.LayoutParams(-1, -2));
        return new NumberField(layout, field);
    }

    private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
}
