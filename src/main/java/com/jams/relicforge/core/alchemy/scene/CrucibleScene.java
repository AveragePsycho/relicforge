package com.jams.relicforge.core.alchemy.scene;

import com.jams.relicforge.core.alchemy.SteepGame;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;

import java.util.List;

/**
 * The Crucible's panel (rf113, polished rf209): an iron pot of swirling brew ringed by the colour wheel. The next
 * reagent waits at its bloom on the wheel, its window bracketed in white with a gold heart; the pointer leaves a
 * trail and lights up inside the window. A drop flies into the pot and splashes in its bloom's colour; a perfect one
 * flashes gold and settles the foam. Foam creeps in from the rim, the rim reddens near a boil-over, and a boil-over
 * spills over the side.
 */
public final class CrucibleScene extends LabScene<CrucibleScene.Cue> {
    public enum Cue { BUBBLE, WINDOW, HEART, DROP, DROP_PERFECT, DROP_GOOD, DROP_POOR, FOAM_WARN, BOIL_OVER, DONE }

    public static final int H = 214;
    /** The Drop in button: x, y, w, h. */
    public static final int[] DROP = {156, 156, 90, 16};
    private static final int PX = 80, PY = 108, PR = 42;
    private static final int TRAIL = 8;

    private final SteepGame game;
    private final double[] trail = new double[TRAIL];
    private double swirl;
    private int ripple = -1, lastBoil, lastZone = -1, flyAt = -100, flyIndex, spillAt = -100, perfectAt = -100;
    private boolean warned, dropEarly, finished;
    private double rippleHue, flyFrom;

    public CrucibleScene(List<Double> blooms, double volatility, int clashes, double window, long seed, List<String> names, List<Icon> icons,
                         int brewColour) {
        super(names, icons, brewColour);
        game = new SteepGame(blooms, volatility, clashes, window, seed);
        java.util.Arrays.fill(trail, game.hue());
    }

    public SteepGame game() {
        return game;
    }

    @Override
    public int bowlX() {
        return PX;
    }

    @Override
    public int bowlY() {
        return PY;
    }

    @Override
    public int bowlR() {
        return PR;
    }

    @Override
    public int height() {
        return H;
    }

    @Override
    public double score() {
        return game.score();
    }

    @Override
    public boolean done() {
        return game.done();
    }

    @Override
    public com.jams.relicforge.core.workshop.StageReport report() {
        return game.report();
    }

    /** The wheel's angle for a hue: 0 at the top, clockwise. */
    private static double angle(double hue) {
        return -Math.PI / 2 + hue * Math.PI * 2;
    }

    private static double wheel() {
        return PR + 13;
    }

    /** Drops the next reagent in now. */
    public void drop() {
        if (game.done()) return;
        int i = game.index();
        double bloom = game.blooms.get(i);
        dropEarly = behind(bloom);
        game.drop();
        double acc = game.accuracy(i);
        flyAt = t;
        flyIndex = i;
        flyFrom = bloom;
        rippleHue = bloom;
        cue(Cue.DROP);
        if (game.perfect(i)) {
            perfectAt = t;
            cue(Cue.DROP_PERFECT);
        } else {
            cue(acc >= 0.8 ? Cue.DROP_GOOD : Cue.DROP_POOR);
        }
        lastZone = -1;
    }

    /** The splash, once the drop lands in the pot. */
    private void splash() {
        int i = flyIndex;
        ripple = 0;
        int col = lerp(hue(rippleHue, 0.7f, 1f), WHITE, 0.2);
        for (int k = 0; k < 14; k++) {
            double a = k / 14.0 * Math.PI * 2 + hash(k, t) * 0.4, sp = 0.8 + hash(k, t + 1) * 1.4;
            bit(PX, PY, Math.cos(a) * sp, Math.sin(a) * sp - 1.2, 16, col, 2, 0.12);
        }
        double acc = game.accuracy(i);
        boolean perfect = game.perfect(i);
        String word = perfect ? "screen.relicforge.alchemy.pop.perfect" : acc >= 0.8 ? "screen.relicforge.alchemy.pop.good"
                : dropEarly ? "screen.relicforge.alchemy.pop.early" : "screen.relicforge.alchemy.pop.late";
        pop(word, PX, PY - 20, perfect ? GOLD : acc >= 0.8 ? GOOD : WARN);
        if (perfect) {
            for (int k = 0; k < 18; k++) {
                double a = k / 18.0 * Math.PI * 2;
                bit(PX + Math.cos(a) * 10, PY + Math.sin(a) * 10, Math.cos(a) * 1.8, Math.sin(a) * 1.8, 14, GOLD, 1, 0);
            }
        }
        finish();
    }

    /** Asks for the results once the game is over (after the last drop's splash, or when time runs out). */
    private void finish() {
        if (game.done() && !finished) {
            finished = true;
            cue(Cue.DONE);
        }
    }

    /** Whether the pointer hadn't reached the bloom yet when the drop went in (the wheel turns clockwise). */
    private boolean behind(double bloom) {
        double d = ((bloom - game.hue()) % 1 + 1) % 1;
        return d < 0.5;
    }

    /** One tick with the rod moving {@code speed} radians round the pot. */
    public void tick(double speed) {
        tickBits();
        if (flyAt >= 0 && t - flyAt == 6) splash();
        if (ripple >= 0 && ++ripple > 18) ripple = -1;
        if (game.done()) return;
        swirl += 0.06 + speed * 0.6;
        game.stir(speed);
        game.tick();
        if (game.done()) {
            finish(); // out of time
            return;
        }
        System.arraycopy(trail, 0, trail, 1, TRAIL - 1);
        trail[0] = game.hue();
        if (t % 9 == 0) cue(Cue.BUBBLE);
        int zone = game.zone();
        if (zone != lastZone) {
            if (zone == 0 && lastZone < 0) cue(Cue.WINDOW);
            if (zone == 1) cue(Cue.HEART);
            lastZone = zone;
        }
        if (game.foam() > SteepGame.FOAM_WARN && !warned) {
            warned = true;
            cue(Cue.FOAM_WARN);
        } else if (game.foam() < SteepGame.FOAM_WARN - 0.1) {
            warned = false;
        }
        if (game.boilovers() != lastBoil) {
            lastBoil = game.boilovers();
            spillAt = t;
            warned = false;
            cue(Cue.BOIL_OVER);
            pop("screen.relicforge.alchemy.pop.boilover", PX, PY - 30, BAD);
            for (int k = 0; k < 28; k++) {
                double a = hash(k, t) * Math.PI * 2, sp = 0.6 + hash(k, t + 3) * 1.2;
                bit(PX + Math.cos(a) * (PR - 2), PY + Math.sin(a) * (PR - 2), Math.cos(a) * sp, Math.sin(a) * sp + 0.2, 26, 0xFFF0E8E0,
                        2 + (int) (hash(k, t + 5) * 2), 0.06);
            }
            for (int k = 0; k < 8; k++) bit(PX - 30 + hash(k, t + 7) * 60, PY - 10, 0, -0.8 - hash(k, t + 8), 30, 0x70E0E0E8, 4, -0.01);
        }
    }

    @Override
    public void draw(Canvas c, int x, int y, float partial) {
        int cx = x + PX, cy = y + PY, r = PR;
        double wheel = wheel();
        double foam = game.foam();
        boolean hot = foam > SteepGame.FOAM_WARN && !game.done();
        int zone = game.zone();
        // The ring behind the wheel, and the wheel: dark-edged, ticked every twelfth.
        disc(c, cx, cy, wheel + 6, 0xFF17141E);
        for (int i = 0; i < 240; i++) {
            double h = i / 240.0, a = angle(h);
            int colour = hue(h, 0.7f, 0.85f);
            for (int k = 0; k < 5; k++) {
                double rr = wheel + k;
                c.fill(cx + (int) Math.round(Math.cos(a) * rr), cy + (int) Math.round(Math.sin(a) * rr),
                        cx + (int) Math.round(Math.cos(a) * rr) + 1, cy + (int) Math.round(Math.sin(a) * rr) + 1, k == 4 ? lerp(colour, 0xFF000000, 0.4) : colour);
            }
            if (i % 20 == 0) {
                int tx = cx + (int) Math.round(Math.cos(a) * (wheel - 2)), ty = cy + (int) Math.round(Math.sin(a) * (wheel - 2));
                c.fill(tx, ty, tx + 1, ty + 1, 0x80FFFFFF);
            }
        }
        if (!game.done()) {
            int i = game.index();
            double bloom = game.blooms.get(i), tol = game.tolerance, heart = tol * SteepGame.PERFECT;
            double glow = zone >= 0 ? 0.6 + 0.4 * Math.sin((t + partial) * 0.9) : 0.85;
            // The window: white brackets either side of the wheel, the heart in gold between them.
            for (double h = bloom - tol; h <= bloom + tol; h += 0.003) {
                double a = angle(h);
                boolean inHeart = Math.abs(h - bloom) <= heart;
                int col = alpha(inHeart ? GOLD : WHITE, glow);
                int ix = cx + (int) Math.round(Math.cos(a) * (wheel - 3)), iy = cy + (int) Math.round(Math.sin(a) * (wheel - 3));
                int ox = cx + (int) Math.round(Math.cos(a) * (wheel + 6)), oy = cy + (int) Math.round(Math.sin(a) * (wheel + 6));
                c.fill(ix, iy, ix + 2, iy + 2, col);
                c.fill(ox, oy, ox + 2, oy + 2, col);
            }
            // Later blooms, dim, numbered by when they go in.
            for (int k = i + 1; k < game.blooms.size(); k++) {
                double a = angle(game.blooms.get(k));
                disc(c, cx + (int) (Math.cos(a) * (wheel + 10)), cy + (int) (Math.sin(a) * (wheel + 10)), 2, MUTED);
            }
            // The next reagent waits at its bloom, outside the wheel.
            double a = angle(bloom);
            int ix = cx + (int) Math.round(Math.cos(a) * (wheel + 12)), iy = cy + (int) Math.round(Math.sin(a) * (wheel + 12));
            Icon icon = icon(i);
            disc(c, ix, iy, 7, zone >= 0 ? alpha(zone == 1 ? GOLD : WHITE, 0.55) : 0xA0000000);
            if (icon != null) c.iconQuiet(icon, ix - 6, iy - 6, 0.75f);
            else disc(c, ix, iy, 3, WHITE);
        }
        // The pointer: where the brew's colour stands, with a fading trail behind it.
        for (int k = TRAIL - 1; k >= 1; k--) {
            double ta = angle(trail[k]);
            int col = alpha(WHITE, 0.5 * (1 - k / (double) TRAIL));
            line(c, cx + Math.cos(ta) * (wheel - 1), cy + Math.sin(ta) * (wheel - 1), cx + Math.cos(ta) * (wheel + 5), cy + Math.sin(ta) * (wheel + 5), col, 1);
        }
        double pa = angle(game.hue());
        int pointer = zone == 1 ? GOLD : zone == 0 ? GOOD : WHITE;
        line(c, cx + Math.cos(pa) * (wheel - 5), cy + Math.sin(pa) * (wheel - 5), cx + Math.cos(pa) * (wheel + 9), cy + Math.sin(pa) * (wheel + 9),
                0xA0000000, 4);
        line(c, cx + Math.cos(pa) * (wheel - 4), cy + Math.sin(pa) * (wheel - 4), cx + Math.cos(pa) * (wheel + 8), cy + Math.sin(pa) * (wheel + 8), pointer, 2);

        // The pot: an iron rim with rivets (reddening near a boil-over) and the swirling brew.
        int shake = hot ? (int) Math.round(Math.sin((t + partial) * 2.7)) : 0;
        cx += shake;
        double heat = hot ? 0.4 + 0.3 * Math.sin((t + partial) * 0.8) : 0;
        disc(c, cx, cy, r + 4, lerp(0xFF2E2A30, 0xFF6A2018, heat));
        disc(c, cx, cy, r + 2, lerp(0xFF5A5660, 0xFFA03A28, heat));
        arc(c, cx, cy, r + 3, Math.PI * 1.05, Math.PI * 1.55, 0xFF8A8690, 1);
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4 + Math.PI / 8;
            int rx = cx + (int) Math.round(Math.cos(a) * (r + 2)), ry = cy + (int) Math.round(Math.sin(a) * (r + 2));
            c.fill(rx - 1, ry - 1, rx + 1, ry + 1, 0xFF2A262C);
        }
        int liquid = lerp(hue(game.hue(), 0.75f, 0.85f), brew, 0.25);
        disc(c, cx, cy, r - 1, lerp(liquid, 0xFF000000, 0.45));
        disc(c, cx, cy, r - 4, lerp(liquid, 0xFF000000, 0.2));
        disc(c, cx, cy, r - 9, liquid);
        for (int arm = 0; arm < 3; arm++) {
            double base = swirl + arm * Math.PI * 2 / 3;
            for (int s = 0; s < 26; s++) {
                double u = s / 26.0, a = base + u * 2.6, rr = 4 + u * (r - 10);
                int px = cx + (int) (Math.cos(a) * rr), py = cy + (int) (Math.sin(a) * rr);
                c.fill(px, py, px + 2, py + 2, lerp(liquid, WHITE, 0.25 + 0.2 * (1 - u)));
            }
        }
        oval(c, cx - 14, cy - 16, 8, 3, 0x30FFFFFF);
        // A perfect drop's flash, and the ripple in the bloom's colour.
        int sincePerfect = t - perfectAt;
        if (sincePerfect >= 6 && sincePerfect < 14) ring(c, cx, cy, r - 2, alpha(GOLD, 1 - (sincePerfect - 6) / 8.0), 2);
        if (ripple >= 0) {
            int rc = lerp(hue(rippleHue, 0.6f, 1f), WHITE, ripple / 18.0);
            ring(c, cx, cy, 4 + ripple * 2.0, rc, 1);
            if (ripple > 4) ring(c, cx, cy, 4 + (ripple - 4) * 2.0, alpha(rc, 0.6), 1);
        }
        // Foam creeping in from the rim, shaded.
        int blobs = (int) (foam * 64);
        for (int i = 0; i < blobs; i++) {
            double a = hash(i, 101) * Math.PI * 2 + Math.sin((t + partial) * 0.05 + i) * 0.03;
            double depth = hash(i, 102) * foam * (r - 6);
            double rr = r - 3 - depth;
            int bx = cx + (int) (Math.cos(a) * rr), by = cy + (int) (Math.sin(a) * rr);
            int size = 2 + (i % 3) + (hot ? 1 : 0);
            disc(c, bx, by + 1, size, 0xFFB8B0B0);
            disc(c, bx, by, size, foam > SteepGame.FOAM_WARN ? 0xFFF4E8E0 : 0xFFE8F0F4);
            c.fill(bx - 1, by - size + 1, bx, by - size + 2, WHITE);
        }
        // Spilt foam running down over the rim after a boil-over.
        int sinceSpill = t - spillAt;
        if (sinceSpill >= 0 && sinceSpill < 40) {
            for (int k = 0; k < 10; k++) {
                double a = Math.PI * (0.15 + k * 0.07);
                int sx = cx + (int) (Math.cos(a) * (r + 2)), sy = cy + (int) (Math.sin(a) * (r + 2));
                int len = Math.min(14, sinceSpill / 2 + (int) (hash(k, spillAt) * 6));
                c.fill(sx - 1, sy, sx + 2, sy + len, alpha(0xFFF0E8E0, 1 - sinceSpill / 40.0));
            }
        }
        cx -= shake;
        // The drop on its way in from its bloom.
        int sinceFly = t - flyAt;
        if (sinceFly >= 0 && sinceFly < 6) {
            double u = (sinceFly + partial) / 6.0, a = angle(flyFrom), d = (wheel + 12) * (1 - u);
            int fx = cx + (int) Math.round(Math.cos(a) * d), fy = cy + (int) Math.round(Math.sin(a) * d - Math.sin(u * Math.PI) * 10);
            Icon icon = icon(flyIndex);
            float s = (float) (0.75 * (1 - 0.5 * u));
            if (icon != null) c.iconQuiet(icon, fx - Math.round(8 * s), fy - Math.round(8 * s), s);
            else disc(c, fx, fy, 3, WHITE);
        }
        // The rod.
        double[] tip = toolAt(x, y, swirl * 1.3);
        line(c, cx + 34, y + 22, tip[0], tip[1], 0xFF4A2E1A, 4);
        line(c, cx + 34, y + 22, tip[0], tip[1], 0xFF9A6A3A, 2);
        disc(c, (int) tip[0], (int) tip[1], 2, 0xFF6A4A2A);
        drawBits(c, x, y);
        drawPops(c, x, y, partial);

        // Right: the next reagent and the list.
        int rx = x + 158;
        if (!game.done()) {
            c.text("screen.relicforge.alchemy.next", rx, y + 30, MUTED);
            Icon icon = icon(game.index());
            if (icon != null) c.iconQuiet(icon, rx, y + 41, 1);
            text(c, name(game.index()), rx + 20, y + 45, W - 164 - 20, WHITE);
        }
        reagentList(c, rx, y + 66, W - 164, game.index(), game::accuracy, 7);
        meter(c, x + 10, y + 196, 120, 1 - (double) game.ticks() / SteepGame.LIMIT, MUTED, "screen.relicforge.workshop.time");
        int foamCol = foam > SteepGame.FOAM_WARN ? (t / 4 % 2 == 0 ? BAD : 0xFFFF8A80) : foam > 0.4 ? WARN : GOOD;
        meter(c, x + 150, y + 196, 96, foam, foamCol, "screen.relicforge.alchemy.foam", game.boilovers());
        int warnX = x + 150 + (int) (96 * SteepGame.FOAM_WARN);
        c.fill(warnX, y + 195, warnX + 1, y + 203, 0xA0FFFFFF);
    }
}
