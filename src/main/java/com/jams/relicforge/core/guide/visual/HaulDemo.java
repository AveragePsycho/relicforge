package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Haul (rf295): what you pick up in the Annex glows as haul in your hotbar. Out through an exit seal it stops being
 * haul and is yours; leave any other way (or die) and it crumbles to dust. The two endings play in turn.
 */
public final class HaulDemo extends Anim {
    private static final int HALF = 140;
    private static final Icon[] LOOT = {Icon.relic("mythic"), Icon.artifact("blade", "iron", "fabled"), Icon.of("lattice_ingot"),
            Icon.of("sigil_stone"), Icon.of("blight_ichor", 6)};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, w - 4, 58);
        float t = time(partial), ph = t % (HALF * 2);
        boolean out = ph < HALF;
        float p = (ph % HALF) / HALF;
        int ground = y + 60, cx = x + w / 2;
        BlightArt.ground(c, x + 2, x + w - 2, ground, ground + 3);
        // Left: the exit seal; right: the Ward, the edge of the region.
        int sealX = x + 40, wardX = x + w - 24;
        Draw.ring(c, sealX, ground - 3, 8, BlightArt.TEAL, 1);
        Draw.centred(c, "guide.relicforge.ui.haul.exit", sealX, ground - 26, BlightArt.TEAL);
        c.tip(sealX - 20, ground - 28, 40, 30, "guide.relicforge.ui.haul.exit.tip");
        for (int yy = y + 22; yy < ground; yy += 4) c.fill(wardX, yy, wardX + 2, yy + 2, Draw.alpha(0xFFB76BFF, 0.7));
        Draw.centred(c, "guide.relicforge.ui.haul.ward", wardX - 4, y + 10, 0xFFB76BFF);
        // The player walks to one or the other.
        float walk = Math.min(1, p / 0.5f);
        int px = out ? (int) (cx - (cx - sealX) * walk) : (int) (cx + (wardX - 4 - cx) * walk);
        if (p < 0.55f) Draw.player(c, px, ground, 24);
        else Draw.sparkle(c, out ? sealX : wardX, ground - 10, 4, out ? BlightArt.TEAL : Draw.BAD);
        // The hotbar.
        int bx = cx - LOOT.length * 10, by = y + h - 40;
        boolean done = p > 0.55f;
        for (int i = 0; i < LOOT.length; i++) {
            int sx = bx + i * 20;
            if (!done) Draw.socket(c, sx, by, 18, Draw.alpha(BlightArt.TEAL, 0.6 + 0.4 * Math.sin(t * 0.2 + i)));
            else Draw.socket(c, sx, by, 18, out ? Draw.GOOD : Draw.FRAME);
            if (!done || out) c.icon(LOOT[i].note(out && done ? "" : "guide.relicforge.ui.haul.mark"), sx + 1, by + 1, 1);
            else {
                // Crumbling: dust falling out of the slot.
                float d = (p - 0.55f) / 0.45f;
                for (int k = 0; k < 4; k++) {
                    int dx = sx + 3 + (k * 37 + i * 11) % 12, dy = by + 4 + (int) (d * 10) + k * 2;
                    if (dy < by + 17) c.fill(dx, dy, dx + 2, dy + 2, Draw.alpha(0xFF8A8070, 1 - d * 0.6));
                }
            }
        }
        String verdict = !done ? "guide.relicforge.ui.haul.carrying" : out ? "guide.relicforge.ui.haul.yours" : "guide.relicforge.ui.haul.crumbles";
        Draw.centred(c, verdict, cx, y + h - 16, !done ? BlightArt.TEAL : out ? Draw.GOOD : Draw.BAD);
    }
}
