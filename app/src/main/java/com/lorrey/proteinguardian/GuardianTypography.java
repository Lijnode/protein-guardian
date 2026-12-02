package com.lorrey.proteinguardian;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import java.util.Locale;
import android.widget.TextView;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.widget.TextViewCompat;

final class GuardianTypography {
    static final Typeface EMPHASIS = Build.VERSION.SDK_INT >= 28
            ? Typeface.create(Typeface.DEFAULT, 600, false)
            : Typeface.create("sans-serif", Typeface.BOLD);

    private GuardianTypography() {}

    static TextView dayNumber(Context context, String digits, int color, boolean emphasized) {
        TextView number = new AppCompatTextView(context) {
            private final Rect ink = new Rect();

            @Override protected void onDraw(Canvas canvas) {
                Layout layout = getLayout();
                if (layout == null || layout.getLineCount() != 1) {
                    super.onDraw(canvas);
                    return;
                }
                getPaint().getTextBounds(digits, 0, digits.length(), ink);
                float inkX = getTotalPaddingLeft() + layout.getLineLeft(0) + ink.exactCenterX();
                float inkY = getBaseline() + ink.exactCenterY();
                int saved = canvas.save();
                canvas.translate(getWidth() / 2f - inkX, getHeight() / 2f - inkY);
                super.onDraw(canvas);
                canvas.restoreToCount(saved);
            }
        };
        apply(number, 14, emphasized);
        number.setText(digits);
        number.setTextColor(color);
        number.setGravity(Gravity.CENTER);
        return number;
    }

    static void apply(TextView view, int size, boolean emphasized) {
        view.setTextSize(size);
        view.setTextLocale(Locale.SIMPLIFIED_CHINESE);
        view.setLetterSpacing(0f);
        view.setIncludeFontPadding(false);
        view.setTypeface(emphasized ? EMPHASIS : Typeface.DEFAULT);
        int lineHeight = switch (size) {
            case 12 -> 18;
            case 14 -> 20;
            case 16 -> 24;
            case 17 -> 24;
            case 18 -> 26;
            case 20 -> 28;
            case 22 -> 30;
            case 24 -> 32;
            case 34 -> 44;
            case 56 -> 68;
            default -> size + 6;
        };
        int pixels = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, lineHeight,
                view.getResources().getDisplayMetrics()));
        TextViewCompat.setLineHeight(view, pixels);
        view.setMinHeight(Math.max(view.getMinHeight(), pixels));
    }
}
