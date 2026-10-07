package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.ControlResist;

/**
 * The six attributes as the character sheet lists them: a pointer spends points one by one (each row's pips
 * fill), each row says what it feeds, and the four that shrug off crowd control carry a tag for it. Hovering a
 * row says it in full.
 */
public final class AttributeSheet extends Anim {
    private static final Attribute[] ATTRS = Attribute.values();
    private static final int[] SPEND = {0, 3, 0, 4, 1, 5, 3, 0, 2, 5};
    private static final int EACH = 22, ROW = 17, PIPS = 6;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int spent = (int) (t / EACH) % (SPEND.length + 4);
        int[] points = new int[ATTRS.length];
        for (int i = 0; i < Math.min(spent, SPEND.length); i++) points[SPEND[i]]++;
        int left = SPEND.length - Math.min(spent, SPEND.length);
        c.text("screen.relicforge.character.points", x + 4, y + 4, left > 0 ? Draw.GOOD : Draw.MUTED, String.valueOf(left));
        int top = y + 18;
        int pressing = spent < SPEND.length ? SPEND[spent] : -1;
        boolean down = (t % EACH) > EACH - 6;
        for (int i = 0; i < ATTRS.length; i++) {
            Attribute a = ATTRS[i];
            int ry = top + i * ROW;
            boolean over = c.hovering(x + 2, ry - 3, w - 4, ROW);
            if (over || i == pressing) c.fill(x + 2, ry - 3, x + w - 2, ry + ROW - 4, over ? 0x30F2C14E : 0x18FFFFFF);
            c.text("attribute.name.relicforge." + a.id(), x + 6, ry, Draw.TEXT);
            // The + button and the pips.
            int bx = x + 58;
            boolean lit = i == pressing && down;
            c.fill(bx, ry - 1, bx + 9, ry + 8, lit ? Draw.STAMINA : 0xFF3A3150);
            c.fill(bx + 2, ry + 3, bx + 7, ry + 4, lit ? 0xFF2A1A0A : Draw.TEXT);
            c.fill(bx + 4, ry + 1, bx + 5, ry + 6, lit ? 0xFF2A1A0A : Draw.TEXT);
            for (int p = 0; p < PIPS; p++) {
                int px = bx + 13 + p * 6;
                c.fill(px, ry + 1, px + 4, ry + 6, p < points[i] ? Draw.STAMINA : 0xFF2A2433);
            }
            int fx = bx + 13 + PIPS * 6 + 4;
            String feeds = "guide.relicforge.ui.attr." + a.id();
            c.text(feeds, fx, ry, Draw.MUTED);
            ControlResist.Control resists = resists(a);
            if (resists != null) {
                String tag = "guide.relicforge.ui.attr.resists." + resists.name().toLowerCase(java.util.Locale.ROOT);
                int tw = c.width(tag);
                c.fill(x + w - 8 - tw, ry - 1, x + w - 4, ry + 9, 0x40E0524D);
                c.text(tag, x + w - 6 - tw, ry, 0xFFE89090);
            }
            c.tip(x + 2, ry - 3, w - 4, ROW, "guide.relicforge.ui.attr." + a.id() + ".tip");
        }
    }

    private static ControlResist.Control resists(Attribute a) {
        for (ControlResist.Control k : ControlResist.Control.values()) if (k.attribute == a) return k;
        return null;
    }
}
