package com.jams.relicforge.core.workshop.bench;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;

/**
 * The bench's readouts (minigame visual pass), made as fittings on the station rather than flat bars: a brass dial
 * with a needle on a {@link Spring}, a glass tube that fills, stamped tally marks for strikes, and key caps that press
 * down. All in the Forge Kit's brass ({@link ForgeKit}) so every game reads as one set of tools.
 */
public final class Gauges {
    private Gauges() {}

    static final int GLASS = 0x40C8E0F0, GLASS_EDGE = 0xFF2A3038;

    /**
     * A brass dial: a face from {@code a0} to {@code a1} (radians), coloured {@code zones} (pairs of start/end shares
     * and a colour), engraved ticks, and a needle at share {@code needle}.
     */
    public static void dial(Canvas c, double cx, double cy, double r, double a0, double a1, double needle, double[][] zones) {
        Px.disc(c, cx + 1, cy + 2, r + 2, 0x60000000);
        Px.disc(c, cx, cy, r + 2, ForgeKit.EDGE);
        Px.disc(c, cx, cy, r + 1, ForgeKit.BRASS_DARK);
        Px.disc(c, cx, cy, r, 0xFF1C1610);
        Px.arc(c, cx, cy, r + 0.2, r + 1.2, Math.PI * 1.05, Math.PI * 1.7, ForgeKit.BRASS_LIGHT);
        if (zones != null) {
            for (double[] z : zones) {
                double s0 = a0 + (a1 - a0) * z[0], s1 = a0 + (a1 - a0) * z[1];
                Px.arc(c, cx, cy, r * 0.62, r * 0.9, s0, s1, (int) (long) z[2]);
            }
        }
        for (int i = 0; i <= 10; i++) {
            double a = a0 + (a1 - a0) * i / 10.0, r0 = i % 5 == 0 ? r * 0.55 : r * 0.72;
            Px.bar(c, cx, cy, a, r0, r * 0.92, 0.5, ForgeKit.BRASS);
        }
        double na = a0 + (a1 - a0) * Math.max(-0.05, Math.min(1.05, needle));
        Px.bar(c, cx, cy, na, -r * 0.18, r * 0.88, 1.0, 0xFF000000);
        Px.bar(c, cx, cy, na, -r * 0.15, r * 0.85, 0.6, 0xFFE84030);
        Px.disc(c, cx, cy, Math.max(1.5, r * 0.14), ForgeKit.BRASS);
        Px.disc(c, cx - 0.5, cy - 0.5, Math.max(0.6, r * 0.06), ForgeKit.BRASS_LIGHT);
        // The glass: a faint sheen across the top.
        Px.arc(c, cx, cy, r * 0.3, r * 0.95, Math.PI * 1.15, Math.PI * 1.45, 0x18FFFFFF);
    }

    /**
     * An upright glass tube in a brass cage, filled to {@code share} with {@code liquid}; {@code band} (two shares, or
     * null) is the band the level should sit in, marked on the cage.
     */
    public static void tube(Canvas c, int x, int y, int w, int h, double share, int liquid, double[] band) {
        c.fill(x - 2, y - 3, x + w + 2, y + h + 3, ForgeKit.EDGE);
        Px.raised(c, x - 1, y - 2, w + 2, 2, ForgeKit.BRASS);
        Px.raised(c, x - 1, y + h, w + 2, 2, ForgeKit.BRASS);
        c.fill(x, y, x + w, y + h, 0xFF0E0C0A);
        int top = y + h - (int) Math.round(h * Math.max(0, Math.min(1, share)));
        if (top < y + h) {
            c.fill(x, top, x + w, y + h, liquid);
            c.fill(x, top, x + w, top + 1, Px.lighter(liquid, 0.5));
            c.fill(x + w - 2, top, x + w, y + h, Px.darker(liquid, 0.3));
        }
        if (band != null) {
            int b0 = y + h - (int) Math.round(h * band[1]), b1 = y + h - (int) Math.round(h * band[0]);
            c.fill(x - 4, b0, x - 2, b1, ForgeKit.FREE);
            c.fill(x + w + 2, b0, x + w + 4, b1, ForgeKit.FREE);
        }
        c.fill(x + 1, y + 1, x + 2, y + h - 1, GLASS);
        c.fill(x, y, x + w, y + h, 0x10FFFFFF);
    }

    /** A row of stamped tally marks: {@code marks} colours (0 for one not yet struck), left to right from ({@code x, y}). */
    public static void tally(Canvas c, int x, int y, int[] marks, int size, int gap) {
        for (int i = 0; i < marks.length; i++) {
            int mx = x + i * (size + gap);
            Px.sunk(c, mx, y, size, size, 0xFF16100C);
            if (marks[i] != 0) {
                int col = marks[i];
                c.fill(mx + 2, y + 2, mx + size - 2, y + size - 2, col);
                c.fill(mx + 2, y + 2, mx + size - 2, y + 3, Px.lighter(col, 0.4));
                c.fill(mx + 2, y + size - 3, mx + size - 2, y + size - 2, Px.darker(col, 0.35));
            }
        }
    }

    /**
     * A key cap with its label (a key name or a mouse button), pressed down while {@code down}: the cap sinks into its
     * plinth. Returns its width.
     */
    public static int key(Canvas c, String label, int x, int y, boolean down) {
        int w = Math.max(12, c.width(label) + 8), h = 12, d = down ? 1 : 0;
        c.fill(x - 1, y - 1, x + w + 1, y + h + 2, ForgeKit.EDGE);
        c.fill(x, y + h - 1, x + w, y + h + 1, ForgeKit.BRASS_DARK);
        Px.raised(c, x, y + d, w, h - 1, down ? ForgeKit.BRASS_DARK : 0xFF8A6A3A);
        c.text(label, x + 4, y + 2 + d, down ? ForgeKit.BRASS_LIGHT : 0xFFFFF0D0);
        return w;
    }

    /** A brass nameplate with two rivets, its words centred. */
    public static void plate(Canvas c, String key, int cx, int y, int colour) {
        int w = c.width(key) + 16, x = cx - w / 2;
        c.fill(x - 1, y - 1, x + w + 1, y + 13, ForgeKit.EDGE);
        Px.raised(c, x, y, w, 13, 0xFF6A5030);
        c.fill(x + 2, y + 2, x + 3, y + 3, ForgeKit.BRASS_LIGHT);
        c.fill(x + w - 3, y + 2, x + w - 2, y + 3, ForgeKit.BRASS_LIGHT);
        c.text(key, x + 8, y + 3, colour);
    }

    /** A brass rail (a timing track) with its slot sunk in: the zones lie in the slot. */
    public static void rail(Canvas c, int x, int y, int w, int h) {
        c.fill(x - 3, y - 3, x + w + 3, y + h + 3, ForgeKit.EDGE);
        Px.raised(c, x - 2, y - 2, w + 4, h + 4, ForgeKit.BRASS_DARK);
        Px.sunk(c, x, y, w, h, 0xFF120C08);
        Surfaces.rivet(c, x - 2, y + h / 2 - 1);
        Surfaces.rivet(c, x + w, y + h / 2 - 1);
    }
}
