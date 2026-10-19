package com.jams.relicforge.core.nullspace;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Nullspace relic's page on its relic panel (rf444): the field's state and poise, how it's tuned (what it lets
 * through, whether known shots go back, which point sneak-cast sets) and the Hush, every kind it has stopped, with
 * the one picked shown against what it takes to be known and a button to forget it. Pure: the runtime passes what it
 * knows and carries out the returned {@link Hush}.
 */
public final class NullspacePanel {
    private NullspacePanel() {}

    public static final String PAGE = "nullspace";
    public static final String ALLIES = "allies", OWN = "own", ITEMS = "items", RETURNS = "returns", NEXT = "next", KIND = "kind",
            FORGET = "forget";
    private static final int MUTED = 0x8A8070, ON_RGB = 0xB8A8F0, KNOWN_RGB = 0xE8D27A;

    /**
     * What the runtime knows right now.
     *
     * @param on       the field is up
     * @param poise    0 to 1
     * @param standing points of yours standing now
     */
    public record State(boolean on, double poise, int standing) {
        public static final State OFF = new State(false, 0, 0);
    }

    public static Page page(NullSpec spec, Hush hush, State state, boolean pushes, Map<String, String> view) {
        List<Widget> col = new ArrayList<>();
        Hush.Tune tune = hush.tune();
        if (spec.field()) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.nullspace.field")));
            col.add(Widgets.text(state.on()
                    ? Txt.colored(Txt.of("panel.relicforge.nullspace.on", Txt.number(spec.radius())), ON_RGB)
                    : Txt.colored(Txt.of("panel.relicforge.nullspace.off", Txt.number(spec.radius())), MUTED)));
            col.add(Widgets.gauge(Txt.of("panel.relicforge.nullspace.poise", (int) Math.round(state.poise() * 100)), state.poise(), 1, ON_RGB));
            col.add(Widgets.row(Widgets.toggle(ALLIES, Txt.of("panel.relicforge.nullspace.allies"), tune.allies(), true),
                    Widgets.toggle(OWN, Txt.of("panel.relicforge.nullspace.own"), tune.ownShots(), true)));
            col.add(Widgets.row(Widgets.toggle(ITEMS, Txt.of("panel.relicforge.nullspace.items"), tune.items(), true),
                    Widgets.toggle(RETURNS, Txt.of("panel.relicforge.nullspace.returns"), tune.returns(), true)));
        }
        if (spec.points() > 0 && (spec.field() ? spec.points() > 0 : pushes)) {
            col.add(Widgets.heading(Txt.of(spec.field() ? "panel.relicforge.nullspace.points" : "panel.relicforge.nullspace.hit_points",
                    state.standing(), spec.points())));
            List<Map<String, Object>> opts = new ArrayList<>();
            for (String n : Hush.NEXT) opts.add(Widgets.option(n, Txt.of("panel.relicforge.nullspace.next." + n)));
            col.add(Widgets.cycle(NEXT, Txt.of(spec.field() ? "panel.relicforge.nullspace.next" : "panel.relicforge.nullspace.hit_next"),
                    opts, tune.next(), true));
            if (spec.erase()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.nullspace.erase_hint"), MUTED)));
            if (spec.refract()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.nullspace.refract_hint"), MUTED)));
        }
        if (!spec.field()) {
            if (col.isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.nullspace.hits_only"), MUTED)));
            return new Page(PAGE, Txt.of("panel.relicforge.nullspace"), Widgets.column(col));
        }

        col.add(Widgets.heading(Txt.of("panel.relicforge.nullspace.hush", hush.entries().size(), spec.hush(), hush.knownCount(spec.know()))));
        if (hush.entries().isEmpty()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.nullspace.hush_empty"), MUTED)));
            return new Page(PAGE, Txt.of("panel.relicforge.nullspace"), Widgets.column(col));
        }
        Hush.Entry sel = selected(hush, view);
        List<Map<String, Object>> tiles = new ArrayList<>();
        for (Hush.Entry e : hush.entries()) {
            Map<String, Object> o = Widgets.option(e.kind(), Txt.of(e.name()));
            if (e.known(spec.know())) o.put("color", (double) KNOWN_RGB);
            tiles.add(o);
        }
        col.add(Widgets.strip(KIND, tiles, sel.kind(), 26).with("view", true));
        boolean known = sel.known(spec.know());
        Map<String, Object> label = known ? Txt.colored(Txt.of("panel.relicforge.nullspace.known", Txt.of(sel.name()), sel.count()), KNOWN_RGB)
                : Txt.of("panel.relicforge.nullspace.learning", Txt.of(sel.name()), sel.count(), spec.know());
        col.add(Widgets.row(new double[] {1.6, 1},
                Widgets.gauge(label, Math.min(sel.count(), spec.know()), spec.know(), known ? KNOWN_RGB : ON_RGB),
                Widgets.button(FORGET, Txt.of("panel.relicforge.nullspace.forget"), true).with("style", "danger").with("confirm", true)));
        if (hush.full(spec.hush())) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.nullspace.full"), MUTED)));
        return new Page(PAGE, Txt.of("panel.relicforge.nullspace"), Widgets.column(col));
    }

    /** The kind the view has open (the newest if none, or if it's been forgotten). */
    public static Hush.Entry selected(Hush hush, Map<String, String> view) {
        String key = view.get(KIND);
        for (Hush.Entry e : hush.entries()) if (e.kind().equals(key)) return e;
        return hush.entries().get(hush.entries().size() - 1);
    }

    /** The Hush after {@code action} (already checked against the page), or null if nothing changes. */
    public static Hush apply(Hush hush, PanelAction action, Map<String, String> view) {
        Hush.Tune t = hush.tune();
        boolean on = "true".equals(action.value());
        return switch (action.widget()) {
            case ALLIES -> hush.tuned(new Hush.Tune(on, t.ownShots(), t.items(), t.returns(), t.next()));
            case OWN -> hush.tuned(new Hush.Tune(t.allies(), on, t.items(), t.returns(), t.next()));
            case ITEMS -> hush.tuned(new Hush.Tune(t.allies(), t.ownShots(), on, t.returns(), t.next()));
            case RETURNS -> hush.tuned(new Hush.Tune(t.allies(), t.ownShots(), t.items(), on, t.next()));
            case NEXT -> Hush.NEXT.contains(action.value()) && !action.value().equals(t.next())
                    ? hush.tuned(new Hush.Tune(t.allies(), t.ownShots(), t.items(), t.returns(), action.value())) : null;
            case FORGET -> hush.entries().isEmpty() ? null : hush.forget(selected(hush, view).kind());
            default -> null;
        };
    }
}
