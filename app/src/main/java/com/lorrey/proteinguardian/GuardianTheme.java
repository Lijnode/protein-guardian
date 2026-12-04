package com.lorrey.proteinguardian;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.ContextThemeWrapper;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.WindowCompat;
import com.google.android.material.color.MaterialColors;

enum GuardianTheme {
    GREEN("青绿色", "自然、清爽", R.style.Theme_Guardian, true),
    LAVENDER("淡紫色", "柔和、舒缓", R.style.Theme_Guardian_Lavender, true),
    DARK("商务黑", "低光环境", R.style.Theme_Guardian_Dark, false);

    final String label;
    final String description;
    private final int style;
    private final boolean darkSystemIcons;

    GuardianTheme(String label, String description, int style, boolean darkSystemIcons) {
        this.label = label;
        this.description = description;
        this.style = style;
        this.darkSystemIcons = darkSystemIcons;
    }

    static GuardianTheme applySaved(Activity activity) {
        String saved = preferences(activity).getString("theme", LAVENDER.name());
        GuardianTheme current = LAVENDER;
        for (GuardianTheme candidate : values()) {
            if (candidate.name().equals(saved)) {
                current = candidate;
                break;
            }
        }
        activity.setTheme(current.style);
        return current;
    }

    void select(Activity activity) {
        preferences(activity).edit().putString("theme", name()).apply();
        activity.recreate();
    }

    Palette preview(Context context) {
        return Palette.from(new ContextThemeWrapper(context, style));
    }

    static AlertDialog showDialog(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        dialog.show();
        Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        for (Button action : new Button[]{neutral, negative, positive}) {
            if (action != null && action.getVisibility() == View.VISIBLE) GuardianButtons.styleDialogAction(action);
        }
        if (neutral != null && neutral.getVisibility() == View.VISIBLE && neutral.getParent() instanceof LinearLayout actions) {
            View spacer = actions.findViewById(com.google.android.material.R.id.spacer);
            if (spacer != null) {
                spacer.setVisibility(View.GONE);
                actions.setGravity(android.view.Gravity.END | android.view.Gravity.BOTTOM);
            }
        }
        if (dialog.getWindow() != null) {
            int scrim = MaterialColors.getColor(builder.getContext(), R.attr.guardianScrim, "GuardianTheme");
            dialog.getWindow().setDimAmount(Color.alpha(scrim) / 255f);
        }
        return dialog;
    }

    void applySystemBars(Activity activity, View root, Palette palette) {
        activity.getWindow().setStatusBarColor(palette.background());
        activity.getWindow().setNavigationBarColor(Build.VERSION.SDK_INT < 26 && darkSystemIcons
                ? palette.ink() : palette.background());
        var insets = WindowCompat.getInsetsController(activity.getWindow(), root);
        insets.setAppearanceLightNavigationBars(darkSystemIcons);
        insets.setAppearanceLightStatusBars(darkSystemIcons);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("guardian", Context.MODE_PRIVATE);
    }

    record Palette(int primary, int onPrimary, int soft, int ink, int muted, int surface,
                   int background, int outline, int fieldSurface, int onSoft, int focus,
                   int primaryPressed, int disabledSurface, int disabledText, int error, int ripple, int scrim) {
        static Palette from(Context context) {
            return new Palette(
                    color(context, com.google.android.material.R.attr.colorPrimary),
                    color(context, com.google.android.material.R.attr.colorOnPrimary),
                    color(context, com.google.android.material.R.attr.colorPrimaryContainer),
                    color(context, com.google.android.material.R.attr.colorOnSurface),
                    color(context, com.google.android.material.R.attr.colorOnSurfaceVariant),
                    color(context, com.google.android.material.R.attr.colorSurface),
                    color(context, R.attr.guardianPage),
                    color(context, com.google.android.material.R.attr.colorOutline),
                    color(context, com.google.android.material.R.attr.colorSurfaceVariant),
                    color(context, com.google.android.material.R.attr.colorOnPrimaryContainer),
                    color(context, R.attr.guardianFocus),
                    color(context, R.attr.guardianPrimaryPressed),
                    color(context, R.attr.guardianDisabledSurface),
                    color(context, R.attr.guardianDisabledText),
                    color(context, com.google.android.material.R.attr.colorError),
                    color(context, R.attr.guardianRipple),
                    color(context, R.attr.guardianScrim));
        }

        private static int color(Context context, int attr) {
            return MaterialColors.getColor(context, attr, "GuardianTheme");
        }
    }
}
