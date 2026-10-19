package com.jams.relicforge.core.umbral;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The shadow's hold as a relic panel page (G): the creatures it keeps (which rises next, raise one now, call one back,
 * let one go) and the stacks it keeps (sink what's in your hand, take one back). Built and read here, pure; what touches
 * the world comes back as a {@link Change#verb} for umbral.UmbralService to carry out.
 */
public final class ShadowHoldPanel {
    private ShadowHoldPanel() {}

    public static final String PAGE = "shadow";
    public static final String READY = "ready", STASH = "stash", RAISE = "raise:", CALL = "call:", FREE = "free:", TAKE = "take:";
    private static final int SHADE = 0x9C8FD0, MUTED = 0x8A8070, OUT = 0x7FD6A0, HURT = 0xFF8A6B;

    /**
     * What a press did: the hold as it is now, and what the world has to do (one of {@code raise}, {@code call},
     * {@code free}, {@code take}, {@code stash}, or "" for nothing) with which creature key or stack index.
     */
    public record Change(ShadowHold hold, String verb, String arg) {
        public static Change none(ShadowHold hold) {
            return new Change(hold, "", "");
        }
    }

    /**
     * The page, or null when the rite keeps no hold.
     *
     * @param now      game time (to show who is still resting)
     * @param holding  whether the player has something in their main hand to sink
     */
    public static Page page(ShadowHold hold, UmbralSpec spec, long now, boolean holding) {
        if (!spec.hold()) return null;
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.shadow.creatures", hold.creatures().size(), spec.creatures())));
        if (hold.creatures().isEmpty()) {
            left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.shadow.no_creatures", Txt.number(UmbralSpec.SWALLOW_RANGE),
                    Txt.number(spec.swallowBelow() * 100)), MUTED)));
        } else {
            List<Map<String, Object>> opts = new ArrayList<>();
            opts.add(Widgets.option("", Txt.of("panel.relicforge.shadow.ready_any")));
            for (ShadowHold.Kept k : hold.creatures()) opts.add(Widgets.option(k.key(), name(k)));
            left.add(Widgets.cycle(READY, Txt.of("panel.relicforge.shadow.ready"), opts, hold.creature(hold.ready()) == null ? "" : hold.ready(), true));
            for (ShadowHold.Kept k : hold.creatures()) {
                left.add(Widgets.text(Txt.of("panel.relicforge.shadow.creature", name(k), UmbralSpec.bond(k.kills()),
                        Txt.number(Math.ceil(k.health())), Txt.number(k.maxHealth()))));
                Map<String, Object> state = k.isOut() ? Txt.colored(Txt.of("panel.relicforge.shadow.serving"), OUT)
                        : !k.rested(now) ? Txt.colored(Txt.of("panel.relicforge.shadow.resting", Txt.number(Math.ceil((k.restUntil() - now) / 20.0))), HURT)
                        : Txt.colored(Txt.of("panel.relicforge.shadow.waiting"), MUTED);
                left.add(Widgets.text(state));
                left.add(Widgets.row(
                        Widgets.button(RAISE + k.key(), Txt.of("panel.relicforge.shadow.raise"), !k.isOut() && k.rested(now)),
                        Widgets.button(CALL + k.key(), Txt.of("panel.relicforge.shadow.call"), k.isOut()),
                        Widgets.button(FREE + k.key(), Txt.of("panel.relicforge.shadow.free"), !k.isOut()).with("style", "danger")));
            }
        }

        List<Widget> right = new ArrayList<>();
        right.add(Widgets.heading(Txt.of("panel.relicforge.shadow.items", hold.items().size(), spec.items())));
        right.add(Widgets.button(STASH, Txt.of("panel.relicforge.shadow.stash"), spec.items() > hold.items().size() && holding));
        if (hold.items().isEmpty()) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.shadow.no_items"), MUTED)));
        for (int i = 0; i < hold.items().size(); i++) {
            ShadowHold.Item it = hold.items().get(i);
            Map<String, Object> label = it.custom().isEmpty() ? Txt.of(it.name()) : Txt.lit(it.custom());
            right.add(Widgets.row(new double[] {2.2, 1}, Widgets.text(Txt.of("panel.relicforge.shadow.stack", label, it.count())),
                    Widgets.button(TAKE + i, Txt.of("panel.relicforge.shadow.take"), true)));
        }
        Widget body = Widgets.column(Widgets.text(Txt.colored(Txt.of("panel.relicforge.shadow.intro", spec.dark()), SHADE)),
                Widgets.row(new double[] {1.3, 1}, Widgets.column(left), Widgets.column(right)));
        return new Page(PAGE, Txt.of("panel.relicforge.shadow"), body);
    }

    /** {@code action} (already checked against the page as built now) read: the hold, and what the world must do. */
    public static Change apply(ShadowHold hold, PanelAction action) {
        String w = action.widget(), v = action.value();
        if (w.equals(READY)) return Change.none(v.isEmpty() || hold.creature(v) != null ? hold.withReady(v) : hold);
        if (w.equals(STASH)) return new Change(hold, "stash", "");
        for (String verb : List.of(RAISE, CALL, FREE)) {
            if (!w.startsWith(verb)) continue;
            String key = w.substring(verb.length());
            if (hold.creature(key) == null) return Change.none(hold);
            return new Change(hold, verb.substring(0, verb.length() - 1), key);
        }
        if (w.startsWith(TAKE)) {
            try {
                int i = Integer.parseInt(w.substring(TAKE.length()));
                if (i >= 0 && i < hold.items().size()) return new Change(hold, "take", Integer.toString(i));
            } catch (NumberFormatException ignored) {
                // A stale press: nothing to take.
            }
        }
        return Change.none(hold);
    }

    private static Map<String, Object> name(ShadowHold.Kept k) {
        return k.custom().isEmpty() ? Txt.of(k.name()) : Txt.lit(k.custom());
    }
}
