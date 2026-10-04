package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The six armour classes as six cards, lightest first: the chest piece of each, its name, whether
 * it's light, plated or a burden, and a full set's armour as a bar filling one card at a time.
 * The numbers are {@code ArmorClass}'s per-set scale (vanilla diamond is 20).
 */
public final class ArmourClasses extends Anim {
    private static final String[] CLASS = {"cloth", "leather", "chain", "scale", "plate", "heavy"};
    private static final String[] CHEST = {"cloth_robe", "leather_jerkin", "chain_shirt", "scale_hauberk", "plate_cuirass", "heavy_warplate"};
    private static final double[] ARMOUR = {5.5, 8.5, 12, 14, 17, 17};
    private static final int FILL = 30;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int cw = w / 3, ch = 54;
        int on = (int) (t / FILL) % CLASS.length;
        for (int i = 0; i < CLASS.length; i++) {
            int cx = x + (i % 3) * cw, cy = y + 4 + (i / 3) * (ch + 6);
            boolean lit = i == on;
            Draw.box(c, cx + 1, cy, cw - 2, ch, Draw.CARD, lit ? Draw.EMBER : Draw.FRAME);
            c.icon(Icon.artifact("chestplate", "iron", "rare", CHEST[i]), cx + 3, cy + 4, 1);
            c.text("artifact.relicforge.class." + CLASS[i], cx + 21, cy + 4, Draw.TEXT);
            String tag = i < 3 ? "light" : i < 5 ? "plated" : "burden";
            int tagColour = i < 3 ? Draw.GOOD : i < 5 ? Draw.MUTED : Draw.BAD;
            c.text("guide.relicforge.ui.class_" + tag, cx + 21, cy + 14, tagColour);
            // A full set's armour, filling on the lit card, full on those before it.
            double full = ARMOUR[i] / 20.0;
            double f = i < on ? full : lit ? full * Math.min(1, (t % FILL) / (FILL * 0.6)) : full;
            Draw.bar(c, cx + 5, cy + 28, cw - 10, 5, f, i == 5 ? 0xFFB0B8C8 : 0xFF8FA2C0);
            if (i == 5) {
                // Heavy plate: toughness on top, the armour no higher than plate's.
                c.fill(cx + 5, cy + 25, cx + 5 + (int) Math.round((cw - 10) * f), cy + 27, Draw.EMBER);
            }
            String n = ARMOUR[i] == Math.floor(ARMOUR[i]) ? String.valueOf((int) ARMOUR[i]) : String.valueOf(ARMOUR[i]);
            Draw.centred(c, "guide.relicforge.ui.armour_set", cx + cw / 2, cy + 39, lit ? Draw.TEXT : Draw.MUTED, n);
        }
    }
}
