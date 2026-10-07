package com.jams.relicforge.core.summon;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The ossuary as a relic panel page (rf83; it was its own screen since rf58): pick which remains is
 * the next thrall's body, graft parts from the others into each slot and growths onto it, up to the
 * rite's graft limit, with the thrall as it will rise turning beside it. Built and applied here, pure,
 * so tests can prove every action the page offers does what it says and nothing else gets through.
 */
public final class OssuaryPanel {
    private OssuaryPanel() {}

    public static final String PAGE = "ossuary";
    public static final String BODY = "body", SLOT = "slot:", GROWTH_FROM = "growth_from", GROWTH_ADD = "growth_add",
            GROWTH_CLEAR = "growth_clear", RESET = "reset";
    /** The slots a single part can be grafted into (growths are added, not swapped). */
    public static final List<String> PART_SLOTS = List.of(Grafting.HEAD, Grafting.ARM_L, Grafting.ARM_R, Grafting.LEG_L,
            Grafting.LEG_R, Grafting.SKIN);
    private static final int FACSIMILE = 0xD58CFF, REFUSED = 0xFF6B5E, MUTED = 0x8A8070;

    /**
     * The page for {@code ossuary} under a rite allowing {@code spec.grafts()} grafts.
     *
     * @param body    the thrall as the recipe builds it, as body genome JSON (null: no preview)
     * @param refused what the grafting refused and why
     * @param view    this player's panel view (which remains the growth button adds from)
     */
    public static Page page(Ossuary ossuary, ThrallSpec spec, String body, List<String> refused, Map<String, String> view) {
        List<Remains> rs = ossuary.remains();
        ThrallRecipe recipe = ossuary.recipe();
        int base = recipe.baseIn(rs.size()), used = recipe.grafts().size(), limit = spec.grafts();
        boolean canGraft = limit > 0 && rs.size() > 1;

        // The remains: pick the body.
        List<Map<String, Object>> bodies = new ArrayList<>();
        for (int i = 0; i < rs.size(); i++) bodies.add(Widgets.option(Integer.toString(i), name(rs.get(i))));
        Widget remains = Widgets.column(Widgets.heading(Txt.of("panel.relicforge.ossuary.remains", rs.size())),
                Widgets.choice(BODY, null, bodies, Integer.toString(base), true));

        // The slots: its own part, or any other remains'.
        List<Widget> grafts = new ArrayList<>();
        grafts.add(Widgets.heading(Txt.of("screen.relicforge.ossuary.grafts", used, limit)));
        for (String slot : PART_SLOTS) {
            int donor = donorOf(recipe, slot);
            List<Map<String, Object>> opts = new ArrayList<>();
            opts.add(Widgets.option("-1", Txt.of("screen.relicforge.ossuary.own")));
            for (int i = 0; i < rs.size(); i++) if (i != base) opts.add(Widgets.option(Integer.toString(i), name(rs.get(i))));
            grafts.add(Widgets.cycle(SLOT + slot, Txt.of("panel.relicforge.ossuary.slot." + slot), opts, Integer.toString(donor),
                    canGraft && (donor >= 0 || used < limit)));
        }
        long growths = recipe.grafts().stream().filter(g -> g.slot().equals(Grafting.GROWTH)).count();
        int from = growthDonor(view, rs.size());
        List<Map<String, Object>> donors = new ArrayList<>();
        for (int i = 0; i < rs.size(); i++) donors.add(Widgets.option(Integer.toString(i), name(rs.get(i))));
        grafts.add(Widgets.cycle(GROWTH_FROM, Txt.of("panel.relicforge.ossuary.growth_from"), donors, Integer.toString(from), canGraft)
                .with("view", true));
        grafts.add(Widgets.row(Widgets.button(GROWTH_ADD, Txt.of("panel.relicforge.ossuary.growth_add"), canGraft && used < limit),
                Widgets.button(GROWTH_CLEAR, Txt.of("screen.relicforge.ossuary.growths", growths), growths > 0)));
        grafts.add(Widgets.button(RESET, Txt.of("screen.relicforge.ossuary.reset"), !recipe.none()).with("style", "danger"));

        // The thrall as it will rise, and what the grafting refused.
        List<Widget> side = new ArrayList<>();
        side.add(Widgets.heading(Txt.of("panel.relicforge.ossuary.next")));
        if (body != null) side.add(Widgets.preview("body", body, 118));
        for (String r : refused.subList(0, Math.min(3, refused.size()))) side.add(Widgets.text(Txt.colored(Txt.lit(r), REFUSED)));
        if (limit == 0) side.add(Widgets.text(Txt.colored(Txt.of("screen.relicforge.ossuary.no_grafts"), MUTED)));

        return new Page(PAGE, Txt.of("panel.relicforge.ossuary"),
                Widgets.row(new double[] {1.05, 1.25, 0.9}, remains, Widgets.column(grafts), Widgets.column(side)));
    }

    /**
     * {@code action} (already checked against the page) applied: the ossuary with its new recipe,
     * trimmed to what it holds and to the graft limit. View-only actions leave it as it is.
     */
    public static Ossuary apply(Ossuary ossuary, ThrallSpec spec, PanelAction action, Map<String, String> view) {
        int size = ossuary.remains().size();
        ThrallRecipe r = ossuary.recipe();
        String w = action.widget(), v = action.value();
        int n;
        try {
            n = v.isEmpty() ? 0 : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return ossuary;
        }
        if (w.equals(BODY)) {
            if (n < 0 || n >= size) return ossuary;
            r = r.withBase(n);
            // A part can't come from the body itself: drop any graft that now points at it.
            for (ThrallRecipe.Graft g : List.copyOf(r.grafts())) {
                if (g.donor() == n && !g.slot().equals(Grafting.GROWTH)) r = r.withoutGraft(g.slot());
            }
        } else if (w.startsWith(SLOT)) {
            String slot = w.substring(SLOT.length());
            if (!PART_SLOTS.contains(slot)) return ossuary;
            if (n < 0) r = r.withoutGraft(slot);
            else if (n < size && n != r.baseIn(size)) r = r.withGraft(slot, n);
            else return ossuary;
        } else if (w.equals(GROWTH_ADD)) {
            r = r.withGraft(Grafting.GROWTH, growthDonor(view, size));
        } else if (w.equals(GROWTH_CLEAR)) {
            r = r.withoutGraft(Grafting.GROWTH);
        } else if (w.equals(RESET)) {
            r = ThrallRecipe.NONE;
        } else {
            return ossuary;
        }
        r = r.within(size);
        if (r.grafts().size() > spec.grafts()) r = new ThrallRecipe(r.base(), r.grafts().subList(0, spec.grafts()));
        return ossuary.withRecipe(r);
    }

    static int donorOf(ThrallRecipe recipe, String slot) {
        for (ThrallRecipe.Graft g : recipe.grafts()) if (g.slot().equals(slot)) return g.donor();
        return -1;
    }

    private static int growthDonor(Map<String, String> view, int size) {
        try {
            int d = Integer.parseInt(view.getOrDefault(GROWTH_FROM, "0"));
            return d >= 0 && d < size ? d : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Map<String, Object> name(Remains r) {
        Map<String, Object> n = Txt.of(r.name());
        return r.facsimile() ? Txt.colored(n, FACSIMILE) : n;
    }
}
