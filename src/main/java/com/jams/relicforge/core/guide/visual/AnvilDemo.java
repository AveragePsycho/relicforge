package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.AnvilArt;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.AnvilGame;

import java.util.ArrayList;
import java.util.List;

/**
 * The Forge Anvil, played on the real game: the ghost strikes as the marker crosses the mark. Most
 * blows land; one each run comes early and misses, so the streak breaks.
 */
public final class AnvilDemo extends Anim {
    private final AnvilArt art = new AnvilArt();
    private final List<AnvilGame.Hit> hits = new ArrayList<>();
    private AnvilGame game;
    private int run, rest, popAge = 99, struckAt = -99;
    private AnvilGame.Hit pop;
    private double slack;

    public AnvilDemo() {
        restart();
    }

    private void restart() {
        game = new AnvilGame(1.3, 0xA4F1L + run * 31L);
        hits.clear();
        rest = 0;
        slack = 0;
    }

    @Override
    public void tick() {
        super.tick();
        art.tick();
        popAge++;
        if (game.done()) {
            if (++rest > 50) {
                run++;
                restart();
            }
            return;
        }
        AnvilGame.Hit missed = game.advance(1);
        if (missed != null) record(missed);
        // Each blow aims a little off centre; the fifth comes early.
        boolean early = game.struck() == 4;
        double err = game.marker() - game.mark();
        double want = early ? game.window * 2.2 : game.window * (0.1 + 0.25 * ((game.struck() * 7 + run) % 4) / 3.0);
        if (ticks - struckAt > 8 && Math.abs(Math.abs(err) - want) < 0.03 && (early || Math.abs(err) < game.window)) {
            struckAt = ticks;
            record(game.strike());
        }
    }

    private void record(AnvilGame.Hit hit) {
        if (hit == null) return;
        hits.add(hit);
        pop = hit;
        popAge = 0;
        art.strike(hit == AnvilGame.Hit.PERFECT ? 1f : hit == AnvilGame.Hit.GOOD ? 0.55f : 0.15f);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        art.draw(c, x + w / 2 - AnvilArt.W, y + 48, 2, t, Draw.heat(Math.max(0.35, 0.9 - hits.size() * 0.05)) & 0xFFFFFF, true);
        int bx = x + 24, by = y + 78, bw = w - 48, bh = 12;
        c.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, Draw.FRAME);
        c.fill(bx, by, bx + bw, by + bh, 0xFF2A2230);
        double win = game.window;
        int m0 = bx + (int) ((game.mark() - win) * bw), m1 = bx + (int) ((game.mark() + win) * bw);
        int p0 = bx + (int) ((game.mark() - win / 3) * bw), p1 = bx + (int) ((game.mark() + win / 3) * bw);
        c.fill(Math.max(bx, m0), by, Math.min(bx + bw, m1), by + bh, 0xA0B07A2E);
        c.fill(Math.max(bx, p0), by, Math.min(bx + bw, p1), by + bh, popAge < 3 ? Draw.WHITE : 0xFFF2C14E);
        int mx = bx + (int) (game.marker() * bw);
        c.fill(mx - 1, by - 5, mx + 2, by + bh + 5, Draw.WHITE);
        // The blows so far.
        for (int i = 0; i < AnvilGame.STRIKES; i++) {
            int sx = x + w / 2 - AnvilGame.STRIKES * 7 + i * 14 + 2, sy = by + 17;
            int col = i >= hits.size() ? Draw.FRAME : switch (hits.get(i)) {
                case PERFECT -> Draw.GOOD;
                case GOOD -> Draw.WARN;
                case MISS -> Draw.BAD;
            };
            c.fill(sx, sy, sx + 9, sy + 9, col);
        }
        c.text("guide.relicforge.ui.streak", x + 24, by + 32, Draw.MUTED, game.streak());
        String form = "guide.relicforge.ui.result.form";
        int fw = c.width(form, Math.round(game.form() * 100) + "%");
        c.text(form, x + w - 24 - fw, by + 32, Draw.TEXT, Math.round(game.form() * 100) + "%");
        // What the blow was.
        if (pop != null && popAge < 18) {
            String key = "guide.relicforge.ui.hit." + pop.name().toLowerCase(java.util.Locale.ROOT);
            int col = pop == AnvilGame.Hit.PERFECT ? Draw.GOOD : pop == AnvilGame.Hit.GOOD ? Draw.WARN : Draw.BAD;
            float s = 1.5f - Math.min(0.5f, popAge / 10f);
            int kw = Math.round(c.width(key) * s);
            c.scaled(key, x + w - 8 - kw, y + 30 - Math.min(4, popAge / 3f), s, Draw.alpha(col, 1 - Math.max(0, popAge - 10) / 8.0));
        }
        boolean down = ticks - struckAt < 4;
        Draw.mouse(c, x + 6, y + 6, down);
    }
}
