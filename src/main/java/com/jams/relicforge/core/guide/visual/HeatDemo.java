package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.HeatGame;

/**
 * The Bellows Furnace, played by a ghost smith on the real game: it pumps to keep the needle in the
 * drifting band. Every third run it gets greedy for a moment and runs past the red line, so the
 * meltdown meter shows what that costs.
 */
public final class HeatDemo extends Anim {
    private static final double TOP = 1.2;
    private HeatGame game;
    private boolean held;
    private int run, pumpAnim, rest, lastPump = -10;

    public HeatDemo() {
        restart();
    }

    private void restart() {
        game = new HeatGame(0.2, 1.4, 0x5EED + run * 7919L);
        rest = 0;
        lastPump = -10;
    }

    @Override
    public void tick() {
        super.tick();
        if (pumpAnim > 0) pumpAnim--;
        if (game.done()) {
            if (++rest > 50) {
                run++;
                restart();
            }
            return;
        }
        int t = game.ticks();
        boolean greedy = run % 3 == 2 && t > 110 && t < 150;
        double aim = greedy ? 1.15 : game.centreAt(t + 6);
        boolean cold = game.temperature() < aim - game.half * 0.35;
        held = cold && (held ? game.air() > 0 : game.air() > 0.5);
        if (held && game.air() > 0) {
            pumpAnim = 5;
            lastPump = t;
        }
        game.squeeze(held);
        game.tick();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float time = time(partial);
        // The gauge.
        int gx = x + 22, gy = y + 10, gw = 16, gh = h - 22;
        c.fill(gx - 2, gy - 2, gx + gw + 2, gy + gh + 2, Draw.FRAME);
        for (int i = 0; i < gh; i++) {
            double tt = (gh - i) / (double) gh * TOP;
            c.fill(gx, gy + i, gx + gw, gy + i + 1, Draw.lerp(0xFF1A1420, 0xFF3A1A10, tt));
        }
        int bandTop = gy + (int) ((1 - game.high() / TOP) * gh), bandBottom = gy + (int) ((1 - game.low() / TOP) * gh);
        c.fill(gx, bandTop, gx + gw, bandBottom, game.inBand() ? 0xC0F2C14E : 0x80B07A2E);
        int melt = gy + (int) ((1 - HeatGame.MELT / TOP) * gh);
        c.fill(gx - 4, melt, gx + gw + 4, melt + 1, Draw.BAD);
        double temp = Math.min(TOP, game.temperature());
        int fillTop = gy + (int) ((1 - temp / TOP) * gh);
        c.fill(gx + 5, fillTop, gx + gw - 5, gy + gh, Draw.lerp(0xFF8A2010, 0xFFFFF2C0, temp / TOP));
        c.fill(gx - 5, fillTop - 1, gx + gw + 5, fillTop + 1, Draw.WHITE);
        // Labels on the gauge.
        c.text("guide.relicforge.ui.band", gx + gw + 7, Math.max(gy, Math.min(gy + gh - 9, (bandTop + bandBottom) / 2 - 4)), Draw.STAMINA);
        c.text("guide.relicforge.ui.melts", gx + gw + 7, melt - 10, Draw.BAD);

        // The bellows, squashed on each pump, and the fire from its nozzle.
        int bx = x + 92, by = y + 30, squash = pumpAnim * 2;
        int top = by + squash, bottom = by + 46;
        c.fill(bx, top, bx + 56, top + 5, 0xFF6B4A2B);
        c.fill(bx + 3, top + 5, bx + 53, bottom - 5, 0xFF7A2E22);
        for (int yy = top + 8; yy < bottom - 7; yy += 5) c.fill(bx + 3, yy, bx + 53, yy + 1, 0xFF4E1C16);
        c.fill(bx, bottom - 5, bx + 56, bottom, 0xFF6B4A2B);
        c.fill(bx + 56, bottom - 10, bx + 78, bottom - 7, 0xFF8C8C8C);
        c.fill(bx + 25, top - 12, bx + 30, top, 0xFF5A3A22);
        int flames = (int) (game.temperature() * 14);
        for (int i = 0; i < flames; i++) {
            double r1 = frac(Math.sin(i * 12.9898 + (int) time * 78.233) * 43758.5453);
            double r2 = frac(Math.sin(i * 39.346 + (int) time * 11.135) * 24634.6345);
            int fx = bx + 80 + (int) (r1 * 12), fy = bottom - 9 - (int) (r2 * (5 + game.temperature() * 24));
            c.fill(fx, fy, fx + 2, fy + 2, r1 < 0.5 ? Draw.EMBER : 0xFFFFE08A);
        }
        // What the ghost presses.
        boolean down = pumpAnim > 2;
        int kx = bx + 2, ky = bottom + 8;
        Draw.mouse(c, kx, ky, down);
        c.text("guide.relicforge.ui.or", kx + 16, ky + 5, Draw.MUTED);
        Draw.key(c, "guide.relicforge.ui.space", kx + 18 + c.width("guide.relicforge.ui.or"), ky + 2, down);

        // Purity, and the meltdown when it's coming.
        int mx = x + 178, mw = 62;
        c.text("guide.relicforge.ui.purity", mx, y + 12, Draw.MUTED);
        Draw.bar(c, mx, y + 23, mw, 5, game.purity(), Draw.GOOD);
        c.text("=" + Math.round(game.purity() * 100) + "%", mx, y + 31, Draw.TEXT);
        if (game.meltdown() > 0) {
            boolean flash = (ticks / 3) % 2 == 0;
            c.text("guide.relicforge.ui.melting", mx, y + 48, flash ? Draw.BAD : 0xFFFF9080);
            Draw.bar(c, mx, y + 59, mw, 5, game.meltdown(), Draw.BAD);
        }
        Draw.bar(c, mx, y + h - 14, mw, 3, game.progress(), Draw.MUTED);
        if (game.done()) {
            Draw.pill(c, game.disaster() ? "guide.relicforge.ui.meltdown" : "guide.relicforge.ui.result.purity",
                    x + w / 2 + 20, y + h - 30, game.disaster() ? Draw.BAD : Draw.GOOD, Math.round(game.purity() * 100) + "%");
        }
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }
}
