package com.jams.relicforge.core.cultivate;

import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Cultivation relic's page on its relic panel (the G key): the realm and the qi gathered toward the next, the three
 * paths, what the realm gives the body, and the techniques (known ones readied with a button, the rest shown at the
 * realm they open). Pure.
 */
public final class CultivationPanel {
    private CultivationPanel() {}

    public static final String PAGE = "cultivation";
    public static final String PATH = "path:", TECH = "tech:";
    public static final int QI_RGB = 0x7FD8C8, REALM_RGB = 0xE8D27A, MUTED = 0x7C8A86, LOCKED = 0x5A6462;

    /** @param tribulating whether a tribulation is under way */
    public static Page page(Cultivation c, CultivateSpec spec, boolean tribulating) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.colored(c.ascended() ? Txt.of("panel.relicforge.cultivation.ascended")
                : Txt.of("panel.relicforge.cultivation.realm_line", realmName(c.realm()), c.realm(), spec.cap()), REALM_RGB)));
        if (!c.ascended()) {
            col.add(Widgets.gauge(Txt.of("panel.relicforge.cultivation.qi", (int) c.qi(), c.need()), c.qi(), c.need(), QI_RGB));
            if (tribulating) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.cultivation.tribulating"), REALM_RGB)));
            else if (c.ready(spec)) col.add(Widgets.text(Txt.colored(Txt.of(c.ascending(spec)
                    ? "panel.relicforge.cultivation.ascend_ready" : "panel.relicforge.cultivation.ready"), REALM_RGB)));
            else if (c.realm() >= spec.cap() && !c.ascending(spec)) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.cultivation.peak"), MUTED)));
        }

        col.add(Widgets.heading(Txt.of("panel.relicforge.cultivation.paths")));
        List<Widget> paths = new ArrayList<>();
        for (CultivatePath p : CultivatePath.values()) {
            boolean on = p.id().equals(c.path());
            paths.add(Widgets.button(PATH + p.id(), Txt.of(on ? "panel.relicforge.cultivation.path_on" : "panel.relicforge.cultivation.path",
                    Txt.of("panel.relicforge.cultivation.path." + p.id())), !on));
        }
        col.add(Widgets.row(paths.toArray(new Widget[0])));
        if (c.walked() != null) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.cultivation.path_line." + c.path()), MUTED)));
        else col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.cultivation.no_path"), MUTED)));
        if (!c.path().isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.cultivation.path_cost"), LOCKED)));

        Cultivation.Gains g = c.gains(spec);
        if (c.realm() > 0) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.cultivation.gains")));
            col.add(Widgets.text(Txt.of("panel.relicforge.cultivation.gain.health", Txt.number(g.health() / 2))));
            if (g.armor() > 0) col.add(Widgets.text(Txt.of("panel.relicforge.cultivation.gain.armor", Txt.number(g.armor()), Txt.number(g.toughness()))));
            col.add(Widgets.text(Txt.of("panel.relicforge.cultivation.gain.blows", SignatureText.percent(g.damage()))));
            if (g.swing() > 0) col.add(Widgets.text(Txt.of("panel.relicforge.cultivation.gain.swing", SignatureText.percent(g.swing()))));
            col.add(Widgets.text(Txt.of("panel.relicforge.cultivation.gain.speed", SignatureText.percent(g.speed()))));
            col.add(Widgets.text(Txt.of("panel.relicforge.cultivation.gain.technique", SignatureText.percent(g.technique()))));
        }

        col.add(Widgets.heading(Txt.of("panel.relicforge.cultivation.techniques")));
        for (Technique t : Technique.values()) {
            if (t.realm > spec.cap()) continue;
            boolean known = t.opens(c.realm(), c.walked());
            boolean readied = t.id().equals(c.readied());
            boolean otherPath = t.path != null && c.walked() != null && t.path != c.walked();
            if (otherPath) continue;
            Map<String, Object> name = Txt.of("panel.relicforge.cultivation.tech." + t.id());
            Map<String, Object> line = known ? Txt.of(readied ? "panel.relicforge.cultivation.tech_readied" : "panel.relicforge.cultivation.tech_known",
                    name, Txt.of("panel.relicforge.cultivation.does." + t.id()))
                    : t.path == null ? Txt.of("panel.relicforge.cultivation.tech_locked", name, t.realm)
                    : Txt.of("panel.relicforge.cultivation.tech_locked_path", name, t.realm, Txt.of("panel.relicforge.cultivation.path." + t.path.id()));
            int rgb = readied ? QI_RGB : known ? 0xD8E4E0 : LOCKED;
            if (known) col.add(Widgets.row(new double[] {4, 1}, Widgets.text(Txt.colored(line, rgb)),
                    Widgets.button(TECH + t.id(), Txt.of("panel.relicforge.cultivation.ready_tech"), !readied)));
            else col.add(Widgets.text(Txt.colored(line, rgb)));
        }
        if (spec.tier() < 2) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.cultivation.rank." + spec.tier()), LOCKED)));
        return new Page(PAGE, Txt.of("panel.relicforge.cultivation"), Widgets.column(col));
    }

    public static Map<String, Object> realmName(int realm) {
        return Txt.of("panel.relicforge.cultivation.realm." + realm);
    }

    public static Cultivation apply(Cultivation c, CultivateSpec spec, PanelAction action) {
        String w = action.widget();
        if (w.startsWith(PATH)) return c.withPath(CultivatePath.byId(w.substring(PATH.length())));
        if (w.startsWith(TECH)) {
            Technique t = Technique.byId(w.substring(TECH.length()));
            return t != null && t.opens(c.realm(), c.walked()) ? c.withReadied(t) : c;
        }
        return c;
    }
}
