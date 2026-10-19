package com.jams.relicforge.core.swarm;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The swarm's relic panel page (G): the colony (motes, what it likes, what it ate, the jelly toward the next queen), how
 * many squads it splits into, which shape a sneak-cast takes, and the queens: which reigns, raising one from what it ate,
 * crossing two, letting one go. Built and applied here, pure, so tests can prove every action does what it says.
 */
public final class SwarmPanel {
    private SwarmPanel() {}

    public static final String PAGE = "swarm";
    public static final String SQUADS = "squads", SHAPE = "shape", REIGN = "reign", RAISE = "raise", CROSS = "cross",
            CROSS_A = "cross_a", CROSS_B = "cross_b", PICK = "pick", RELEASE = "release";
    private static final int MUTED = 0x8A8070, GOLD = 0xE8C46A;

    public static Page page(Colony c, SwarmSpec spec, long relicSeed, Map<String, String> view) {
        SwarmSpecies sp = spec.species();
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.swarm.colony", Txt.of("swarm.relicforge.species." + sp.id()))));
        left.add(Widgets.gauge(Txt.of("panel.relicforge.swarm.motes", c.motes(), spec.cap()), c.motes(), spec.cap(), sp.accent));
        left.add(Widgets.text(Txt.of("panel.relicforge.swarm.favourite", food(sp.favourite))));
        if (spec.queens() > 0) {
            left.add(Widgets.gauge(Txt.of("panel.relicforge.swarm.jelly", Math.round(c.jelly() * 100)), c.jelly(), 1, GOLD));
            List<Object> ate = new ArrayList<>();
            for (Food f : Food.values()) ate.add(c.eaten().getOrDefault(f, 0));
            left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.swarm.eaten", ate.toArray()), MUTED)));
            Trait next = c.raisedTrait(relicSeed);
            left.add(Widgets.text(next == null ? Txt.colored(Txt.of("panel.relicforge.swarm.next_none"), MUTED)
                    : Txt.of("panel.relicforge.swarm.next", trait(next, 1))));
        }
        if (spec.squads() > 1) {
            left.add(Widgets.slider(SQUADS, Txt.of("panel.relicforge.swarm.squads"), 1, spec.squads(), 1, c.squads(), true));
        }
        List<String> shapes = spec.shapeList();
        if (!shapes.isEmpty()) {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (String s : shapes) opts.add(Widgets.option(s, Txt.of("panel.relicforge.swarm.shape." + s)));
            left.add(Widgets.cycle(SHAPE, Txt.of("panel.relicforge.swarm.shape"), opts, c.shape(), true));
        }

        List<Widget> right = new ArrayList<>();
        if (spec.queens() <= 0) {
            right.add(Widgets.heading(Txt.of("panel.relicforge.swarm.queens", 0, 0)));
            right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.swarm.no_queens"), MUTED)));
        } else {
            right.add(Widgets.heading(Txt.of("panel.relicforge.swarm.queens", c.queens().size(), spec.queens())));
            List<Map<String, Object>> qs = new ArrayList<>();
            for (int i = 0; i < c.queens().size(); i++) qs.add(Widgets.option(Integer.toString(i), queen(c.queens().get(i))));
            if (!qs.isEmpty()) right.add(Widgets.choice(REIGN, Txt.of("panel.relicforge.swarm.reign"), qs, Integer.toString(c.reigning()), true));
            String why = c.raiseWhy(spec);
            right.add(Widgets.button(RAISE, Txt.of("panel.relicforge.swarm.raise"), why == null).with("style", "primary"));
            if (why != null) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.swarm.why." + why), MUTED)));
            if (c.queens().size() >= 2) {
                int a = index(view, CROSS_A, 0, c.queens().size()), b = index(view, CROSS_B, 1, c.queens().size());
                right.add(Widgets.row(Widgets.cycle(CROSS_A, null, qs, Integer.toString(a), true).with("view", true),
                        Widgets.cycle(CROSS_B, null, qs, Integer.toString(b), true).with("view", true)));
                String cw = c.crossWhy(a, b, spec);
                right.add(Widgets.button(CROSS, Txt.of("panel.relicforge.swarm.cross"), cw == null));
                if (cw != null && !cw.equals(why)) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.swarm.why." + cw), MUTED)));
            }
            if (!c.queens().isEmpty()) {
                int p = index(view, PICK, 0, c.queens().size());
                right.add(Widgets.row(Widgets.cycle(PICK, null, qs, Integer.toString(p), true).with("view", true),
                        Widgets.button(RELEASE, Txt.of("panel.relicforge.swarm.release"), true).with("style", "danger").with("confirm", true)));
            }
        }
        return new Page(PAGE, Txt.of("panel.relicforge.swarm"), Widgets.row(new double[] {1.1, 1.2}, Widgets.column(left), Widgets.column(right)));
    }

    /** {@code action} (already checked against the page) applied to the colony. View-only actions leave it as it is. */
    public static Colony apply(Colony c, SwarmSpec spec, long relicSeed, PanelAction action, Map<String, String> view) {
        String v = action.value();
        Colony next = switch (action.widget()) {
            case SQUADS -> {
                int n = (int) Math.round(number(v, c.squads()));
                yield n >= 1 && n <= spec.squads() ? c.withSquads(n) : c;
            }
            case SHAPE -> spec.shapeList().contains(v) ? c.withShape(v) : c;
            case REIGN -> c.reign((int) number(v, -1));
            case RAISE -> c.raise(spec, relicSeed);
            case CROSS -> c.cross(index(view, CROSS_A, 0, c.queens().size()), index(view, CROSS_B, 1, c.queens().size()), spec, relicSeed);
            case RELEASE -> c.released(index(view, PICK, 0, c.queens().size()));
            default -> c;
        };
        return next.within(spec);
    }

    private static double number(String v, double fallback) {
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int index(Map<String, String> view, String key, int fallback, int size) {
        int i = (int) number(view.getOrDefault(key, ""), fallback);
        return i >= 0 && i < size ? i : Math.min(fallback, Math.max(0, size - 1));
    }

    public static Map<String, Object> food(Food f) {
        return Txt.of("swarm.relicforge.food." + f.id());
    }

    public static Map<String, Object> trait(Trait t, int level) {
        return Txt.of("swarm.relicforge.trait." + t.id(), level);
    }

    /** "Vessa (Venom 2, Speed 1)". */
    public static Map<String, Object> queen(Queen q) {
        List<Object> args = new ArrayList<>();
        args.add(Txt.lit(q.name()));
        q.traits().forEach((t, l) -> {
            if (args.size() < 5) args.add(trait(t, l));
        });
        return Txt.of("panel.relicforge.swarm.queen." + (args.size() - 1), args.toArray());
    }
}
