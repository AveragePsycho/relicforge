package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The Ledger's four risks (rf314, the rf294 rules): a card each with its pay and where it's offered (Blight
 * contracts, field errands, bench errands: yes, some, or never). The cards are taken one after another and the pay
 * multiplier at the bottom stacks up; at double pay a relic-paying contract pays one more relic.
 */
public final class RiskCards extends Anim {
    private static final String[] RISKS = {"no_healing", "one_life", "hunted", "rushed"};
    private static final double[] PAY = {1.4, 1.6, 1.3, 1.3};
    /** Where each is offered: 2 yes, 1 some, 0 never; rows Blight, field errands, bench errands. */
    private static final int[][] WHERE = {{2, 1, 0}, {2, 1, 0}, {2, 1, 0}, {1, 2, 2}};
    private static final String[] ROWS = {"blight", "field", "bench"};
    private static final int EACH = 45;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int taken = (int) (t / EACH) % (RISKS.length + 2);
        int labelW = 52, cw = (w - labelW - 8) / RISKS.length;
        for (int r = 0; r < ROWS.length; r++) {
            String key = "guide.relicforge.ui.risk.row." + ROWS[r];
            c.text(key, x + 4, y + 44 + r * 13, Draw.MUTED);
            c.tip(x + 2, y + 42 + r * 13, labelW, 12, key + ".tip");
        }
        double pay = 1;
        for (int i = 0; i < RISKS.length; i++) {
            int cx = x + labelW + 4 + i * cw;
            boolean on = i < taken;
            if (on) pay *= PAY[i];
            Draw.box(c, cx + 1, y + 4, cw - 4, 82, on ? 0xFF2E2216 : Draw.CARD, on ? Draw.EMBER : Draw.FRAME);
            String name = "guide.relicforge.ui.risk." + RISKS[i];
            float s = Math.min(1, (cw - 8) / (float) c.width(name));
            c.scaled(name, cx + 4, y + 8, s, on ? Draw.WHITE : Draw.TEXT);
            c.text("=×" + PAY[i], cx + 4, y + 20, on ? Draw.WARN : Draw.MUTED);
            for (int r = 0; r < ROWS.length; r++) {
                int ry = y + 44 + r * 13, mx = cx + cw / 2 - 4;
                switch (WHERE[i][r]) {
                    case 2 -> Draw.check(c, mx, ry + 1, Draw.GOOD);
                    case 1 -> Draw.disc(c, mx + 3, ry + 3, 2, Draw.WARN);
                    default -> Draw.cross(c, mx + 1, ry + 1, Draw.alpha(Draw.BAD, 0.8));
                }
            }
            c.tip(cx + 1, y + 4, cw - 4, 82, name + ".tip");
            if (on && i == taken - 1) Draw.sparkle(c, cx + cw - 8, y + 9, 2, Draw.WARN);
        }
        // The pay so far.
        int by = y + h - 30;
        c.fill(x + 2, by, x + w - 2, y + h - 2, 0x30F2C14E);
        String total = String.format(java.util.Locale.ROOT, "%.2f", pay);
        c.text("guide.relicforge.ui.risk.total", x + 8, by + 5, Draw.EMBER, total);
        c.text(pay >= 2 ? "guide.relicforge.ui.risk.extra_relic" : "guide.relicforge.ui.risk.stack", x + 8, by + 16,
                pay >= 2 ? Draw.GOOD : Draw.MUTED);
    }
}
