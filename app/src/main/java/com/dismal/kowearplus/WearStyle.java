package com.dismal.kowearplus;

/**
 * Shared look of the watch UI.
 *
 * <p>The colours and sizes here are an original set of design tokens: neutral dark
 * surfaces, a single light-blue accent and grey secondary text. They follow the general
 * idea of a modern round-watch interface. No colour table, layout, font or drawable is
 * copied from another app, so this file carries no third-party material.
 */
final class WearStyle {
    private WearStyle() {
    }

    /** App chip, dialogs and cards. */
    static final int SURFACE = 0xFF202124;
    /** Raised surface, for example a disabled chip. */
    static final int SURFACE_RAISED = 0xFF2D2F33;
    /** Selected card, pinned row, "add" card. */
    static final int SURFACE_SELECTED = 0xFF313C4E;

    /** Single accent: the light blue used for time, selections and progress. */
    static final int ACCENT = 0xFFA8C7FA;
    /** Text and icons drawn on top of {@link #ACCENT}. */
    static final int ON_ACCENT = 0xFF0A305F;

    static final int TEXT_PRIMARY = 0xFFE8EAED;
    static final int TEXT_SECONDARY = 0xFF9AA0A6;

    static final int BACKGROUND = 0xFF000000;
    /** Scroll indicator track and inactive dots. */
    static final int TRACK = 0xFF3C4043;
    /** Scroll indicator thumb and the active dot. */
    static final int KNOB = 0xFFA8C7FA;

    /** Ripple colour: 22% white. */
    static final int RIPPLE = 0x38FFFFFF;

    /** Text of a destructive action, for example the delete button. */
    static final int DANGER = 0xFFF28B82;

    /** Height of one app chip, and the radius that makes it a full pill. */
    static final float ROW_HEIGHT_DP = 68.0f;
    static final float ROW_HEIGHT_COMPACT_DP = 64.0f;
    static final int ROW_RADIUS_DP = 34;
    static final float ROW_ICON_DP = 36.0f;
    static final int ROW_LABEL_SP = 19;
}
