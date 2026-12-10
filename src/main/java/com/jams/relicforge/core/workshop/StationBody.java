package com.jams.relicforge.core.workshop;

import java.util.List;
import java.util.Map;

/**
 * Expandable stations (Jams 2026-11-07, E1-E8 all A): every workshop station is a body the smith builds out from its
 * core plus parts they choose, as a Tinkers smeltery is walls plus drains.
 *
 * <ul>
 *   <li><b>Body.</b> The station's own body blocks, joined to the core side by side; its size (the core counts as one)
 *       sets the station's main number (the longest piece the anvil takes, the mill's wheel slots, the trough's bath).</li>
 *   <li><b>Grade.</b> The footing under the core and its body: three in four of those blocks set it (1 stone, 3
 *       Nether, 5 resonant), as the kiln's walls do.</li>
 *   <li><b>Parts.</b> Blocks touching the body. Each changes one rule of the station's game. The grade sets how many
 *       count ({@link #slots}): the nearest to the core first.</li>
 *   <li><b>Level</b>, the 1 to 5 summary everything older reads (windows, caps, the core's look): the grade's base
 *       plus one for every two parts ({@link #level}).</li>
 * </ul>
 *
 * This class is the rules; which block is which part lives with the game ({@code workshop.Stations}).
 */
public final class StationBody {
    private StationBody() {}

    /**
     * A part: its id, how many of it count at most, whether that is also capped by the body's size less one, and whether
     * it is a room part (workshop rooms, Jams 2026-11-07, K4 A): bolted parts work the station and must touch its body;
     * room parts are kept nearby and count anywhere in the station's room ({@link #ROOM_REACH}) or, in the open, within
     * {@link #OPEN_REACH} blocks on its floor. A room part serves every station in reach that uses it.
     */
    public record Part(String id, int max, boolean bySize, boolean room) {
        public Part(String id, int max, boolean bySize) {
            this(id, max, bySize, false);
        }

        public int cap(int size) {
            return bySize ? Math.min(max, Math.max(0, size - 1)) : max;
        }
    }

    /**
     * A station's body: the body block's id, how big it can be built (the core counts), and its parts. {@code under}: the
     * core stands on its body (Jams 2026-11-08: the Soul Font rests on a dais floor or stepped pyramid, the Armourer's
     * Stand on its planishing floor) instead of the body ringing it on its own layer.
     */
    public record Spec(String station, String body, int maxSize, List<Part> parts, boolean under) {
        public Part part(String id) {
            for (Part p : parts) if (p.id().equals(id)) return p;
            return null;
        }
    }

    private static Part p(String id, int max) {
        return new Part(id, max, false);
    }

    /** A room part (K4 A). */
    private static Part r(String id, int max) {
        return new Part(id, max, false, true);
    }

    /** How far from the core a room part counts inside a closed room, and in the open (K3 A). */
    public static final int ROOM_REACH = 16, OPEN_REACH = 6;
    /** In the open, how far above or below the core's layer a room part may stand and still be on its floor. */
    public static final int OPEN_RISE = 2;

    /** Every station may carry a Station Brace, as it took the old upgrades. */
    public static final Part BRACE = p("brace", 1);

    public static final Map<String, Spec> SPECS = Map.ofEntries(
            spec("forge_anvil", "anvil_bed", 3, p("horn", 1), p("hardy", 1), r("brazier", 1), r("hammer_rack", 2), r("slack_tub", 1)),
            spec("quench_trough", "quench_trough", 4, p("oil_cask", 1), r("ice_chest", 1), p("hoist", 1)),
            spec("grindstone_mill", "axle_frame", 3, new Part("wheel", 2, true), p("treadle", 1), p("drip_cooler", 1), p("water_wheel", 1)),
            under("armourers_stand", "planishing_floor", 10, r("stake_flat", 1), r("stake_dome", 1), r("stake_edge", 1), r("rivet_set", 2)),
            spec("balance_beam", "beam_span", 7, p("counterweight", 3), r("lantern", 1)),
            spec("lathe", "lathe_bed", 4, new Part("tool_rest", 3, false), p("flywheel", 1), p("treadle", 1), p("water_wheel", 1)),
            spec("stitching_frame", "frame_rail", 9, r("spool_rack", 3), r("loom", 1)),
            // Assemblies: the Assembly Bench (the Fitter's Bench grown, Q16 A). The vise holds the piece and its grade sets
            // how deep a frame's part tree goes; the strain gauge shows strain as a number; racks in the room offer their
            // parts; a test butt makes the stat bars read true; a rune lamp lights the rune flow.
            spec("fitters_bench", "bench_section", 3, p("vise", 1), p("strain_gauge", 1), r("parts_rack", 3), r("test_butt", 1),
                    r("rune_lamp", 1)),
            // The Casting Forge keeps its kiln (its walls are its body, the hollow its size); these are its parts.
            spec("relic_forge", "relic_forge", 27, p("bellows", 3), p("chimney", 4), p("spy_glass", 1), r("forge_shelf", 3)),
            // The font rests on its dais (font_rim, named Font Dais): a floor of them under it, or a stepped pyramid (1 + 9 + 25 under the font).
            under("soul_font", "font_rim", 36, r("candles", 4), r("soul_lantern", 4)),
            // The Attunement Circle (the Resonance Altar's core): it rests on Circle Flagstones; candles steady it and
            // amethyst makes its rings sing and clash louder (ResonanceGame.circle). Its standing stones are not parts.
            under("resonance_altar", "circle_floor", 10, r("candles", 4), r("amethyst", 2)),
            // The relic thread's benches (E8): the Jeweller's Bench (FacetGame.Lapidary), the Wire Bench
            // (WireGame.Drawbench) and the Inlay Bench (RuneScript.Desk).
            spec("jewellers_bench", "lapidary_board", 3, p("loupe", 3), r("cleaving_block", 1), r("iron_lap", 1), r("felt_buff", 1),
                    p("angle_plate", 1)),
            spec("wire_bench", "draw_run", 5, p("draw_plate", 2), r("annealing_furnace", 1), r("tallow_pot", 1), p("ratchet", 1)),
            spec("inlay_bench", "inlay_desk", 3, r("bookshelf", 3), r("rune_book", 1), p("copper_tray", 1), r("amethyst", 1)));

    /** The largest kiln hollow (workshop.Stations.CHAMBER_MAX). */
    public static final int CHAMBER_MAX = 27;

    /** How much higher a kiln melts for its chimney: half a level a block past the first. */
    public static int ceiling(int level, int chimney) {
        return Math.min(StationLevel.MAX, level + Math.max(0, chimney - 1) / 2);
    }

    /** How hard each pump of the bellows pushes: a quarter more for each bellows past the first (coarser, but quicker). */
    public static double pump(int bellows) {
        return 1 + 0.3 * (Math.max(1, Math.min(3, bellows)) - 1);
    }

    /** How much a Soul Font's candles and soul lanterns steady its binding: 6% a part. */
    public static double steadied(int parts) {
        return 1 + 0.06 * Math.max(0, parts);
    }

    private static Map.Entry<String, Spec> spec(String station, String body, int max, Part... parts) {
        return spec(station, body, max, false, parts);
    }

    /** A station that stands on its body (see {@link Spec}). */
    private static Map.Entry<String, Spec> under(String station, String body, int max, Part... parts) {
        return spec(station, body, max, true, parts);
    }

    private static Map.Entry<String, Spec> spec(String station, String body, int max, boolean under, Part... parts) {
        List<Part> all = new java.util.ArrayList<>(List.of(parts));
        all.add(BRACE);
        return Map.entry(station, new Spec(station, body, max, List.copyOf(all), under));
    }

    /** The station's body rules, or null for a block that isn't an expandable station. */
    public static Spec of(String station) {
        return SPECS.get(station);
    }

    /** How many parts a grade carries: 2 at Crude, 4 at Tempered, 6 at Resonant; none on no footing. */
    public static int slots(int grade) {
        return grade >= 5 ? 6 : grade >= 3 ? 4 : grade >= 1 ? 2 : 0;
    }

    /** A grade's base level: 1 Crude, 2 Tempered, 3 Resonant (0: no footing). */
    public static int base(int grade) {
        return grade >= 5 ? 3 : grade >= 3 ? 2 : grade >= 1 ? 1 : 0;
    }

    /** The station's level: the grade's base plus one for every two parts, at most 5. */
    public static int level(int grade, int parts) {
        int b = base(grade);
        return b == 0 ? 0 : Math.min(StationLevel.MAX, b + Math.max(0, Math.min(parts, slots(grade))) / 2);
    }

    /** The grade three in four of the footing blocks meet (each 0, 1, 3 or 5). */
    public static int grade(List<Integer> footing) {
        if (footing.isEmpty()) return 0;
        int n = footing.size(), g1 = 0, g3 = 0, g5 = 0;
        for (int g : footing) {
            if (g >= 1) g1++;
            if (g >= 3) g3++;
            if (g >= 5) g5++;
        }
        return g5 * 4 >= n * 3 ? 5 : g3 * 4 >= n * 3 ? 3 : g1 * 4 >= n * 3 ? 1 : 0;
    }

    /**
     * Which of the touching parts count, nearest the core first: {@code found} is the part ids in that order (one per
     * block). Each part counts up to its cap, and all of them up to the grade's slots.
     */
    public static Rig assemble(Spec spec, int size, int grade, List<String> found) {
        return assemble(spec, size, grade, found, List.of());
    }

    /**
     * Workshop rooms (K4 A): the same with the bolted parts touching the body ({@code bolted}, nearest first) counted
     * before the room parts in reach ({@code room}, nearest first). A room part found touching counts in either list.
     */
    public static Rig assemble(Spec spec, int size, int grade, List<String> bolted, List<String> room) {
        List<String> found = new java.util.ArrayList<>(bolted);
        found.addAll(room);
        return assembleInOrder(spec, size, grade, found);
    }

    private static Rig assembleInOrder(Spec spec, int size, int grade, List<String> found) {
        java.util.LinkedHashMap<String, Integer> parts = new java.util.LinkedHashMap<>();
        int slots = slots(grade), used = 0;
        for (String id : found) {
            if (used >= slots) break;
            Part part = spec.part(id);
            if (part == null) continue;
            int have = parts.getOrDefault(id, 0);
            if (have >= part.cap(size)) continue;
            parts.put(id, have + 1);
            used++;
        }
        return new Rig(spec.station(), Math.max(1, Math.min(spec.maxSize(), size)), grade, parts);
    }
}
