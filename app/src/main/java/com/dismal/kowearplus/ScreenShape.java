package com.dismal.kowearplus;

enum ScreenShape {
    SQUARE,
    ROUND,
    TRAPEZOID;

    static final float TRAPEZOID_CENTER = 0.59f;

    static float trapezoidHalfWidth(float heightFraction) {
        float offset = (heightFraction - TRAPEZOID_CENTER) / TRAPEZOID_CENTER;
        return ((float) Math.sqrt(Math.max(0.0f, 1.0f - (offset * offset)))) * 0.5f;
    }

    float halfWidthAt(float heightFraction) {
        if (heightFraction < 0.0f || heightFraction > 1.0f) {
            return 0.0f;
        }
        if (this == TRAPEZOID) {
            return trapezoidHalfWidth(heightFraction);
        }
        if (this == ROUND) {
            return (float) Math.sqrt(Math.max(0.0f, heightFraction * (1.0f - heightFraction)));
        }
        return 0.5f;
    }

    static ScreenShape fromLauncherMode(String launcherMode, int width, int height) {
        if (launcherMode == null) {
            return TRAPEZOID;
        }
        String mode = launcherMode.trim();
        mode.hashCode();
        switch (mode) {
            case "1":
                return SQUARE;
            case "2":
            case "3":
                return (width <= 0 || width != height) ? TRAPEZOID : ROUND;
            default:
                return TRAPEZOID;
        }
    }
}
