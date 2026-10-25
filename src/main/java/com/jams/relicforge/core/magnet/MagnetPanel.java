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
    public static final String POLE = "pole", CLEAR = "clear", ATTUNE = "attune:";
    public static final int METAL_RGB = 0xC8C0B0;
    public static final int RED = 0xE05040, BLUE = 0x4070E0, MUTED = 0x8A8070;

    /** What's charged now: creatures and blocks the bearer charged, lodestones near. */
    public record Field(int creatures, int blocks, int lodestones) {}

    public static Page page(MagnetSpec spec, int pole, Field f) {
        return page(spec, pole, f, Armature.EMPTY, java.util.Map.of());
    }

    /**
     * @param armature what's attuned into the relic (polish P10)
     * @param have     per metal, how many pieces its bearer carries (an attune button for each they have)
     */
    public static Page page(MagnetSpec spec, int pole, Field f, Armature armature, Map<Armature.Metal, Integer> have) {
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
        // The armature: the metal attuned into the relic, and what more the bearer could attune.
        int slots = Armature.slots(spec);
        col.add(Widgets.heading(Txt.of("panel.relicforge.magnetism.armature", armature.metals().size(), slots)));
        for (Armature.Metal m : Armature.Metal.values()) {
            int n = armature.count(m);
            if (n > 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.magnetism.metal." + m.id(), n), METAL_RGB)));
        }
        MagnetSpec armed = armature.arm(spec);
        if (!armature.metals().isEmpty()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.magnetism.armed", Txt.number(armed.field()),
                    Txt.number(Math.round(armed.force() / spec.force() * 100)), armed.chargeSeconds()), MUTED)));
        }
        if (armature.metals().size() < slots) {
            for (Armature.Metal m : Armature.Metal.values()) {
                int carried = have.getOrDefault(m, 0);
                if (carried > 0) col.add(Widgets.button(ATTUNE + m.id(), Txt.of("panel.relicforge.magnetism.attune." + m.id(), carried), true));
            }
        }
        return new Page(PAGE, Txt.of("panel.relicforge.magnetism"), Widgets.column(col));
    }

    public static int colour(int pole) {
        return pole == MagnetRules.NORTH ? RED : pole == MagnetRules.SOUTH ? BLUE : MUTED;
    }
}
