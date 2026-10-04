package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.ResonanceGame;

import java.util.List;

/**
 * The Resonance Altar, played on the real game with fire, ice and void: the ghost drags each ring's
 * notch up to the top, the worst first, while fire and ice keep pushing each other out of line.
 * Once all three hold, it seals.
 */
public final class AltarDemo extends Anim {
    private static final List<String> ELEMENTS = List.of("fire", "ice", "void");
    private static final int[] COLOURS = {0xFFFF6A2B, 0xFFBDEBFF, 0xFF8A6ACA};
    private static final SynergyTable TABLE = new SynergyTable().set("fire", "ice", -1).set("ice", "void", 1);
    private ResonanceGame game;
    private int run, rest, held, selected = -1, dragging;

    public AltarDemo() {
        restart();
    }

    private void restart() {
        game = new ResonanceGame(ELEMENTS, TABLE, 1.2, 0xA17A2L + run * 101L);
        rest = 0;
        held = 0;
        selected = -1;
    }

    @Override
    public void tick() {
        super.tick();
        if (game.done()) {
            if (++rest > 50) {
                run++;
                restart();
            }
            return;
        }
        // Pick the ring furthest out of line, and keep at it until it's close.
        if (selected < 0 || game.alignment(selected) > 0.95) {
            int worst = -1;
            double most = 0;
            for (int i = 0; i < game.rings(); i++) {
                double off = Math.abs(game.angle(i));
                if (game.alignment(i) < 0.9 && off > most) {
                    most = off;
                    worst = i;
                }
            }
            selected = worst;
        }
        dragging = 0;
        if (selected >= 0 && ticks > 15) {
            double a = game.angle(selected);
            double step = Math.copySign(Math.min(Math.abs(a), 4), -a);
            game.turn(selected, step);
            dragging = step > 0 ? 1 : -1;
        }
        held = game.meanAlignment() > 0.9 ? held + 1 : 0;
        if (held > 12) game.seal();
        game.tick();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int cx = x + 66, cy = y + 64;
        double outer = radius(game.rings() - 1) + 8;
        c.fill(cx - 1, cy - (int) outer - 7, cx + 2, cy - (int) outer + 1, Draw.WHITE);
        Draw.centred(c, "guide.relicforge.ui.up", cx, cy - (int) outer - 17, Draw.MUTED);
        for (int i = 0; i < game.rings(); i++) {
            int col = COLOURS[i];
            double r = radius(i);
            Draw.ring(c, cx, cy, r, Draw.lerp(0xFF2A2230, col, 0.35 + 0.35 * game.alignment(i)), i == selected ? 3 : 2);
            double a = Math.toRadians(game.angle(i)) - Math.PI / 2;
            int nx = cx + (int) Math.round(Math.cos(a) * r), ny = cy + (int) Math.round(Math.sin(a) * r);
            c.fill(nx - 3, ny - 3, nx + 4, ny + 4, game.alignment(i) >= 0.85 ? Draw.WHITE : col);
            if (i == selected && !game.done()) Draw.cursor(c, nx + 2, ny + 2, dragging != 0);
        }
        int glow = Draw.lerp(0xFF4A3A6A, 0xFFE8D2FF, game.meanAlignment());
        c.fill(cx - 4, cy - 7, cx + 5, cy + 8, glow);
        // The legend: elements, who clashes and who sings.
        int lx = x + 138, ly = y + 10;
        for (int i = 0; i < game.rings(); i++) {
            c.fill(lx, ly + i * 12 + 1, lx + 6, ly + i * 12 + 7, COLOURS[i]);
            c.text("guide.relicforge.element." + ELEMENTS.get(i), lx + 10, ly + i * 12, i == selected ? Draw.WHITE : Draw.TEXT);
        }
        c.text("guide.relicforge.ui.clash", lx, ly + 40, Draw.BAD);
        c.text("guide.relicforge.ui.sing", lx, ly + 51, Draw.GOOD);
        c.text("guide.relicforge.ui.stability", lx, ly + 68, Draw.MUTED, Math.round(game.stability() * 100) + "%");
        Draw.bar(c, lx, ly + 79, 90, 4, game.stability(), Draw.GOOD);
        c.text("guide.relicforge.ui.strain", lx, ly + 88, Draw.MUTED);
        Draw.bar(c, lx, ly + 99, 90, 4, game.strain(), Draw.BAD);
        if (game.done()) Draw.pill(c, game.collapsed() ? "guide.relicforge.ui.collapsed" : "guide.relicforge.ui.sealed", cx, y + h - 12,
                game.collapsed() ? Draw.BAD : Draw.GOOD);
        else {
            Draw.key(c, "=A", x + 4, y + h - 17, dragging < 0);
            Draw.key(c, "=D", x + 20, y + h - 17, dragging > 0);
        }
    }

    private static double radius(int ring) {
        return 16 + ring * 11;
    }
}
