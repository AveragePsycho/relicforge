package com.jams.relicforge.core.leaf.margin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Margin's rules (New Leaf depth pass, 2026-10-29, Jams all A). A player's first page opens it.
 * <ul>
 *   <li><b>Ink</b> (Q1): 20 at page I, then 30 / 40 / 50 / 60. Kept for good.</li>
 *   <li><b>Pace</b> (Q2): one written place inks in per level, never past the Ink, in the order written.</li>
 *   <li><b>Plan</b> (Q3): kept through every page turn; at level 1 it is all outline and inks in again as they level.</li>
 *   <li><b>Rubrics and Seals</b> (Q5): 1 / 2 / 2 / 3 / 3 by page, together.</li>
 *   <li><b>Incipits</b> (Q6): one of six at page I, one more each page, the Gutter as well at page V.</li>
 *   <li><b>Erasure</b> (Q9): free while level 1 (just after a page turn) and once a day at a Ledger board; more with
 *       Erasure Slips.</li>
 * </ul>
 */
public final class Margins {
    private Margins() {}

    public static final int[] INK = {0, 20, 30, 40, 50, 60};
    public static final int[] KEYSTONES = {0, 1, 2, 2, 3, 3};
    public static final int GUTTER = 6;

    /** Why writing a place was refused (OK when it wasn't). */
    public enum Result { OK, CLOSED, UNKNOWN, ALREADY, NO_INK, NOT_JOINED, KEYSTONES, NOT_WRITTEN, CUTS_OFF, NO_SLOT }

    private static int clamp(int pages) {
        return Math.max(0, Math.min(INK.length - 1, pages));
    }

    /** Ink after {@code pages} pages. */
    public static int ink(int pages) {
        return INK[clamp(pages)];
    }

    /** Rubrics and Seals held at once after {@code pages} pages. */
    public static int keystones(int pages) {
        return KEYSTONES[clamp(pages)];
    }

    /** Rubrics and Seals {@code b} can hold after {@code pages} pages (the run's extra included). */
    public static int keystones(MarginBook b, int pages) {
        return keystones(pages) + b.extraKeystones();
    }

    /**
     * The inked places that work: Rubrics and Seals past the cap (one written under Unwritten, on a later page) sleep,
     * the last written first.
     */
    public static List<String> capped(MarginWeb web, MarginBook b, List<String> lit, int pages) {
        int cap = keystones(b, pages), n = 0;
        List<String> out = new ArrayList<>();
        for (String k : lit) {
            MarginNode m = web.node(k);
            if (m != null && m.kind().keystone() && ++n > cap) continue;
            out.add(k);
        }
        return out;
    }

    /** Rim Incipits that can be open after {@code pages} pages. */
    public static int rimIncipits(int pages) {
        return Math.min(6, clamp(pages));
    }

    /** Whether the Gutter can be open. */
    public static boolean gutterOpens(int pages) {
        return pages >= 5;
    }

    /**
     * How many written places are inked at {@code level} with {@code pages} pages: one per level, in the order
     * written, stopping at the first one still in pencil.
     */
    public static int inked(MarginBook b, int level, int pages) {
        int n = Math.max(0, Math.min(Math.min(level, ink(pages)), b.plan().size()));
        for (int i = 0; i < n; i++) if (b.pencilled(b.plan().get(i))) return i;
        return n;
    }

    /** The places that are inked now, in the order written. */
    public static List<String> lit(MarginBook b, int level, int pages) {
        return b.plan().subList(0, inked(b, level, pages));
    }

    /** Opens sector {@code s}'s Incipit (6 the Gutter). */
    public static Result open(MarginBook b, int s, int pages) {
        if (pages <= 0) return Result.CLOSED;
        if (s < 0 || s > GUTTER) return Result.UNKNOWN;
        if (b.opened(s)) return Result.ALREADY;
        if (s == GUTTER) {
            if (!gutterOpens(pages)) return Result.NO_SLOT;
        } else {
            int rim = 0;
            for (int o : b.incipits()) if (o != GUTTER) rim++;
            if (rim >= rimIncipits(pages)) return Result.NO_SLOT;
        }
        b.open(s);
        return Result.OK;
    }

    /** Whether {@code key} could be written next: what would refuse it, or OK. */
    public static Result check(MarginWeb web, MarginBook b, String key, int pages) {
        if (pages <= 0) return Result.CLOSED;
        MarginNode n = web.node(key);
        if (n == null || n.kind() == MarginNode.Kind.INCIPIT) return Result.UNKNOWN;
        if (b.planned(key)) return Result.ALREADY;
        if (b.plan().size() >= ink(pages)) return Result.NO_INK;
        if (!touches(web, b, n.index(), new HashSet<>(b.plan()))) return Result.NOT_JOINED;
        if (n.kind().keystone() && keystonesWritten(web, b) >= keystones(b, pages)) return Result.KEYSTONES;
        return Result.OK;
    }

    /** Writes {@code key} at the end of the plan, in ink (as at a board). */
    public static Result write(MarginWeb web, MarginBook b, String key, int pages) {
        return write(web, b, key, pages, true);
    }

    /** Writes {@code key} at the end of the plan: in ink at a board, in pencil away from one. */
    public static Result write(MarginWeb web, MarginBook b, String key, int pages, boolean atBoard) {
        Result r = check(web, b, key, pages);
        if (r == Result.OK) {
            b.write(key);
            if (atBoard) b.inkIn(pages);
            else b.pencil(key);
        }
        return r;
    }

    /** At a board: every pencilled place is inked in, on page {@code pages}. */
    public static void inkIn(MarginBook b, int pages) {
        b.inkIn(pages);
    }

    /** Erases {@code key}; refused if the rest would be cut off from every open Incipit. */
    public static Result erase(MarginWeb web, MarginBook b, String key) {
        if (!b.planned(key)) return Result.NOT_WRITTEN;
        List<String> rest = new ArrayList<>(b.plan());
        rest.remove(key);
        List<String> order = joinedOrder(web, b, rest);
        if (order.size() != rest.size()) return Result.CUTS_OFF;
        b.replan(order);
        if (web.node(key).kind() == MarginNode.Kind.HAND) b.choose(key, -1);
        return Result.OK;
    }

    /** Chooses {@code choice} (0-2) at a written Hand. */
    public static Result choose(MarginWeb web, MarginBook b, String hand, int choice) {
        MarginNode n = web.node(hand);
        if (n == null || n.kind() != MarginNode.Kind.HAND || choice < -1 || choice > 2) return Result.UNKNOWN;
        if (!b.planned(hand)) return Result.NOT_WRITTEN;
        b.choose(hand, choice);
        return Result.OK;
    }

    /** Whether an Erasure is free: at level 1 (just after a page turn) or the first at a board on {@code day}. */
    public static boolean freeErase(MarginBook b, int level, long day, boolean atBoard) {
        return level <= 1 || (atBoard && b.freeEraseDay() != day);
    }

    /** Whether erasing {@code key} costs nothing at all: pencil rubs out, and so does ink not yet lit by a level. */
    public static boolean rubsOut(MarginBook b, String key, int level, int pages) {
        return b.pencilled(key) || b.plan().indexOf(key) >= inked(b, level, pages);
    }

    /** Spends the day's free Erasure (when it wasn't free for being level 1). */
    public static void spendFreeErase(MarginBook b, long day) {
        b.usedFreeErase(day);
    }

    /** Rubrics and Seals written. */
    public static int keystonesWritten(MarginWeb web, MarginBook b) {
        int n = 0;
        for (String k : b.plan()) {
            MarginNode m = web.node(k);
            if (m != null && m.kind().keystone()) n++;
        }
        return n;
    }

    /**
     * {@code keys} in an order where each is joined to an open Incipit or one before it (their order kept where it
     * can be); keys that can't be joined at all are left out.
     */
    public static List<String> joinedOrder(MarginWeb web, MarginBook b, List<String> keys) {
        List<String> out = new ArrayList<>();
        Set<String> placed = new HashSet<>();
        List<String> waiting = new ArrayList<>(keys);
        boolean moved = true;
        while (moved && !waiting.isEmpty()) {
            moved = false;
            for (int i = 0; i < waiting.size(); i++) {
                String k = waiting.get(i);
                MarginNode n = web.node(k);
                if (n != null && touches(web, b, n.index(), placed)) {
                    out.add(k);
                    placed.add(k);
                    waiting.remove(i);
                    moved = true;
                    break;
                }
            }
        }
        return out;
    }

    /**
     * The shortest road of unwritten places to {@code key} (it last), from what is written or an open Incipit; null
     * if there is none. Rubrics and Seals are never passed through on the way; other sectors' Incipits are
     * crossroads, passed through for nothing.
     */
    public static List<String> road(MarginWeb web, MarginBook b, String key) {
        MarginNode target = web.node(key);
        if (target == null || target.kind() == MarginNode.Kind.INCIPIT) return null;
        if (b.planned(key)) return List.of();
        int n = web.nodes().size();
        int[] from = new int[n];
        java.util.Arrays.fill(from, -2);
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        Set<String> written = new HashSet<>(b.plan());
        for (MarginNode m : web.nodes()) {
            if (m.kind() == MarginNode.Kind.INCIPIT || written.contains(m.key())) continue;
            if (touches(web, b, m.index(), written)) {
                from[m.index()] = -1;
                queue.add(m.index());
            }
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            if (i == target.index()) break;
            if (web.node(i).kind().keystone()) continue;
            for (int a : web.adjacent(i)) {
                MarginNode m = web.node(a);
                if (from[a] != -2 || written.contains(m.key())) continue;
                if (m.kind() == MarginNode.Kind.INCIPIT && b.opened(m.sector() < 0 ? GUTTER : m.sector())) continue;
                from[a] = i;
                queue.add(a);
            }
        }
        if (from[target.index()] == -2) return null;
        java.util.LinkedList<String> out = new java.util.LinkedList<>();
        for (int i = target.index(); i >= 0; i = from[i])
            if (web.node(i).kind() != MarginNode.Kind.INCIPIT) out.addFirst(web.node(i).key());
        return out;
    }

    /** Whether place {@code index} touches an open Incipit or one of {@code written}. */
    static boolean touches(MarginWeb web, MarginBook b, int index, Set<String> written) {
        for (int a : web.adjacent(index)) {
            MarginNode n = web.node(a);
            if (n.kind() == MarginNode.Kind.INCIPIT) {
                if (b.opened(n.sector() < 0 ? GUTTER : n.sector())) return true;
                // Another sector's Incipit is a crossroads: written roads pass straight through it.
                for (int c : web.adjacent(a)) if (c != index && written.contains(web.node(c).key())) return true;
            } else if (written.contains(n.key())) return true;
        }
        return false;
    }

    /**
     * What the inked places give all the time: Strokes, Glosses that hold always (not crew ones: those are added
     * by whoever stands near), and the chosen Hands.
     */
    public static Map<String, Double> steadyStats(MarginWeb web, MarginBook b, List<String> lit) {
        Map<String, Double> out = new LinkedHashMap<>();
        // The Blank Page: Strokes give double, Glosses nothing.
        boolean blank = keystonesLit(web, lit).contains("blank_page");
        for (String k : lit) {
            MarginNode n = web.node(k);
            if (n == null) continue;
            switch (n.kind()) {
                case STROKE -> n.stats().forEach((s, v) -> out.merge(s, blank ? v * 2 : v, Double::sum));
                case GLOSS -> {
                    if (blank) continue;
                    MarginContent.Gloss g = MarginContent.gloss(n.id());
                    if (g != null && g.when() == MarginContent.Cond.ALWAYS && !g.crew())
                        g.stats().forEach((s, v) -> out.merge(s, v, Double::sum));
                }
                case HAND -> {
                    int c = b.hand(k);
                    if (c >= 0) {
                        String[] parts = n.id().split("\\.");
                        int s = java.util.Arrays.asList(MarginContent.SECTORS).indexOf(parts[0]);
                        int h = Integer.parseInt(parts[1]);
                        if (s >= 0) MarginContent.hand(s, h).get(c).stats().forEach((st, v) -> out.merge(st, v, Double::sum));
                    }
                }
                default -> { }
            }
        }
        return out;
    }

    /** The lit Glosses whose stats hold only sometimes, or go to the crew too. */
    public static List<MarginContent.Gloss> conditional(MarginWeb web, List<String> lit) {
        List<MarginContent.Gloss> out = new ArrayList<>();
        if (keystonesLit(web, lit).contains("blank_page")) return out;
        for (String k : lit) {
            MarginNode n = web.node(k);
            if (n == null || n.kind() != MarginNode.Kind.GLOSS) continue;
            MarginContent.Gloss g = MarginContent.gloss(n.id());
            if (g != null && (g.when() != MarginContent.Cond.ALWAYS || g.crew() || g.proc() != MarginContent.Proc.NONE)) out.add(g);
        }
        return out;
    }

    /**
     * What the Glosses that hold only sometimes give now: each lit Gloss whose condition is in {@code holding}, plus
     * every crew Gloss in {@code crew} (the reader's own and those of crewmates near them, each counted once however
     * many hold it). Always-on Glosses are left to {@link #steadyStats}.
     */
    public static Map<String, Double> whenStats(List<MarginContent.Gloss> conditional, Set<MarginContent.Cond> holding, Set<String> crew) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (MarginContent.Gloss g : conditional) {
            if (g.crew() || g.when() == MarginContent.Cond.ALWAYS || !holding.contains(g.when())) continue;
            g.stats().forEach((s, v) -> out.merge(s, v, Double::sum));
        }
        for (String id : new java.util.TreeSet<>(crew)) {
            MarginContent.Gloss g = MarginContent.gloss(id);
            if (g == null || !g.crew() || (g.when() != MarginContent.Cond.ALWAYS && !holding.contains(g.when()))) continue;
            g.stats().forEach((s, v) -> out.merge(s, v, Double::sum));
        }
        return out;
    }

    /** The ids of the lit crew Glosses (shared with crewmates near). */
    public static Set<String> crewGlosses(MarginWeb web, List<String> lit) {
        Set<String> out = new java.util.TreeSet<>();
        for (MarginContent.Gloss g : conditional(web, lit)) if (g.crew()) out.add(g.id());
        return out;
    }

    /** The conditions the lit Glosses wait on (what the server needs to watch). */
    public static Set<MarginContent.Cond> watched(List<MarginContent.Gloss> conditional) {
        Set<MarginContent.Cond> out = java.util.EnumSet.noneOf(MarginContent.Cond.class);
        for (MarginContent.Gloss g : conditional) if (g.when() != MarginContent.Cond.ALWAYS) out.add(g.when());
        return out;
    }

    /** The strongest lit Gloss with this proc's number (0: none lit). Procs of the same kind don't add up. */
    public static double proc(List<MarginContent.Gloss> conditional, MarginContent.Proc proc) {
        double best = 0;
        for (MarginContent.Gloss g : conditional) if (g.proc() == proc) best = Math.max(best, g.value());
        return best;
    }

    /** The lit Rubrics' and Seals' ids ("one_well", "many_ribbons"). */
    public static Set<String> keystonesLit(MarginWeb web, List<String> lit) {
        Set<String> out = new HashSet<>();
        for (String k : lit) {
            MarginNode n = web.node(k);
            if (n != null && n.kind().keystone()) out.add(n.id());
        }
        return out;
    }
}
