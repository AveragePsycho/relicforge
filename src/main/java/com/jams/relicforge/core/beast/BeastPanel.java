package com.jams.relicforge.core.beast;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Bound Beast relic's page on its relic panel (the G key): the beast, your trust, how many tails it lets you hold,
 * the cloak's strain while you wear it, food for it from your pack, the day's meeting, and (Mythic) whether it can come
 * out. Pure: the runtime (beast.BeastService) carries out the clicks.
 */
public final class BeastPanel {
    private BeastPanel() {}

    public static final String PAGE = "bound_beast";
    /** FEED + an index into BeastSpec.FOODS. */
    public static final String FEED = "feed_", MEET = "meet", LEAVE = "leave";
    public static final int EMBER = 0xE07830, STRAIN = 0xC03028, MUTED = 0x8A8070;

    /**
     * Where things stand now.
     *
     * @param tails       tails drawn (0: no cloak)
     * @param strain      the cloak's strain
     * @param rampage     the beast has the body now
     * @param meeting     the bearer is in the relic with it now
     * @param outSeconds  seconds left out as itself (0: not out)
     * @param restSeconds seconds it rests after falling (0: rested)
     */
    public record Now(int tails, double strain, boolean rampage, boolean meeting, int outSeconds, int restSeconds) {
        public static final Now IDLE = new Now(0, 0, false, false, 0, 0);
    }

    /** {@code foods}: indexes into BeastSpec.FOODS the bearer carries. */
    public static Page page(BeastSpec spec, String kind, BeastBond bond, Now now, List<Integer> foods) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.colored(Txt.of("panel.relicforge.bound_beast.kind." + kind), EMBER)));
        col.add(Widgets.gauge(Txt.of("panel.relicforge.bound_beast.trust", (int) Math.floor(bond.trust()), (int) BeastSpec.TRUST_MAX),
                bond.trust(), BeastSpec.TRUST_MAX, EMBER));
        col.add(Widgets.text(Txt.of("panel.relicforge.bound_beast.safe", spec.safeTails(bond.trust()), spec.maxTails())));
        if (now.meeting()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.bound_beast.meeting"), MUTED)));
            col.add(Widgets.button(LEAVE, Txt.of("panel.relicforge.bound_beast.leave"), true));
            return new Page(PAGE, Txt.of("panel.relicforge.bound_beast"), Widgets.column(col));
        }
        if (now.rampage()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.bound_beast.rampage"), STRAIN)));
        } else if (now.tails() > 0) {
            col.add(Widgets.gauge(Txt.of("panel.relicforge.bound_beast.strain", now.tails()), now.strain(), BeastSpec.STRAIN_MAX, STRAIN));
        }
        col.add(Widgets.heading(Txt.of("panel.relicforge.bound_beast.food")));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.bound_beast.fed", bond.fed(), BeastSpec.FEEDS), MUTED)));
        if (bond.hungry()) {
            for (int i : foods) {
                if (i < 0 || i >= BeastSpec.FOODS.size()) continue;
                col.add(Widgets.button(FEED + i, Txt.of("panel.relicforge.bound_beast.feed", Txt.of(item(BeastSpec.FOODS.get(i)))), true));
            }
            if (foods.isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.bound_beast.no_food"), MUTED)));
        }
        col.add(Widgets.heading(Txt.of("panel.relicforge.bound_beast.relic")));
        if (bond.met()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.bound_beast.met"), MUTED)));
        else col.add(Widgets.button(MEET, Txt.of("panel.relicforge.bound_beast.meet"), now.tails() == 0 && now.outSeconds() == 0).with("confirm", true));
        if (spec.partner()) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.bound_beast.partner")));
            Map<String, Object> state;
            if (now.outSeconds() > 0) state = Txt.of("panel.relicforge.bound_beast.out", now.outSeconds());
            else if (now.restSeconds() > 0) state = Txt.of("panel.relicforge.bound_beast.resting", now.restSeconds());
            else if (bond.trust() < BeastSpec.PARTNER_TRUST) state = Txt.of("panel.relicforge.bound_beast.wary");
            else state = Txt.of("panel.relicforge.bound_beast.ready");
            col.add(Widgets.text(Txt.colored(state, MUTED)));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.bound_beast"), Widgets.column(col));
    }

    /** An item's name key from its id. */
    static String item(String id) {
        int c = id.indexOf(':');
        return "item." + (c < 0 ? "minecraft." + id : id.substring(0, c) + "." + id.substring(c + 1));
    }
}
