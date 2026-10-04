package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.List;

/**
 * Crafting-table recipes, one after another: the ingredients drop into the grid one by one and the
 * result appears. Each recipe is three rows of three item ids ("" for an empty cell) and a result.
 */
public final class CraftGrid extends Anim {
    /** One recipe; {@code grid} is 9 ids, row by row. */
    public record Recipe(List<String> grid, Icon result, String name) {}

    private static final int EACH = 110;
    private final List<Recipe> recipes;

    public CraftGrid(List<Recipe> recipes) {
        this.recipes = List.copyOf(recipes);
    }

    public static Recipe shaped(Icon result, String name, String... cells) {
        return new Recipe(List.of(cells), result, name);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int i = (int) (t / EACH) % recipes.size();
        float into = t % EACH;
        Recipe r = recipes.get(i);
        int gx = x + w / 2 - 74, gy = y + 26;
        int filled = 0;
        for (int cell = 0; cell < 9; cell++) {
            int sx = gx + (cell % 3) * 18, sy = gy + (cell / 3) * 18;
            Draw.slot(c, sx, sy);
            String id = r.grid().get(cell);
            if (id.isEmpty()) continue;
            filled++;
            float appear = into - filled * 5;
            if (appear < 0) continue;
            int drop = (int) Math.max(0, 6 - appear);
            c.icon(Icon.of(id), sx + 1, sy + 1 - drop, 1);
        }
        boolean done = into > filled * 5 + 12;
        Draw.arrow(c, gx + 62, gy + 27, 26, done ? Draw.EMBER : Draw.FRAME, t);
        int ox = gx + 96, oy = gy + 14;
        c.fill(ox - 2, oy - 2, ox + 28, oy + 28, 0xFF8B8B8B);
        c.fill(ox, oy, ox + 26, oy + 26, 0xFF6F6F6F);
        if (done) {
            float pop = Math.min(1, (into - filled * 5 - 12) / 5f);
            float s = 1.25f + 0.25f * (1 - pop);
            int size = Math.round(16 * s);
            c.icon(r.result(), ox + 13 - size / 2, oy + 13 - size / 2, s);
            if (pop < 1) Draw.sparkle(c, ox + 24, oy + 2, 3, Draw.WHITE);
        }
        Draw.centred(c, r.name(), x + w / 2, y + 6, Draw.EMBER);
        // Which recipe of how many.
        if (recipes.size() > 1) {
            int dx = x + w / 2 - recipes.size() * 4;
            for (int k = 0; k < recipes.size(); k++) c.fill(dx + k * 8, y + h - 8, dx + k * 8 + 5, y + h - 5, k == i ? Draw.EMBER : Draw.FRAME);
        }
    }
}
