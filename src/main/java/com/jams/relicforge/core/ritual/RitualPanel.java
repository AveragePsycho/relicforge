package com.jams.relicforge.core.ritual;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Ritualist relic's page on its relic panel (the G key): the circle (where, and the candles lit in it), the grimoire
 * (each page with its time, candles and offerings, the ritual chosen for the next performance, a button that copies a
 * page into a nearby Crew-mate's grimoire) and, for the great rite, the land it makes. Pure.
 */
public final class RitualPanel {
    private RitualPanel() {}

    public static final String PAGE = "ritual";
    public static final String CHOSEN = "chosen", SHARE = "share:", BIOME = "biome";
    public static final int CANDLE_RGB = 0xF2C46A, MUTED = 0x8A8070, PAGE_RGB = 0xE9DFC9;

    /** What the player asked for: a new grimoire, and a page to copy to a Crew-mate (or null). */
    public record Result(Grimoire after, Ritual shared) {}

    /**
     * @param candles lit candles in the drawer's circle now, or -1 with no circle drawn
     * @param mates   whether a Crew-mate with a grimoire stands near (pages can be shared)
     */
    public static Page page(Grimoire g, RitualSpec spec, Rarity rarity, int candles, boolean mates) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.text(Txt.colored(candles < 0 ? Txt.of("panel.relicforge.ritual.no_circle")
                : Txt.of("panel.relicforge.ritual.circle", candles), candles < 0 ? MUTED : CANDLE_RGB)));
        List<Map<String, Object>> options = new ArrayList<>();
        for (String id : g.pages()) options.add(Widgets.option(id, name(Ritual.byId(id))));
        if (!options.isEmpty()) col.add(Widgets.choice(CHOSEN, Txt.of("panel.relicforge.ritual.chosen"), options, g.chosen(), true));

        col.add(Widgets.heading(Txt.of("panel.relicforge.ritual.grimoire", g.pages().size(), g.performed())));
        for (Ritual r : Ritual.within(rarity)) {
            if (!g.knows(r)) {
                int need = Math.max(0, Grimoire.PAGE_AT.getOrDefault(r.tier(), 0) - g.performed());
                col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.ritual.missing", name(r), need), MUTED)));
                continue;
            }
            List<Object> offer = new ArrayList<>();
            for (String item : r.offerings().keySet()) offer.add(Txt.of("item." + item.replace(':', '.')));
            while (offer.size() < 4) offer.add(Txt.lit(""));
            col.add(Widgets.row(new double[] {2.6, 1},
                    Widgets.text(Txt.colored(Txt.of("panel.relicforge.ritual.page", name(r), Txt.of("panel.relicforge.ritual.window." + r.window().id()),
                            r.candles()), PAGE_RGB)),
                    Widgets.button(SHARE + r.id(), Txt.of("panel.relicforge.ritual.share"), mates)));
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.ritual.offerings", offer.get(0), offer.get(1), offer.get(2), offer.get(3)), MUTED)));
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.ritual.does." + r.id()), MUTED)));
        }
        if (g.knows(Ritual.GREAT_RITE)) {
            List<Map<String, Object>> lands = new ArrayList<>();
            for (String b : Grimoire.BIOMES) lands.add(Widgets.option(b, Txt.of("biome." + b.replace(':', '.'))));
            col.add(Widgets.cycle(BIOME, Txt.of("panel.relicforge.ritual.biome"), lands, g.biome(), true));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.ritual"), Widgets.column(col));
    }

    public static Result apply(Grimoire g, PanelAction action) {
        String w = action.widget();
        if (w.equals(CHOSEN)) return new Result(g.choosing(action.value()), null);
        if (w.equals(BIOME) && Grimoire.BIOMES.contains(action.value())) return new Result(g.landing(action.value()), null);
        if (w.startsWith(SHARE)) {
            Ritual r = Ritual.byId(w.substring(SHARE.length()));
            return new Result(g, r != null && g.knows(r) ? r : null);
        }
        return new Result(g, null);
    }

    public static Map<String, Object> name(Ritual r) {
        return Txt.of("panel.relicforge.ritual.name." + r.id());
    }
}
