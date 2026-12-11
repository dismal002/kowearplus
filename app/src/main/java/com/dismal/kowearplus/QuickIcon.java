package com.dismal.kowearplus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class QuickIcon extends View {
    private final String glyph;
    private final Paint paint;
    private final Path path;

    QuickIcon(Context context, String glyph, int color) {
        super(context);
        Paint paint = new Paint(1);
        this.paint = paint;
        this.path = new Path();
        this.glyph = glyph;
        setImportantForAccessibility(2);
        paint.setColor(color);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(Math.min(getWidth(), getHeight()) * 0.91f, getResources().getDisplayMetrics().density * 27.0f);
        canvas.save();
        canvas.translate((getWidth() - size) / 2.0f, (getHeight() - size) / 2.0f);
        float unit = size / 24.0f;
        canvas.scale(unit, unit);
        this.paint.setStyle(Paint.Style.STROKE);
        boolean isCalendar = "calendar".equals(this.glyph);
        Paint paint = this.paint;
        if (isCalendar) {
            canvas.drawRoundRect(3.0f, 5.0f, 21.0f, 22.0f, 2.0f, 2.0f, paint);
            lines(canvas, 3.0f, 10.0f, 21.0f, 10.0f);
            lines(canvas, 7.0f, 2.0f, 7.0f, 6.0f);
            lines(canvas, 17.0f, 2.0f, 17.0f, 6.0f);
            this.paint.setStyle(Paint.Style.FILL);
            for (int columnX = 7; columnX <= 17; columnX += 5) {
                canvas.drawCircle(columnX, 14.0f, 1.05f, this.paint);
            }
        } else {
            canvas.drawRoundRect(7.0f, 4.0f, 17.0f, 22.0f, 1.0f, 1.0f, paint);
            this.paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(10.0f, 1.0f, 14.0f, 4.0f, 1.0f, 1.0f, this.paint);
            canvas.drawRect(8.0f, 11.0f, 16.0f, 21.0f, this.paint);
        }
        canvas.restore();
    }

    private void lines(Canvas canvas, float... points) {
        this.path.reset();
        this.path.moveTo(points[0], points[1]);
        int index = 2;
        while (true) {
            int length = points.length;
            Path path = this.path;
            if (index < length) {
                path.lineTo(points[index], points[index + 1]);
                index += 2;
            } else {
                canvas.drawPath(path, this.paint);
                return;
            }
        }
    }
}
