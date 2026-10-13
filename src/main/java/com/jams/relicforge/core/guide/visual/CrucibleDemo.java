package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Starving a Hegemon's core in its Crucible (rf320): three conduits pump ichor into a core. A climber cuts one
 * conduit's valve and it goes dark; a Mender comes along it to relight the valve, and is cut down. The steps are
 * spelled out along the bottom, with a Kernel Shard as the other way to keep a conduit dark.
 */
public final class CrucibleDemo extends Anim {
    private static final int PERIOD = 260;
    private static final String[] STEPS = {"fed", "cut", "mender", "kept"};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, w - 4, h - 22);
        float t = time(partial), ph = t % PERIOD;
        int step = ph < 60 ? 0 : ph < 110 ? 1 : ph < 200 ? 2 : 3;
        int cx = x + w / 2, cy = y + 46;
        int[][] ends = {{x + 16, y + 14}, {x + 16, y + 84}, {x + w - 16, y + 48}};
        boolean menderDown = step == 3 || (step == 2 && ph > 175);
        for (int i = 0; i < ends.length; i++) {
            boolean dark = i == 0 && step >= 1;
            int ex = ends[i][0], ey = ends[i][1];
            Draw.line(c, ex, ey, cx, cy, dark ? 0xFF1E1624 : BlightArt.SHEEN, 3);
            if (!dark) {
                for (int k = 0; k < 3; k++) {
                    double f = ((t * 0.012) + k / 3.0) % 1;
                    Draw.disc(c, ex + (cx - ex) * f, ey + (cy - ey) * f, 1.6, BlightArt.ICHOR);
                }
            }
            // The valve, a third of the way along.
            int vx = ex + (cx - ex) / 3, vy = ey + (cy - ey) / 3;
            Draw.disc(c, vx, vy, 4, dark ? 0xFF2A1830 : BlightArt.TEAL);
            if (dark) Draw.cross(c, vx - 2, vy - 2, Draw.BAD);
            c.tip(vx - 5, vy - 5, 10, 10, "guide.relicforge.ui.crucible.valve");
            if (i == 0) {
                if (step == 1) Draw.player(c, vx - 8, vy + 10, 16);
                if (step == 2) {
                    // The Mender crawls up the conduit from the core toward the valve; the climber meets it.
                    double f = Math.min(1, (ph - 110) / 65.0);
                    int mx = (int) (cx + (vx - cx) * f * 0.85), my = (int) (cy + (vy - cy) * f * 0.85);
                    if (!menderDown) {
                        c.fill(mx - 4, my - 3, mx + 4, my + 3, 0xFF6A4E88);
                        c.fill(mx - 2, my - 5, mx + 2, my - 3, BlightArt.TEAL);
                        c.tip(mx - 5, my - 6, 10, 10, "guide.relicforge.ui.crucible.mender");
                    } else Draw.sparkle(c, mx, my, 3, Draw.WARN);
                    Draw.player(c, vx + 4, vy + 10, 16);
                }
            }
        }
        // The core: brighter while fed by all three.
        double fed = step == 0 ? 1 : 0.55;
        Draw.disc(c, cx, cy, 13, BlightArt.CHITIN);
        Draw.ring(c, cx, cy, 13, BlightArt.SHEEN, 2);
        Draw.disc(c, cx, cy, 6 + 2 * Math.sin(t * 0.3) * fed, Draw.alpha(BlightArt.ICHOR, 0.5 + 0.5 * fed));
        c.tip(cx - 13, cy - 13, 26, 26, "guide.relicforge.ui.crucible.core");
        BlightArt.tag(c, step == 0 ? "guide.relicforge.ui.crucible.boost" : "guide.relicforge.ui.crucible.starved", cx, cy + 18,
                step == 0 ? Draw.BAD : Draw.GOOD, null);
        // A Kernel Shard: the other way to keep a conduit dark.
        c.icon(Icon.of("hegemon_kernel_shard").note("guide.relicforge.ui.crucible.shard"), x + w - 26, y + 6, 1);
        // The steps.
        int sy = y + h - 18;
        c.fill(x + 2, sy - 3, x + w - 2, y + h - 2, 0x30000000);
        int each = (w - 8) / STEPS.length;
        for (int i = 0; i < STEPS.length; i++) {
            int sx = x + 4 + i * each;
            boolean on = i == step;
            c.fill(sx, sy - 3, sx + each - 2, sy - 2, on ? Draw.EMBER : Draw.FRAME);
            String key = "guide.relicforge.ui.crucible.step." + STEPS[i];
            float s = Math.min(1, (each - 4) / (float) c.width(key));
            c.scaled(key, sx + 1, sy + 2, s, on ? Draw.WHITE : Draw.MUTED);
            c.tip(sx, sy - 3, each - 2, 16, key + ".tip");
        }
    }
}
