package com.jams.relicforge.core.ravenous;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Ravenous Edge's page on its relic panel (the G key): its evolution tree, one line per diet (what it has eaten, the
 * branch that grows from it and how far), the fused pair (Fabled up, chosen here among grown branches) and its final
 * form (Mythic). Pure.
 */
public final class RavenousPanel {
    private RavenousPanel() {}

    public static final String PAGE = "ravenous";
    public static final String FUSE = "fuse", NONE = "none";
    public static final int MAW_RGB = 0xC23B3B, GROWN_RGB = 0xE8C9C9, MUTED = 0x8A8070, FORM_RGB = 0xFF8A5C;

    /** @param baneName the boss its bane is named for, as text (null before it has one) */
    public static Page page(Hunger h, RavenousSpec spec, Map<String, Object> baneName) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.gauge(Txt.of("panel.relicforge.ravenous.branches", h.open().size(), spec.branches()), h.open().size(), spec.branches(), MAW_RGB));
        if (spec.finalForm()) {
            if (!h.form().isEmpty()) {
                col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.ravenous.form", Txt.of("panel.relicforge.ravenous.form." + h.form())), FORM_RGB)));
            } else {
                col.add(Widgets.gauge(Txt.of("panel.relicforge.ravenous.to_form", Math.max(0, spec.finalMeals() - h.total())), h.total(), spec.finalMeals(), FORM_RGB));
            }
        }
        // Polish P10: the belly, which the gorge press (sneak-cast) spends once it holds enough.
        col.add(Widgets.gauge(Txt.of(h.canGorge() ? "panel.relicforge.ravenous.belly_full" : "panel.relicforge.ravenous.belly", h.belly(), Hunger.GORGE_MEALS),
                h.belly(), Hunger.BELLY_MAX, h.canGorge() ? FORM_RGB : MAW_RGB));
        col.add(Widgets.heading(Txt.of("panel.relicforge.ravenous.tree", h.total())));
        for (Diet d : Diet.values()) {
            int lv = h.level(d, spec.feed());
            Map<String, Object> branch = branchName(d, baneName);
            Map<String, Object> line;
            if (lv > 0) {
                int next = h.toNext(d, spec.feed());
                line = next > 0 ? Txt.of("panel.relicforge.ravenous.grown", dietName(d), branch, lv, next)
                        : Txt.of("panel.relicforge.ravenous.grown_top", dietName(d), branch, lv);
            } else if (h.open().size() >= spec.branches()) {
                line = Txt.of("panel.relicforge.ravenous.closed", dietName(d), h.eaten(d));
            } else {
                line = Txt.of("panel.relicforge.ravenous.growing", dietName(d), h.eaten(d), h.toNext(d, spec.feed()), branch);
            }
            col.add(Widgets.text(Txt.colored(line, lv > 0 ? GROWN_RGB : MUTED)));
            if (lv > 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.ravenous.does." + d.branch()), MUTED)));
        }
        if (spec.fusion()) {
            List<Diet> can = h.fusible(spec.feed());
            List<Map<String, Object>> options = new ArrayList<>();
            options.add(Widgets.option(NONE, Txt.of("panel.relicforge.ravenous.fuse_none")));
            for (int i = 0; i < can.size(); i++) {
                for (int j = i + 1; j < can.size(); j++) {
                    options.add(Widgets.option(pair(can.get(i), can.get(j)),
                            Txt.of("panel.relicforge.ravenous.fuse_pair", branchName(can.get(i), baneName), branchName(can.get(j), baneName))));
                }
            }
            String selected = h.fused().isEmpty() ? NONE : pair(h.fused().get(0), h.fused().get(1));
            col.add(Widgets.cycle(FUSE, Txt.of("panel.relicforge.ravenous.fuse"), options, selected, options.size() > 1));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.ravenous"), Widgets.column(col));
    }

    public static Hunger apply(Hunger h, RavenousSpec spec, PanelAction action) {
        if (!action.widget().equals(FUSE) || !spec.fusion()) return h;
        if (action.value().equals(NONE)) return h.fusing("");
        int plus = action.value().indexOf('+');
        if (plus < 0) return h;
        Diet a = Diet.byId(action.value().substring(0, plus)), b = Diet.byId(action.value().substring(plus + 1));
        List<Diet> can = h.fusible(spec.feed());
        if (a == null || b == null || a == b || !can.contains(a) || !can.contains(b)) return h;
        return h.fusing(action.value());
    }

    static String pair(Diet a, Diet b) {
        return a.id() + "+" + b.id();
    }

    public static Map<String, Object> dietName(Diet d) {
        return Txt.of("panel.relicforge.ravenous.diet." + d.id());
    }

    public static Map<String, Object> branchName(Diet d, Map<String, Object> baneName) {
        if (d == Diet.BOSS && baneName != null) return Txt.of("panel.relicforge.ravenous.branch.bane_of", baneName);
        return Txt.of("panel.relicforge.ravenous.branch." + d.branch());
    }
}
