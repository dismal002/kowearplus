package com.dismal.kowearplus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;


final class AppActionIcon extends View {
    private final Kind kind;
    private final Paint paint;
    private final Path pin;
    private final boolean pinned;

    enum Kind {
        PIN,
        DELETE
    }

    AppActionIcon(Context context, Kind kind, int color, boolean pinned) {
        super(context);
        Paint paint = new Paint(1);
        this.paint = paint;
        Path path = new Path();
        this.pin = path;
        this.kind = kind;
        this.pinned = pinned;
        paint.setColor(color);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        path.moveTo(8.0f, 4.0f);
        path.lineTo(16.0f, 4.0f);
        path.lineTo(15.0f, 10.0f);
        path.lineTo(18.0f, 13.0f);
        path.lineTo(18.0f, 15.0f);
        path.lineTo(6.0f, 15.0f);
        path.lineTo(6.0f, 13.0f);
        path.lineTo(9.0f, 10.0f);
        path.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = (Math.min(getWidth(), getHeight()) * 0.66f) / 24.0f;
        int savedLayer = canvas.save();
        float size = 24.0f * scale;
        canvas.translate((getWidth() - size) / 2.0f, (getHeight() - size) / 2.0f);
        canvas.scale(scale, scale);
        if (this.kind == Kind.DELETE) {
            canvas.drawRoundRect(6.0f, 8.0f, 18.0f, 21.0f, 2.0f, 2.0f, this.paint);
            canvas.drawLine(4.0f, 6.0f, 20.0f, 6.0f, this.paint);
            canvas.drawLine(9.0f, 3.0f, 15.0f, 3.0f, this.paint);
        } else {
            canvas.drawPath(this.pin, this.paint);
            canvas.drawLine(12.0f, 15.0f, 12.0f, 21.0f, this.paint);
            if (this.pinned) {
                canvas.drawLine(3.0f, 3.0f, 21.0f, 21.0f, this.paint);
            }
        }
        canvas.restoreToCount(savedLayer);
    }
}
