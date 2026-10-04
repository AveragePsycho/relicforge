package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * What widens a Crude workshop's windows: carrying Forge Flux (x1.3), blaze powder for the furnace
 * (x1.25), and mastery (+1% per finished forging, up to 25%). Each lights in turn and the timing
 * window below grows with it.
 */
public final class AidsDemo extends Anim {
    private static final int EACH = 45;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int on = (int) (t / EACH) % 5; // 0 none, 1 flux, 2 +blaze, 3 +mastery, 4 hold
        int mastery = on >= 3 ? Math.min(25, (int) ((t % (EACH * 5) - EACH * 3) / 3)) : 0;
        if (on == 4) mastery = 25;
        Icon[] icons = {Icon.of("forge_flux"), Icon.of("minecraft:blaze_powder"), Icon.workpiece(0.9)};
        String[] names = {"guide.relicforge.ui.aid.flux", "guide.relicforge.ui.aid.blaze", "guide.relicforge.ui.aid.mastery"};
        String[] gains = {"=×1.3", "=×1.25", "=+" + mastery + "%"};
        int cw = (w - 12) / 3;
        for (int i = 0; i < 3; i++) {
            boolean lit = on > i;
            int cx = x + 6 + i * cw + cw / 2;
            c.fill(cx - cw / 2 + 2, y + 4, cx + cw / 2 - 2, y + 66, lit ? 0x30F2C14E : 0x14FFFFFF);
            if (lit) Draw.disc(c, cx, y + 22, 13, Draw.alpha(Draw.EMBER, 0.3));
            c.icon(icons[i], cx - 12, y + 10, 1.5f);
            Draw.centred(c, names[i], cx, y + 38, lit ? Draw.TEXT : Draw.MUTED);
            Draw.centred(c, gains[i], cx, y + 50, lit ? Draw.GOOD : 0xFF5B4A7A);
        }
        double win = 1 * (on >= 1 ? 1.3 : 1) * (on >= 2 ? 1.25 : 1) * (1 + mastery / 100.0);
        int bx = x + 10, bw = w - 20, by = y + 84, cx = x + w / 2;
        c.text("guide.relicforge.ui.window_now", bx, by - 11, Draw.MUTED, String.format("×%.2f", win));
        c.fill(bx, by, bx + bw, by + 12, 0xFF2A2230);
        int half = (int) Math.round(14 * win);
        c.fill(cx - half, by, cx + half, by + 12, 0xA0B07A2E);
        c.fill(cx - half / 3, by, cx + half / 3, by + 12, 0xFFF2C14E);
        int base = 14;
        c.fill(cx - base, by + 13, cx - base + 1, by + 17, Draw.MUTED);
        c.fill(cx + base, by + 13, cx + base + 1, by + 17, Draw.MUTED);
        Draw.centred(c, "guide.relicforge.ui.crude_window", cx, by + 19, 0xFF5B4A7A);
    }
}
