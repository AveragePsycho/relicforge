package com.jams.relicforge.core.magnet;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Magnetism relic's page on its relic panel (the G key): your own pole (what fields do to you, worn as charged
 * armour), what you've charged and the lodestones near, and the field's numbers. Pure: the runtime
 * (magnet.MagnetService) counts what's charged and carries out the click.
 */
public final class MagnetPanel {
    private MagnetPanel() {}

    public static final String PAGE = "magnetism";
    public static final String POLE = "pole", CLEAR = "clear";
    public static final int RED = 0xE05040, BLUE = 0x4070E0, MUTED = 0x8A8070;

    /** What's charged now: creatures and blocks the bearer charged, lodestones near. */
    public record Field(int creatures, int blocks, int lodestones) {}

    public static Page page(MagnetSpec spec, int pole, Field f) {
        List<Widget> col = new ArrayList<>();
        List<Map<String, Object>> poles = new ArrayList<>();
        for (int p : new int[] {MagnetRules.NONE, MagnetRules.NORTH, MagnetRules.SOUTH}) {
            Map<String, Object> t = Txt.of("panel.relicforge.magnetism.pole." + MagnetRules.name(p));
            poles.add(Widgets.option(MagnetRules.name(p), p == MagnetRules.NONE ? t : Txt.colored(t, colour(p))));
        }
        col.add(Widgets.choice(POLE, Txt.of("panel.relicforge.magnetism.yours"), poles, MagnetRules.name(pole), true));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.magnetism.yours_does." + MagnetRules.name(pole)), MUTED)));
        col.add(Widgets.heading(Txt.of("panel.relicforge.magnetism.field")));
        col.add(Widgets.text(Txt.of("panel.relicforge.magnetism.charged", f.creatures(), f.blocks())));
        if (spec.blocks()) col.add(Widgets.text(Txt.of("panel.relicforge.magnetism.lodestones", f.lodestones(), MagnetSpec.LODESTONE_REACH)));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.magnetism.numbers", Txt.number(spec.field()), spec.chargeSeconds()), MUTED)));
        if (f.creatures() + f.blocks() > 0) col.add(Widgets.button(CLEAR, Txt.of("panel.relicforge.magnetism.clear"), true).with("confirm", true));
        return new Page(PAGE, Txt.of("panel.relicforge.magnetism"), Widgets.column(col));
    }

    public static int colour(int pole) {
        return pole == MagnetRules.NORTH ? RED : pole == MagnetRules.SOUTH ? BLUE : MUTED;
    }
}
