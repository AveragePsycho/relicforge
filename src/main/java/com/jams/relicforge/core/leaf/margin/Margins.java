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
        if (n == null || n.kind() == MarginNode.Kind.INCIPIT || !present(web, b, n)) return Result.UNKNOWN;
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
        if (target == null || target.kind() == MarginNode.Kind.INCIPIT || !present(web, b, target)) return null;
        if (b.planned(key)) return List.of();
        int n = web.nodes().size();
        int[] from = new int[n];
        java.util.Arrays.fill(from, -2);
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        Set<String> written = new HashSet<>(b.plan());
        for (MarginNode m : web.nodes()) {
            if (m.kind() == MarginNode.Kind.INCIPIT || written.contains(m.key()) || !present(web, b, m)) continue;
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
                if (from[a] != -2 || written.contains(m.key()) || !present(web, b, m)) continue;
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
        if (loosened(web, b, web.node(index), written)) return true;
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
        List<Set_> named = namedLit(web, b, lit);
        for (String k : lit) {
            MarginNode n = web.node(k);
            if (n == null) continue;
            switch (n.kind()) {
                case STROKE, GRAFT -> {
                    double f = (blank ? 2 : 1) * strokeBy(named, n);
                    if (f > 0) strokeStats(b, n).forEach((s, v) -> out.merge(s, v * f, Double::sum));
                }
                case GLOSS, GRAFT_GLOSS -> {
                    if (blank) continue;
                    MarginContent.Gloss g = glossAt(b, n);
                    // Palimpsest: a Gloss within its reach holds all the time.
                    boolean always = g != null && (g.when() == MarginContent.Cond.ALWAYS || near(named, n, "palimpsest"));
                    double f = glossBy(named, n);
                    if (g != null && always && !g.crew()) g.stats().forEach((s, v) -> out.merge(s, v * f, Double::sum));
                }
                case WELL -> {
                    Inkstone st = shown(web, b, lit, k);
                    if (st != null && !st.is("watching_ink")) st.mods().forEach((s, v) -> out.merge(s, v, Double::sum));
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
        return conditional(web, new MarginBook(), lit);
    }

    /** As above, with what the book's Inkstones do to them (and Watching Ink's stats, which hold near a crewmate). */
    public static List<MarginContent.Gloss> conditional(MarginWeb web, MarginBook b, List<String> lit) {
        List<MarginContent.Gloss> out = new ArrayList<>();
        if (keystonesLit(web, lit).contains("blank_page")) return out;
        List<Set_> named = namedLit(web, b, lit);
        for (String k : lit) {
            MarginNode n = web.node(k);
            if (n == null) continue;
            if (n.kind() == MarginNode.Kind.WELL) {
                Inkstone st = shown(web, b, lit, k);
                if (st != null && st.is("watching_ink") && !st.mods().isEmpty())
                    out.add(new MarginContent.Gloss("watching_ink", MarginContent.Cond.NEAR_CREW, st.mods(), MarginContent.Proc.NONE, 0, false));
                continue;
            }
            if (n.kind() != MarginNode.Kind.GLOSS && n.kind() != MarginNode.Kind.GRAFT_GLOSS) continue;
            MarginContent.Gloss g = glossAt(b, n);
            if (g == null) continue;
            boolean always = g.when() == MarginContent.Cond.ALWAYS || near(named, n, "palimpsest");
            if (always && !g.crew() && g.proc() == MarginContent.Proc.NONE) continue;
            double f = glossBy(named, n);
            if (f != 1 || always != (g.when() == MarginContent.Cond.ALWAYS)) {
                Map<String, Double> scaled = new LinkedHashMap<>();
                // A Palimpsested Gloss's stats are already counted steadily; only its crew share and proc stay here.
                if (!always || g.crew()) g.stats().forEach((st, v) -> scaled.put(st, v * f));
                g = new MarginContent.Gloss(g.id(), always ? MarginContent.Cond.ALWAYS : g.when(), scaled, g.proc(), g.value(), g.crew());
            }
            out.add(g);
        }
        return out;
    }

    // ---- Inkstones ---------------------------------------------------------------------------------------------------

    /** A Well holding a named stone, and that stone. */
    record Set_(MarginNode well, Inkstone stone) {}

    /** The stone set in Well {@code key}, or null. */
    public static Inkstone stone(MarginBook b, String key) {
        return Inkstone.decode(b.sockets().get(key));
    }

    /** Whether {@code a} lies within a named stone's reach of {@code b}. */
    public static boolean within(MarginNode a, MarginNode b) {
        double dx = a.x() - b.x(), dy = a.y() - b.y();
        return dx * dx + dy * dy <= Inkstone.REACH * Inkstone.REACH;
    }

    /** The named stones in the Wells of {@code where}. */
    static List<Set_> named(MarginWeb web, MarginBook b, java.util.Collection<String> where) {
        List<Set_> out = new ArrayList<>();
        if (b.sockets().isEmpty()) return out;
        for (Map.Entry<String, String> e : b.sockets().entrySet()) {
            MarginNode w = web.node(e.getKey());
            if (w == null || w.kind() != MarginNode.Kind.WELL || !where.contains(e.getKey())) continue;
            Inkstone st = Inkstone.decode(e.getValue());
            if (st != null && !st.plain()) out.add(new Set_(w, st));
        }
        return out;
    }

    static List<Set_> namedLit(MarginWeb web, MarginBook b, List<String> lit) {
        return named(web, b, new HashSet<>(lit));
    }

    static boolean near(List<Set_> named, MarginNode n, String id) {
        for (Set_ s : named) if (s.stone.is(id) && within(s.well, n)) return true;
        return false;
    }

    /** What a lit Stroke gives, times: Spilled Ink half again, a Blot nothing. */
    static double strokeBy(List<Set_> named, MarginNode n) {
        if (near(named, n, "blot")) return 0;
        return near(named, n, "spilled_ink") ? 1.5 : 1;
    }

    /** What a lit Gloss gives, times: Margin Note half again, a Blot twice. */
    static double glossBy(List<Set_> named, MarginNode n) {
        double f = 1;
        if (near(named, n, "margin_note")) f *= 1.5;
        if (near(named, n, "blot")) f *= 2;
        return f;
    }

    /**
     * The stone Well {@code key} shows while lit: its own, or (Looking-Glass Ink) a copy of the best plain stone lit
     * in another Well.
     */
    static Inkstone shown(MarginWeb web, MarginBook b, List<String> lit, String key) {
        Inkstone st = stone(b, key);
        if (st == null || !st.is("looking_glass_ink")) return st;
        Inkstone best = null;
        for (String k : lit) {
            if (k.equals(key)) continue;
            MarginNode n = web.node(k);
            Inkstone o = n != null && n.kind() == MarginNode.Kind.WELL ? stone(b, k) : null;
            if (o != null && o.plain() && (best == null || o.rank().ordinal() > best.rank().ordinal()
                    || (o.rank() == best.rank() && o.mods().size() > best.mods().size())))
                best = o;
        }
        return best;
    }

    /**
     * Whether a named stone in a written Well lets {@code n} be written with no road to it: Stray Thread (anything within
     * its reach) and Way Around (its Rubric, and anything within reach of that Rubric).
     */
    static boolean loosened(MarginWeb web, MarginBook b, MarginNode n, Set<String> written) {
        if (n == null || b.sockets().isEmpty()) return false;
        for (Set_ s : named(web, b, written)) {
            if (s.stone.is("stray_thread") && within(s.well, n)) return true;
            if (s.stone.is("way_around")) {
                MarginNode r = web.node("r." + s.stone.arg());
                if (r != null && (r == n || within(r, n))) return true;
            }
        }
        return false;
    }

    /** The Crown a lit Forbidden Margin lends, or "". */
    public static String forbidden(MarginWeb web, MarginBook b, List<String> lit) {
        for (Set_ s : namedLit(web, b, lit)) if (s.stone.is("forbidden_margin")) return s.stone.arg();
        return "";
    }

    // ---- deeds -------------------------------------------------------------------------------------------------------

    /**
     * The Margin's advancements (step 7) this book has earned with {@code lit}: "relics/margin_ink" (a place lit),
     * "relics/rubric" (a Rubric or Seal lit), "relics/gutter" (the Gutter open), "relics/inkstone" and
     * "relics/named_inkstone" (a lit Well holding one), "relics/quire" (one stitched) and "relics/large_quire" (all
     * three of a Large one's Glosses lit).
     */
    public static Set<String> deeds(MarginWeb web, MarginBook b, List<String> lit) {
        Set<String> out = new java.util.TreeSet<>();
        if (!lit.isEmpty()) out.add("relics/margin_ink");
        if (b.opened(GUTTER)) out.add("relics/gutter");
        Map<String, Integer> large = new java.util.HashMap<>();
        for (String k : lit) {
            MarginNode n = web.node(k);
            if (n == null) continue;
            if (n.kind().keystone()) out.add("relics/rubric");
            if (n.kind() == MarginNode.Kind.WELL) {
                Inkstone st = stone(b, k);
                if (st != null) out.add(st.plain() ? "relics/inkstone" : "relics/named_inkstone");
            }
            if (n.kind() == MarginNode.Kind.GRAFT_GLOSS) {
                Quire q = quire(b, bindingOf(n));
                if (q != null && q.size() == Quire.LARGE) large.merge(bindingOf(n), 1, Integer::sum);
            }
        }
        if (out.contains("relics/named_inkstone")) out.add("relics/inkstone");
        for (String k : b.sockets().keySet()) if (quire(b, k) != null) out.add("relics/quire");
        if (large.containsValue(3)) out.add("relics/large_quire");
        return out;
    }

    // ---- Quires ------------------------------------------------------------------------------------------------------

    /** The Quire stitched in Binding {@code key}, or null. */
    public static Quire quire(MarginBook b, String key) {
        return Quire.decode(b.sockets().get(key));
    }

    /** The Binding a Quire place hangs from. */
    public static String bindingOf(MarginNode n) {
        return "b." + MarginContent.SECTORS[n.sector()];
    }

    /** Whether place {@code n} is on the page: always, unless it is a Quire's and no Quire big enough grafts it on. */
    public static boolean present(MarginWeb web, MarginBook b, MarginNode n) {
        int need = MarginWeb.graftNeed(n.key());
        if (need == 0) return true;
        Quire q = quire(b, bindingOf(n));
        return q != null && q.size() >= need;
    }

    /** What a Stroke (or a Quire's grafted one) gives when lit. */
    public static Map<String, Double> strokeStats(MarginBook b, MarginNode n) {
        if (n.kind() != MarginNode.Kind.GRAFT) return n.stats();
        Quire q = quire(b, bindingOf(n));
        return q == null ? Map.of() : q.stroke();
    }

    /** The Gloss at {@code n}: its own, or the notable a Quire grafts there; null if neither. */
    public static MarginContent.Gloss glossAt(MarginBook b, MarginNode n) {
        if (n.kind() == MarginNode.Kind.GLOSS) return MarginContent.gloss(n.id());
        if (n.kind() != MarginNode.Kind.GRAFT_GLOSS) return null;
        Quire q = quire(b, bindingOf(n));
        return q == null ? null : q.notable(MarginWeb.graftNotable(n.key()));
    }

    /**
     * Stitches {@code quire} in written Binding {@code key} (null takes it out). Whatever was written on the old one's
     * places goes (they were its notables, not the new one's); the caller hands back the stones set in its Well.
     */
    public static Result stitch(MarginWeb web, MarginBook b, String key, Quire quire) {
        MarginNode n = web.node(key);
        if (n == null || n.kind() != MarginNode.Kind.BINDING) return Result.UNKNOWN;
        if (!b.planned(key)) return Result.NOT_WRITTEN;
        String sec = MarginContent.SECTORS[n.sector()];
        List<String> kept = new ArrayList<>();
        for (String k : b.plan()) {
            MarginNode m = web.node(k);
            if (m == null || MarginWeb.graftNeed(k) == 0 || m.sector() != n.sector()) kept.add(k);
        }
        b.socket(key, quire == null ? null : quire.encode());
        List<String> order = joinedOrder(web, b, kept);
        if (!order.equals(b.plan())) b.replan(order);
        return Result.OK;
    }

    /** Takes out (and returns) every Quire stitched in a Binding that is no longer written. */
    public static List<Quire> orphanQuires(MarginWeb web, MarginBook b) {
        List<Quire> out = new ArrayList<>();
        for (String k : new ArrayList<>(b.sockets().keySet())) {
            if (b.planned(k)) continue;
            Quire q = quire(b, k);
            if (q == null) continue;
            b.socket(k, null);
            out.add(q);
        }
        return out;
    }

    /** Takes out (and returns) every stone set in a Well that is no longer written. */
    public static List<Inkstone> orphans(MarginWeb web, MarginBook b) {
        List<Inkstone> out = new ArrayList<>();
        for (String k : new ArrayList<>(b.sockets().keySet())) {
            if (b.planned(k) || quire(b, k) != null) continue;
            Inkstone st = stone(b, k);
            b.socket(k, null);
            if (st != null) out.add(st);
        }
        return out;
    }

    /** Sets {@code stone} in written Well {@code key} (null takes it out). */
    public static Result socket(MarginWeb web, MarginBook b, String key, Inkstone stone) {
        MarginNode n = web.node(key);
        if (n == null || n.kind() != MarginNode.Kind.WELL) return Result.UNKNOWN;
        if (!b.planned(key)) return Result.NOT_WRITTEN;
        b.socket(key, stone == null ? null : stone.encode());
        // A stone that loosened the road may leave places cut off: they go (the caller hands back what they held).
        List<String> order = joinedOrder(web, b, b.plan());
        if (order.size() != b.plan().size()) b.replan(order);
        return Result.OK;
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
        return crewGlosses(web, new MarginBook(), lit);
    }

    /** As above, a Quire's notables counted. */
    public static Set<String> crewGlosses(MarginWeb web, MarginBook b, List<String> lit) {
        Set<String> out = new java.util.TreeSet<>();
        for (MarginContent.Gloss g : conditional(web, b, lit)) if (g.crew()) out.add(g.id());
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
