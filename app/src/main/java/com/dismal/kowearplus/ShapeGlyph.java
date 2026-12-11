package com.dismal.kowearplus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class ShapeGlyph extends View {
    private final Path outline;
    private final Paint paint;
    private final ScreenShape shape;

    ShapeGlyph(Context context, ScreenShape shape, int color) {
        super(context);
        Paint paint = new Paint(1);
        this.paint = paint;
        Path path = new Path();
        this.outline = path;
        this.shape = shape;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(1.6f);
        setImportantForAccessibility(2);
        path.moveTo(4.0f, 17.0f);
        path.cubicTo(-1.0f, 12.0f, 2.0f, 3.0f, 10.0f, 3.0f);
        path.cubicTo(18.0f, 3.0f, 21.0f, 12.0f, 16.0f, 17.0f);
        path.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Canvas target;
        super.onDraw(canvas);
        int savedLayer = canvas.save();
        canvas.scale(getWidth() / 20.0f, getHeight() / 20.0f);
        int shapeIndex = AnonymousClass1.$SwitchMap$com$dismal$kowearplus$ScreenShape[this.shape.ordinal()];
        if (shapeIndex == 1) {
            target = canvas;
            target.drawCircle(10.0f, 10.0f, 7.0f, this.paint);
        } else if (shapeIndex == 2) {
            target = canvas;
            target.drawPath(this.outline, this.paint);
        } else {
            target = canvas;
            target.drawRoundRect(3.0f, 3.0f, 17.0f, 17.0f, 3.0f, 3.0f, this.paint);
        }
        target.restoreToCount(savedLayer);
    }

    static /* synthetic */ class AnonymousClass1 {
        static final /* synthetic */ int[] $SwitchMap$com$dismal$kowearplus$ScreenShape;

        static {
            int[] switchMap = new int[ScreenShape.values().length];
            $SwitchMap$com$dismal$kowearplus$ScreenShape = switchMap;
            try {
                switchMap[ScreenShape.ROUND.ordinal()] = 1;
            } catch (NoSuchFieldError unused) {
            }
            try {
                $SwitchMap$com$dismal$kowearplus$ScreenShape[ScreenShape.TRAPEZOID.ordinal()] = 2;
            } catch (NoSuchFieldError unused2) {
            }
        }
    }
}
