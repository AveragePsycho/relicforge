package com.jams.relicforge.core.mind;

import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A Mindlink relic's page on its relic panel (the G key): the web, each link with how strong it has grown and what it
 * carries (sight, pain, strength, each switched on its own), and a button that cuts it. Pure.
 */
public final class MindlinkPanel {
    private MindlinkPanel() {}

    public static final String PAGE = "mindlink";
    public static final String UNLINK = "unlink:";
    public static final List<String> CHANNELS = List.of("sight", "pain", "strength");
    public static final int MIND_RGB = 0xC08CFF, NEAR_RGB = 0xE6DAF5, MUTED = 0x8A8070;

    /** @param near ids of linked minds within reach now */
    public static Page page(Web web, MindlinkSpec spec, Set<String> near) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.gauge(Txt.of("panel.relicforge.mindlink.links", web.size(), spec.links()), web.size(), spec.links(), MIND_RGB));
        if (web.size() == 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.mindlink.empty"), MUTED)));
        for (int i = 0; i < web.size(); i++) {
            Web.Link k = web.links().get(i);
            boolean here = near.contains(k.id());
            col.add(Widgets.heading(Txt.colored(Txt.of(here ? "panel.relicforge.mindlink.link" : "panel.relicforge.mindlink.link_far",
                    Txt.lit(k.name()), SignatureText.percent(k.strengthShare())), here ? NEAR_RGB : MUTED)));
            List<Widget> row = new ArrayList<>();
            for (String c : CHANNELS) {
                boolean allowed = !c.equals("sight") || spec.sight();
                row.add(Widgets.toggle(c + ":" + i, Txt.of("panel.relicforge.mindlink.channel." + c), allowed && k.carries(c), allowed));
            }
            row.add(Widgets.button(UNLINK + i, Txt.of("panel.relicforge.mindlink.unlink"), true).with("confirm", true));
            col.add(Widgets.row(row.toArray(new Widget[0])));
        }
        if (spec.oneMind()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.mindlink.one_mind", SignatureText.amount(spec.oneMindTicks() / 20.0)), MIND_RGB)));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.mindlink"), Widgets.column(col));
    }

    public static Web apply(Web web, PanelAction action) {
        String w = action.widget();
        try {
            if (w.startsWith(UNLINK)) return web.without(Integer.parseInt(w.substring(UNLINK.length())));
            int colon = w.indexOf(':');
            if (colon > 0 && CHANNELS.contains(w.substring(0, colon))) {
                return web.tuned(Integer.parseInt(w.substring(colon + 1)), w.substring(0, colon), Boolean.parseBoolean(action.value()));
            }
        } catch (NumberFormatException e) {
            return web;
        }
        return web;
    }
}
