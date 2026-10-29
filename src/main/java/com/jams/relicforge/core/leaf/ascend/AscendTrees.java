package com.jams.relicforge.core.leaf.ascend;

import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.margin.MarginContent.Cond;
import com.jams.relicforge.core.leaf.margin.MarginContent.Proc;
import com.jams.relicforge.core.stats.Stats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every Path's Ascendancy (New Leaf depth pass, step 5; roster in the design doc's "Ascendancy roster" tab). Nodes with
 * no stats are rules, coded by id in {@code leaf.ascend}. Paths whose trees aren't written yet have none.
 */
public final class AscendTrees {
    private AscendTrees() {}

    private static final Map<Path, AscendTree> TREES = new EnumMap<>(Path.class);

    static {
        // Bloodcaster: the health they cast from, the bleeding they lay, the crew they pay for.
        tree(Path.BLOODCASTER, List.of("haemomancer", "sanguine_ward", "tithe"),
                List.of(rule("vein_tap"), rule("thin_blood"), when("sanguine_crown", Cond.HIGH_HEALTH, Stats.ELEMENT_POWER, 0.15, Stats.PHYSICAL_POWER, 0.15)),
                List.of(rule("open_wound"), rule("clotted_spear"), rule("arterial"), rule("exsanguinate"), rule("red_tide")),
                List.of(rule("scab"), when("thick_blood", Cond.LOW_HEALTH, Stats.KNOCKBACK_RES, 0.5, Stats.TOUGHNESS, 0.05),
                        proc("transfusion", Proc.OVERHEAL_ABSORB, 4), rule("second_pulse"), rule("clot")),
                List.of(rule("blood_price"), rule("shared_vein"), rule("haemal_sight"), rule("tithe_collector"), rule("red_tithe")),
                trial("blood_low_cast", 1), trial("blood_dry_boss", 1), trial("blood_casts", 200), trial("blood_keeper", 1));
    }

    /** The Path's Ascendancy, or null while it is unwritten. */
    public static AscendTree tree(Path path) {
        return path == null ? null : TREES.get(path);
    }

    public static List<AscendTree> all() {
        return List.copyOf(TREES.values());
    }

    /** The tree holding node {@code id}, or null. */
    public static AscendTree holding(String id) {
        for (AscendTree t : TREES.values()) if (t.node(id) != null) return t;
        return null;
    }

    // ---- building ----------------------------------------------------------------------------------------------------

    /** A node before its place is known. */
    private record Spec(String id, Cond when, Map<String, Double> stats, Proc proc, double value) {}

    private static void tree(Path path, List<String> branches, List<Spec> roots, List<Spec> b0, List<Spec> b1, List<Spec> b2,
                             AscendTree.Trial... trials) {
        List<AscendNode> nodes = new ArrayList<>();
        for (int i = 0; i < roots.size(); i++) nodes.add(place(roots.get(i), -1, i));
        List<List<Spec>> bs = List.of(b0, b1, b2);
        for (int b = 0; b < bs.size(); b++) for (int i = 0; i < bs.get(b).size(); i++) nodes.add(place(bs.get(b).get(i), b, i));
        TREES.put(path, new AscendTree(path, List.copyOf(branches), List.copyOf(nodes), List.of(trials)));
    }

    private static AscendNode place(Spec s, int branch, int tier) {
        return new AscendNode(s.id(), branch, tier, s.when(), s.stats(), s.proc(), s.value());
    }

    /** A rule node: what it does is coded by id. */
    private static Spec rule(String id) {
        return new Spec(id, Cond.ALWAYS, Map.of(), Proc.NONE, 0);
    }

    private static Spec stats(String id, Object... kv) {
        return new Spec(id, Cond.ALWAYS, map(kv), Proc.NONE, 0);
    }

    private static Spec when(String id, Cond when, Object... kv) {
        return new Spec(id, when, map(kv), Proc.NONE, 0);
    }

    private static Spec proc(String id, Proc proc, double value, Object... kv) {
        return new Spec(id, Cond.ALWAYS, map(kv), proc, value);
    }

    private static AscendTree.Trial trial(String id, int goal) {
        return new AscendTree.Trial(id, goal);
    }

    private static Map<String, Double> map(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return Collections.unmodifiableMap(m);
    }
}
