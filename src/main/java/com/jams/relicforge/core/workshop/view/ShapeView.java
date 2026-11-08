package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.ShapeGame;
import com.jams.relicforge.core.workshop.bench.BenchFrame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Liquid;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;
import com.jams.relicforge.core.workshop.bench.Tools;

import java.util.ArrayList;
import java.util.List;

/**
 * The anvil for a cast piece (minigame visual pass): the rough cast lies on the anvil's face, glowing with its heat and
 * scaling dark as it cools, with the mold's outline chalked round it in soapstone. The hammer is held over the column
 * it will strike and swings from the wrist on a spring: holding lifts it (the swing dial shows how high against its gold
 * band), letting go brings it down hard with a bounce, and the blow throws sparks and flakes of scale. A heavy blow on
 * cool metal leaves a crack. The anvil is built as the station is: its bed (a long piece hangs off a short one), horn,
 * hardy and slack tub.
 */
public final class ShapeView {
    private final Particles fx;
    /** The hammer's swing (radians up from the face) and where along the piece it hangs. */
    private final Spring swing = new Spring(0.3, 0.32, 0.62), slide = Spring.snappy(0);
    private final List<int[]> cracks = new ArrayList<>();
    private int lastCracks, stampAge = 99, steam;
    private ShapeGame.Blow lastBlow;
    private double stampX;
    private boolean slideSet;

    public ShapeView(long seed) {
        fx = new Particles(seed);
    }

    /** Where the piece lies (x and width), for the screen's aiming. */
    public static int ax(int[] s) {
        return s[0] + 22;
    }

    public static int aw(int[] s) {
        return s[2] - 64;
    }

    public static int cy(int[] s) {
        return s[1] + 96;
    }

    private static final double SCALE = 30;

    private static double columnX(int[] s, double col) {
        return ax(s) + (col + 0.5) * aw(s) / (double) Mold.COLUMNS;
    }

    /** The hammer's strike landed: a bounce, sparks and scale by how it went. */
    public void blow(ShapeGame g, ShapeGame.Blow b, int column, int tick, int[] s) {
        lastBlow = b;
        double x = columnX(s, column), y = cy(s);
        swing.pos = -0.03;
        swing.vel = b == ShapeGame.Blow.HEAVY ? 0.16 : 0.1;
        double heat = g.heatAt(tick);
        switch (b) {
            case CLEAN -> {
                fx.sparks(x, y - 2, 0.9 * (0.4 + heat), 16);
                fx.chips(x, y, 0xFF2A2420, 4 + (int) ((1 - heat) * 6), 1.2);
            }
            case HEAVY -> {
                fx.sparks(x, y - 2, 1.3 * (0.4 + heat), 26);
                fx.chips(x, y, 0xFF2A2420, 8, 1.6);
            }
            case TAP -> fx.sparks(x, y - 2, 0.3, 4);
            case WHIFF -> fx.chips(x, y, 0xFF3A3430, 2, 0.6);
        }
        if (g.cracks() > lastCracks) {
            cracks.add(new int[] {column, (int) (fx.rand() * 1000)});
            lastCracks = g.cracks();
        }
        stampAge = 0;
        stampX = x;
    }

    /** The slack tub's dip: steam roars up off the piece. */
    public void dipped() {
        steam = 20;
    }

    public void tick(ShapeGame g, int tick, boolean lifting, double meter, int column, int[] s) {
        double target = lifting ? 0.3 + Math.min(1.2, meter) * 0.85 : 0.3;
        swing.to(target).tick();
        double cx = columnX(s, column);
        if (!slideSet) {
            slide.set(cx);
            slideSet = true;
        }
        slide.to(cx).tick();
        stampAge++;
        double heat = g.heatAt(tick);
        if (heat > 0.4 && fx.rand() < heat * 0.25) fx.embers(ax(s), cy(s) - 4, aw(s), 1);
        if (steam > 0) {
            steam--;
            fx.steam(ax(s), cy(s) - 6, aw(s), 3);
        }
        fx.floor = cy(s) + 30;
        fx.tick();
    }

    public void draw(Canvas c, int[] s, ShapeGame g, int tick, double meter, int column, ShapeGame.Stroke stroke,
                     ShapeGame.Hammer hammer, boolean lifting, float partial, float time) {
        double heat = g.heatAt(tick);
        int ax = ax(s), aw = aw(s), cy = cy(s);
        double cw = aw / (double) Mold.COLUMNS;
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.KILN, s[0], s[1], s[2], s[3], 41);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.45, s[0] - 20, s[1] + s[3], 140, 0x40FF7A20);
            drawAnvil(c, s, g, cw, stroke);
            drawPiece(c, s, g, heat, cw, time);
            // Where the stroke falls: the horn's draw is a cool blue, the hardy's cut an orange chisel under the column.
            double hx = slide.at(partial);
            if (stroke == ShapeGame.Stroke.CUT) {
                Px.poly(c, new double[] {hx - 3, hx + 3, hx}, new double[] {cy + 36, cy + 36, cy + 30}, 0xFFFF9A5A);
            }
            fx.draw(c, partial);
            drawHammer(c, hx, cy, hammer, stroke, heat, partial);
            drawReadouts(c, s, g, heat, meter, hammer, lifting);
            if (lastBlow != null && stampAge < 18) {
                String key = "screen.relicforge.bench.blow." + lastBlow.name().toLowerCase(java.util.Locale.ROOT);
                int col = switch (lastBlow) {
                    case CLEAN -> 0xFFFFE08A;
                    case HEAVY -> 0xFFFF8A4A;
                    case TAP -> 0xFFC8C0B0;
                    case WHIFF -> 0xFF9A9088;
                };
                BenchFrame.stamp(c, key, stampX, cy - 54, stampAge + partial, col);
            }
        });
    }

    /** The anvil from a little above: its face, the horn, the hardy hole, the waist and feet on a stump. */
    private void drawAnvil(Canvas c, int[] s, ShapeGame g, double cw, ShapeGame.Stroke stroke) {
        int ax = ax(s), aw = aw(s), cy = cy(s);
        int bedEnd = g.overhang() >= Mold.COLUMNS ? ax + aw + 6 : ax + (int) Math.round(g.overhang() * cw);
        int top = cy - 34, face = cy + 30, x0 = ax - 10;
        // The stump and the anvil's waist and feet below the face.
        int mid = (x0 + bedEnd) / 2;
        c.fill(mid - 40, face + 26, mid + 40, s[1] + s[3], 0xFF4A3420);
        for (int i = 0; i < 6; i++) c.fill(mid - 40 + i * 14, face + 26, mid - 39 + i * 14, s[1] + s[3], 0xFF2A1C10);
        c.fill(mid - 40, face + 26, mid + 40, face + 28, 0xFF7A5A36);
        Px.poly(c, new double[] {x0 + 18, bedEnd - 18, bedEnd - 34, x0 + 34}, new double[] {face + 8, face + 8, face + 18, face + 18}, 0xFF26282C);
        c.fill(mid - 22, face + 18, mid + 22, face + 22, 0xFF26282C);
        Px.poly(c, new double[] {mid - 22, mid + 22, mid + 36, mid - 36}, new double[] {face + 22, face + 22, face + 27, face + 27}, 0xFF303238);
        // The front of the face (its thickness), then the face itself.
        c.fill(x0, face, bedEnd, face + 8, 0xFF2E3036);
        c.fill(x0, face, bedEnd, face + 1, 0xFF5A5E66);
        if (g.anvil.horn()) {
            Px.poly(c, new double[] {bedEnd, bedEnd + 24, bedEnd}, new double[] {top + 18, cy + 4, face + 6}, 0xFF3A3C42);
            Px.poly(c, new double[] {bedEnd, bedEnd + 24, bedEnd}, new double[] {top + 18, cy + 4, top + 24}, 0xFF6A6E76);
            if (stroke == ShapeGame.Stroke.DRAW) Px.glow(c, bedEnd + 8, cy, 14, 10, 0x608FD0FF);
        }
        c.fill(x0 - 1, top - 1, bedEnd + 1, face + 1, 0xFF101114);
        c.fill(x0, top, bedEnd, face, 0xFF4A4E56);
        for (int y = top + 2; y < face; y += 3) c.fill(x0 + 1, y, bedEnd - 1, y + 1, 0x08FFFFFF);
        c.fill(x0, top, bedEnd, top + 1, 0xFF8A8E96);
        c.fill(x0, top + 1, x0 + 1, face, 0xFF6A6E76);
        if (g.anvil.hardy()) {
            Px.sunk(c, x0 + 3, face - 9, 6, 6, 0xFF0A0A0C);
            if (stroke == ShapeGame.Stroke.CUT) Px.glow(c, x0 + 6, face - 6, 8, 0x60FF9A5A);
        }
        // The slack tub beside the stump.
        if (g.anvil.slack()) {
            int tx = s[0] + 4, ty = s[1] + s[3] - 26;
            c.fill(tx, ty, tx + 22, ty + 26, 0xFF3A2614);
            c.fill(tx + 2, ty + 2, tx + 20, ty + 6, g.dipped() ? 0xFF2A3A44 : 0xFF3A5A6A);
            c.fill(tx, ty + 8, tx + 22, ty + 9, 0xFF6A6C72);
            c.fill(tx, ty + 18, tx + 22, ty + 19, 0xFF6A6C72);
        }
    }

    /** The piece on the face, its chalked outline, its cracks; past a short bed's end it hangs off in shadow. */
    private void drawPiece(Canvas c, int[] s, ShapeGame g, double heat, double cw, float time) {
        int ax = ax(s), cy = cy(s);
        int hot = Liquid.molten(Math.max(0, heat * 0.78)), cold = 0xFF3A3632;
        int body = heat > 0.15 ? Px.mix(cold, hot, Math.min(1, (heat - 0.1) * 1.6)) : cold;
        if (heat > 0.3) Px.glow(c, ax + aw(s) / 2.0, cy, aw(s) / 2.0 + 10, 30, Px.alpha(hot, 0.25 * heat));
        for (int i = 0; i < Mold.COLUMNS; i++) {
            int x0 = ax + (int) Math.round(i * cw), x1 = ax + (int) Math.round((i + 1) * cw);
            int h = (int) Math.round(g.width(i) * SCALE);
            boolean off = i >= g.overhang();
            int col = off ? Px.mix(body, 0xFF101014, 0.45) : body;
            c.fill(x0, cy - h - 1, x1, cy + h + 2, 0xFF0C0A08);
            c.fill(x0, cy - h, x1, cy + h, col);
            c.fill(x0, cy - h, x1, cy - h + 1, Px.lighter(col, 0.4));
            c.fill(x0, cy + h - 1, x1, cy + h, Px.darker(col, 0.4));
            // Rounded: a lit band on the upper half, a darker one on the lower.
            if (h > 3) {
                c.fill(x0, cy - h + 1, x1, cy - h / 3, Px.lighter(col, 0.12));
                c.fill(x0, cy + h / 3, x1, cy + h - 1, Px.darker(col, 0.18));
            }
            // Scale: dark flecks that thicken as it cools.
            int specks = (int) ((1 - heat) * 5);
            for (int k = 0; k < specks; k++) {
                int sy = cy - h + 1 + (Px.hash(i, k, 5) & 0x7FFF) % Math.max(1, h * 2 - 2), sx = x0 + (Px.hash(k, i, 6) & 0x7FFF) % Math.max(1, x1 - x0);
                c.fill(sx, sy, sx + 1, sy + 1, 0x90201810);
            }
        }
        // The outline chalked in soapstone, dashed.
        for (int i = 0; i < Mold.COLUMNS; i++) {
            int x0 = ax + (int) Math.round(i * cw), x1 = ax + (int) Math.round((i + 1) * cw);
            int t = (int) Math.round(g.target(i) * SCALE);
            if (t <= 0) continue;
            int chalk = (i % 2 == 0) ? 0xE0F0F4F0 : 0x70F0F4F0;
            c.fill(x0, cy - t - 1, x1, cy - t, chalk);
            c.fill(x0, cy + t, x1, cy + t + 1, chalk);
        }
        for (int[] k : cracks) {
            int x = ax + (int) Math.round((k[0] + 0.5) * cw), h = (int) Math.round(g.width(k[0]) * SCALE);
            int y = cy - h + 1;
            for (int step = 0; step < h * 2 - 2; step++) {
                int jx = x + (int) Math.round(Math.sin(step * 0.9 + k[1]) * 1.5);
                c.fill(jx, y + step, jx + 1, y + step + 1, 0xFF0A0604);
            }
        }
    }

    /**
     * The hammer, side on over the work and swung from the wrist (the grip off to the right): turning it up about the
     * grip lifts the head; at rest it hovers just over the work, struck it lands on the column. A light hammer is small and
     * bright, the sledge broad and dark; its shadow on the work shrinks as it comes down.
     */
    private void drawHammer(Canvas c, double hx, int cy, ShapeGame.Hammer hammer, ShapeGame.Stroke stroke, double heat, float partial) {
        boolean heavy = hammer == ShapeGame.Hammer.SLEDGE, light = hammer == ShapeGame.Hammer.LIGHT;
        double len = heavy ? 72 : light ? 52 : 62;
        double hw = heavy ? 11 : light ? 6 : 8.5, hd = heavy ? 7 : light ? 3.5 : 5;
        double theta = swing.at(partial);
        double angle = Math.PI + theta;
        double gripY = cy - hw;
        // Keep the head over the column as it swings: the grip slides to suit.
        double gripX = hx - Math.cos(angle) * len;
        double headY = gripY + Math.sin(angle) * len;
        double lift = Math.max(0, cy - headY);
        Px.ellipse(c, hx, cy, hd + 3 + lift * 0.08, 2 + lift * 0.02, Px.alpha(0xFF000000, Math.max(0.1, 0.5 - lift * 0.006)));
        Tools.hammer(c, gripX, gripY, angle, len, hw, hd, -1, theta < 0.05 ? Math.max(0, heat - 0.4) : 0, heavy);
        if (stroke == ShapeGame.Stroke.DRAW) Px.glow(c, hx, headY, 12, 10, 0x408FD0FF);
    }

    /** The swing dial (how high the hammer is against its gold band), the swings struck, the heat, the form. */
    private void drawReadouts(Canvas c, int[] s, ShapeGame g, double heat, double meter, ShapeGame.Hammer hammer, boolean lifting) {
        int[] marks = new int[g.swings];
        for (int i = 0; i < g.swings; i++) {
            marks[i] = i >= g.blows().size() ? 0 : switch (g.blows().get(i)) {
                case CLEAN -> 0xFF6BE08A;
                case HEAVY -> 0xFFE8743C;
                case TAP -> 0xFFE8D25A;
                case WHIFF -> 0xFFE0524D;
            };
        }
        int size = Math.min(10, (s[2] - 90) / Math.max(1, g.swings) - 2);
        Gauges.tally(c, s[0] + 8, s[1] + 8, marks, size, 2);
        double gold = ShapeGame.GOLD, top = Math.min(1, g.goldTop(hammer));
        int dx = s[0] + s[2] - 22, dy = s[1] + 26;
        Gauges.dial(c, dx, dy, 15, Math.PI * 0.75, Math.PI * 2.25, lifting ? Math.min(1.05, meter) : 0,
                new double[][] {{0.25, gold, 0xFF5A4A2A}, {gold, top, 0xFFE8C040}, {top, 1, 0xFF8A2A1A}});
        // The heat: a tube on the right, the cool line marked.
        Gauges.tube(c, s[0] + s[2] - 14, s[1] + 52, 6, 66, heat, Liquid.molten(Math.max(0.15, heat)), new double[] {ShapeGame.COOL, 1});
        // The form, on a plate under the tube.
        Gauges.plate(c, "=" + Math.round(g.form() * 100) + "%", s[0] + s[2] - 22, s[1] + 128, g.form() >= g.startForm() ? ForgeKit.GOOD : ForgeKit.TEXT);
        if (hammer != ShapeGame.Hammer.HAND) {
            String hn = "screen.relicforge.shape.hammer." + hammer.name().toLowerCase(java.util.Locale.ROOT);
            c.text(hn, s[0] + s[2] - 8 - c.width(hn), s[1] + s[3] - 12, ForgeKit.MUTED);
        }
    }
}
