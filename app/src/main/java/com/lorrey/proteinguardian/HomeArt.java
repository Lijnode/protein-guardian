package com.lorrey.proteinguardian;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import androidx.core.graphics.ColorUtils;

final class HomeArt extends Drawable {
    private final GuardianTheme.Palette palette;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mountain = new Path();

    HomeArt(GuardianTheme.Palette palette) { this.palette = palette; }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        canvas.save();
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(bounds.width() / 360f, bounds.height() / 100f);
        paint.setShader(new LinearGradient(142, 0, 343, 97,
                palette.background(), ColorUtils.blendARGB(palette.background(), palette.soft(), .95f),
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 360, 100, paint);
        paint.setShader(null);
        paint.setColor(ColorUtils.blendARGB(palette.surface(), palette.soft(), .28f));
        canvas.drawCircle(278, 24, 9, paint);

        ridge(canvas, .27f, 144, 76, 180, 68, 211, 53, 225, 56, 251, 40, 269, 49, 300, 31, 324, 34, 344, 24, 360, 28);
        ridge(canvas, .34f, 181, 85, 202, 73, 236, 74, 257, 59, 279, 62, 306, 49, 320, 55, 342, 43, 360, 41);
        ridge(canvas, .46f, 230, 94, 258, 86, 283, 73, 299, 77, 328, 65, 339, 68, 360, 56);
        paint.setShader(new LinearGradient(0, 73, 0, 100,
                ColorUtils.setAlphaComponent(palette.background(), 0), palette.background(), Shader.TileMode.CLAMP));
        canvas.drawRect(0, 73, 360, 100, paint);
        paint.setShader(null);
        canvas.restore();
    }

    private void ridge(Canvas canvas, float strength, float... coordinates) {
        mountain.reset();
        mountain.moveTo(coordinates[0], coordinates[1]);
        for (int i = 2; i < coordinates.length; i += 2) mountain.lineTo(coordinates[i], coordinates[i + 1]);
        mountain.lineTo(360, 100);
        mountain.lineTo(coordinates[0], 100);
        mountain.close();
        paint.setColor(ColorUtils.blendARGB(palette.background(), palette.primary(), strength));
        canvas.drawPath(mountain, paint);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    static final class WeekLine extends View {
        private final long[] totals;
        private final int count;
        private final GuardianTheme.Palette palette;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        WeekLine(Context context, long[] totals, int count, GuardianTheme.Palette palette) {
            super(context);
            this.totals = totals;
            this.count = count;
            this.palette = palette;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            float inset = 6 * density, right = getWidth() - inset;
            float left = count == 1 ? getWidth() / 2f : inset;
            float bottom = getHeight() - 5 * density, top = 8 * density;
            float step = (right - left) / Math.max(1, count - 1);
            long peak = 0;
            int last = 0;
            for (int i = 0; i < count; i++) {
                peak = Math.max(peak, totals[i]);
                if (totals[i] != 0) last = i;
            }
            if (peak == 0 || right <= left || bottom <= top) return;
            int accent = ColorUtils.blendARGB(palette.primary(), palette.soft(), .25f);
            float x = left, y = value(totals[0], peak, top, bottom);
            Path stroke = new Path();
            stroke.moveTo(x, y);
            for (int i = 1; i < count; i++) {
                float nextX = left + step * i, nextY = value(totals[i], peak, top, bottom);
                stroke.cubicTo(x + step / 2, y, nextX - step / 2, nextY, nextX, nextY);
                x = nextX;
                y = nextY;
            }
            Path area = new Path(stroke);
            area.lineTo(x, getHeight());
            area.lineTo(left, getHeight());
            area.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, top, 0, getHeight(),
                    ColorUtils.setAlphaComponent(accent, 118), ColorUtils.setAlphaComponent(accent, 0),
                    Shader.TileMode.CLAMP));
            canvas.drawPath(area, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(accent);
            canvas.drawPath(stroke, paint);
            paint.setStyle(Paint.Style.FILL);
            float pointX = left + step * last, pointY = value(totals[last], peak, top, bottom);
            paint.setColor(palette.surface());
            canvas.drawCircle(pointX, pointY, 5.5f * density, paint);
            paint.setColor(accent);
            canvas.drawCircle(pointX, pointY, 3.5f * density, paint);
        }

        private static float value(long value, long peak, float top, float bottom) {
            return bottom - (bottom - top) * (float)(value / (double)peak);
        }
    }
}
