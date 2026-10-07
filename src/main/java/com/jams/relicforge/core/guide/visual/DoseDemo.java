package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Array doses (rf114): a splash flask set in a carved face as its focus, its doses shown beside it. Creatures walk
 * into the ward one after another; each firing touches one with the brew and spends a dose, and the last dose
 * leaves the socket empty, the flask shattered.
 */
public final class DoseDemo extends Anim {
    private static final int DOSES = Brewing.DOSES[1];
    private static final int WALK = 44, HIT = 26, EACH = WALK + HIT, SET = 24, ROUND = SET + DOSES * EACH + 40;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % ROUND;
        int ground = y + h - 12;
        c.fill(x, ground, x + w, ground + 2, 0xFF4A4038);
        int bx = x + 24, bs = 30;
        for (int k = 0; k < 3; k++) {
            int top = ground - bs * (k + 1);
            c.fill(bx, top, bx + bs, top + bs, k == 1 ? 0xFF7A7672 : 0xFF6A6662);
            Draw.outline(c, bx, top, bs, bs, 0xFF4E4A46);
        }
        int fx = bx + bs, fy = ground - bs * 2;
        int round = (int) Math.max(-1, Math.floor((t - SET) / EACH));
        float into = t - SET - round * EACH;
        int spent = Math.max(0, Math.min(DOSES, round + (into >= WALK ? 1 : 0)));
        if (t < SET) spent = 0;
        boolean empty = spent >= DOSES;
        // The flask in the socket, and its doses.
        float drop = Math.min(1, t / SET);
        if (!empty) c.icon(Icon.brew(AlchemyArt.SAMPLE_ROT, false), fx - 8, (int) (y + 2 + (fy + 4 - y - 2) * drop * drop), 1);
        else if (into - WALK < 20 && round == DOSES - 1) {
            float k = (into - WALK) / 20f;
            for (int g = 0; g < 6; g++) c.fill(fx + g * 2 - 4, fy + 12 + (int) (k * k * 24) - g, fx + g * 2 - 2, fy + 14 + (int) (k * k * 24) - g,
                    Draw.alpha(0xFFBFE0F0, 1 - k));
        }
        for (int d = 0; d < DOSES; d++) {
            int px = fx + 4 + d * 6, py = fy - 8;
            c.fill(px, py, px + 4, py + 4, d < DOSES - spent ? AlchemyArt.ROT : 0xFF2C2A28);
        }
        AlchemyArt.small(c, "guide.relicforge.ui.alchemy.doses", fx + 4 + DOSES * 3, fy - 17, 0.55f, Draw.MUTED, DOSES - spent);
        if (empty && round >= DOSES - 1) AlchemyArt.small(c, "guide.relicforge.ui.alchemy.socket_empty", fx + 20, fy + 34, 0.55f, Draw.MUTED);
        // The ward.
        int wardR = 56;
        Draw.dashedRing(c, fx, ground - 14, wardR, 14, 0x70E8D25A, time(partial) * 0.05f);
        // A creature walks in; the dose touches it and it slows, tinted.
        if (round >= 0 && round < DOSES) {
            double cx = x + w - 10 - Math.min(into, WALK) / WALK * (x + w - 10 - (fx + wardR - 8));
            float hit = into - WALK;
            if (hit >= 0) cx += Math.min(1, hit / HIT) * 6;
            AlchemyArt.creature(c, (int) cx, ground, AlchemyArt.ROT, hit >= 0 ? 0.65 : 0);
            if (hit >= 0 && hit < HIT) {
                float k = hit / HIT;
                if (hit < 6) Draw.line(c, fx + 2, fy + 14, (int) cx - 2, ground - 20, Draw.alpha(AlchemyArt.ROT, 1 - hit / 6), 2);
                AlchemyArt.mist(c, (int) cx, ground - 20, AlchemyArt.ROT, k, 12);
            }
        }
    }
}
