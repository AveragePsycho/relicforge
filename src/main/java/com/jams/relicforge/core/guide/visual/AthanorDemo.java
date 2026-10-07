package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.alchemy.Base;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.alchemy.SampleBrews;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Map;

/**
 * Loading the Athanor (rf114): reagents drop into its slots one at a time with a base and bottles, and the preview
 * beside them fills in as each one adds its aspects: the brew's name, its effects, and how toxic it is. Then
 * Begin, and the brew vessel comes out.
 */
public final class AthanorDemo extends Anim {
    private static final List<Icon> REAGENTS = List.of(Icon.shard("uncommon", 1), Icon.of("minecraft:sugar"), Icon.of("minecraft:lapis_lazuli"),
            Icon.of("minecraft:glowstone_dust"), Icon.of("facsimile_membrane"));
    private static final Brew BREW = SampleBrews.make(Form.DRAUGHT, Rarity.RARE, Base.HONEY, List.of("lightning"),
            Map.of("quicken", 3.0, "mana", 3.0, "keen", 2.5));
    private static final int EACH = 16, BEGIN = 30 + REAGENTS.size() * EACH + 30, ROUND = BEGIN + 50;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % ROUND;
        int sx = x + 6, sy = y + 18;
        Draw.box(c, sx - 3, sy - 14, 118, 102, Draw.CARD, Draw.FRAME);
        c.scaled("block.relicforge.athanor", sx, sy - 11, 0.7f, Draw.EMBER);
        // Base and bottles first, then the reagents one by one.
        int loaded = (int) Math.max(0, Math.min(REAGENTS.size(), (t - 30) / EACH + 1));
        for (int i = 0; i < 10; i++) {
            int px = sx + (i % 5) * 20, py = sy + (i / 5) * 20;
            Draw.slot(c, px, py);
            if (i == 9 && t > 6) c.icon(Icon.of("minecraft:honey_bottle"), px + 1, py + 1, 1);
            else if (i < loaded) {
                float into = t - 30 - i * EACH;
                int drop = (int) Math.max(0, 6 - into);
                c.icon(REAGENTS.get(i), px + 1, py + 1 - drop, 1);
            }
        }
        AlchemyArt.small(c, "guide.relicforge.ui.alchemy.base", sx + 89, sy + 41, 0.5f, Draw.MUTED);
        Draw.slot(c, sx, sy + 52);
        if (t > 14) c.icon(Icon.of("minecraft:glass_bottle", 3), sx + 1, sy + 53, 1);
        AlchemyArt.small(c, "guide.relicforge.ui.alchemy.bottles", sx + 9, sy + 71, 0.5f, Draw.MUTED);
        // Begin, then the vessel.
        boolean begun = t >= BEGIN;
        int bx = sx + 30, by = sy + 54;
        Draw.box(c, bx, by, 40, 13, begun && t < BEGIN + 6 ? 0xFF6B4A1E : 0xFF3A3150, Draw.EMBER);
        AlchemyArt.small(c, "guide.relicforge.ui.alchemy.begin", bx + 20, by + 3, 0.7f, Draw.TEXT);
        if (t > BEGIN - 14 && t < BEGIN + 4) Draw.cursor(c, bx + 24, by + 8, t >= BEGIN);
        Draw.slot(c, sx + 80, sy + 52);
        if (begun) {
            float pop = Math.min(1, (t - BEGIN) / 6f);
            float s = 1 + 0.3f * (1 - pop);
            c.icon(Icon.of("brew_vessel"), sx + 89 - Math.round(8 * s), sy + 61 - Math.round(8 * s), s);
            if (pop < 1) Draw.sparkle(c, sx + 96, sy + 54, 3, Draw.WHITE);
        }
        // The preview: what this would brew, as it stands.
        int px = x + 128, py = y + 4;
        Draw.box(c, px, py, 114, 114, Draw.DEEP, Draw.FRAME);
        c.scaled("guide.relicforge.ui.alchemy.preview", px + 4, py + 3, 0.6f, Draw.MUTED);
        int shown = Math.min(BREW.effects().size(), loaded <= 1 ? 0 : loaded - 1);
        if (shown > 0) {
            c.icon(Icon.brew(AlchemyArt.SAMPLE_QUICK, false), px + 4, py + 12, 1);
            c.scaled("=" + BREW.name(), px + 22, py + 14, 0.5f, Draw.rank(BREW.rarity().ordinal()));
            c.scaled("rarity.relicforge." + BREW.rarity().id(), px + 22, py + 21, 0.5f, Draw.MUTED);
        }
        double most = 0;
        for (BrewEffect e : BREW.effects()) most = Math.max(most, Math.abs(e.value()));
        for (int i = 0; i < shown; i++) {
            BrewEffect e = BREW.effects().get(i);
            int ly = py + 34 + i * 14;
            c.scaled("=" + Brewing.noun(e.aspect()), px + 4, ly, 0.6f, Draw.TEXT);
            float grow = Math.min(1, (t - 30 - (i + 1) * EACH - EACH) / 10f);
            Draw.bar(c, px + 4, ly + 7, 104, 3, Math.max(0, grow) * Math.abs(e.value()) / most, BREW.effects().get(i).aspect().equals("mana") ? Draw.MANA : Draw.WARN);
        }
        if (shown > 0) {
            int ty = py + 34 + BREW.effects().size() * 14 + 4;
            c.scaled("guide.relicforge.ui.alchemy.toxicity", px + 4, ty, 0.6f, 0xFF9ACD5A);
            Draw.bar(c, px + 4, ty + 7, 104, 3, Math.min(1, BREW.toxicity() / Brewing.MAX_TOXICITY) * shown / (double) BREW.effects().size(), 0xFF7CA040);
        } else {
            AlchemyArt.small(c, "guide.relicforge.ui.alchemy.add_reagents", px + 57, py + 54, 0.6f, Draw.MUTED);
        }
    }
}
