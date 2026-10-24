package com.jams.relicforge.core.prism;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Prism relic's page on its relic panel (the G key): the sunlight held, the lens the light goes through (and the
 * crystals carried that could be set in as lenses), the mode new prisms take, and each prism standing (its mode to
 * turn, or to take it down). Pure: the runtime (prism.PrismService) says what's carried and standing, and carries out
 * the click.
 */
public final class PrismPanel {
    private PrismPanel() {}

    public static final String PAGE = "prism";
    public static final String LENS = "lens", SET_IN = "set_", MODE = "mode", TURN = "turn_", DOWN = "down_";
    public static final int SUN = 0xF0C850, MUTED = 0x8A8070;

    /** A prism standing: its id, its mode, how far off it is, and the ally it rides on (null if it stands alone). */
    public record Standing(int id, String mode, int away, Map<String, Object> on) {}

    /**
     * @param crystals the lenses whose crystal the bearer carries and hasn't set in yet
     * @param day      whether the sky gives light where the bearer is now
     */
    public static Page page(PrismSpec spec, PrismLight light, List<String> crystals, List<Standing> standing, boolean day) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.gauge(Txt.of("panel.relicforge.prism.light", (int) Math.floor(light.light()), spec.capacity()), light.light(), spec.capacity(), SUN));
        col.add(Widgets.text(Txt.colored(Txt.of(day ? "panel.relicforge.prism.soaking" : "panel.relicforge.prism.ration", spec.cost()), MUTED)));

        List<Map<String, Object>> lenses = new ArrayList<>();
        for (String l : PrismLight.LENSES) {
            if (!l.equals(PrismLight.CLEAR) && !light.lenses().contains(l)) continue;
            lenses.add(Widgets.option(l, Txt.of("panel.relicforge.prism.lens." + l)));
        }
        if (lenses.size() > 1) col.add(Widgets.cycle(LENS, Txt.of("panel.relicforge.prism.lenses"), lenses, light.lens(), true));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.prism.lens_does." + light.lens()), MUTED)));
        for (String l : crystals) {
            col.add(Widgets.button(SET_IN + l, Txt.of("panel.relicforge.prism.set_in", Txt.of(item(PrismLight.crystal(l))),
                    Txt.of("panel.relicforge.prism.lens." + l)), true).with("confirm", true));
        }

        if (spec.prisms() > 0) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.prism.prisms", standing.size(), spec.prisms())));
            List<Map<String, Object>> modes = new ArrayList<>();
            for (String m : PrismOptics.MODES) modes.add(Widgets.option(m, Txt.of("panel.relicforge.prism.mode." + m)));
            col.add(Widgets.choice(MODE, Txt.of("panel.relicforge.prism.new_mode"), modes, light.mode(), true));
            if (standing.isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.prism.none"), MUTED)));
            for (Standing s : standing) {
                Map<String, Object> where = s.on() != null ? Txt.of("panel.relicforge.prism.on", s.on()) : Txt.of("panel.relicforge.prism.away", s.away());
                col.add(Widgets.row(new double[] {4, 2, 1},
                        Widgets.text(where),
                        Widgets.button(TURN + s.id(), Txt.of("panel.relicforge.prism.mode." + s.mode()), true),
                        Widgets.button(DOWN + s.id(), Txt.of("panel.relicforge.prism.down"), true).with("style", "danger")));
            }
        }
        return new Page(PAGE, Txt.of("panel.relicforge.prism"), Widgets.column(col));
    }

    /** An item's name by its vanilla-style lang key ("item.minecraft.amethyst_shard"). */
    static String item(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? id : "item." + id.substring(0, colon) + "." + id.substring(colon + 1);
    }
}
