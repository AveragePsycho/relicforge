package com.jams.relicforge.core.rune.works;

/**
 * Where a writ's wall sits on the Writ page: cells at a readable size, the whole wall centred when it fits, panned (by
 * dragging with the middle mouse button) when it doesn't. Shared by the game's panel and the offline previews. Pure.
 */
public final class WritView {
    private WritView() {}

    /** Cells are never drawn smaller than this (a wall that won't fit at it is panned), nor larger than the other. */
    public static final double MIN_CELL = 24, MAX_CELL = 44;

    /** The wall's first cell's corner on screen, pixels to a cell, and whether it's too big to show whole. */
    public record Box(double x0, double y0, double cell, boolean pans) {}

    /**
     * The wall, {@code wide} by {@code high} cells, in a widget at ({@code x}, {@code y}) {@code w} by {@code h}. {@code pan}
     * (how far it's panned, kept by the caller) is clamped in place; NaN in it starts it with cell ({@code sealC},
     * {@code sealR}) from the wall's corner (or the wall's middle when that's -1) in the middle.
     */
    public static Box box(double x, double y, double w, double h, int wide, int high, int sealC, int sealR, double[] pan) {
        return box(x, y, w, h, wide, high, sealC, sealR, pan, 1);
    }

    /** {@link #box(double, double, double, double, int, int, int, int, double[])} with the reader's zoom (P14b, the wheel). */
    public static Box box(double x, double y, double w, double h, int wide, int high, int sealC, int sealR, double[] pan, double zoom) {
        double cell = Math.max(MIN_CELL, Math.min(MAX_CELL, Math.min((w - 4) / wide, (h - 4) / high))) * zoom;
        double spareX = wide * cell - (w - 4), spareY = high * cell - (h - 4);
        if (Double.isNaN(pan[0])) {
            pan[0] = sealC < 0 ? spareX / 2 : (sealC + 0.5) * cell - (w - 4) / 2;
            pan[1] = sealR < 0 ? spareY / 2 : (sealR + 0.5) * cell - (h - 4) / 2;
        }
        pan[0] = spareX <= 0 ? 0 : Math.max(0, Math.min(spareX, pan[0]));
        pan[1] = spareY <= 0 ? 0 : Math.max(0, Math.min(spareY, pan[1]));
        double x0 = spareX <= 0 ? x + (w - wide * cell) / 2 : x + 2 - pan[0];
        double y0 = spareY <= 0 ? y + (h - high * cell) / 2 : y + 2 - pan[1];
        return new Box(x0, y0, cell, spareX > 0 || spareY > 0);
    }
}
