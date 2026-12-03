package com.lorrey.proteinguardian;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import androidx.core.view.ViewCompat;
import java.time.LocalDate;
import java.util.List;
import java.util.function.IntConsumer;

final class GuardianTrend extends View {
    record Day(LocalDate date, long millis, int count) {}

    private final List<Day> days;
    private final GuardianTheme.Palette palette;
    private final IntConsumer selected;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final double max;
    private int index;
    private float left, right;

    GuardianTrend(Context context, List<Day> days, int index, GuardianTheme.Palette palette,
                  IntConsumer selected) {
        super(context);
        this.days = days;
        this.index = index;
        this.palette = palette;
        this.selected = selected;
        long peak = 30_000;
        for (Day day : days) peak = Math.max(peak, day.millis());
        max = Math.ceil(peak / 15_000d) * 15_000d;
        setClickable(true);
        setFocusable(true);
        setContentDescription("记录趋势折线图");
    }

    void select(int position) {
        index = Math.max(0, Math.min(days.size() - 1, position));
        selected.accept(index);
        ViewCompat.setStateDescription(this, days.get(index).date().toString());
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setTextSize(dp(11));
        left = Math.min(getWidth() * .38f, paint.measureText(MainActivity.time((long)max)) + dp(9));
        right = getWidth() - dp(10);
        float top = dp(11), bottom = getHeight() - dp(27);
        if (right <= left || bottom <= top) return;
        for (int i = 0; i <= 3; i++) {
            float y = bottom - (bottom - top) * i / 3f;
            paint.setColor(palette.outline());
            paint.setStrokeWidth(dp(1));
            canvas.drawLine(left, y, right, y, paint);
            paint.setColor(palette.muted());
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(MainActivity.time((long)(max * i / 3)), left - dp(5), y + dp(4), paint);
        }
        paint.setColor(palette.primary());
        paint.setStrokeWidth(dp(2));
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < days.size(); i++) {
            Day day = days.get(i);
            if (day.count() == 0) continue;
            float x = x(i), y = y(day.millis(), top, bottom);
            if (i > 0 && days.get(i - 1).count() > 0) {
                canvas.drawLine(x(i - 1), y(days.get(i - 1).millis(), top, bottom), x, y, paint);
            }
            canvas.drawCircle(x, y, dp(i == index ? 5 : 2.5f), paint);
        }
        paint.setColor(palette.muted());
        for (int position : new int[]{0, (days.size() - 1) / 2, days.size() - 1}) {
            LocalDate date = days.get(position).date();
            paint.setTextAlign(position == 0 ? Paint.Align.LEFT : position == days.size() - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            canvas.drawText(date.getMonthValue() + "/" + date.getDayOfMonth(), x(position), bottom + dp(19), paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_UP && right > left) {
            select(Math.round((event.getX() - left) * (days.size() - 1) / (right - left)));
            performClick();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private float x(int position) { return left + (right - left) * position / (days.size() - 1); }

    private float y(long millis, float top, float bottom) {
        return bottom - (float)((bottom - top) * millis / max);
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}
