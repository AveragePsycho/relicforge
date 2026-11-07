package com.jams.relicforge.core.workshop.bench;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.ForgeKit;

/**
 * The one frame every forge game sits in (minigame visual pass): the Forge Kit's walnut and brass window, a brass
 * nameplate for the station, and a scene sunk into it where the game is played on its station's own surface
 * ({@link Surfaces}). The screen and the offline previews both draw it from here, so they always match.
 */
public final class BenchFrame {
    private BenchFrame() {}

    /** The scene's inset from the panel's sides, its top below the nameplate, and its inset from the bottom. */
    public static final int SIDE = 7, TOP = 22, BOTTOM = 7;

    /** The scene box inside a panel: x, y, w, h. */
    public static int[] scene(int px, int py, int pw, int ph) {
        return new int[] {px + SIDE, py + TOP, pw - SIDE * 2, ph - TOP - BOTTOM};
    }

    /**
     * The panel: window, nameplate with {@code title} (a lang key or "=literal"), and the scene's sunken bezel, its
     * surface left for the game to fill. {@code ruleTo} stops the title's rule short of a corner button.
     */
    public static void panel(Canvas c, int px, int py, int pw, int ph, String title, int ruleTo, long seed) {
        ForgeFrame.window(c::fill, px, py, pw, ph, seed);
        int tw = Math.min(c.width(title), Math.max(10, ruleTo - px - 30));
        // A riveted brass plate behind the title, then the rule on along the top.
        int tx = px + 8, ty = py + 6;
        c.fill(tx - 4, ty - 2, tx + tw + 5, ty + 11, ForgeKit.EDGE);
        Px.raised(c, tx - 3, ty - 1, tw + 7, 11, 0xFF5A4228);
        c.fill(tx - 2, ty + 4, tx - 1, ty + 5, ForgeKit.BRASS_LIGHT);
        c.fill(tx + tw + 2, ty + 4, tx + tw + 3, ty + 5, ForgeKit.BRASS_LIGHT);
        c.clip(tx, ty - 1, tw + 1, 11);
        c.text(title, tx + 1, ty + 1, 0xFF201408);
        c.text(title, tx, ty, ForgeKit.BRASS_LIGHT);
        c.unclip();
        ForgeFrame.rule(c::fill, tx + tw + 8, ruleTo, ty + 4);
        int[] s = scene(px, py, pw, ph);
        // The bezel: a dark edge, a brass lip, the scene sunk behind it.
        c.fill(s[0] - 2, s[1] - 2, s[0] + s[2] + 2, s[1] + s[3] + 2, ForgeKit.EDGE);
        c.fill(s[0] - 1, s[1] - 1, s[0] + s[2] + 1, s[1], ForgeKit.BRASS_DARK);
        c.fill(s[0] - 1, s[1] + s[3], s[0] + s[2] + 1, s[1] + s[3] + 1, ForgeKit.BRASS);
        c.fill(s[0] - 1, s[1], s[0], s[1] + s[3], ForgeKit.BRASS_DARK);
        c.fill(s[0] + s[2], s[1], s[0] + s[2] + 1, s[1] + s[3], ForgeKit.BRASS);
        c.fill(s[0], s[1], s[0] + s[2], s[1] + s[3], 0xFF0C0806);
    }

    /** The scene's inner shadow, drawn over the game last so its edges sit under the bezel. */
    public static void bezelShade(Canvas c, int[] s) {
        c.fill(s[0], s[1], s[0] + s[2], s[1] + 2, 0x90000000);
        c.fill(s[0], s[1] + 2, s[0] + 2, s[1] + s[3], 0x70000000);
        c.fill(s[0], s[1] + 2, s[0] + s[2], s[1] + 3, 0x40000000);
    }

    /** A short-lived word stamped over the scene (a strike's "Perfect"): it pops in large and settles. */
    public static void stamp(Canvas c, String key, double cx, double cy, double age, int colour) {
        if (age < 0 || age > 18) return;
        double s = age < 3 ? 1.6 - age * 0.15 : 1.15;
        double a = age < 12 ? 1 : 1 - (age - 12) / 6;
        float w = (float) (c.width(key) * s);
        int col = Px.alpha(colour, a);
        c.scaled(key, (float) (cx - w / 2 + 1), (float) (cy - age * 0.6 + 1), (float) s, Px.alpha(0xFF000000, a * 0.8));
        c.scaled(key, (float) (cx - w / 2), (float) (cy - age * 0.6), (float) s, col);
    }

    /** A grade seal for the results card: a stamped brass disc with the grade struck in it. */
    public static void seal(Canvas c, String grade, int cx, int cy, int colour, double in) {
        double r = 13 * (in < 1 ? 1.4 - 0.4 * in : 1);
        Px.disc(c, cx + 1, cy + 2, r + 1, 0x80000000);
        Px.disc(c, cx, cy, r + 1, ForgeKit.EDGE);
        Px.disc(c, cx, cy, r, Px.darker(colour, 0.55));
        Px.annulus(c, cx, cy, r - 3, r - 2, Px.darker(colour, 0.25));
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2 * i / 16;
            Px.disc(c, cx + Math.cos(a) * (r - 0.5), cy + Math.sin(a) * (r - 0.5), 1, Px.darker(colour, 0.35));
        }
        float s = 2;
        float w = c.width("=" + grade) * s;
        c.scaled("=" + grade, cx - w / 2 + 1, cy - 7, s, 0xFF000000);
        c.scaled("=" + grade, cx - w / 2, cy - 8, s, colour);
    }
}
