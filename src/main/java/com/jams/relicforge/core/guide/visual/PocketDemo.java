package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The Sub-space Pocket's point, played out: shards that won't stack in the inventory (each a different affinity)
 * fall one by one into a violet rift and land as lines in the Pocket's ledger, where each one is a pile with a
 * count. With {@code search} on, the ledger's search box types "@fire" and only the fire piles stay.
 */
public final class PocketDemo extends Anim {
    private static final int PERIOD = 200, EACH = 22;
    private static final int VIOLET = 0xFF8A6AE0, VIOLET_LIGHT = 0xFFC8A0FF, PARCH = 0xFFE6D6B0, INK = 0xFF3A2A1A;

    /** The loose stacks: rank, affinity (as shown), how many. */
    private static final Object[][] LOOSE = {
            {"common", "=Fire", 7}, {"common", "=Ice", 3},
            {"uncommon", "=Fire", 5}, {"common", "=Zombie", 12},
            {"rare", "=Lightning", 2}, {"common", "=Fire", 9},
    };

    private final boolean search;

    public PocketDemo() {
        this(false);
    }

    public PocketDemo(boolean search) {
        this.search = search;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % PERIOD;
        int gone = Math.min(LOOSE.length, (int) (t / EACH));
        float into = (t % EACH) / EACH;

        // The inventory: six slots of shards that won't stack.
        int sx = x + 8, sy = y + 16;
        c.text("guide.relicforge.ui.pocket.inventory", sx, y + 4, Draw.MUTED);
        for (int i = 0; i < LOOSE.length; i++) {
            int cx = sx + (i % 3) * 20, cy = sy + (i / 3) * 20;
            Draw.slot(c, cx, cy);
            if (i < gone) continue;
            int ox = cx + 1, oy = cy + 1;
            if (i == gone && gone < LOOSE.length) {
                // Flying across to the rift.
                float k = into * into;
                ox = Math.round(ox + (x + 86 - ox) * k);
                oy = Math.round(oy + (y + 62 - oy) * k - 18 * (float) Math.sin(Math.PI * into));
            }
            c.iconQuiet(Icon.shard((String) LOOSE[i][0], (Integer) LOOSE[i][2]), ox, oy, 1);
        }

        // The rift: a round swirl, three arms turning into a dark eye, a soft glow around it.
        int rx = x + 94, ry = y + 70;
        float spin = time(partial) * 0.12f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(time(partial) * 0.2f);
        Draw.disc(c, rx, ry, 17, Draw.alpha(VIOLET, 0.12 + 0.08 * pulse));
        Draw.disc(c, rx, ry, 14, 0xFF1C1034);
        Draw.ring(c, rx, ry, 14, Draw.alpha(VIOLET, 0.8), 1);
        for (int arm = 0; arm < 3; arm++) {
            for (float r = 2.5f; r < 13.5f; r += 0.7f) {
                double ang = arm * Math.PI * 2 / 3 + r * 0.32 - spin;
                int px = (int) Math.round(rx + Math.cos(ang) * r), py = (int) Math.round(ry + Math.sin(ang) * r);
                int col = Draw.lerp(VIOLET_LIGHT, VIOLET, r / 13.5);
                c.fill(px - 1, py - 1, px + 1, py + 1, r < 9 ? col : Draw.alpha(col, 1.2 - r / 13.5));
            }
        }
        Draw.disc(c, rx, ry, 2.5, 0xFF0A0614);
        c.fill(rx - 1, ry - 1, rx + 1, ry + 1, Draw.alpha(0xFFFFFFFF, 0.4 + 0.4 * pulse));
        Draw.arrow(c, rx + 18, ry, 9, VIOLET, time(partial));

        // The ledger: one line per pile; same rank and affinity share a line.
        int lx = x + 126, ly = y + 6, lw = w - 132;
        c.fill(lx - 1, ly - 1, lx + lw + 1, ly + 101, Draw.BRASS_DARK);
        c.fill(lx, ly, lx + lw, ly + 100, PARCH);
        String typed = "";
        if (search) {
            // The search box, typing "@fire" once every shard has landed.
            int letters = Math.max(0, Math.min(5, (int) ((t - EACH * LOOSE.length) / 6)));
            typed = "@fire".substring(0, letters);
            c.fill(lx + 3, ly + 2, lx + lw - 3, ly + 12, 0xFFF4EAD0);
            Draw.outline(c, lx + 3, ly + 2, lw - 6, 10, 0xFF8A7A5A);
            boolean caret = ((int) (time(partial) / 8)) % 2 == 0;
            c.scaled("=" + typed + (caret ? "_" : ""), lx + 6, ly + 4, 0.75f, 0xFF6A4A9A);
        } else {
            c.text("guide.relicforge.ui.pocket.ledger", lx + 4, ly + 3, INK);
        }
        c.fill(lx + 3, ly + 13, lx + lw - 3, ly + 14, 0xFF8A7A5A);
        String[] ranks = {"common", "common", "uncommon", "common", "rare"};
        String[] affs = {"=Fire", "=Ice", "=Fire", "=Zombie",
                "=Lightning"};
        int[] counts = new int[ranks.length];
        // Fold the stacks that have landed into their lines (the last fire common joins the first line).
        int[] lineOf = {0, 1, 2, 3, 4, 0};
        int[] lit = new int[ranks.length];
        for (int i = 0; i < gone; i++) {
            counts[lineOf[i]] += (Integer) LOOSE[i][2];
            lit[lineOf[i]] = i == gone - 1 && into < 0.5f ? 1 : lit[lineOf[i]];
        }
        int row = 0;
        for (int l = 0; l < ranks.length; l++) {
            if (counts[l] == 0) continue;
            if (typed.length() == 5 && !affs[l].equals("=Fire")) continue;
            int yy = ly + 17 + row * 15;
            if (lit[l] == 1) c.fill(lx + 2, yy - 2, lx + lw - 2, yy + 11, Draw.alpha(VIOLET, 0.3));
            c.iconQuiet(Icon.shard(ranks[l], 1), lx + 3, yy - 4, 0.75f);
            String rank = Character.toUpperCase(ranks[l].charAt(0)) + ranks[l].substring(1);
            c.fill(lx + 16, yy, lx + 17, yy + 7, Draw.rank(ranks[l]) == Draw.WHITE ? 0xFF8A7A5A : Draw.rank(ranks[l]));
            c.scaled("=" + rank + "  " + affs[l].substring(1), lx + 19, yy + 1, 0.75f, INK);
            String n = "=x" + counts[l];
            c.scaled(n, lx + lw - 4 - c.width(n) * 0.75f, yy + 1, 0.75f, 0xFF6A4A9A);
            row++;
        }

        // How to open it.
        int kx = x + 8, ky = y + h - 20;
        int kw = Draw.key(c, "guide.relicforge.ui.key.pocket", kx, ky, ((int) (time(partial) / 20)) % 4 == 0);
        c.text("guide.relicforge.ui.pocket.open", kx + kw + 4, ky + 3, Draw.TEXT);
        c.tip(rx - 14, ry - 14, 28, 28, "guide.relicforge.ui.pocket.rift_tip");
    }
}
