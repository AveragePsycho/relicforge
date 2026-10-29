package com.jams.relicforge.core.leaf.ascend;

import com.jams.relicforge.core.leaf.margin.MarginContent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Ascendancies' rules (New Leaf depth pass, step 5, Jams all A, Q7 A). Each of a Path's four hidden trials pays two
 * Marks when cleared, eight a run, so a run fills under half its eighteen nodes. A Mark takes a root node, or the next
 * node down a branch once any root node is taken. Taking is for the run: the next page gives every Mark back.
 */
public final class Ascends {
    private Ascends() {}

    public static final int MARKS_PER_TRIAL = 2;
    /** How far a trial reaches: crewmates on the same Path this close count it too. */
    public static final double CREW_RANGE = 32;

    public enum Result { OK, UNKNOWN, ALREADY, NO_MARKS, NOT_JOINED }

    /**
     * Unbound's Borrower: the Crowns that work on any page (no other Path's rule under them), so can be borrowed from
     * an earlier page's tree.
     */
    public static final java.util.Set<String> BORROWABLE = java.util.Set.of("clot", "iron_skin", "severed_meridian", "thousand_palms",
            "true_shape", "standing_arms", "murmuration", "living_steel", "second_skin", "named_metal", "plague_flask", "pressure_native",
            "undertow");

    /** Rubrics and Seals an Unbound run holds past the page's cap (Unwritten). */
    public static int extraKeystones(com.jams.relicforge.core.leaf.Path path, AscendBook b) {
        return path == com.jams.relicforge.core.leaf.Path.UNBOUND && b.has("unwritten") ? 1 : 0;
    }

    /** Kept Crowns an Unbound run may wear: one with Borrowed Crown, two with Palimpsest Soul. */
    public static int borrowSlots(AscendBook b) {
        return b.has("palimpsest_soul") ? 2 : b.has("borrowed_crown") ? 1 : 0;
    }

    /** The kept Crowns that could be borrowed (taken on an earlier page, and borrowable). */
    public static List<String> borrowable(AscendBook b) {
        List<String> out = new ArrayList<>();
        for (String c : b.capstones()) if (BORROWABLE.contains(c)) out.add(c);
        return out;
    }

    /** The borrowed Crowns that work now (as many as there are slots, first chosen first). */
    public static List<String> borrowing(AscendBook b) {
        List<String> out = new ArrayList<>();
        for (String c : b.borrowed()) if (out.size() < borrowSlots(b) && BORROWABLE.contains(c) && b.capstones().contains(c)) out.add(c);
        return out;
    }

    /** Borrows a kept Crown, or gives one back ({@code tree}: the Unbound tree walked now). */
    public static Result borrow(AscendTree tree, AscendBook b, String id) {
        if (tree == null || tree.path() != com.jams.relicforge.core.leaf.Path.UNBOUND || !borrowable(b).contains(id)) return Result.UNKNOWN;
        if (b.borrowed().contains(id)) {
            b.borrow(id, false);
            return Result.OK;
        }
        if (borrowing(b).size() >= borrowSlots(b)) return Result.NO_MARKS;
        b.borrow(id, true);
        return Result.OK;
    }

    /** Marks earned this run. */
    public static int earned(AscendBook b) {
        return b.done().size() * MARKS_PER_TRIAL;
    }

    /** Marks left to spend. */
    public static int marks(AscendBook b) {
        return Math.max(0, earned(b) - b.taken().size());
    }

    /** Whether node {@code id} could be taken now: what would refuse it, or OK. */
    public static Result check(AscendTree tree, AscendBook b, String id) {
        AscendNode n = tree == null ? null : tree.node(id);
        if (n == null) return Result.UNKNOWN;
        if (b.has(id)) return Result.ALREADY;
        if (!open(tree, b, n)) return Result.NOT_JOINED;
        if (marks(b) <= 0) return Result.NO_MARKS;
        return Result.OK;
    }

    /** Whether {@code n} is joined to what is taken: a root always; a branch node once a root and the one above it are. */
    public static boolean open(AscendTree tree, AscendBook b, AscendNode n) {
        if (n.root()) return true;
        boolean anyRoot = false;
        for (AscendNode r : tree.roots()) anyRoot |= b.has(r.id());
        if (!anyRoot) return false;
        if (n.tier() == 0) return true;
        for (AscendNode above : tree.branch(n.branch())) if (above.tier() == n.tier() - 1) return b.has(above.id());
        return false;
    }

    public static Result take(AscendTree tree, AscendBook b, String id) {
        Result r = check(tree, b, id);
        if (r == Result.OK) b.take(id, tree.node(id).capstone());
        return r;
    }

    /**
     * Adds {@code by} to a trial's count; true when that clears it (its Marks are earned). Trials of another Path, and
     * ones already cleared, are left alone.
     */
    public static boolean advance(AscendTree tree, AscendBook b, String trial, int by) {
        AscendTree.Trial t = tree == null ? null : tree.trial(trial);
        if (t == null || by <= 0 || b.cleared(trial)) return false;
        int to = (int) Math.min(t.goal(), (long) b.progress(trial) + by);
        if (to >= t.goal()) {
            b.clear(trial);
            return true;
        }
        b.advance(trial, to);
        return false;
    }

    /** A streak trial broken: its count back to nothing (cleared trials stay cleared). */
    public static void reset(AscendBook b, String trial) {
        if (!b.cleared(trial) && b.progress(trial) > 0) b.advance(trial, 0);
    }

    /** How much of a trial's blot has worn away (0 untouched, 1 cleared). */
    public static double worn(AscendTree tree, AscendBook b, AscendTree.Trial t) {
        if (b.cleared(t.id())) return 1;
        return Math.min(0.95, b.progress(t.id()) / (double) Math.max(1, t.goal()));
    }

    /** The taken nodes as Glosses (id "ascend.<id>"): those that hold only sometimes, or have a proc. */
    public static List<MarginContent.Gloss> conditional(AscendTree tree, AscendBook b) {
        List<MarginContent.Gloss> out = new ArrayList<>();
        if (tree == null) return out;
        for (String id : b.taken()) {
            AscendNode n = tree.node(id);
            if (n == null || (n.when() == MarginContent.Cond.ALWAYS && n.proc() == MarginContent.Proc.NONE)) continue;
            if (n.stats().isEmpty() && n.proc() == MarginContent.Proc.NONE) continue;
            out.add(new MarginContent.Gloss("ascend." + id, n.when(), n.stats(), n.proc(), n.value(), false));
        }
        return out;
    }

    /** What the taken nodes give all the time. */
    public static Map<String, Double> steady(AscendTree tree, AscendBook b) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (tree == null) return out;
        for (String id : b.taken()) {
            AscendNode n = tree.node(id);
            if (n != null && n.when() == MarginContent.Cond.ALWAYS) n.stats().forEach((s, v) -> out.merge(s, v, Double::sum));
        }
        return out;
    }
}
