package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.emblem.AttunementGame;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.List;

/**
 * Attunement played by a steady hand (Emblems step 5), with the minigame's own rules ({@link AttunementGame}): each
 * relic rides a ring round the blank; a strike as its notch passes the top counts a step, three steps bind it, and a
 * bound ring fades unless struck again now and then. The bind is made when every ring is bound at once.
 */
public final class AttunementDemo extends Anim {
    private static final int[] RANKS = {0, 2, 1, 3};
    private AttunementGame game;
    private final int[] last = new int[RANKS.length], flash = new int[RANKS.length];
    private int strikeFlash, rest, round;

    public AttunementDemo() {
        reset();
    }

    private void reset() {
        List<AttunementGame.Ring> rings = new ArrayList<>();
        for (int r : RANKS) rings.add(new AttunementGame.Ring(r, null));
        game = new AttunementGame(rings, null, 1.3, 4100 + round++);
        java.util.Arrays.fill(last, -1000);
    }

    @Override
    public void tick() {
        super.tick();
        for (int i = 0; i < flash.length; i++) if (flash[i] > 0) flash[i]--;
        if (strikeFlash > 0) strikeFlash--;
        if (game.done()) {
            if (++rest > 60) {
                rest = 0;
                reset();
            }
            return;
        }
        // Strike as a notch comes nearest the top, at most once a pass per ring.
        boolean go = false;
        for (int i = 0; i < game.rings(); i++) {
            double now = Math.abs(game.angle(i)), next = Math.abs(game.angleAt(i, 1));
            if (game.open(i) && now <= next && game.ticks() - last[i] > 20) go = true;
        }
        if (go) {
            strikeFlash = 4;
            for (int i : game.strike()) {
                last[i] = game.ticks();
                flash[i] = 6;
            }
        }
        game.tick();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int cx = x + 62, cy = y + 64;
        Draw.line(c, cx, cy - 12, cx, cy - 58, strikeFlash > 0 ? 0xFFFFE6A0 : 0x50FFE6A0, 1);
        for (int i = 0; i < game.rings(); i++) {
            double r = 20 + i * 11;
            int colour = Draw.rank(RANKS[i]);
            boolean bound = game.bound(i);
            double phase = game.phase(i);
            Draw.ring(c, cx, cy, r, bound ? Draw.lerp(Draw.alpha(colour, 0.35), colour, phase) : Draw.alpha(colour, 0.25), bound ? 2 : 1);
            double win = Math.toRadians(game.window(i));
            for (double a = -win; a <= win; a += 0.06) {
                c.fill((int) Math.round(cx + Math.sin(a) * r), (int) Math.round(cy - Math.cos(a) * r),
                        (int) Math.round(cx + Math.sin(a) * r) + 1, (int) Math.round(cy - Math.cos(a) * r) + 1, game.open(i) ? Draw.GOOD : Draw.alpha(Draw.GOOD, 0.4));
            }
            double a = Math.toRadians(game.angleAt(i, partial));
            int nx = (int) Math.round(cx + Math.sin(a) * r), ny = (int) Math.round(cy - Math.cos(a) * r);
            Draw.disc(c, nx, ny, 3, flash[i] > 0 ? Draw.WHITE : colour);
            // Its steps down the right.
            int sx = x + 132, sy = y + 8 + i * 16;
            c.icon(Icon.relic(Draw.RANKS[RANKS[i]]), sx, sy - 3, 0.75f);
            for (int s = 0; s < AttunementGame.STEPS; s++) {
                c.fill(sx + 16 + s * 9, sy, sx + 23 + s * 9, sy + 6, s < game.steps(i) ? (bound ? Draw.GOOD : Draw.WARN) : Draw.TRACK);
            }
            if (bound) Draw.bar(c, sx + 46, sy + 1, 30, 4, phase, phase < 0.3 ? Draw.BAD : Draw.GOOD);
        }
        c.icon(Icon.of(game.done() && game.sealed() ? "emblem" : "emblem_blank"), cx - 8, cy - 8, 1);
        Draw.bar(c, x + 132, y + 76, 100, 4, 1 - game.progress(), game.progress() > 0.8 ? Draw.BAD : Draw.WARN);
        String state = game.done() ? (game.sealed() ? "guide.relicforge.ui.emblem.attuned" : "guide.relicforge.ui.emblem.slipped") : "guide.relicforge.ui.emblem.strike";
        c.text(state, x + 132, y + 86, game.done() ? (game.sealed() ? Draw.GOOD : Draw.BAD) : Draw.TEXT,
                game.done() && game.sealed() && game.grade() != null ? game.grade().name() : "");
        Draw.key(c, "=Space", x + 132, y + 102, strikeFlash > 0);
        Draw.mouse(c, x + 172, y + 100, strikeFlash > 0);
    }
}
