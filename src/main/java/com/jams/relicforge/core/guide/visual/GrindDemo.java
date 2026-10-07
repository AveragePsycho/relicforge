package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.alchemy.GrindGame;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.List;

/**
 * The Mortar's game, played on the real {@link GrindGame} (rf114): the ghost circles the pestle at a steady pace
 * and the needle climbs; it tips each reagent out with the needle in its band. On the second reagent it grinds
 * wildly for a moment, and grit scatters out of the bowl.
 */
public final class GrindDemo extends Anim {
    private static final List<Double> TARGETS = List.of(0.42, 0.62, 0.5);
    private static final List<Icon> REAGENTS = List.of(Icon.of("minecraft:sugar"), Icon.of("minecraft:glowstone_dust"), Icon.of("facsimile_membrane"));
    private GrindGame game;
    private double angle, speed;
    private int rest, tipped = -10;

    public GrindDemo() {
        game = new GrindGame(TARGETS, 1.2);
    }

    @Override
    public void tick() {
        super.tick();
        if (game.done()) {
            if (++rest > 50) {
                game = new GrindGame(TARGETS, 1.2);
                rest = 0;
            }
            return;
        }
        int i = game.index();
        boolean wild = i == 1 && game.fineness() > 0.15 && game.fineness() < 0.3;
        speed = wild ? 0.95 : 0.3;
        angle += speed;
        game.grind(speed);
        if (game.fineness() >= game.target(i) + game.half * 0.2) {
            game.tip();
            tipped = ticks;
        }
        game.tick();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int cx = x + 62, cy = y + 64;
        // The bowl, the powder in it, and the pestle going round.
        Draw.disc(c, cx, cy, 40, 0xFF6A6460);
        Draw.disc(c, cx, cy, 36, 0xFFD8D2C8);
        Draw.disc(c, cx, cy, 30, 0xFFC4BCAE);
        int i = Math.min(game.index(), TARGETS.size() - 1);
        int powder = Draw.lerp(0xFF9A8F80, 0xFFF4F0E8, game.fineness());
        if (!game.done()) Draw.disc(c, cx, cy, 10 + 14 * game.fineness(), powder);
        double a = angle + speed * partial;
        int px = cx + (int) Math.round(Math.cos(a) * 18), py = cy + (int) Math.round(Math.sin(a) * 18);
        Draw.disc(c, px, py, 7, 0xFF8A7A66);
        Draw.disc(c, px - 1, py - 1, 5, 0xFFB09C82);
        if (!game.done()) {
            Draw.cursor(c, px + 3, py + 3, true);
            Draw.dashedRing(c, cx, cy, 18, 18, 0x60FFFFFF, time(partial) * 0.3f);
        }
        // Scatter flies out when it's ground wildly.
        if (speed > GrindGame.WILD && !game.done()) {
            for (int s = 0; s < 6; s++) {
                double sa = a + s * 1.05;
                double r = 30 + ((ticks * 3 + s * 7) % 16);
                c.fill(cx + (int) (Math.cos(sa) * r), cy + (int) (Math.sin(sa) * r), cx + (int) (Math.cos(sa) * r) + 2,
                        cy + (int) (Math.sin(sa) * r) + 2, 0xFFF4F0E8);
            }
            Draw.pill(c, "guide.relicforge.ui.alchemy.scatter", cx, y + 2, Draw.BAD);
        }
        // The needle against this reagent's band.
        int gx = x + 124, gy = y + 10, gh = 100;
        Draw.box(c, gx, gy, 12, gh, Draw.DEEP, Draw.FRAME);
        if (!game.done()) {
            double lo = game.target(i) - game.half, hi = game.target(i) + game.half;
            c.fill(gx, gy + gh - (int) (hi * gh), gx + 12, gy + gh - (int) (lo * gh), 0x806BE08A);
            double scorch = hi + GrindGame.SCORCH;
            c.fill(gx, gy, gx + 12, gy + gh - (int) (scorch * gh), 0x60E0524D);
            int ny = gy + gh - (int) Math.round(game.fineness() * gh);
            c.fill(gx - 3, ny - 1, gx + 15, ny + 1, Draw.WHITE);
        }
        c.scaled("guide.relicforge.ui.alchemy.fineness", gx - 2, gy + gh + 3, 0.5f, Draw.MUTED);
        // The reagents in turn, ticked as they're tipped out.
        for (int k = 0; k < TARGETS.size(); k++) {
            int rx = x + 150, ry = y + 12 + k * 26;
            Draw.slot(c, rx, ry);
            c.icon(REAGENTS.get(k), rx + 1, ry + 1, 1);
            if (k < game.index()) {
                double s = game.scoreOf(k);
                if (s >= 0.85) Draw.check(c, rx + 22, ry + 6, Draw.GOOD);
                else Draw.cross(c, rx + 22, ry + 6, Draw.WARN);
                c.scaled("=" + Math.round(s * 100) + "%", rx + 32, ry + 6, 0.6f, s >= 0.85 ? Draw.GOOD : Draw.WARN);
            } else if (k == game.index()) {
                Draw.arrow(c, rx + 20, ry + 8, 10, Draw.EMBER, time(partial));
            }
        }
        boolean tipping = ticks - tipped < 6;
        Draw.key(c, "guide.relicforge.ui.alchemy.tip", x + 150, y + 96, tipping);
        if (game.done()) Draw.pill(c, "guide.relicforge.ui.alchemy.yield", x + 200, y + 112, Draw.GOOD, Math.round(game.score() * 100) + "%");
    }
}
