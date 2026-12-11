package com.dismal.kowearplus;

/** The built-in watch faces. Each one is a different layout of the same clock. */
enum ClockStyle {
    /** Date on top, hour over minute, battery at the bottom. The original look. */
    PLAIN(R.string.face_default),
    /** Hour and minute in one column, a thin rule between them. */
    COLUMN(R.string.face_style_column),
    /** The time on one line, with a battery bar under it. */
    BANNER(R.string.face_style_banner),
    /** Time on the left, the other details in a right column. */
    SPLIT(R.string.face_style_split),
    /** Monospaced digits, small date above. */
    MONO(R.string.face_style_mono),
    /** Round dial: tick marks, hour and minute hands, date below the centre. */
    ANALOG(R.string.face_style_analog),
    /** Twelve shapes on a ring, one per hour, with thin hands. */
    SHAPES(R.string.face_style_shapes);

    final int labelRes;

    ClockStyle(int labelRes) {
        this.labelRes = labelRes;
    }

    String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    static ClockStyle fromId(String styleId) {
        if (styleId != null) {
            for (ClockStyle style : values()) {
                if (style.id().equals(styleId)) {
                    return style;
                }
            }
        }
        return PLAIN;
    }
}
