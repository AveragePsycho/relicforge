package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.emblem.EmblemRules;
import com.jams.relicforge.core.emblem.Seats;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Resonance (Emblems step 5): what an emblem lends its own members, by the grade its Attunement earned and how many
 * relics it holds, from {@link EmblemRules} itself. Beside it the medallion's ring lighting as it fills, and the lock:
 * relics inside never level again.
 */
public final class ResonanceTable extends Anim {
    private static final EmblemRules.Grade[] GRADES = {EmblemRules.Grade.S, EmblemRules.Grade.A, EmblemRules.Grade.B, EmblemRules.Grade.C, EmblemRules.Grade.D};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int members = 2 + (int) (time(partial) / 30) % (Seats.MEMBERS - 1);
        int tx = x + 4, ty = y + 4, cw = 28, rh = 14;
        c.text("guide.relicforge.ui.emblem.relics", tx, ty, Draw.MUTED);
        for (int m = EmblemRules.MIN_MEMBERS; m <= Seats.MEMBERS; m++) {
            int col = tx + 30 + (m - 2) * cw;
            Draw.centred(c, Canvas.literal(String.valueOf(m)), col + cw / 2, ty + 12, m == members ? Draw.EMBER : Draw.TEXT);
        }
        double best = EmblemRules.resonance(EmblemRules.Grade.S.perMember, Seats.MEMBERS);
        for (int r = 0; r < GRADES.length; r++) {
            int ry = ty + 24 + r * rh;
            c.text(Canvas.literal(GRADES[r].name()), tx + 8, ry + 2, Draw.TEXT);
            for (int m = EmblemRules.MIN_MEMBERS; m <= Seats.MEMBERS; m++) {
                int col = tx + 30 + (m - 2) * cw;
                double v = EmblemRules.resonance(GRADES[r].perMember, m);
                int fill = Draw.lerp(0xFF2A2018, 0xFF000000 | EmblemPurposes.COLOURS[0], v / best);
                Draw.box(c, col + 1, ry, cw - 2, rh - 2, fill, m == members ? Draw.EMBER : Draw.EDGE);
                double pc = Math.round(v * 1000) / 10.0;
                String pct = Canvas.literal(pc == Math.rint(pc) ? String.valueOf((long) pc) : String.valueOf(pc));
                Draw.centred(c, pct, col + cw / 2, ry + 2, Draw.TEXT);
            }
        }
        // The medallion, its ring as lit as this many members make it.
        int mx = x + 204, my = y + 40, rgb = EmblemRules.ringColour(EmblemPurposes.COLOURS[0], members);
        double light = EmblemRules.ringLight(members);
        for (int k = 0; k < 12; k++) {
            double a = Math.PI * 2 * k / 12 + Math.PI / 12;
            Draw.disc(c, mx + Math.cos(a) * 22, my + Math.sin(a) * 22, 2, 0xFF000000 | rgb);
        }
        if (light >= 1) Draw.ring(c, mx, my, 26, Draw.alpha(0xFF000000 | rgb, 0.4 + 0.3 * Math.sin(time(partial) / 5)), 1);
        c.icon(Icon.of("emblem"), mx - 16, my - 16, 2);
        Draw.centred(c, "guide.relicforge.ui.emblem.full", mx, my + 30, light >= 1 ? Draw.EMBER : Draw.MUTED, members);
        Draw.centred(c, "guide.relicforge.ui.emblem.locked", mx, y + h - 12, Draw.MUTED);
    }
}
