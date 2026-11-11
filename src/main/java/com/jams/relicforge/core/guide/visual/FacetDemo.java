package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.FacetGame;

/**
 * The Jeweller's Bench, played on the real game: the chisel is turned until it lies along a face's grain and struck,
 * then the face is held to the turning lap and lifted as its shine reaches the mark. Three faces, then the clarity.
 */
public final class FacetDemo extends Anim {
    private FacetGame game;
    private int run, rest, step, wait, held, flash;

    public FacetDemo() {
        restart();
    }

    private void restart() {
        game = FacetGame.gem(0xFACE + run * 7919L, 1, 1.2, 3);
        rest = 0;
        step = 4;
        wait = 0;
        held = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (flash > 0) flash--;
        if (game.done()) {
            if (++rest > 50) {
                run++;
                restart();
            }
            return;
        }
        int f = game.face();
        if (!game.cleaved()) {
            if (flash > 0 || ticks % 3 != 0) return;
            int steps = game.bench.steps(), best = (int) Math.round(game.grain(f) / (180.0 / steps)) % steps;
            if (step != best) {
                int fwd = Math.floorMod(best - step, steps);
                step = Math.floorMod(step + (fwd <= steps / 2 ? 1 : -1), steps);
                wait = 0;
            } else if (++wait > 3) {
                game.strike(step, false);
                flash = 8;
                held = 0;
            }
        } else if (flash == 0) {
            held++;
            if (game.shine(f, held) >= FacetGame.PEAK - 0.01) {
                game.grind(held);
                flash = 8;
                wait = 0;
            }
        }
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int cx = x + 92, cy = y + h / 2 + 6, r = 30;
        boolean done = game.done(), lap = !done && game.cleaved() && flash == 0;
        int f = Math.min(game.face(), game.faces - 1);
        // The lap, turning under the stone while a face is held to it.
        if (lap) {
            Draw.ring(c, cx, cy, r + 14, 0xFF6A6A74, 3);
            for (int i = 0; i < 8; i++) {
                double a = time(partial) * 0.5 + i * Math.PI / 4;
                int tx = cx + (int) Math.round(Math.cos(a) * (r + 14)), ty = cy + (int) Math.round(Math.sin(a) * (r + 14));
                c.fill(tx - 1, ty - 1, tx + 2, ty + 2, 0xFFB8BCC4);
            }
        }
        // The stone's face: a blocky octagon, brighter as it shines.
        double shine = lap ? Math.min(1, game.shine(f, held)) : done || game.face() > 0 && !game.cleaved() ? 0.25 : 0.1;
        int body = Draw.lerp(0xFF3A6A8A, 0xFFD8F4FF, shine), edge = 0xFF24465E;
        for (int dy = -r; dy <= r; dy++) {
            int half = Math.min(r, r + r / 2 - Math.abs(dy));
            c.fill(cx - half, cy + dy, cx + half, cy + dy + 1, Math.abs(dy) == r || half < r && half == r + r / 2 - Math.abs(dy) && dy % 2 == 0 ? edge : body);
        }
        if (!done && !game.cleaved()) {
            // The grain, faint, and the chisel turned toward it.
            double g = Math.toRadians(game.grain(f)), a = Math.toRadians(step * (180.0 / game.bench.steps()));
            Draw.line(c, cx - Math.cos(g) * (r - 6), cy - Math.sin(g) * (r - 6), cx + Math.cos(g) * (r - 6), cy + Math.sin(g) * (r - 6), 0x90FFFFFF, 1);
            boolean along = game.error(f, step) <= FacetGame.TOLERANCE * game.window * 0.5;
            int tipX = cx + (int) Math.round(Math.cos(a) * (r + 10)), tipY = cy + (int) Math.round(Math.sin(a) * (r + 10));
            Draw.line(c, cx - Math.cos(a) * (r + 10), cy - Math.sin(a) * (r + 10), tipX, tipY, along ? Draw.GOOD : Draw.BRASS_LIGHT, 2);
            Draw.cursor(c, tipX + 2, tipY + 2, false);
        } else if (!done && flash > 0 && game.cleaved()) {
            // The strike: the face parts along the grain.
            double g = Math.toRadians(game.grain(f));
            Draw.line(c, cx - Math.cos(g) * r, cy - Math.sin(g) * r, cx + Math.cos(g) * r, cy + Math.sin(g) * r, Draw.WHITE, 2);
            Draw.ring(c, cx, cy, 6 + (8 - flash) * 3, Draw.alpha(Draw.WHITE, flash / 8.0), 1);
            Draw.cursor(c, cx + 4, cy + 4, true);
        } else if (lap) {
            Draw.cursor(c, cx + 6, cy + 6, true);
        }
        // The shine against its mark.
        int sx = x + w - 62, sy = y + 30, sh = h - 48;
        c.text("guide.relicforge.ui.facet.shine", sx - 4, y + 16, Draw.MUTED);
        c.fill(sx - 1, sy - 1, sx + 9, sy + sh + 1, Draw.FRAME);
        c.fill(sx, sy, sx + 8, sy + sh, 0xFF2A2018);
        int peak = sy + sh - (int) (FacetGame.PEAK / 1.1 * sh), band = Math.max(2, (int) (0.06 * game.window / 1.1 * sh));
        c.fill(sx, sy, sx + 8, peak - band, 0xFF4A2224);
        c.fill(sx, peak - band, sx + 8, peak + band, 0xFF24452F);
        if (lap) {
            int top = sy + sh - (int) (Math.min(1.1, game.shine(f, held)) / 1.1 * sh);
            c.fill(sx + 2, top, sx + 6, sy + sh, 0xFFD8F4FF);
        }
        c.fill(sx - 3, peak, sx + 11, peak + 1, Draw.WHITE);
        // The faces done, each as bright as it came out.
        for (int i = 0; i < game.faces; i++) {
            int px = x + 10 + i * 11;
            boolean cut = i < game.face();
            c.fill(px, y + 8, px + 8, y + 16, cut ? Draw.lerp(0xFF3A6A8A, 0xFFD8F4FF, game.cleave(i) * game.grindOf(i)) : 0xFF2A3A46);
        }
        if (done) Draw.pill(c, "guide.relicforge.ui.facet.clarity", cx, y + h - 20, Draw.GOOD, Math.round(game.score() * 100) + "%");
    }
}
