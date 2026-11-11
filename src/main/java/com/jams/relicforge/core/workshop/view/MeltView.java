package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.core.workshop.TwistRun;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Liquid;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

import java.util.List;

/**
 * The melt (minigame visual pass), as the kiln itself: its mouth in the brick wall with the crucible sitting in the
 * coals, flames that stand taller as it heats, a leather bellows whose boards slam shut on each pump and breathe open
 * again on a spring, and the kiln's pyrometer: a brass-caged glass column whose glowing thread climbs with the heat,
 * the band it should sit in lit behind the glass (and where the band is going, faint to its right). A flare gathers as
 * embers spitting from the coals; a backdraft as the flames sucking back before they roar.
 */
public final class MeltView {
    private static final double TOP = 1.2;
    private final Spring bellows = new Spring(0, 0.3, 0.55);
    private final Spring thread = Spring.snappy(0);
    private final Particles fx;
    private int pumps;
    /** rf490: an alloy's band colours (one per material, melt order) and their items; empty for one metal. */
    private int[] tints = new int[0];
    private List<Icon> icons = List.of();
    private boolean spyGlass;
    private int twistColour = ForgeKit.ACCENT;
    /** A relic's lumen glows violet instead of ember (relic forging rework). */
    private boolean lumen;

    public MeltView(long seed) {
        fx = new Particles(seed);
    }

    public MeltView alloy(int[] tints, List<Icon> icons) {
        this.tints = tints;
        this.icons = icons;
        return this;
    }

    public MeltView spyGlass(boolean on) {
        spyGlass = on;
        return this;
    }

    public MeltView twistColour(int c) {
        twistColour = c;
        return this;
    }

    public MeltView lumen(boolean on) {
        lumen = on;
        return this;
    }

    /** A pump: the boards slam shut and air bursts from the nozzle. */
    public void pumped() {
        bellows.pos = Math.min(1, bellows.pos + 0.55);
        bellows.vel = 0.12;
        pumps++;
    }

    private double closed = -1;
    private boolean blowing;

    /** rf799: the bellows as the hand has them: how far shut (0 open, 1 shut) and whether air is leaving the nozzle. */
    public void squeezed(double closed, boolean blowing) {
        this.closed = closed;
        this.blowing = blowing;
    }

    /** Box positions inside the scene, shared by tick (particles) and draw. */
    private int kx, ky, kw, kh, bx, by, gx, gy, gh;

    private void layout(int[] s) {
        kx = s[0] + 10;
        ky = s[1] + 18;
        kw = 92;
        kh = s[3] - 58;
        bx = kx + kw + 10;
        by = s[1] + s[3] - 84;
        gx = s[0] + s[2] - 54;
        gy = s[1] + 12;
        gh = s[3] - 46;
    }

    public void tick(HeatGame g, int[] s) {
        layout(s);
        bellows.to(closed < 0 ? 0 : closed).tick();
        if (blowing) {
            fx.dust(bx - 4, by + 30, 4, 0xFFB0A090, 1);
            if (fx.rand() < 0.7) fx.embers(kx + kw - 30, ky + kh - 16, 20, 2);
        }
        thread.to(Math.min(TOP, g.temperature())).tick();
        double t = Math.min(1, g.temperature());
        int bed = ky + kh - 10;
        fx.floor = ky + kh - 4;
        fx.floorX0 = kx;
        fx.floorX1 = kx + kw;
        if (fx.rand() < 0.15 + t * 0.5) fx.embers(kx + 14, bed - 6, kw - 28, 1);
        if (fx.rand() < 0.2) fx.smoke(kx + kw / 2.0 - 10, ky + 8, 20, 1);
        // A flare gathering: the coals spit.
        if (g.flareIn() >= 0) {
            double near = 1 - g.flareIn() / (double) HeatGame.TELL;
            if (fx.rand() < 0.3 + near * 0.6) fx.sparks(kx + 16 + fx.rand() * (kw - 32), bed - 4, 0.2 + near * 0.6, 1 + (int) (near * 3));
        }
        if (g.backdraftIn() == 0) fx.sparks(kx + kw / 2.0, ky + kh / 2.0, 1.4, 30);
        // A pump's breath at the nozzle: a puff of ash and a lift of embers.
        if (bellows.vel > 0.05 && bellows.pos > 0.5) {
            fx.dust(bx - 4, by + 30, 4, 0xFFB0A090, 2);
            fx.embers(kx + kw - 30, bed - 6, 20, 2);
        }
        if (g.meltdown() > 0 && fx.rand() < g.meltdown()) fx.splash(kx + kw / 2.0, ky + kh - 30, Liquid.molten(1), 2, 1.2);
        fx.tick();
    }

    public void draw(Canvas c, int[] s, HeatGame g, float partial, float time) {
        layout(s);
        double temp = Math.min(TOP, g.temperature()), heat = Math.min(1, temp);
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.KILN, s[0], s[1], s[2], s[3], 31);
            drawKiln(c, g, heat, time);
            drawBellows(c, partial);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.35 - heat * 0.2, kx + kw / 2.0, ky + kh * 0.7, 70 + heat * 60,
                    Px.alpha(lumen ? 0xFFB090FF : 0xFFFF8A30, 0.15 + heat * 0.25));
            fx.draw(c, partial);
            drawGauge(c, g, partial, time);
            drawClock(c, s, g);
        });
        for (int i = 0; i < icons.size(); i++) {
            int iy = gy + gh - 16 - i * 18;
            boolean now = i == g.phase(), done = i < g.phase();
            Px.sunk(c, gx - 26, iy - 2, 18, 18, now ? Px.darker(0xFF000000 | tints[i], 0.4) : 0xFF140E0A);
            c.iconQuiet(icons.get(i), gx - 25, iy - 1, 1);
            if (!now) c.fill(gx - 25, iy - 1, gx - 9, iy + 15, done ? 0xB0000000 : 0x80000000);
        }
    }

    /** The kiln mouth: an arch of fire brick, coals, the crucible, flames. */
    private void drawKiln(Canvas c, HeatGame g, double heat, float time) {
        int cx = kx + kw / 2, archR = kw / 2;
        // The arch's opening: a dark mouth, its top an arc.
        c.fill(kx - 3, ky + archR - 3, kx + kw + 3, ky + kh + 3, 0xFF1A0E0A);
        Px.disc(c, cx, ky + archR, archR + 3, 0xFF1A0E0A);
        // The voussoirs round the arch: a ring of wedge bricks, mortar between.
        Px.arc(c, cx, ky + archR, archR, archR + 9, Math.PI, Math.PI * 2, 0xFF2A1612);
        for (int i = 0; i < 9; i++) {
            double a0 = Math.PI + Math.PI * i / 9 + 0.03, a1 = Math.PI + Math.PI * (i + 1) / 9 - 0.03;
            Px.arc(c, cx, ky + archR, archR + 1, archR + 8, a0, a1, i % 2 == 0 ? 0xFF8A4232 : 0xFF74362A);
            Px.arc(c, cx, ky + archR, archR + 7, archR + 8, a0, a1, 0xFFA0583E);
        }
        c.fill(kx - 8, ky + archR, kx, ky + kh + 4, 0xFF6E3328);
        c.fill(kx + kw, ky + archR, kx + kw + 8, ky + kh + 4, 0xFF6E3328);
        c.fill(kx - 8, ky + archR, kx - 7, ky + kh + 4, 0xFF2A1612);
        c.fill(kx + kw + 7, ky + archR, kx + kw + 8, ky + kh + 4, 0xFF2A1612);
        // Inside: the back wall glowing with the fire.
        int glow = lumen ? Px.mix(0xFF1A1020, 0xFF6A50A0, heat) : Px.mix(0xFF1A0C08, 0xFF8A3A14, heat);
        Px.disc(c, cx, ky + archR, archR, glow);
        c.fill(kx, ky + archR, kx + kw, ky + kh, glow);
        for (int y = ky + 6; y < ky + kh; y += 6) c.fill(kx, y, kx + kw, y + 1, 0x18000000);
        // The flames: columns that lick up, taller and whiter with the heat, pulled back before a backdraft.
        double pull = g.backdraftIn() >= 0 ? 1 - 0.7 * (1 - g.backdraftIn() / (double) HeatGame.TELL) : 1;
        int bed = ky + kh - 10;
        for (int i = 0; i < 14; i++) {
            double fxp = kx + 8 + i * (kw - 16) / 13.0;
            double n = Math.sin(time * 0.6 + i * 1.7) * 0.5 + Math.sin(time * 1.3 + i * 0.9) * 0.5;
            double fh = (10 + heat * 46 + n * 8) * pull * (0.7 + 0.3 * Math.sin(i * 2.3) * Math.sin(i * 2.3));
            if (g.flareIn() >= 0) fh *= 1 + 0.4 * (1 - g.flareIn() / (double) HeatGame.TELL) * (0.5 + 0.5 * Math.sin(time * 3 + i));
            for (int k = 0; k < 3; k++) {
                double hh = fh * (1 - k * 0.3), half = 4.5 - k * 1.4;
                int col = lumen ? Px.ramp(k / 2.0, 0xC05A3AA0, 0xD09A7AF0, 0xF0E8DCFF) : Px.ramp(k / 2.0 + heat * 0.25, 0xC0A82810, 0xD0FF7A1C, 0xF0FFD060, 0xFFFFF4D0);
                Px.ellipse(c, fxp, bed - hh / 2, half, hh / 2, col);
            }
        }
        // The crucible in the coals, its melt glowing through the mouth.
        double cruX = cx, cruY = bed - 2;
        Liquid.molten(heat);
        int melt = lumen ? Px.mix(0xFF3A2A50, 0xFFE8DCFF, heat) : Liquid.molten(heat);
        com.jams.relicforge.core.workshop.bench.Tools.crucible(c, cruX, cruY, 0, 30, 24, 0.75, melt);
        if (g.meltdown() > 0) Px.glow(c, cruX, cruY - 22, 22, 10, Px.alpha(0xFFFFF0C0, 0.4 * g.meltdown() + 0.2 * Math.sin(time)));
        // The coal bed: lumps, their hearts glowing.
        for (int i = 0; i < 18; i++) {
            double lx = kx + 3 + (i * 37 % (kw - 6)), ly = bed + 2 + (i * 13 % 6);
            double r = 3 + (i % 3);
            Px.disc(c, lx, ly, r, 0xFF201410);
            double pulse = 0.5 + 0.5 * Math.sin(time * 0.4 + i * 1.3);
            Px.disc(c, lx, ly - 0.5, r * 0.6, Px.alpha(lumen ? 0xFFB090FF : 0xFFFF7A20, 0.25 + heat * 0.6 * pulse));
        }
        // The spy glass (expandable stations): a brass-ringed port above the mouth onto the melt itself.
        if (spyGlass) {
            int sx = cx, sy = ky - 6;
            Px.disc(c, sx, sy, 7, ForgeKit.EDGE);
            Px.disc(c, sx, sy, 6, ForgeKit.BRASS);
            Px.disc(c, sx, sy, 4, Liquid.molten(heat));
            Px.disc(c, sx - 1.5, sy - 1.5, 1, 0x80FFFFFF);
        }
    }

    /** The bellows: boards hinged at the nozzle, the top one pressed down by the spring, leather pleats between. */
    private void drawBellows(Canvas c, float partial) {
        double close = Math.max(0, Math.min(1.1, bellows.at(partial)));
        int len = 54, nozzleX = bx, hingeY = by + 40;
        double open = 0.55 - close * 0.42;
        // The stand it rests on.
        c.fill(nozzleX + 22, hingeY + 4, nozzleX + 26, hingeY + 38, 0xFF3A2614);
        c.fill(nozzleX + 58, hingeY + 4, nozzleX + 62, hingeY + 38, 0xFF3A2614);
        c.fill(nozzleX + 22, hingeY + 4, nozzleX + 23, hingeY + 38, 0xFF6A4A2A);
        c.fill(nozzleX + 58, hingeY + 4, nozzleX + 59, hingeY + 38, 0xFF6A4A2A);
        double hx = nozzleX + 14;
        // The nozzle: an iron pipe into the kiln's side.
        Px.bar(c, nozzleX, hingeY, Math.PI, -14, 8, 2.5, 0xFF2A2C30);
        Px.bar(c, nozzleX, hingeY, Math.PI, -14, 8, -2.5, -1.5, 0xFF8A8E96);
        // Leather between the boards: pleats fanned from the hinge.
        for (int k = 0; k <= 5; k++) {
            double a = -open * k / 5.0;
            double reach = len * (0.96 - 0.03 * Math.abs(k - 2.5));
            Px.bar(c, hx, hingeY, a, 4, reach, 2.4, k % 2 == 0 ? 0xFF6A2A1E : 0xFF8A3A26);
        }
        // The bottom board, fixed; the top board, on the spring.
        Px.bar(c, hx, hingeY, 0, 0, len, 0, 4, 0xFF6B4A2B);
        Px.bar(c, hx, hingeY, 0, 0, len, 0, 1, 0xFF9A7448);
        Px.bar(c, hx, hingeY, -open, 0, len, -4, 0, 0xFF7B5A33);
        Px.bar(c, hx, hingeY, -open, 0, len, -4, -3, 0xFFB08A58);
        // The handle at the top board's far end.
        double ex = hx + Math.cos(-open) * len, ey = hingeY + Math.sin(-open) * len;
        Px.capsule(c, ex - 2, ey - 3, ex + 8, ey - 3, 2, 0xFF4A3018);
        // Brass studs along the top board.
        for (int i = 1; i < 5; i++) {
            double t = len * i / 5.0;
            Px.disc(c, hx + Math.cos(-open) * t + Math.sin(-open) * 2, hingeY + Math.sin(-open) * t - Math.cos(-open) * 2, 1, ForgeKit.BRASS_LIGHT);
        }
        Px.disc(c, hx, hingeY, 3, ForgeKit.BRASS_DARK);
        Px.disc(c, hx, hingeY, 1.5, ForgeKit.BRASS_LIGHT);
    }

    /** The pyrometer: band lit behind the glass, the glowing thread, the melt line, the band's next two seconds. */
    private void drawGauge(Canvas c, HeatGame g, float partial, float time) {
        int gw = 14;
        c.fill(gx - 4, gy - 6, gx + gw + 4, gy + gh + 8, ForgeKit.EDGE);
        Px.raised(c, gx - 3, gy - 5, gw + 6, gh + 12, 0xFF6A5030);
        c.fill(gx, gy, gx + gw, gy + gh, 0xFF0E0A08);
        int band = bandColour(g.phase());
        int bt = yOf(g.high()), bb = yOf(g.low());
        boolean in = g.inBand();
        c.fill(gx, bt, gx + gw, bb, Px.alpha(band, in ? 0.85 : 0.45));
        double coreHalf = g.half / 3;
        int ct = yOf(g.centre() + coreHalf), cb = Math.max(ct + 1, yOf(g.centre() - coreHalf));
        c.fill(gx, ct, gx + gw, cb, g.inCore() ? 0xF0FFF8E0 : 0x70FFF0C8);
        // rf516: the golden ember, in the band, filling with gold while the thread holds on it.
        TwistRun run = g.twistRun();
        if (g.ember() && run.open()) {
            double ec = g.emberCentre(g.ticks()), eh = g.emberHalf();
            int et = yOf(ec + eh), eb = Math.max(et + 2, yOf(ec - eh));
            c.fill(gx - 2, et, gx + gw + 2, eb, g.onEmber() ? 0xFFFFFFFF : 0xFFFFD86B);
            c.fill(gx - 2, eb - 1, gx - 2 + (int) Math.round((gw + 4) * run.toward()), eb, 0xFFFFFFFF);
            if (((int) time / 3) % 2 == 0) fx.glint(gx + gw + 3, et, 0xFFFFF4B0);
        }
        // The forecast: the band's next two seconds, fading out to the right of the cage.
        int ax = gx + gw + 5;
        for (int k = 1; k <= 18; k++) {
            double cc = g.centreAt(g.ticks() + k * 2);
            int t0 = yOf(cc + g.half), t1 = yOf(cc - g.half);
            c.fill(ax + k - 1, t0, ax + k, t1, Px.alpha(bandColour(g.phaseAt(g.ticks() + k * 2)), 0.45 * (1 - k / 19.0)));
        }
        // The melt line, red; past it the work starts to go.
        int ml = yOf(HeatGame.MELT);
        c.fill(gx - 5, ml, gx + gw + 5, ml + 1, ForgeKit.BAD);
        // The thread: a glowing column up the middle, its bulb at the foot.
        double tv = thread.at(partial);
        int top = yOf(tv), tc = lumen ? Px.mix(0xFF6A50A0, 0xFFF0E8FF, tv / TOP) : Px.ramp(tv / TOP, 0xFFB02010, 0xFFFF5A18, 0xFFFFB040, 0xFFFFF2C0);
        c.fill(gx + 5, top, gx + gw - 5, gy + gh, tc);
        c.fill(gx + 5, top, gx + gw - 5, top + 1, 0xFFFFFFFF);
        Px.disc(c, gx + gw / 2.0, gy + gh + 3, 5, tc);
        Px.disc(c, gx + gw / 2.0 - 1.5, gy + gh + 1.5, 1.2, 0xA0FFFFFF);
        if (g.meltdown() > 0 && ((int) time / 2) % 2 == 0) c.fill(gx, gy, gx + gw, ml, Px.alpha(ForgeKit.BAD, 0.35 * g.meltdown() + 0.15));
        // The glass's sheen and the scale's ticks.
        c.fill(gx + 1, gy + 1, gx + 2, gy + gh - 1, 0x30FFFFFF);
        for (int i = 0; i <= 12; i++) {
            int ty = gy + gh - gh * i / 12;
            c.fill(gx - 3, ty, gx - (i % 3 == 0 ? 0 : 1), ty + 1, ForgeKit.BRASS_LIGHT);
        }
    }

    /** The clock along the bench's foot: a brass rail the shuttle runs along, the twist's span marked on it. */
    private void drawClock(Canvas c, int[] s, HeatGame g) {
        int rx = s[0] + 12, ry = s[1] + s[3] - 12, rw = gx - rx - 34;
        Gauges.rail(c, rx, ry, rw, 4);
        TwistRun run = g.twistRun();
        int dur = HeatGame.duration(Math.max(1, g.phases()));
        if (run.any() && run.twist != com.jams.relicforge.core.workshop.Twist.LUCKY) {
            int m0 = rx + (int) (rw * run.start / (double) dur), m1 = rx + (int) (rw * (run.start + run.length) / (double) dur);
            c.fill(m0, ry, Math.max(m0 + 1, m1), ry + 4, Px.alpha(twistColour, 0.8));
        }
        int sx = rx + (int) Math.round(rw * g.progress());
        c.fill(rx, ry + 1, sx, ry + 3, 0x60FFB060);
        Px.raised(c, sx - 2, ry - 3, 5, 10, ForgeKit.BRASS);
        // The purity: a dial on the wall between the kiln and the pyrometer.
        int dx = (kx + kw + gx) / 2 - 6, dy = ky + 22;
        Gauges.plate(c, "screen.relicforge.bench.purity", dx, dy + 20, ForgeKit.BRASS_LIGHT);
        Gauges.dial(c, dx, dy, 16, Math.PI * 0.8, Math.PI * 2.2, g.purity(),
                new double[][] {{0, 0.6, 0xFF7A2A1E}, {0.6, 0.85, 0xFF8A7A2A}, {0.85, 1, 0xFF3A7A3A}});
    }

    private int yOf(double v) {
        return gy + (int) Math.round((1 - Math.max(0, Math.min(TOP, v)) / TOP) * gh);
    }

    private int bandColour(int phase) {
        int gold = lumen ? 0xFFC8B4FF : 0xFFF2C14E;
        return tints.length > 1 && phase < tints.length ? Px.mix(gold, 0xFF000000 | tints[phase], 0.65) : gold;
    }

    public int pumps() {
        return pumps;
    }
}
