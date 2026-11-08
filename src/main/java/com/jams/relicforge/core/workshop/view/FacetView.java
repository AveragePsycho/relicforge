package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.FacetGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

/**
 * The Jeweller's Bench (minigame visual pass): the rough crystal is set on a dop stick in a brass vise, seen from above.
 * Each face is a facet that takes the lamp's light by its slope: rough faces are cloudy lilac and pitted, cut ones clear and
 * as bright as their polish, with a glint in the colour of the part they hold. The face being worked shows its grain
 * through the loupe. A cleaving chisel lies across the stone at its angle and drives in when struck, throwing chips; once
 * the stone is cleaved the lap (stone, iron or felt) turns beneath it, and a held face brightens to a sparkle, then clouds
 * over if it's held too long.
 */
public final class FacetView {
    public static final int R = 46;
    private final Particles fx;
    private final Spring drive = new Spring(0, 0.45, 0.5), turnTo = Spring.snappy(0), shake = new Spring(0, 0.4, 0.4);
    private double lapTurn, lastLapTurn;
    private int flashAge = 99, flashColour;
    private boolean turnSet;

    public FacetView(long seed) {
        fx = new Particles(seed);
    }

    public static int cx(int[] s) {
        return s[0] + s[2] / 2;
    }

    public static int cy(int[] s) {
        return s[1] + 72;
    }

    /** A strike at the chisel: {@code kind} 0 clean, 1 chipped, 2 shattered by a recut. */
    public void struck(int kind, double angle, int[] s) {
        drive.pos = 1;
        double x = cx(s) + Math.cos(angle) * R * 0.6, y = cy(s) + Math.sin(angle) * R * 0.6;
        if (kind == 2) {
            shake.kick(1.2);
            fx.chips(cx(s), cy(s), 0xFFB8A8E0, 12, 1.8);
            fx.chips(cx(s), cy(s), 0xFFE0524D, 4, 1.2);
            flash(0xFFE0524D);
        } else if (kind == 1) {
            shake.kick(0.5);
            fx.chips(x, y, 0xFF8A7AA8, 5, 1.2);
            flash(0xFFB07A40);
        } else {
            fx.chips(x, y, 0xFFE6E0F0, 3, 0.8);
            fx.glint(x, y - 2, 0xFFFFFFFF);
            flash(0xFFFFFFFF);
        }
    }

    /** A face lifted off the lap: it rings out in its part's colour. */
    public void polished(int colour, boolean good, double faceAngle, int[] s) {
        double x = cx(s) + Math.cos(faceAngle) * R * 0.7, y = cy(s) + Math.sin(faceAngle) * R * 0.7;
        fx.glint(x, y, good ? 0xFFFFFFFF : colour);
        if (good) fx.sparks(x, y, 0.05, 3);
        flash(colour);
    }

    private void flash(int colour) {
        flashAge = 0;
        flashColour = colour;
    }

    public void tick(FacetGame g, double chisel, boolean grinding, double shine, double faceAngle, FacetGame.Lap lap, int[] s) {
        if (!turnSet) {
            turnTo.set(chisel);
            turnSet = true;
        }
        turnTo.to(chisel).tick();
        drive.to(0).tick();
        shake.to(0).tick();
        flashAge++;
        lastLapTurn = lapTurn;
        if (g.cleaved()) lapTurn += grinding ? 0.35 : 0.05;
        fx.floor = s[1] + s[3] - 8;
        if (grinding) {
            double x = cx(s) + Math.cos(faceAngle) * R, y = cy(s) + Math.sin(faceAngle) * R;
            // Slurry off the lap: grey for stone, rust for iron, lint for felt.
            int slurry = lap == FacetGame.Lap.IRON ? 0xFF8C9AB0 : lap == FacetGame.Lap.FELT ? 0xFFC8A890 : 0xFFA8A4B0;
            if (fx.rand() < 0.5) fx.dust(x - 2, y, 4, slurry, 1);
            if (shine > 0.6 && shine < 1.05 && fx.rand() < shine * 0.4) fx.glint(x + (fx.rand() - 0.5) * 10, y + (fx.rand() - 0.5) * 10, 0xFFFFFFFF);
        }
        fx.tick();
    }

    /**
     * {@code chisel} the chisel's angle (radians), {@code faceColours} each face's part colour, {@code ahead} the colour the
     * loupe reads on the face ahead (0 when it can't).
     */
    public void draw(Canvas c, int[] s, FacetGame g, boolean armed, boolean grinding, double shine, FacetGame.Lap lap,
                     int[] faceColours, int ahead, float partial, float time) {
        int cx = cx(s), cy = cy(s), n = g.faces;
        double jx = shake.at(partial) * 2 * Math.sin(time * 3);
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.SLATE, s[0], s[1], s[2], s[3], 131);
            // The bench leather under the vise, the lamp over it.
            Px.ellipse(c, cx, cy + 6, R + 40, R + 18, 0xFF3A2A1E);
            Px.ellipse(c, cx, cy + 5, R + 38, R + 16, 0xFF5A4030);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.4, cx - 30, s[1], 150, 0x38FFF0D0);
            if (g.cleaved()) drawLap(c, cx, cy, lap, grinding, partial);
            else drawVise(c, cx, cy);
            drawStone(c, cx + jx, cy, g, grinding, shine, lap, faceColours, time);
            if (!g.done() && !g.cleaved()) {
                drawGrain(c, cx + jx, cy, g);
                drawChisel(c, cx, cy, armed, partial);
                if (g.bench.loupe() > 0) drawLoupe(c, s, g, ahead, n);
            }
            if (flashAge < 8) Px.glow(c, cx, cy, R + 6, Px.alpha(flashColour, 0.35 * (1 - flashAge / 8.0)));
            fx.draw(c, partial);
            // Faces done, as little cut stones along the bench edge.
            int[] marks = new int[n];
            for (int f = 0; f < n; f++) marks[f] = f < g.face() ? (g.recut() == f ? ForgeKit.BAD : g.chipped(f) ? ForgeKit.WARN : faceColours[f]) : 0;
            Gauges.tally(c, s[0] + s[2] - 10 - n * 9, s[1] + 8, marks, 7, 2);
            Gauges.plate(c, "=" + Math.round(g.score() * 100) + "%", s[0] + 28, s[1] + s[3] - 16, ForgeKit.GOOD);
        });
    }

    /** The vise: two brass jaws gripping the dop, a screw handle off the side. */
    private void drawVise(Canvas c, int cx, int cy) {
        for (int sd = -1; sd <= 1; sd += 2) {
            int x = cx + sd * (R + 4);
            Px.raised(c, x - 6, cy - 14, 12, 28, ForgeKit.BRASS_DARK);
            c.fill(x - 5, cy - 13, x + 5, cy - 11, ForgeKit.BRASS_LIGHT);
            for (int k = 0; k < 4; k++) c.fill(x - sd * 6, cy - 10 + k * 6, x - sd * 4, cy - 8 + k * 6, 0xFF4A3818);
        }
        Px.bar(c, cx + R + 10, cy, 0, 0, 26, 1.5, 0xFF6A6E76);
        Px.capsule(c, cx + R + 36, cy - 8, cx + R + 36, cy + 8, 2, 0xFF6A4628);
    }

    /** The lap: a disc turning under the stone, its face scored, stone/iron/felt by the lap in use. */
    private void drawLap(Canvas c, int cx, int cy, FacetGame.Lap lap, boolean grinding, float partial) {
        double turn = lastLapTurn + (lapTurn - lastLapTurn) * partial;
        int face = lap == FacetGame.Lap.IRON ? 0xFF5A6070 : lap == FacetGame.Lap.FELT ? 0xFF7A3A30 : 0xFF6E6A72;
        double r = R + 16;
        Px.disc(c, cx + 2, cy + 3, r + 1, 0x60000000);
        Px.disc(c, cx, cy, r + 1, 0xFF1A1820);
        Px.disc(c, cx, cy, r, face);
        Px.annulus(c, cx, cy, r - 2, r, Px.lighter(face, 0.2));
        for (int k = 0; k < 18; k++) {
            double a = turn + k * Math.PI / 9;
            double rr = R + 3 + (k % 3) * 4;
            if (grinding) Px.arc(c, cx, cy, rr, rr + 0.8, a, a + 0.4, Px.alpha(Px.lighter(face, 0.3), 0.6));
            else Px.bar(c, cx, cy, a, rr, rr + 3, 0.5, Px.darker(face, 0.25));
        }
        if (lap == FacetGame.Lap.FELT) for (int k = 0; k < 40; k++) {
            double a = turn + (Px.hash(k, 1, 5) & 0xFFFF) / 65535.0 * Math.PI * 2, rr = R + 2 + (Px.hash(k, 2, 5) & 13);
            c.fill((int) (cx + Math.cos(a) * rr), (int) (cy + Math.sin(a) * rr), (int) (cx + Math.cos(a) * rr) + 1, (int) (cy + Math.sin(a) * rr) + 1, 0xFF9A5A48);
        }
    }

    /** The stone: one facet a face, lit by its slope to the lamp; rough, cut, or the one on the lap. */
    private void drawStone(Canvas c, double cx, double cy, FacetGame g, boolean grinding, double shine, FacetGame.Lap lap, int[] colours, float time) {
        int n = g.faces;
        Px.disc(c, cx + 3, cy + 4, R + 1, 0x70000000);
        double light = -Math.PI * 0.75;
        for (int f = 0; f < n; f++) {
            double a0 = -Math.PI / 2 + f * 2 * Math.PI / n, a1 = a0 + 2 * Math.PI / n, am = (a0 + a1) / 2;
            double lit = 0.5 + 0.5 * Math.cos(am - light);
            int fill;
            boolean rough = false;
            if (f < g.face()) {
                fill = Px.mix(0xFF6A5C88, Px.lighter(colours[f], 0.25), 0.35 + 0.5 * g.grindOf(f));
                if (g.chipped(f)) fill = Px.mix(fill, 0xFF4A4050, 0.4);
                if (g.recut() == f) fill = Px.mix(fill, 0xFFE0524D, 0.35);
            } else if (f == g.face() && g.cleaved()) {
                double sh = grinding ? shine : 0;
                fill = sh > 1 ? Px.mix(0xFFB8B0C8, 0xFF5A4A40, Math.min(1, (sh - 1) * 3))
                        : Px.mix(0xFF7A6C98, 0xFFFFFFFF, Math.min(1, sh / FacetGame.PEAK) * 0.9);
                if (lap == FacetGame.Lap.IRON) fill = Px.mix(fill, 0xFF8C9AB0, 0.2);
                else if (lap == FacetGame.Lap.FELT) fill = Px.mix(fill, 0xFFC8A890, 0.2);
            } else {
                fill = f == g.face() ? 0xFF5A4C82 : 0xFF42385E;
                rough = true;
            }
            int outer = Px.mix(Px.darker(fill, 0.35), Px.lighter(fill, 0.25), lit);
            int inner = Px.mix(Px.darker(fill, 0.15), Px.lighter(fill, 0.4), lit);
            double ix0 = cx + Math.cos(a0) * R * 0.45, iy0 = cy + Math.sin(a0) * R * 0.45;
            double ix1 = cx + Math.cos(a1) * R * 0.45, iy1 = cy + Math.sin(a1) * R * 0.45;
            double ox0 = cx + Math.cos(a0) * R, oy0 = cy + Math.sin(a0) * R, ox1 = cx + Math.cos(a1) * R, oy1 = cy + Math.sin(a1) * R;
            // The crown facet (outer) and the star facet toward the table.
            Px.poly(c, new double[] {ix0, ox0, ox1, ix1}, new double[] {iy0, oy0, oy1, iy1}, outer);
            Px.poly(c, new double[] {cx, ix0, ix1}, new double[] {cy, iy0, iy1}, inner);
            if (rough) {
                for (int k = 0; k < 14; k++) {
                    double u = (Px.hash(f, k, 3) & 0xFF) / 255.0, v = 0.3 + 0.65 * (Px.hash(k, f, 4) & 0xFF) / 255.0;
                    double a = a0 + (a1 - a0) * u;
                    int x = (int) (cx + Math.cos(a) * R * v), y = (int) (cy + Math.sin(a) * R * v);
                    c.fill(x, y, x + 1, y + 1, (k & 1) == 0 ? 0x40FFFFFF : 0x40000000);
                }
            }
            Px.capsule(c, ox0, oy0, ox1, oy1, 0.5, 0xFF2A2238);
            Px.capsule(c, ix0, iy0, ox0, oy0, 0.4, Px.alpha(0xFF2A2238, 0.7));
            // A cut face's glint at the rim, twinkling.
            if (f < g.face() && f < colours.length) {
                double gx = cx + Math.cos(am) * (R + 7), gy = cy + Math.sin(am) * (R + 7);
                double tw = 0.6 + 0.4 * Math.sin(time * 0.4 + f * 1.3);
                Px.disc(c, gx, gy, 2, Px.darker(colours[f], 0.3));
                Px.disc(c, gx, gy, 1.4, colours[f]);
                Px.glow(c, gx, gy, 5, Px.alpha(colours[f], 0.35 * tw));
            }
        }
        // The table: a small flat in the middle, catching the lamp.
        double tr = R * 0.18;
        double[] tx = new double[n], ty = new double[n];
        for (int f = 0; f < n; f++) {
            double a = -Math.PI / 2 + f * 2 * Math.PI / n;
            tx[f] = cx + Math.cos(a) * tr;
            ty[f] = cy + Math.sin(a) * tr;
        }
        Px.poly(c, tx, ty, 0x50FFFFFF);
        Px.disc(c, cx - R * 0.35, cy - R * 0.4, 2, 0x90FFFFFF);
    }

    /** The grain on the face being worked: fine lines; none on a blind face. */
    private void drawGrain(Canvas c, double cx, double cy, FacetGame g) {
        if (g.blind(g.face())) return;
        double gr = Math.toRadians(g.grain(g.face()));
        int alpha = 0x30 + 0x20 * Math.min(3, g.bench.loupe());
        double ux = Math.cos(gr), uy = Math.sin(gr), nx = -uy, ny = ux;
        for (int k = -3; k <= 3; k++) {
            double ox = cx + nx * k * 6, oy = cy + ny * k * 6;
            double len = 30 - Math.abs(k) * 3;
            Px.capsule(c, ox - ux * len, oy - uy * len, ox + ux * len, oy + uy * len, 0.35, (alpha << 24) | 0xE8E0FF);
        }
    }

    /** The cleaving chisel across the stone at its angle, its edge driving in on a strike; red-hafted with the recut armed. */
    private void drawChisel(Canvas c, int cx, int cy, boolean armed, float partial) {
        double a = turnTo.at(partial), d = drive.at(partial) * 6;
        double ex = cx + Math.cos(a) * (R * 0.3 - d), ey = cy + Math.sin(a) * (R * 0.3 - d);
        Px.bar(c, ex, ey, a, 0, R + 4, -2.5, 2.5, 0xFF101114);
        Px.bar(c, ex, ey, a, 0.5, R + 4, -1.8, 1.8, 0xFFC8CCD4);
        Px.bar(c, ex, ey, a, 0.5, R + 4, -1.8, -0.8, 0xFFF0F2F6);
        Px.bar(c, ex, ey, a, R + 4, R + 7, -2.8, 2.8, ForgeKit.BRASS);
        Px.bar(c, ex, ey, a, R + 7, R + 26, -3, 3, armed ? 0xFF8A2A1E : 0xFF6A4628);
        Px.bar(c, ex, ey, a, R + 7, R + 26, -3, -2, armed ? 0xFFB04A30 : 0xFF8A6438);
        // The cleave line it will make, faint across the stone.
        Px.bar(c, cx, cy, a, -R, R, 0.3, armed ? 0x50FF6040 : 0x30FFFFFF);
    }

    /** The loupe: a brass-rimmed glass by the stone, the next face's part showing in it with three glasses. */
    private void drawLoupe(Canvas c, int[] s, FacetGame g, int ahead, int n) {
        int lx = s[0] + 30, ly = s[1] + 34;
        Px.disc(c, lx + 2, ly + 2, 13, 0x50000000);
        Px.disc(c, lx, ly, 13, ForgeKit.BRASS_DARK);
        Px.disc(c, lx, ly, 11, 0xFF2A2440);
        // Magnified grain of the face.
        if (!g.blind(g.face())) {
            double gr = Math.toRadians(g.grain(g.face()));
            for (int k = -2; k <= 2; k++) {
                double ox = lx - Math.sin(gr) * k * 4, oy = ly + Math.cos(gr) * k * 4;
                Px.capsule(c, ox - Math.cos(gr) * 9, oy - Math.sin(gr) * 9, ox + Math.cos(gr) * 9, oy + Math.sin(gr) * 9, 0.4, 0x90E8E0FF);
            }
        }
        if (ahead != 0) Px.disc(c, lx + 6, ly - 6, 2, ahead);
        Px.arc(c, lx, ly, 8, 10, Math.PI * 1.1, Math.PI * 1.5, 0x50FFFFFF);
        for (int k = 1; k < g.bench.loupe(); k++) Px.annulus(c, lx, ly, 11 + k, 12 + k, ForgeKit.BRASS);
        Px.bar(c, lx + 9, ly + 9, Math.PI / 4, 0, 10, 1.5, 0xFF6A4628);
    }
}
