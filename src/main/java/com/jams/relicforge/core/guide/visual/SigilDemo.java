package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.Sigils;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.relic.Rarity;

/**
 * Setting a sigil (rf320): an artifact in the anvil's left slot and a Sigil Stone in the right, the level cost by the
 * stone's rank (from {@link Sigils}), and the artifact with the stone set in its socket. On the right, the Invoke
 * Sigil key fires what's set: alone for the held piece, crouching for what you wear.
 */
public final class SigilDemo extends Anim {
    private static final int EACH = 60;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int rank = (int) (t / EACH) % 5;
        float p = (t % EACH) / EACH;
        String rankId = Draw.RANKS[rank];
        // The anvil row.
        int ay = y + 26, ax = x + 8;
        c.text("guide.relicforge.ui.sigil.anvil", ax, y + 6, Draw.EMBER);
        Draw.slot(c, ax, ay);
        c.icon(Icon.artifact("blade", "iron", rankId), ax + 1, ay + 1, 1);
        Draw.plus(c, ax + 28, ay + 9, Draw.TEXT);
        Draw.slot(c, ax + 38, ay);
        if (p < 0.6f) c.icon(Icon.of("sigil_stone"), ax + 39, ay + 1, 1);
        Draw.arrow(c, ax + 62, ay + 9, 22, Draw.EMBER, t);
        Draw.slot(c, ax + 90, ay);
        if (p > 0.4f) {
            c.icon(Icon.artifact("blade", "iron", rankId).note("guide.relicforge.ui.sigil.set"), ax + 91, ay + 1, 1);
            Draw.sparkle(c, ax + 106, ay + 2, 2, Draw.rank(rank));
        }
        Draw.rankChip(c, rank, ax + 48, ay + 26);
        c.text("guide.relicforge.ui.sigil.cost", ax, ay + 42, Draw.GOOD, Sigils.anvilCost(Rarity.values()[rank]));
        c.text(Sigils.sockets(Rarity.values()[rank]) > 1 ? "guide.relicforge.ui.sigil.sockets2" : "guide.relicforge.ui.sigil.sockets1", ax, ay + 54, Draw.MUTED);
        c.tip(ax, ay + 40, 110, 24, "guide.relicforge.ui.sigil.sockets.tip");
        // The invoke key.
        int rx = x + 136;
        c.fill(rx - 6, y + 4, rx - 5, y + h - 4, Draw.FRAME);
        c.text("guide.relicforge.ui.sigil.invoke", rx, y + 6, Draw.EMBER);
        float k = (t % 80) / 80f;
        boolean down = k > 0.3f && k < 0.45f, sneak = (int) (t / 80) % 2 == 1;
        int kw = Draw.key(c, "guide.relicforge.ui.key.invoke", rx, y + 22, down);
        c.tip(rx, y + 22, kw, 15, "guide.relicforge.ui.sigil.invoke.tip");
        if (sneak) Draw.key(c, "guide.relicforge.ui.sneak", rx, y + 40, down || (k > 0.2f && k < 0.5f));
        Draw.player(c, rx + 20, y + h - 12, sneak ? 20 : 24);
        if (k > 0.45f && k < 0.8f) {
            double r = (k - 0.45) / 0.35 * 30;
            Draw.ring(c, rx + 70, y + h - 24, r, Draw.alpha(BlightArt.TEAL, 1 - (k - 0.45) / 0.35), 1);
            Draw.line(c, rx + 24, y + h - 26, rx + 70, y + h - 24, Draw.alpha(Draw.WARN, 0.8), 1);
        }
        Draw.centred(c, sneak ? "guide.relicforge.ui.sigil.worn" : "guide.relicforge.ui.sigil.held", rx + 52, y + h - 10, Draw.TEXT);
    }
}
