package com.lorrey.proteinguardian;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import androidx.core.graphics.ColorUtils;

final class TrainingGuide extends View {
    private final GuardianTheme.Palette palette;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    TrainingGuide(Context context, GuardianTheme.Palette palette) {
        super(context);
        this.palette = palette;
        setContentDescription("感受升高时主动暂停，回到可控区后再继续。");
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.save();
        canvas.scale(getWidth() / 340f, getHeight() / 170f);
        paint.setStyle(Paint.Style.FILL);
        band(canvas, 17, 54, 0xffcf7565);
        band(canvas, 54, 89, 0xffcda74e);
        band(canvas, 89, 141, 0xff69a27f);
        paint.setColor(palette.muted());
        paint.setTextSize(11);
        canvas.drawText("程度高", 9, 37, paint);
        canvas.drawText("主动暂停区", 9, 77, paint);
        canvas.drawText("可控区", 9, 130, paint);
        canvas.drawText("训练时间 →", 260, 158, paint);
        Path curve = new Path();
        curve.moveTo(75, 133);
        curve.cubicTo(86, 131, 91, 73, 107, 71);
        curve.cubicTo(123, 66, 129, 117, 148, 117);
        curve.cubicTo(165, 117, 173, 73, 192, 71);
        curve.cubicTo(212, 68, 217, 117, 235, 117);
        curve.cubicTo(250, 119, 262, 73, 279, 71);
        curve.cubicTo(295, 68, 301, 109, 327, 115);
        paint.setColor(palette.primary());
        paint.setStrokeWidth(3.2f);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(curve, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int point : new int[]{107, 192, 279}) {
            canvas.drawCircle(point, 71, 4, paint);
            canvas.drawText("暂停", point, 62, paint);
        }
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.restore();
    }

    private void band(Canvas canvas, int top, int bottom, int color) {
        paint.setColor(ColorUtils.blendARGB(palette.surface(), color, .18f));
        canvas.drawRect(0, top, 340, bottom, paint);
    }
}
