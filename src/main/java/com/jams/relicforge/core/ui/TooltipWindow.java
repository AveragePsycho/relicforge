package com.jams.relicforge.core.ui;

/**
 * Which lines of a too-tall tooltip are on screen. The first line (the item's name) always stays;
 * below it sit {@code shown} body lines starting at body line {@code first}, with a "N more" line
 * above when {@code above > 0} and below when {@code below > 0}. The total height never changes as
 * you scroll: at either end the missing indicator's row goes to one more body line. Screens too
 * short for {@link #MIN_ROWS} rows still get that many.
 */
public record TooltipWindow(int first, int shown, int above, int below) {
    /** The fewest rows a scrolling tooltip uses: name, both indicators and one body line. */
    public static final int MIN_ROWS = 4;

    public boolean scrolls() {
        return above > 0 || below > 0;
    }

    /** The largest useful offset for a tooltip of {@code bodyLines} lines below its name in {@code rows} rows. */
    public static int maxOffset(int bodyLines, int rows) {
        rows = Math.max(rows, MIN_ROWS);
        return Math.max(0, bodyLines - (rows - 2));
    }

    /** The window for a tooltip with {@code bodyLines} lines under its name, in {@code rows} rows, scrolled {@code offset} lines. */
    public static TooltipWindow of(int bodyLines, int rows, int offset) {
        rows = Math.max(rows, MIN_ROWS);
        if (bodyLines + 1 <= rows) return new TooltipWindow(0, bodyLines, 0, 0);
        int max = maxOffset(bodyLines, rows);
        offset = Math.max(0, Math.min(offset, max));
        if (offset == 0) return new TooltipWindow(0, rows - 2, 0, bodyLines - (rows - 2));
        if (offset == max) return new TooltipWindow(offset, rows - 2, offset, 0);
        int shown = rows - 3;
        return new TooltipWindow(offset, shown, offset, bodyLines - offset - shown);
    }
}
