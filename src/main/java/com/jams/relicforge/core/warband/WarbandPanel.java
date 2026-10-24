package com.jams.relicforge.core.warband;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A Warband relic's page on its relic panel (the G key): the standing order and formation, the roster (each soldier's
 * name, rank and how far to the next, and a button to send it home), and the names of the fallen. Pure.
 */
public final class WarbandPanel {
    private WarbandPanel() {}

    public static final String PAGE = "warband";
    public static final String ORDER = "order", FORMATION = "formation", DISMISS = "dismiss:";
    public static final int BANNER_RGB = 0xD9A441, MUTED = 0x8A8070, FALLEN_RGB = 0x9A6A6A, NEAR_RGB = 0xEEE2C8;

    /** What the player asked for: a new roster, and a soldier to send home (or null). */
    public record Result(Roster after, String dismissed) {}

    /** @param near ids of soldiers loaded near their commander */
    public static Page page(Roster r, WarbandSpec spec, Set<String> near) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.gauge(Txt.of("panel.relicforge.warband.squad", r.size(), spec.squad()), r.size(), spec.squad(), BANNER_RGB));
        List<Map<String, Object>> orders = new ArrayList<>();
        for (String o : Roster.ORDERS) {
            Map<String, Object> opt = Widgets.option(o, Txt.of("panel.relicforge.warband.order." + o));
            if (!o.equals(Roster.GUARD) && !r.hasPoint()) opt.put("enabled", false);
            orders.add(opt);
        }
        col.add(Widgets.cycle(ORDER, Txt.of("panel.relicforge.warband.order"), orders, r.order(), true));
        if (spec.banners()) {
            List<Map<String, Object>> forms = new ArrayList<>();
            for (String f : Formation.IDS) forms.add(Widgets.option(f, Txt.of("panel.relicforge.warband.formation." + f)));
            col.add(Widgets.cycle(FORMATION, Txt.of("panel.relicforge.warband.formation"), forms, r.formation(), true));
        }
        if (r.hasPoint()) {
            col.add(Widgets.text(Txt.colored(Txt.of(spec.banners() ? "panel.relicforge.warband.banner" : "panel.relicforge.warband.point",
                    r.x(), r.y(), r.z()), MUTED)));
        }

        col.add(Widgets.heading(Txt.of("panel.relicforge.warband.roster")));
        if (r.size() == 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.warband.none"), MUTED)));
        for (int i = 0; i < r.size(); i++) {
            Roster.Soldier s = r.soldiers().get(i);
            Rank rank = s.rank();
            Rank next = rank.next();
            Map<String, Object> line = next == null
                    ? Txt.of("panel.relicforge.warband.soldier_top", Txt.lit(s.name()), rankName(rank))
                    : Txt.of("panel.relicforge.warband.soldier", Txt.lit(s.name()), rankName(rank), next.xp() - s.xp());
            col.add(Widgets.row(new double[] {2.4, 1},
                    Widgets.text(Txt.colored(line, near.contains(s.id()) ? NEAR_RGB : MUTED)),
                    Widgets.button(DISMISS + i, Txt.of("panel.relicforge.warband.dismiss"), true).with("confirm", true)));
        }
        if (!r.fallen().isEmpty()) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.warband.fallen")));
            for (int i = r.fallen().size() - 1; i >= 0; i--) col.add(Widgets.text(Txt.colored(Txt.lit(r.fallen().get(i)), FALLEN_RGB)));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.warband"), Widgets.column(col));
    }

    public static Result apply(Roster r, WarbandSpec spec, PanelAction action) {
        String w = action.widget();
        if (w.equals(ORDER)) {
            if (!Roster.ORDERS.contains(action.value()) || !action.value().equals(Roster.GUARD) && !r.hasPoint()) return new Result(r, null);
            return new Result(r.ordered(action.value()), null);
        }
        if (w.equals(FORMATION) && spec.banners() && Formation.IDS.contains(action.value())) return new Result(r.formed(action.value()), null);
        if (w.startsWith(DISMISS)) {
            try {
                int i = Integer.parseInt(w.substring(DISMISS.length()));
                if (i >= 0 && i < r.size()) {
                    String id = r.soldiers().get(i).id();
                    return new Result(r.lost(id, false), id);
                }
            } catch (NumberFormatException e) {
                return new Result(r, null);
            }
        }
        return new Result(r, null);
    }

    public static Map<String, Object> rankName(Rank rank) {
        return Txt.of("panel.relicforge.warband.rank." + rank.id());
    }
}
