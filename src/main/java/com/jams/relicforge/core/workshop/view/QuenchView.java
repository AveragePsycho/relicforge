package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Liquid;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;
import com.jams.relicforge.core.workshop.bench.Tools;

/**
 * The Quench Trough (minigame visual pass): a stave trough cut away to show its bath, its surface springing as the work
 * goes in and comes out. The work hangs in long tongs on a spring, so it dips with a lurch and swings a little as it
 * lifts; under, the bath boils off it in bubbles and steam bursts from the surface. The work shows its two heats: its
 * skin colour, and the core's glow running down its middle, so the gap between them can be read off the blade itself.
 * As the core falls through the hardening band temper colours creep in from its ends. The gap dial (the medium's line
 * in red) and the hardening rail sit on the wall above.
 */
public final class QuenchView {
    private static final double GAP_SCALE = 0.4;
    private final Particles fx;
    private final Spring depth = new Spring(0, 0.22, 0.7), sway = new Spring(0, 0.08, 0.92);
    private final Liquid.Pool bath = new Liquid.Pool(40);
    private double lastStrain;
    private int crackAt = -99, ticks;

    public QuenchView(long seed) {
        fx = new Particles(seed);
    }

    public static int liquid(Medium m) {
        return switch (m) {
            case WATER -> 0xFF2A5AA0;
            case OIL -> 0xFF6A5418;
            case ESSENCE -> 0xFF6A3AA0;
        };
    }

    private int tx, tw, ty, th, surfaceY, cx;

    private void layout(int[] s) {
        tw = Math.min(180, s[2] - 40);
        tx = s[0] + (s[2] - tw) / 2;
        th = 66;
        ty = s[1] + s[3] - th - 8;
        surfaceY = ty + 8;
        cx = tx + tw / 2;
    }

    /** Where the hand holds the tongs: how far down (0 lifted clear, 1 held under) and how far to the side, in pixels. */
    private double hand = -1, handX;

    /**
     * rf799: the tongs go where the hand does. {@code depth} 0 (lifted clear) to 1 (held under), {@code side} pixels off
     * the trough's middle; a negative depth hands them back to the game (in or out, nothing between).
     */
    public void hand(double depth, double side) {
        hand = depth;
        handX = Math.max(-14, Math.min(14, side));
    }

    /** How far down a point on the bench is for the tongs, 0 (lifted clear) to 1 (held under); the surface is at a half. */
    public double depthAt(int[] s, double y) {
        layout(s);
        return Math.max(0, Math.min(1, (y - (surfaceY - 22)) / 46.0));
    }

    /** How far to the side of the trough's middle a point on the bench is, in pixels. */
    public double sideAt(int[] s, double x) {
        layout(s);
        return x - cx;
    }

    /** The work went in or came out. */
    public void plunged(boolean in, double skin, Medium m) {
        bath.disturb(0.5, in ? 3.5 : -2);
        bath.disturb(0.4, in ? 2 : -1);
        bath.disturb(0.6, in ? 2 : -1);
        sway.kick(in ? 0 : (fx.rand() - 0.5) * 3);
        if (in) {
            fx.splash(cx - 20, surfaceY, Px.lighter(liquid(m), 0.4), 10, 1.4);
            fx.splash(cx + 20, surfaceY, Px.lighter(liquid(m), 0.4), 10, 1.4);
            if (skin > 0.3) fx.steam(cx - 40, surfaceY - 2, 80, (int) (skin * 18));
        }
    }

    /** {@code game} is null while the medium is still being picked. */
    public void tick(QuenchGame game, Medium m, double heat, int[] s) {
        layout(s);
        ticks++;
        boolean under = game != null && game.dipped();
        // The game dropping the work in by itself (left hanging too long) wins over the hand.
        boolean dropped = under && hand >= 0 && hand < 0.5;
        depth.to(hand < 0 || dropped || game == null ? (under ? 1 : 0) : hand).tick();
        sway.to(hand < 0 ? 0 : handX).tick();
        bath.tick();
        fx.surface = surfaceY + 1;
        fx.floor = s[1] + s[3] - 2;
        if (game != null && !game.done()) {
            if (under) {
                if (fx.rand() < 0.3 + game.skin() * 1.2 * m.rate) fx.bubbles(cx - 26, surfaceY + 30, 52, 1 + (game.skin() > 0.4 ? 1 : 0));
                if (game.skin() > 0.25 && fx.rand() < game.skin() * 0.6) fx.steam(cx - 30, surfaceY - 2, 60, 1);
                if (fx.rand() < 0.5) bath.disturb(0.35 + fx.rand() * 0.3, 0.4 + game.skin());
            } else if (game.skin() > 0.35 && fx.rand() < 0.4) {
                fx.smoke(cx - 26, workY(s) - 6, 52, 1);
            }
            if (game.strain() - lastStrain > 0.004) {
                crackAt = ticks;
                fx.chips(cx + (fx.rand() - 0.5) * 50, workY(s), 0xFF2A2420, 2, 0.8);
                fx.glint(cx + (fx.rand() - 0.5) * 50, workY(s), 0xFFFFE0D0);
            }
            lastStrain = game.strain();
        } else if (heat > 0.4 && fx.rand() < 0.3) {
            fx.embers(cx - 26, workY(s) - 4, 52, 1);
        }
        fx.tick();
    }

    private double workY(int[] s) {
        layout(s);
        return surfaceY - 22 + depth.pos * 46;
    }

    public void draw(Canvas c, int[] s, QuenchGame game, Medium m, double heat0, QuenchGame.Trough trough, float partial, float time) {
        layout(s);
        Medium med = m == null ? Medium.WATER : m;
        double skin = game == null ? heat0 : Math.max(0, game.skin());
        double core = game == null ? heat0 : game.core();
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.STONE, s[0], s[1], s[2], s[3], 61);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.35, cx, workY(s), 70 + skin * 50, Px.alpha(Liquid.molten(Math.max(0.3, skin)), 0.15 + skin * 0.2));
            if (game != null) drawGauges(c, s, game, time);
            drawTroughBack(c, med, trough, time, game == null);
            double d = depth.at(partial);
            double wy = surfaceY - 22 + d * 46 + (1 - d) * Math.sin(time * 0.2) * 1.2;
            drawWork(c, cx + sway.at(partial), wy, skin, core, game, time);
            drawBath(c, med, game, time, d);
            drawTroughFront(c);
            fx.draw(c, partial);
        });
    }

    /** The trough's back staves and the bath behind the work. */
    private void drawTroughBack(Canvas c, Medium m, QuenchGame.Trough trough, float time, boolean dim) {
        c.fill(tx + 4, ty + th, tx + tw + 8, ty + th + 5, 0x60000000);
        c.fill(tx - 1, ty - 1, tx + tw + 1, ty + th + 1, 0xFF1A120C);
        Surfaces.planks(c, tx, ty, tw, th, 4, 0xFF6B4A2B, 0xFF3A2614);
        int liq = liquid(m);
        int warm = trough == null ? 0 : trough.warmth();
        if (warm > 0) liq = Px.mix(liq, 0xFF8A5A3A, Math.min(0.5, warm * 0.06));
        c.fill(tx + 5, surfaceY, tx + tw - 5, ty + th - 5, Px.darker(liq, 0.35));
        if (dim) c.fill(tx + 5, surfaceY, tx + tw - 5, ty + th - 5, 0x60000000);
        if (warm > 0) {
            for (int i = 0; i < warm + 2; i++) {
                int sx = tx + 10 + (int) ((i * 37 + time * 0.7f) % (tw - 20));
                int sy = surfaceY - 3 - (int) ((time * 0.4f + i * 5) % 10);
                c.fill(sx, sy, sx + 2, sy + 1, 0x50E8E8F0);
            }
        }
    }

    /** The bath in front of the work (so a dipped work sits in it), its moving surface, frost in a cold snap. */
    private void drawBath(Canvas c, Medium m, QuenchGame game, float time, double d) {
        int liq = liquid(m);
        int x0 = tx + 5, w = tw - 10, bottom = ty + th - 5;
        c.clip(x0, surfaceY - 6, w, bottom - surfaceY + 6);
        bath.draw(c, x0, surfaceY, w, bottom, Px.alpha(Px.lighter(liq, 0.15), 0.72), Px.alpha(Px.darker(liq, 0.4), 0.85), false);
        c.unclip();
        int sheen = (int) ((time * 1.5f) % (w + 40)) - 20;
        if (sheen > 0 && sheen < w - 14) c.fill(x0 + sheen, surfaceY + 3, x0 + sheen + 14, surfaceY + 4, 0x40FFFFFF);
        if (game != null && game.coldSnap()) {
            c.fill(x0, surfaceY, x0 + w, bottom, 0x60BFE8FF);
            for (int i = 0; i < 46; i++) {
                boolean left = i % 2 == 0;
                int reach = 4 + (Px.hash(i, 1, 516) & 0x7FFF) % 22;
                int y = surfaceY + (Px.hash(i, 2, 516) & 0x7FFF) % Math.max(1, bottom - surfaceY);
                int x = left ? x0 + (Px.hash(i, 3, 516) & 0x7FFF) % reach : x0 + w - (Px.hash(i, 3, 516) & 0x7FFF) % reach;
                c.fill(x, y, x + 2, y + 1, Px.alpha(0xFFF0FAFF, 0.6 + 0.3 * Math.sin(time * 0.3 + i)));
            }
            c.fill(x0, surfaceY, x0 + w, surfaceY + 1, 0xC0F0FAFF);
        }
    }

    /** Iron hoops round the trough's front. */
    private void drawTroughFront(Canvas c) {
        for (int y : new int[] {ty + 14, ty + th - 16}) {
            c.fill(tx - 2, y, tx + tw + 2, y + 4, 0xFF4A4E56);
            c.fill(tx - 2, y, tx + tw + 2, y + 1, 0xFF8A8E96);
            c.fill(tx - 2, y + 3, tx + tw + 2, y + 4, 0xFF26282C);
            for (int x = tx + 6; x < tx + tw - 4; x += 30) Surfaces.rivet(c, x, y + 1);
        }
        c.fill(tx - 1, ty, tx + 3, ty + th, 0xFF4A3420);
        c.fill(tx + tw - 3, ty, tx + tw + 1, ty + th, 0xFF4A3420);
    }

    /**
     * The work in the tongs: skin colour over the whole blade, the core's glow down its middle (the gap made visible),
     * temper colours creeping in from the ends as the core falls through the band.
     */
    private void drawWork(Canvas c, double x, double y, double skin, double core, QuenchGame game, float time) {
        double half = 30;
        // The tongs' reins, up out of the scene.
        Tools.rod(c, x - 3, y - 6, x - 6, y - 90, 1, 0xFF3A3C42);
        Tools.rod(c, x + 3, y - 6, x + 6, y - 90, 1, 0xFF3A3C42);
        Tools.stock(c, x - half, x + half, y, t -> t < 0.08 ? 2 + t * 30 : t > 0.85 ? Math.max(0.6, 4.4 * (1 - (t - 0.85) / 0.15)) : 4.4,
                skin, 0xFF4A4A52);
        // The core's glow: a hot line down the middle, brighter the hotter the core runs ahead of the skin.
        double ahead = Math.max(0, core - skin);
        if (core > 0.15) {
            int glow = Liquid.molten(Math.min(1, core));
            c.fill((int) (x - half + 4), (int) Math.round(y) - 1, (int) (x + half - 6), (int) Math.round(y) + 1, Px.alpha(glow, Math.min(1, 0.35 + ahead * 2.5)));
        }
        if (game != null && game.core() <= QuenchGame.BAND_TOP) {
            double t = Math.max(0, Math.min(1, (QuenchGame.BAND_TOP - game.core()) / (QuenchGame.BAND_TOP - QuenchGame.BAND_BOTTOM)));
            int temper = Px.ramp(t, 0xFFE8D27A, 0xFFB8783A, 0xFF7A4AA8, 0xFF3A6AC8);
            int reach = (int) Math.round(6 + 22 * t);
            c.fill((int) (x - half), (int) y - 3, (int) (x - half) + reach, (int) y - 1, temper);
            c.fill((int) (x + half) - reach, (int) y - 3, (int) (x + half), (int) y - 1, temper);
        }
        if (ticks - crackAt < 6) Px.glow(c, x, y, half, 6, Px.alpha(0xFFFFE0D0, 0.4));
        Tools.tongs(c, x, y - 8, Math.PI / 2, 8, 6);
    }

    /** The gap dial, the hardening rail, hardness and strain. */
    private void drawGauges(Canvas c, int[] s, QuenchGame g, float time) {
        double line = g.line() / GAP_SCALE, ease = g.line() * QuenchGame.EASE / GAP_SCALE;
        double[][] zones = g.goldenDraw()
                ? new double[][] {{0, ease, 0xFF3A7A3A}, {ease, line, 0xFF8A7A2A}, {g.line() * QuenchGame.DRAW_LOW / GAP_SCALE, line, 0xFFFFD86B}, {line, 1, 0xFF8A2A1A}}
                : new double[][] {{0, ease, 0xFF3A7A3A}, {ease, line, 0xFF8A7A2A}, {line, 1, 0xFF8A2A1A}};
        double gap = Math.max(0, g.gap()) / GAP_SCALE;
        int dx = s[0] + 30, dy = s[1] + 32;
        Gauges.dial(c, dx, dy, 22, Math.PI * 0.75, Math.PI * 2.25, gap, zones);
        if (gap > line && ((int) time / 3) % 2 == 0) Px.glow(c, dx, dy, 26, 0x50E0524D);
        if (g.goldenDraw() && g.inDraw()) fx.glint(dx + 18, dy - 18, 0xFFFFF4B0);
        // The hardening rail: hot on the left, the band marked; the core's bead runs down it, the skin's tick ahead.
        int rx = s[0] + 64, ry = s[1] + 14, rw = s[2] - 80;
        Gauges.rail(c, rx, ry, rw, 6);
        for (int i = 0; i < rw; i += 2) c.fill(rx + i, ry + 1, rx + i + 2, ry + 5, Px.ramp(1 - i / (double) rw, 0xFF1A0A06, 0xFF8A1A08, 0xFFE87A20, 0xFFFFE8B0));
        int b0 = rx + (int) ((1 - QuenchGame.BAND_TOP) * rw), b1 = rx + (int) ((1 - QuenchGame.BAND_BOTTOM) * rw);
        c.fill(b0, ry - 5, b1, ry - 3, 0xFF5FD4E0);
        c.fill(b1, ry - 5, b1 + 1, ry + 9, 0xFFFFFFFF);
        int sk = rx + (int) ((1 - Math.max(0, g.skin())) * rw), co = rx + (int) ((1 - g.core()) * rw);
        c.fill(sk - 1, ry + 1, sk + 1, ry + 5, 0xFF6FA8E0);
        Px.disc(c, co, ry + 3, 4, 0xFF101018);
        Px.disc(c, co, ry + 3, 3, ForgeKit.ACCENT);
        Px.disc(c, co - 1, ry + 2, 1, 0xFFFFE0A0);
        // Hardness and strain as two short tubes under the rail.
        Gauges.plate(c, "=" + Math.round(g.hardness() * 100) + "%", rx + 30, ry + 16, 0xFF8FE0F0);
        double b = g.brittleness();
        Gauges.plate(c, "=" + Math.round(b * 100) + "%", rx + rw - 30, ry + 16, b >= 0.5 ? ForgeKit.BAD : b >= 0.25 ? ForgeKit.WARN : ForgeKit.GOOD);
        c.text("screen.relicforge.bench.hard", rx + 30 - c.width("screen.relicforge.bench.hard") / 2, ry + 31, ForgeKit.MUTED);
        c.text("screen.relicforge.bench.strain", rx + rw - 30 - c.width("screen.relicforge.bench.strain") / 2, ry + 31, ForgeKit.MUTED);
    }
}
