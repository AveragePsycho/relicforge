package com.jams.relicforge.core.grove;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Grove's relic panel page (G): the seed library (pick what the next cast plants, throw a seed out), crossing two
 * seeds into a new one from Fabled up, the plants standing and, at Mythic, the World Tree. Built and applied here,
 * pure, so the tests can prove every action the page offers does what it says; the world side (the levels a crossing
 * costs, where a tree may stand) is grove.GroveService's.
 */
public final class GrovePanel {
    private GrovePanel() {}

    public static final String PAGE = "grove";
    public static final String SEED = "seed", DISCARD = "discard", PARTNER = "partner", CROSS = "cross",
            TREE_RAISE = "tree_raise", TREE_FELL = "tree_fell";
    /** Plants listed by name; more are only counted. */
    public static final int LISTED = 6;
    private static final int LEAF = 0x7FD36B, BARK = 0xC79A5B, MUTED = 0x8A8070, REFUSED = 0xFF6B5E, GRAFT = 0xE6B85C;

    /** A plant standing, as the panel lists it: growth -1 when it's too far away to see (not loaded), distance -1 elsewhere. */
    public record Plant(String species, String graft, double growth, boolean tree, double distance) {}

    /** What the World Tree is doing: none raised, standing (where), or the reason one can't be raised here. */
    public record Tree(boolean standing, int x, int y, int z, String dimension, String refused) {
        public static final Tree NONE = new Tree(false, 0, 0, 0, "", null);
    }

    /**
     * @param crossRefused why a crossing can't be made now (no levels to pay), or null
     */
    public static Page page(SeedLibrary library, GroveSpec spec, List<Plant> plants, Tree tree, String crossRefused, Map<String, String> view) {
        List<Seed> seeds = library.seeds();

        // The library: pick the seed planted next.
        List<Map<String, Object>> opts = new ArrayList<>();
        for (int i = 0; i < seeds.size(); i++) opts.add(Widgets.option(Integer.toString(i), name(seeds.get(i))));
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.grove.library", seeds.size(), spec.library())));
        if (seeds.isEmpty()) left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.grove.no_seeds"), MUTED)));
        else left.add(Widgets.choice(SEED, null, opts, Integer.toString(library.selected()), true));
        left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.grove.gather"), MUTED)));

        // The seed picked: what it does, its traits, and crossing.
        List<Widget> mid = new ArrayList<>();
        Seed next = library.next();
        if (next != null) {
            mid.add(Widgets.heading(name(next)));
            mid.add(Widgets.text(Txt.of("grove.relicforge.does." + next.species())));
            if (next.grafted()) mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.grove.graft",
                    Txt.of("grove.relicforge.species." + next.graft()), pct(Seed.GRAFT_STRENGTH)), GRAFT)));
            mid.add(Widgets.gauge(Txt.of("panel.relicforge.grove.vigour", pct(next.vigour())), next.vigour(), Seed.MAX_VIGOUR, LEAF));
            mid.add(Widgets.gauge(Txt.of("panel.relicforge.grove.haste", pct(next.haste())), next.haste(), Seed.MAX_HASTE, LEAF));
            mid.add(Widgets.gauge(Txt.of("panel.relicforge.grove.reach", pct(next.reach())), next.reach(), Seed.MAX_REACH, LEAF));
            if (next.gen() > 0) mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.grove.gen", next.gen()), MUTED)));
            mid.add(Widgets.button(DISCARD, Txt.of("panel.relicforge.grove.discard"), seeds.size() > 1).with("style", "danger")
                    .with("confirm", true));
        }
        if (spec.cross()) {
            mid.add(Widgets.heading(Txt.of("panel.relicforge.grove.crossing")));
            int partner = partner(view, library);
            if (next == null || partner < 0) {
                mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.grove.cross_none"), MUTED)));
            } else {
                List<Map<String, Object>> partners = new ArrayList<>();
                for (int i = 0; i < seeds.size(); i++) if (i != library.selected()) partners.add(Widgets.option(Integer.toString(i), name(seeds.get(i))));
                mid.add(Widgets.cycle(PARTNER, Txt.of("panel.relicforge.grove.partner"), partners, Integer.toString(partner), true).with("view", true));
                Seed child = Crossing.cross(next, seeds.get(partner), library.crosses());
                boolean room = seeds.size() < spec.library(), kept = library.has(child);
                mid.add(Widgets.text(Txt.of("panel.relicforge.grove.breeds", name(child), pct(child.vigour()), pct(child.haste()), pct(child.reach()))));
                mid.add(Widgets.button(CROSS, Txt.of("panel.relicforge.grove.cross", GroveSpec.CROSS_LEVELS), room && !kept && crossRefused == null)
                        .with("style", "primary"));
                String why = !room ? "panel.relicforge.grove.full" : kept ? "panel.relicforge.grove.kept" : crossRefused;
                if (why != null) mid.add(Widgets.text(Txt.colored(Txt.of(why), REFUSED)));
            }
        }

        // The grove standing, and the World Tree.
        List<Widget> right = new ArrayList<>();
        int count = 0;
        for (Plant p : plants) if (!p.tree()) count++;
        right.add(Widgets.heading(Txt.of("panel.relicforge.grove.plants")));
        right.add(Widgets.gauge(Txt.of("panel.relicforge.grove.standing", count, spec.plants()), count, spec.plants(), BARK));
        int listed = 0;
        for (Plant p : plants) {
            if (p.tree() || listed++ >= LISTED) continue;
            Map<String, Object> plantName = p.graft().isEmpty() ? Txt.of("grove.relicforge.species." + p.species())
                    : Txt.of("grove.relicforge.hybrid", Txt.of("grove.relicforge.species." + p.species()), Txt.of("grove.relicforge.species." + p.graft()));
            Map<String, Object> state = p.growth() < 0 ? Txt.of("panel.relicforge.grove.unseen")
                    : p.growth() >= 1 ? Txt.of("panel.relicforge.grove.grown") : Txt.of("panel.relicforge.grove.growing", pct(p.growth()));
            Object where = p.distance() < 0 ? Txt.of("panel.relicforge.grove.elsewhere") : Txt.lit(Math.round(p.distance()) + "m");
            right.add(Widgets.text(Txt.of("panel.relicforge.grove.plant", plantName, state, where)));
        }
        if (count == 0) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.grove.bare"), MUTED)));
        if (spec.tree()) {
            right.add(Widgets.heading(Txt.of("panel.relicforge.grove.tree")));
            if (tree.standing()) {
                right.add(Widgets.text(Txt.of("panel.relicforge.grove.tree_at", tree.x(), tree.y(), tree.z(), Txt.lit(tree.dimension()))));
                right.add(Widgets.button(TREE_FELL, Txt.of("panel.relicforge.grove.tree_fell"), true).with("style", "danger").with("confirm", true));
            } else {
                right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.grove.tree_none"), MUTED)));
                right.add(Widgets.button(TREE_RAISE, Txt.of("panel.relicforge.grove.tree_raise"), tree.refused() == null).with("style", "primary"));
                if (tree.refused() != null) right.add(Widgets.text(Txt.colored(Txt.of(tree.refused()), REFUSED)));
            }
        }

        return new Page(PAGE, Txt.of("panel.relicforge.grove"),
                Widgets.row(new double[] {1.0, 1.3, 1.1}, Widgets.column(left), Widgets.column(mid), Widgets.column(right)));
    }

    /** What a use of the page changes: the library, and anything the world side must do ({@code world}, or ""). */
    public record Change(SeedLibrary library, String world) {}

    /**
     * {@code action} (already checked against the page) applied to the library. A crossing comes back with the child
     * already in the library and {@code world} {@link #CROSS}: the caller takes the levels and keeps it, or drops it.
     * The tree buttons change nothing here and come back as their {@code world}. View-only actions change nothing.
     */
    public static Change apply(SeedLibrary library, GroveSpec spec, PanelAction action, Map<String, String> view) {
        String w = action.widget();
        switch (w) {
            case SEED -> {
                int n = index(action.value());
                return new Change(library.picking(n), "");
            }
            case DISCARD -> {
                return library.seeds().size() > 1 ? new Change(library.without(library.selected()), "") : new Change(library, "");
            }
            case CROSS -> {
                if (!spec.cross()) return new Change(library, "");
                SeedLibrary crossed = library.crossing(library.selected(), partner(view, library), spec.library());
                return new Change(crossed, crossed == library ? "" : CROSS);
            }
            case TREE_RAISE, TREE_FELL -> {
                return new Change(library, spec.tree() ? w : "");
            }
            default -> {
                return new Change(library, "");
            }
        }
    }

    /** The seed the view crosses the picked one with: the one chosen, else the first other; -1 with no other. */
    static int partner(Map<String, String> view, SeedLibrary library) {
        int size = library.seeds().size(), sel = library.selected();
        int n = index(view.getOrDefault(PARTNER, ""));
        if (n >= 0 && n < size && n != sel) return n;
        for (int i = 0; i < size; i++) if (i != sel) return i;
        return -1;
    }

    /** A seed's name: its species, or the hybrid of its species and graft. */
    public static Map<String, Object> name(Seed s) {
        Map<String, Object> n = s.grafted()
                ? Txt.of("grove.relicforge.hybrid", Txt.of("grove.relicforge.species." + s.species()), Txt.of("grove.relicforge.species." + s.graft()))
                : Txt.of("grove.relicforge.species." + s.species());
        return s.grafted() ? Txt.colored(n, GRAFT) : n;
    }

    private static int index(String v) {
        try {
            return v == null || v.isEmpty() ? -1 : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String pct(double share) {
        return String.format(Locale.ROOT, "%.0f%%", share * 100);
    }
}
