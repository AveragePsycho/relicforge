package com.jams.relicforge.core.seal;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Seals relic's page on its relic panel (the G key): the talisman case. Each talisman can be chosen (the next
 * release lets it out) or taken out as an item to trade or give; a talisman item you carry can be put back in. Pure:
 * the runtime (seal.SealService) says how many talisman items the bearer carries and carries out the click.
 */
public final class SealPanel {
    private SealPanel() {}

    public static final String PAGE = "seals";
    public static final String PICK = "pick_", TAKE = "take_", PUT = "put";
    private static final int MUTED = 0x8A8070, INK = 0xC04040;

    public static Page page(SealSpec spec, SealCase c, int carried) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.seals.room", c.held().size(), spec.slots(), spec.strength()), MUTED)));
        col.add(Widgets.heading(Txt.of("panel.relicforge.seals.case")));
        if (c.held().isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.seals.empty"), MUTED)));
        for (int i = 0; i < c.held().size(); i++) {
            Sealed s = c.held().get(i);
            boolean chosen = i == c.selected();
            Map<String, Object> label = Txt.of("panel.relicforge.seals.held", Txt.of("panel.relicforge.seals.kind." + s.kind()), s.name(), s.weight());
            Widget pick = Widgets.button(PICK + i, chosen ? Txt.colored(label, INK) : label, !chosen);
            if (chosen) pick = pick.with("style", "primary");
            col.add(Widgets.row(new double[] {5, 2}, pick, Widgets.button(TAKE + i, Txt.of("panel.relicforge.seals.take"), true)));
        }
        if (carried > 0) {
            col.add(Widgets.button(PUT, Txt.of("panel.relicforge.seals.put", carried), c.held().size() < spec.slots()));
        }
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.seals.trade"), MUTED)));
        return new Page(PAGE, Txt.of("panel.relicforge.seals"), Widgets.column(col));
    }
}
