package com.jams.relicforge.core.exo;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Exosuit's relic panel page: the rack of modules the relic carries (load them from your pack, eject one back), a
 * line per slot to fit any rack module that fits it, and what the suit adds up to. Built and applied here, pure, so tests
 * can prove every action the page offers does what it says; loading reads the inventory, so the handler does that one.
 */
public final class ExoPanel {
    private ExoPanel() {}

    public static final String PAGE = "exosuit";
    public static final String RACK = "rack", LOAD = "load", EJECT = "eject", SLOT = "slot:";
    private static final int MUTED = 0x8A8070, HOT = 0xFF8A2B, GOOD = 0x9FE08A;

    /**
     * The page for {@code frame} on a suit of {@code spec}.
     *
     * @param canLoad whether the player carries a module the rack could take
     * @param view    this player's panel view (which rack entry is picked)
     */
    public static Page page(ExoFrame frame, ExoSpec spec, boolean canLoad, Map<String, String> view) {
        List<ModuleStack> rack = frame.rack();
        int picked = picked(view, rack.size());

        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.exosuit.rack", rack.size(), spec.rack())));
        if (rack.isEmpty()) {
            left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.exosuit.empty"), MUTED)));
        } else {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (int i = 0; i < rack.size(); i++) opts.add(Widgets.option(Integer.toString(i), label(rack.get(i), frame.slotOf(i) != null)));
            left.add(Widgets.choice(RACK, null, opts, Integer.toString(picked), true).with("view", true));
        }
        left.add(Widgets.row(Widgets.button(LOAD, Txt.of("panel.relicforge.exosuit.load"), canLoad && rack.size() < spec.rack()),
                Widgets.button(EJECT, Txt.of("panel.relicforge.exosuit.eject"), !rack.isEmpty())));

        List<Widget> mid = new ArrayList<>();
        mid.add(Widgets.heading(Txt.of("panel.relicforge.exosuit.slots")));
        for (ExoSlot s : ExoSlot.values()) {
            boolean open = spec.suit().atLeast(s.opens);
            List<Map<String, Object>> opts = new ArrayList<>();
            opts.add(Widgets.option("-1", open ? Txt.of("panel.relicforge.exosuit.none")
                    : Txt.of("panel.relicforge.exosuit.opens", Txt.of("rarity.relicforge." + s.opens.id()))));
            if (open) {
                for (int i = 0; i < rack.size(); i++) {
                    ModuleStack m = rack.get(i);
                    if (m.kind().fits(s) && spec.suit().atLeast(m.kind().suit)) opts.add(Widgets.option(Integer.toString(i), label(m, false)));
                }
            }
            Integer at = frame.fitted().get(s);
            mid.add(Widgets.cycle(SLOT + s.id(), Txt.of("panel.relicforge.exosuit.slot." + s.id()), opts,
                    at == null ? "-1" : Integer.toString(at), open && opts.size() > 1));
        }

        ExoRules.Loadout l = ExoRules.of(spec, frame.worn(spec.suit()));
        List<Widget> right = new ArrayList<>();
        right.add(Widgets.heading(Txt.of("panel.relicforge.exosuit.suit")));
        right.add(Widgets.text(Txt.of("panel.relicforge.exosuit.armour", Txt.number(l.armour()), Txt.number(l.toughness()))));
        if (l.speed() > 0) right.add(Widgets.text(Txt.of("panel.relicforge.exosuit.speed", Math.round(l.speed() * 100))));
        if (l.shield() > 0) right.add(Widgets.text(Txt.of("panel.relicforge.exosuit.shield", Math.round(l.shield() * 100))));
        if (l.blade() > 0) right.add(Widgets.text(Txt.of("panel.relicforge.exosuit.blade", Txt.number(l.blade()))));
        if (l.droneHeal() > 0) right.add(Widgets.text(Txt.of("panel.relicforge.exosuit.drone", Txt.number(l.droneHeal()))));
        right.add(Widgets.text(Txt.of("panel.relicforge.exosuit.vent", Txt.number(l.vent()))));
        if (l.flight()) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.exosuit.flight", Txt.number(l.flightHeat())), GOOD)));
        if (!l.weapons().isEmpty()) {
            right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.exosuit.volley", l.weapons().size(), Txt.number(l.volleyHeat())), HOT)));
        } else if (spec.suit().atLeast(com.jams.relicforge.core.relic.Rarity.FABLED)) {
            right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.exosuit.unarmed"), MUTED)));
        }
        if (!spec.mode().isEmpty()) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.exosuit.mode." + spec.mode()), GOOD)));
        right.add(Widgets.gauge(Txt.of("panel.relicforge.exosuit.volley_gauge"), Math.min(100, l.volleyHeat()), 100, HOT));

        return new Page(PAGE, Txt.of("panel.relicforge.exosuit"),
                Widgets.row(new double[] {1.05, 1.25, 1.0}, Widgets.column(left), Widgets.column(mid), Widgets.column(right)));
    }

    /** What applying an action did: the frame after it, and the module ejected (to give back), if any. */
    public record Result(ExoFrame frame, ModuleStack ejected) {}

    /**
     * {@code action} (already checked against the page) applied to {@code frame}. Loading isn't done here (the handler
     * reads the inventory); view-only actions leave the frame as it is.
     */
    public static Result apply(ExoFrame frame, ExoSpec spec, PanelAction action, Map<String, String> view) {
        String w = action.widget(), v = action.value();
        if (w.equals(EJECT)) {
            int i = picked(view, frame.rack().size());
            if (i >= frame.rack().size()) return new Result(frame, null);
            return new Result(frame.eject(i), frame.rack().get(i));
        }
        if (!w.startsWith(SLOT)) return new Result(frame, null);
        ExoSlot slot = ExoSlot.byId(w.substring(SLOT.length()));
        if (slot == null) return new Result(frame, null);
        int n;
        try {
            n = Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return new Result(frame, null);
        }
        return new Result(n < 0 ? frame.unfit(slot) : frame.fit(slot, n, spec.suit()), null);
    }

    /** The rack entry the view has picked (the first when none, or when it's gone). */
    static int picked(Map<String, String> view, int size) {
        try {
            int i = Integer.parseInt(view.getOrDefault(RACK, "0"));
            return i >= 0 && i < size ? i : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** "Plating (Fine, Rare)", in the module's colour; a fitted one marked. */
    static Map<String, Object> label(ModuleStack m, boolean fitted) {
        return Txt.colored(Txt.of(fitted ? "panel.relicforge.exosuit.module_fitted" : "panel.relicforge.exosuit.module",
                Txt.of(m.kind().langKey()), Txt.of("artifact.relicforge.quality." + m.quality().id()),
                Txt.of("rarity.relicforge." + m.rarity().id())), m.kind().colour);
    }
}
