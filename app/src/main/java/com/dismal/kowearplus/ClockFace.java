package com.dismal.kowearplus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.format.DateFormat;
import android.view.View;
import java.util.Calendar;

/** Draws the clock. One layout per {@link ClockStyle}. */
final class ClockFace extends View {
    private static final int UNKNOWN_GLYPH = 8;
    /** Space between the text and the edge of the screen, in the 200-unit box. */
    private static final float EDGE_MARGIN = 8.0f;
    /** Colours of the twelve shapes, one per hour. */
    private static final int[] SHAPE_COLOURS = {
            0xFF8AB4F8, 0xFF81C995, 0xFFF28B82, 0xFFC58AF9, 0xFFFDD663, 0xFF78D9EC,
            0xFFE8A0C8, 0xFFA5D6A7, 0xFF9FA8DA, 0xFFFFCC80, 0xFF80CBC4, 0xFFD7AEFB
    };

    private final boolean badge;
    private String battery;
    private final Drawable[] batteryGlyphs;
    private int batteryLevel;
    private String day;
    private final Typeface details;
    private final Typeface digits;
    private final boolean haveBattery;
    private String hour;
    private int hourOfDay;
    private String minute;
    private int minuteOfHour;
    private final Typeface mono;
    private final Paint paint;
    private String period;
    private final ScreenShape shape;
    private final ClockStyle style;

    ClockFace(Context context, ScreenShape screenShape, ClockStyle clockStyle, boolean hasBadge, boolean showBattery) {
        super(context);
        this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        this.digits = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        this.details = Typeface.create("sans-serif", Typeface.NORMAL);
        this.mono = Typeface.create("monospace", Typeface.NORMAL);
        this.shape = screenShape;
        this.style = clockStyle;
        this.hour = "";
        this.minute = "";
        this.day = "";
        Calendar now = Calendar.getInstance();
        this.hourOfDay = now.get(Calendar.HOUR_OF_DAY);
        this.minuteOfHour = now.get(Calendar.MINUTE);
        this.battery = "";
        this.period = "";
        this.badge = hasBadge;
        this.haveBattery = showBattery;
        int[] glyphResIds = {R.drawable.ic_ms_battery_0_bar, R.drawable.ic_ms_battery_1_bar, R.drawable.ic_ms_battery_2_bar, R.drawable.ic_ms_battery_3_bar, R.drawable.ic_ms_battery_4_bar, R.drawable.ic_ms_battery_5_bar, R.drawable.ic_ms_battery_6_bar, R.drawable.ic_ms_battery_full, R.drawable.ic_ms_battery_unknown};
        this.batteryGlyphs = new Drawable[showBattery ? 9 : 0];
        int glyphIndex = 0;
        while (glyphIndex < this.batteryGlyphs.length) {
            this.batteryGlyphs[glyphIndex] = context.getDrawable(glyphResIds[glyphIndex]).mutate();
            this.batteryGlyphs[glyphIndex].setTint(WearStyle.TEXT_PRIMARY);
            glyphIndex++;
        }
    }

    boolean isBadge() {
        return this.badge;
    }

    void setFace(String hour, String minute, String day, int level, String period) {
        this.hour = hour;
        this.minute = minute;
        this.day = day;
        this.batteryLevel = level;
        this.battery = level < 0 ? "—" : level + "%";
        this.period = period;
        StringBuilder description = new StringBuilder();
        description.append(hour).append(":").append(minute);
        if (!period.isEmpty()) {
            description.append(' ').append(period);
        }
        if (!this.badge) {
            description.append(", ").append(day);
        }
        if (this.haveBattery) {
            description.append(", ").append(this.battery);
        }
        setContentDescription(description.toString());
        readHandTime();
        invalidate();
    }

    /** Turns the shown text back into an hour and a minute, for the faces with hands. */
    private void readHandTime() {
        try {
            int hourValue = Integer.parseInt(this.hour.trim());
            int minuteValue = Integer.parseInt(this.minute.trim());
            if (minuteValue < 0 || minuteValue > 59) {
                throw new NumberFormatException();
            }
            if (!this.period.isEmpty()) {
                Calendar sample = Calendar.getInstance();
                sample.set(Calendar.HOUR_OF_DAY, 15);
                boolean pm = DateFormat.format("a", sample).toString().equalsIgnoreCase(this.period);
                hourValue = hourValue % 12;
                if (pm) {
                    hourValue += 12;
                }
            }
            this.hourOfDay = hourValue;
            this.minuteOfHour = minuteValue;
        } catch (RuntimeException unused) {
            Calendar now = Calendar.getInstance();
            this.hourOfDay = now.get(Calendar.HOUR_OF_DAY);
            this.minuteOfHour = now.get(Calendar.MINUTE);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        float scale = Math.min(width, height) / 200.0f;
        if (scale <= 0.0f) {
            return;
        }
        canvas.save();
        canvas.translate(width / 2.0f, height / 2.0f);
        canvas.scale(scale, scale);
        if (this.badge) {
            drawBadge(canvas);
        } else {
            switch (this.style) {
                case COLUMN:
                    drawColumn(canvas);
                    break;
                case BANNER:
                    drawBanner(canvas);
                    break;
                case SPLIT:
                    drawSplit(canvas);
                    break;
                case MONO:
                    drawMono(canvas);
                    break;
                case ANALOG:
                    drawAnalog(canvas);
                    break;
                case SHAPES:
                    drawShapes(canvas);
                    break;
                default:
                    drawPlain(canvas);
                    break;
            }
        }
        this.paint.clearShadowLayer();
        canvas.restore();
    }

    /** Small clock drawn on top of an imported badge image. */
    private void drawBadge(Canvas canvas) {
        this.paint.setShadowLayer(2.0f, 0.0f, 1.0f, -268435456);
        text(canvas, this.hour + ":" + this.minute, 0.0f, -87.0f, 11.0f, WearStyle.TEXT_PRIMARY, this.digits);
        if (!this.period.isEmpty()) {
            text(canvas, this.period, 0.0f, -77.0f, 7.0f, WearStyle.TEXT_PRIMARY, this.details);
        }
        if (this.haveBattery) {
            drawBattery(canvas, 84.0f);
        }
    }

    private void drawPlain(Canvas canvas) {
        text(canvas, this.day, 0.0f, -70.0f, 12.0f, WearStyle.TEXT_SECONDARY, this.details);
        text(canvas, this.hour, 0.0f, -16.0f, 58.0f, WearStyle.TEXT_PRIMARY, this.digits);
        text(canvas, this.minute, 0.0f, 38.0f, 58.0f, WearStyle.ACCENT, this.digits);
        if (!this.period.isEmpty()) {
            text(canvas, this.period, 50.0f, -42.0f, 10.0f, WearStyle.TEXT_SECONDARY, this.details);
        }
        if (this.haveBattery) {
            drawBattery(canvas, 80.0f);
        }
    }

    private void drawColumn(Canvas canvas) {
        text(canvas, this.day, 0.0f, -62.0f, 11.0f, WearStyle.TEXT_SECONDARY, this.details);
        text(canvas, this.hour, 0.0f, -14.0f, 52.0f, WearStyle.TEXT_PRIMARY, this.digits);
        rule(canvas, -20.0f, 16.0f, 20.0f, 16.0f, 2.5f, WearStyle.ACCENT);
        text(canvas, this.minute, 0.0f, 46.0f, 52.0f, WearStyle.TEXT_PRIMARY, this.digits);
        if (!this.period.isEmpty()) {
            text(canvas, this.period, 46.0f, -36.0f, 9.0f, WearStyle.TEXT_SECONDARY, this.details);
        }
        if (this.haveBattery) {
            text(canvas, this.battery, 0.0f, 76.0f, 10.0f, WearStyle.TEXT_SECONDARY, this.details);
        }
    }

    private void drawBanner(Canvas canvas) {
        text(canvas, this.day, 0.0f, -36.0f, 12.0f, WearStyle.ACCENT, this.details);
        text(canvas, this.hour + ":" + this.minute, 0.0f, 8.0f, 44.0f, WearStyle.TEXT_PRIMARY, this.digits);
        if (!this.period.isEmpty()) {
            text(canvas, this.period, 0.0f, 32.0f, 10.0f, WearStyle.TEXT_SECONDARY, this.details);
        }
        if (this.haveBattery) {
            rule(canvas, -30.0f, 50.0f, 30.0f, 50.0f, 6.0f, WearStyle.TRACK);
            if (this.batteryLevel > 0) {
                float filled = -30.0f + (60.0f * this.batteryLevel) / 100.0f;
                rule(canvas, -30.0f, 50.0f, filled, 50.0f, 6.0f, WearStyle.ACCENT);
            }
        }
    }

    private void drawSplit(Canvas canvas) {
        float hourSize = fitSize(this.hour, -12.0f, 46.0f, this.digits, 72.0f);
        float minuteSize = fitSize(this.minute, 38.0f, 46.0f, this.digits, 72.0f);
        text(canvas, this.hour, -64.0f, -12.0f, hourSize, WearStyle.TEXT_PRIMARY, this.digits, Paint.Align.LEFT);
        text(canvas, this.minute, -64.0f, 38.0f, minuteSize, WearStyle.ACCENT, this.digits, Paint.Align.LEFT);
        rule(canvas, 12.0f, -40.0f, 12.0f, 56.0f, 2.0f, WearStyle.SURFACE_RAISED);
        text(canvas, this.day, 66.0f, -20.0f, 9.0f, WearStyle.TEXT_SECONDARY, this.details, Paint.Align.RIGHT);
        if (!this.period.isEmpty()) {
            text(canvas, this.period, 66.0f, 4.0f, 10.0f, WearStyle.TEXT_SECONDARY, this.details, Paint.Align.RIGHT);
        }
        if (this.haveBattery) {
            text(canvas, this.battery, 66.0f, 48.0f, 11.0f, WearStyle.ACCENT, this.details, Paint.Align.RIGHT);
        }
    }

    private void drawMono(Canvas canvas) {
        text(canvas, this.day, 0.0f, -38.0f, 9.0f, WearStyle.TEXT_SECONDARY, this.mono);
        text(canvas, this.hour + ":" + this.minute, 0.0f, 6.0f, 38.0f, WearStyle.TEXT_PRIMARY, this.mono);
        if (!this.period.isEmpty()) {
            text(canvas, this.period, 0.0f, 30.0f, 9.0f, WearStyle.TEXT_SECONDARY, this.mono);
        }
        if (this.haveBattery) {
            text(canvas, this.battery, 0.0f, 54.0f, 11.0f, WearStyle.ACCENT, this.mono);
        }
    }

    /** Round dial with tick marks and two hands, and the date below the centre. */
    private void drawAnalog(Canvas canvas) {
        float hourAngle = (((this.hourOfDay % 12) + (this.minuteOfHour / 60.0f)) * 30.0f);
        float minuteAngle = this.minuteOfHour * 6.0f;
        int index = 0;
        while (index < 12) {
            boolean quarter = index % 3 == 0;
            double angle = Math.toRadians((index * 30.0d) - 90.0d);
            float inner = quarter ? 69.0f : 76.0f;
            float outer = 84.0f;
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeWidth(quarter ? 2.4f : 1.6f);
            this.paint.setColor(quarter ? WearStyle.TEXT_PRIMARY : WearStyle.TEXT_SECONDARY);
            canvas.drawLine(
                    (float) (Math.cos(angle) * inner),
                    (float) (Math.sin(angle) * inner),
                    (float) (Math.cos(angle) * outer),
                    (float) (Math.sin(angle) * outer),
                    this.paint);
            index++;
        }
        hand(canvas, hourAngle, 40.0f, 4.6f);
        hand(canvas, minuteAngle, 60.0f, 3.2f);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(WearStyle.ACCENT);
        canvas.drawCircle(0.0f, 0.0f, 4.2f, this.paint);
        text(canvas, this.day, 0.0f, 36.0f, 10.0f, WearStyle.TEXT_SECONDARY, this.details);
        if (this.haveBattery) {
            drawBattery(canvas, 54.0f);
        }
    }

    /** Twelve shapes on a ring, one per hour. The shape of the current hour is filled. */
    private void drawShapes(Canvas canvas) {
        float hourAngle = (((this.hourOfDay % 12) + (this.minuteOfHour / 60.0f)) * 30.0f);
        float minuteAngle = this.minuteOfHour * 6.0f;
        int activeHour = this.hourOfDay % 12;
        int index = 0;
        while (index < 12) {
            double angle = Math.toRadians((index * 30.0d) - 90.0d);
            float x = (float) (Math.cos(angle) * 64.0d);
            float y = (float) (Math.sin(angle) * 64.0d);
            boolean active = index == activeHour;
            Path shape = shapePath(index, x, y, active ? 10.0f : 7.5f);
            this.paint.setColor(SHAPE_COLOURS[index]);
            if (active) {
                this.paint.setStyle(Paint.Style.FILL);
            } else {
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(1.6f);
                this.paint.setStrokeJoin(Paint.Join.ROUND);
            }
            canvas.drawPath(shape, this.paint);
            index++;
        }
        hand(canvas, hourAngle, 28.0f, 3.6f);
        hand(canvas, minuteAngle, 42.0f, 2.6f);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(WearStyle.ACCENT);
        canvas.drawCircle(0.0f, 0.0f, 3.4f, this.paint);
    }

    /** One hand from the centre, pointing at {@code degrees} measured clockwise from the top. */
    private void hand(Canvas canvas, float degrees, float length, float strokeWidth) {
        double angle = Math.toRadians(degrees - 90.0d);
        float dx = (float) Math.cos(angle);
        float dy = (float) Math.sin(angle);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeCap(Paint.Cap.ROUND);
        this.paint.setStrokeWidth(strokeWidth);
        this.paint.setColor(WearStyle.TEXT_PRIMARY);
        canvas.drawLine(-dx * 9.0f, -dy * 9.0f, dx * length, dy * length, this.paint);
    }

    /** Six different shapes, repeated twice around the ring. */
    private Path shapePath(int index, float centerX, float centerY, float radius) {
        Path path = new Path();
        switch (index % 6) {
            case 0:
                path.addCircle(centerX, centerY, radius, Path.Direction.CW);
                break;
            case 1:
                float side = radius * 0.86f;
                path.addRect(centerX - side, centerY - side, centerX + side, centerY + side, Path.Direction.CW);
                break;
            case 2:
                polygon(path, 3, centerX, centerY, radius);
                break;
            case 3:
                polygon(path, 4, centerX, centerY, radius);
                break;
            case 4:
                polygon(path, 5, centerX, centerY, radius);
                break;
            default:
                polygon(path, 6, centerX, centerY, radius);
                break;
        }
        return path;
    }

    private void polygon(Path path, int sides, float centerX, float centerY, float radius) {
        int side = 0;
        while (side < sides) {
            double angle = Math.toRadians(((side * 360.0d) / sides) - 90.0d);
            float x = centerX + (float) (Math.cos(angle) * radius);
            float y = centerY + (float) (Math.sin(angle) * radius);
            if (side == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
            side++;
        }
        path.close();
    }

    /** Battery icon and its percentage, centred on {@code centerY}. */
    private void drawBattery(Canvas canvas, float centerY) {
        this.paint.setTypeface(this.details);
        float textSize = 12.0f;
        this.paint.setTextSize(textSize);
        float textWidth = this.paint.measureText(this.battery);
        float available = availableWidth(centerY, textSize);
        if (textWidth + 18.0f > available && textWidth > 0.0f) {
            textSize = Math.max(6.0f, textSize * (available / (textWidth + 18.0f)));
            this.paint.setTextSize(textSize);
            textWidth = this.paint.measureText(this.battery);
        }
        float left = -((textWidth + 18.0f) / 2.0f);
        float glyphSide = 15.0f * (textSize / 12.0f);
        int glyphIndex = this.batteryLevel < 0 ? UNKNOWN_GLYPH : (this.batteryLevel == 100 ? 7 : (this.batteryLevel * 7) / 100);
        Drawable glyph = this.batteryGlyphs[glyphIndex];
        int glyphTop = Math.round(centerY - (glyphSide / 2.0f));
        glyph.setBounds(Math.round(left), glyphTop, Math.round(left + glyphSide), Math.round(glyphTop + glyphSide));
        glyph.draw(canvas);
        text(canvas, this.battery, left + 18.0f + (textWidth / 2.0f), centerY, textSize, WearStyle.TEXT_PRIMARY, this.details);
    }

    /**
     * The width that is visible at {@code centerY} on this screen shape, in the 200-unit box.
     * A round screen is narrow near the top and the bottom, so text has to shrink there.
     */
    private float availableWidth(float centerY, float textSize) {
        if (this.shape == ScreenShape.SQUARE) {
            return 200.0f - (EDGE_MARGIN * 2.0f);
        }
        float top = heightFraction(centerY - (textSize / 2.0f));
        float bottom = heightFraction(centerY + (textSize / 2.0f));
        float halfWidth = Math.min(this.shape.halfWidthAt(top), this.shape.halfWidthAt(bottom));
        return Math.max(30.0f, (2.0f * halfWidth * 200.0f) - (EDGE_MARGIN * 2.0f));
    }

    /** A text size that keeps {@code value} inside the visible width at {@code centerY}. */
    private float fitSize(String value, float centerY, float textSize, Typeface typeface) {
        return fitSize(value, centerY, textSize, typeface, 200.0f - (EDGE_MARGIN * 2.0f));
    }

    /** The same, but never wider than {@code maxWidth}. */
    private float fitSize(String value, float centerY, float textSize, Typeface typeface, float maxWidth) {
        this.paint.setTypeface(typeface);
        this.paint.setTextSize(textSize);
        float textWidth = this.paint.measureText(value);
        float available = Math.min(maxWidth, availableWidth(centerY, textSize));
        if (textWidth > available && textWidth > 0.0f) {
            return Math.max(7.0f, textSize * (available / textWidth));
        }
        return textSize;
    }

    private static float heightFraction(float centerY) {
        return Math.max(0.0f, Math.min(1.0f, (centerY + 100.0f) / 200.0f));
    }

    private void rule(Canvas canvas, float startX, float startY, float stopX, float stopY, float strokeWidth, int color) {
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeWidth(strokeWidth);
        this.paint.setStrokeCap(Paint.Cap.ROUND);
        this.paint.setColor(color);
        canvas.drawLine(startX, startY, stopX, stopY, this.paint);
    }

    private void text(Canvas canvas, String value, float centerX, float centerY, float textSize, int color, Typeface typeface) {
        text(canvas, value, centerX, centerY, fitSize(value, centerY, textSize, typeface), color, typeface, Paint.Align.CENTER);
    }

    private void text(Canvas canvas, String value, float x, float centerY, float textSize, int color, Typeface typeface, Paint.Align align) {
        this.paint.setTypeface(typeface);
        this.paint.setTextAlign(align);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setTextSize(textSize);
        this.paint.setColor(color);
        canvas.drawText(value, x, centerY - ((this.paint.ascent() + this.paint.descent()) / 2.0f), this.paint);
    }
}
