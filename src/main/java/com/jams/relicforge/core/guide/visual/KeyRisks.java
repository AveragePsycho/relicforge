package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.blight.annex.KeyRisk;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.GuideBook;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * A Breach Key's risks (guide pass 2026-10-27, Q4 A): a card for each of {@link KeyRisk}, its pay on it; hover one for
 * what it does, click up to {@link KeyRisk#MAX} onto the key and the pay and the region's strength stack up below, the
 * same sums the Annex uses. Until the reader clicks, a key takes risks on and sheds them by itself.
 */
public final class KeyRisks extends Anim {
    private static final int COLS = 4, CARD_H = 34, TOP = 4, EACH = 40;

    private final Set<KeyRisk> chosen = EnumSet.noneOf(KeyRisk.class);
    private boolean touched;

    private static int cardW(int w) {
        return (w - 8) / COLS;
    }

    private Set<KeyRisk> shown() {
        if (touched) return chosen;
        Set<KeyRisk> out = EnumSet.noneOf(KeyRisk.class);
        KeyRisk[] all = KeyRisk.values();
        int n = (ticks / EACH) % (KeyRisk.MAX + 2), start = (ticks / (EACH * (KeyRisk.MAX + 2))) * 3;
        for (int i = 0; i < Math.min(n, KeyRisk.MAX); i++) out.add(all[(start + i * 3) % all.length]);
        return out;
    }

    @Override
    public boolean click(int x, int y) {
        int cw = cardW(GuideBook.VISUAL_W);
        KeyRisk[] all = KeyRisk.values();
        for (int i = 0; i < all.length; i++) {
            int cx = 4 + (i % COLS) * cw, cy = TOP + (i / COLS) * (CARD_H + 4);
            if (x < cx || x >= cx + cw - 3 || y < cy || y >= cy + CARD_H) continue;
            if (!touched) chosen.clear();
            touched = true;
            if (!chosen.remove(all[i]) && chosen.size() < KeyRisk.MAX) chosen.add(all[i]);
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        Set<KeyRisk> on = shown();
        int cw = cardW(w);
        KeyRisk[] all = KeyRisk.values();
        KeyRisk over = null;
        for (int i = 0; i < all.length; i++) {
            KeyRisk r = all[i];
            int cx = x + 4 + (i % COLS) * cw, cy = y + TOP + (i / COLS) * (CARD_H + 4);
            boolean in = on.contains(r), hover = c.hovering(cx, cy, cw - 3, CARD_H);
            if (hover) over = r;
            Draw.box(c, cx, cy, cw - 3, CARD_H, in ? 0xFF2E2216 : Draw.CARD, in ? Draw.EMBER : hover ? Draw.BRASS : Draw.FRAME);
            String name = "annex.relicforge.risk." + r.key();
            float s = Math.min(1, (cw - 9) / (float) c.width(name));
            c.scaled(name, cx + 3, cy + 4, s, in ? Draw.WHITE : Draw.TEXT);
            c.text("=×" + r.pay, cx + 3, cy + 18, in ? Draw.WARN : Draw.MUTED);
            if (in) Draw.check(c, cx + cw - 14, cy + 19, Draw.GOOD);
            c.tip(cx, cy, cw - 3, CARD_H, name + ".desc");
        }
        // The key so far.
        int by = y + TOP + 2 * (CARD_H + 4) + 2;
        c.fill(x + 2, by, x + w - 2, y + h - 2, 0x30F2C14E);
        double pay = KeyRisk.pay(on);
        c.text("guide.relicforge.ui.key_risks.pay", x + 8, by + 4, Draw.EMBER, String.format(Locale.ROOT, "%.2f", pay), on.size(), KeyRisk.MAX);
        String line = over != null ? "annex.relicforge.risk." + over.key() + ".desc"
                : touched ? "guide.relicforge.ui.key_risks.stronger" : "guide.relicforge.ui.key_risks.try";
        float fit = Math.min(1, (w - 16) / (float) c.width(line));
        c.scaled(line, x + 8, by + 16, fit, over != null ? Draw.TEXT : Draw.MUTED);
    }
}
