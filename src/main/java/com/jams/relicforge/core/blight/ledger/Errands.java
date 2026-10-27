package com.jams.relicforge.core.blight.ledger;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Ledger's errands (rf234): its work away from the Blight, about relics, artifacts, the Backrooms and the world.
 * Each still points at something real: a wild rune trap or a structure where it stands, or an ask the Ledger posts each
 * day (the same for everyone, read off the day and the world's seed). An errand's strain is its difficulty (rarity
 * asked, level asked, how deep a level, what kind of structure), so Renown ranks open the harder ones as they do for
 * Hives. A taken errand stands in the book for {@link #LIFE} even after the board moves on.
 */
public final class Errands {
    private Errands() {}

    /** How long a taken errand stands: three days. */
    public static final long LIFE = 3 * 24000L;
    /** Whether an errand's work is in the Nether. */
    public static boolean nether(QuestKind k) {
        return k == QuestKind.GAUGES || k == QuestKind.SALVAGE || k == QuestKind.ROOT_CUT;
    }

    /** Whether an errand's work is in the End (the Interstice). */
    public static boolean end(QuestKind k) {
        return k == QuestKind.FIBRE || k == QuestKind.PLATING;
    }

    /** A Fibre errand asks for at least this much Strand fibre. */
    public static final int FIBRE_BASE = 12;
    /** A Plating errand asks for this many segments of its Strand cut clean. */
    public static final int PLATING_SEGMENTS = 2;

    /** A Plating errand on Strand {@code strand} (to a room called {@code room}), at its middle (x, y, z) in the End. */
    public static Board.Offer plating(long day, long strand, String room, int x, int y, int z, int hop) {
        long id = mix(strand ^ (day * 0x2545F4914F6CDD1DL)) & Long.MAX_VALUE;
        return new Board.Offer(Board.key(QuestKind.PLATING, Board.TargetType.ERRAND, id), QuestKind.PLATING, Board.TargetType.ERRAND, id,
                "minecraft:the_end", x, y, z, 45 + 15 * hop, PLATING_SEGMENTS, 1, 1, Spec.of("strand", Long.toString(strand), "room", room).toString());
    }

    /** A Gauges errand asks for this many different Mains' gauges. */
    public static final int NETHER_GAUGES = 3;

    /** The Backrooms levels, shallowest first, and how hard each is to reach and walk. */
    public static final List<String> LEVELS = List.of("lobby", "parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library");
    private static final int[] DEPTH = {10, 30, 50, 50, 70, 90, 110, 130};

    /** Structures a Delve may send you to, and how hard each is. */
    public static final Map<String, Integer> STRUCTURES = new LinkedHashMap<>();
    static {
        STRUCTURES.put("minecraft:desert_pyramid", 15);
        STRUCTURES.put("minecraft:jungle_pyramid", 15);
        STRUCTURES.put("minecraft:pillager_outpost", 25);
        STRUCTURES.put("minecraft:trail_ruins", 20);
        STRUCTURES.put("minecraft:stronghold", 40);
        STRUCTURES.put("minecraft:fortress", 45);
        STRUCTURES.put("minecraft:monument", 60);
        STRUCTURES.put("minecraft:mansion", 65);
        STRUCTURES.put("minecraft:bastion_remnant", 75);
        STRUCTURES.put("minecraft:ancient_city", 110);
    }

    /** Materials a Requisition may ask for, by how hard each is to come by. */
    static final String[][] MATERIALS = {
            {"iron", "gold", "copper", "quartz", "amethyst"},
            {"diamond", "emerald", "relic_shard", "facsimile_fang", "facsimile_plate", "facsimile_scale", "facsimile_rib"},
            {"netherite", "facsimile_eye", "facsimile_lure", "megalodon_jaw", "blight_ichor"},
            {"mutant_carapace", "mutant_heart"},
            {"hegemon_kernel"}};
    private static final int[] MATERIAL_DIFFICULTY = {5, 25, 50, 90, 160};

    static final String[] ELEMENTS = {"water", "fire", "ice", "earth", "corrosive", "force", "psychic", "lightning", "blood", "void", "spatial",
            "necrotic", "verdant"};
    static final String[] ROLES = {"active", "reactive", "passive"};
    static final String[] CATEGORIES = {"weapon", "armor", "tool", "trinket"};

    public static int difficulty(Rarity r) {
        return switch (r) {
            case COMMON -> 0;
            case UNCOMMON -> 15;
            case RARE -> 35;
            case FABLED -> 80;
            case MYTHIC -> 160;
        };
    }

    public static int depth(String level) {
        int i = LEVELS.indexOf(level);
        return i < 0 ? 10 : DEPTH[i];
    }

    /** Errands done in the Backrooms (a Cull of the Backrooms' Facsimiles, not of a Mutant wherever it walks). */
    public static boolean backrooms(Board.Offer o) {
        return switch (o.kind()) {
            case CHART, DESCEND, WAY_OUT -> true;
            case CULL -> !Spec.parse(o.spec()).get("where").equals("mutant");
            default -> false;
        };
    }

    /** Errands whose work can kill you (not the ones done at a workbench or a still). */
    public static boolean dangerous(QuestKind k) {
        return switch (k) {
            case DISARM, DELVE, CHART, DESCEND, WAY_OUT, CULL, BOUNTY -> true;
            default -> false;
        };
    }

    // --- what an errand asks -----------------------------------------------------------------------------------------

    /** What an errand asks, as {@code key=value} pairs ("rarity=rare;element=fire"). */
    public record Spec(Map<String, String> values) {
        public static Spec parse(String s) {
            Map<String, String> m = new LinkedHashMap<>();
            if (s != null) {
                for (String part : s.split(";")) {
                    int i = part.indexOf('=');
                    if (i > 0) m.put(part.substring(0, i), part.substring(i + 1));
                }
            }
            return new Spec(m);
        }

        public static Spec of(String... kv) {
            Map<String, String> m = new LinkedHashMap<>();
            for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
            return new Spec(m);
        }

        public String get(String k) {
            return values.getOrDefault(k, "");
        }

        public int num(String k) {
            try {
                return Integer.parseInt(get(k));
            } catch (NumberFormatException e) {
                return 0;
            }
        }

        @Override
        public String toString() {
            StringBuilder b = new StringBuilder();
            values.forEach((k, v) -> b.append(b.length() == 0 ? "" : ";").append(k).append('=').append(v));
            return b.toString();
        }
    }

    private static Rarity rarity(Spec s) {
        try {
            return s.get("rarity").isEmpty() ? Rarity.COMMON : Rarity.byId(s.get("rarity"));
        } catch (IllegalArgumentException e) {
            return Rarity.COMMON;
        }
    }

    private static Quality quality(Spec s) {
        try {
            return s.get("quality").isEmpty() ? Quality.FLAWED : Quality.valueOf(s.get("quality").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Quality.FLAWED;
        }
    }

    /** Whether a relic answers a Commission or a Forge errand. */
    public static boolean relic(Spec s, Rarity rarity, Collection<String> elements, Collection<String> roles) {
        if (!rarity.atLeast(rarity(s))) return false;
        if (!s.get("element").isEmpty() && !elements.contains(s.get("element"))) return false;
        return s.get("role").isEmpty() || roles.contains(s.get("role"));
    }

    /** Whether an artifact answers an Armourer or a Requisition errand. */
    public static boolean artifact(Spec s, String category, String kind, Quality quality, String material) {
        if (!s.get("category").isEmpty() && !s.get("category").equalsIgnoreCase(category)) return false;
        if (!s.get("kind").isEmpty() && !s.get("kind").equalsIgnoreCase(kind)) return false;
        if (!s.get("material").isEmpty() && !s.get("material").equals(material)) return false;
        return quality.ordinal() >= quality(s).ordinal();
    }

    /** Whether a brew answers a Brew errand (its aspects' kinds, lower case: "blessing", "elixir"...). */
    public static boolean brew(Spec s, Rarity rarity, Collection<String> kinds) {
        return rarity.atLeast(rarity(s)) && (s.get("aspect").isEmpty() || kinds.contains(s.get("aspect")));
    }

    // --- the day's errands -------------------------------------------------------------------------------------------

    /** The errands the Ledger posts on {@code day} (the same everywhere for one world). */
    public static List<Board.Offer> daily(long day, long seed) {
        List<Board.Offer> out = new ArrayList<>();
        long h = mix(seed ^ (day * 0x9E3779B97F4A7C15L));
        int n = 0;
        // Two Commissions: one by element, one by role; one a shade harder than the other.
        for (int i = 0; i < 2; i++) {
            Rarity r = new Rarity[]{Rarity.UNCOMMON, Rarity.RARE, Rarity.RARE, Rarity.FABLED}[(int) pick(h, n, 4) / (i == 0 ? 2 : 1)];
            Spec s = i == 0 ? Spec.of("rarity", r.id(), "element", ELEMENTS[(int) pick(h, n + 1, ELEMENTS.length)])
                    : Spec.of("rarity", r.id(), "role", ROLES[(int) pick(h, n + 1, ROLES.length)]);
            out.add(errand(QuestKind.COMMISSION, day, n, difficulty(r) + (i == 0 ? 5 : 0), 1, s));
            n += 2;
        }
        // Temper: level 5, 10 or 15.
        int lv = new int[]{5, 5, 10, 15}[(int) pick(h, n, 4)];
        out.add(errand(QuestKind.TEMPER, day, n++, lv == 5 ? 20 : lv == 10 ? 60 : 120, 1, Spec.of("level", "" + lv)));
        // Forge a relic.
        Rarity fr = new Rarity[]{Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC}[(int) pick(h, n, 4)];
        out.add(errand(QuestKind.FORGE, day, n++, difficulty(fr), 1, Spec.of("rarity", fr.id())));
        // Armourer: a category at a quality.
        String cat = CATEGORIES[(int) pick(h, n, CATEGORIES.length)];
        Quality q = new Quality[]{Quality.PLAIN, Quality.FINE, Quality.FINE, Quality.MASTERWORK}[(int) pick(h, n + 1, 4)];
        out.add(errand(QuestKind.ARMOURER, day, n, 10 + 15 * q.ordinal(), 1, Spec.of("category", cat, "quality", q.name().toLowerCase(Locale.ROOT))));
        n += 2;
        // Two Requisitions, one easy, one harder.
        for (int i = 0; i < 2; i++) {
            int tier = i == 0 ? (int) pick(h, n, 2) : 2 + (int) pick(h, n, 3);
            String m = MATERIALS[tier][(int) pick(h, n + 1, MATERIALS[tier].length)];
            out.add(errand(QuestKind.REQUISITION, day, n, MATERIAL_DIFFICULTY[tier], 1, Spec.of("material", m)));
            n += 2;
        }
        // The Backrooms: chart one level, reach another, find a way out, cull.
        String chart = LEVELS.get((int) pick(h, n++, LEVELS.size()));
        out.add(errand(QuestKind.CHART, day, n++, depth(chart), 6 + depth(chart) / 30, Spec.of("level", chart)));
        String deep = LEVELS.get(1 + (int) pick(h, n++, LEVELS.size() - 1));
        out.add(errand(QuestKind.DESCEND, day, n++, depth(deep), 1, Spec.of("level", deep)));
        out.add(errand(QuestKind.WAY_OUT, day, n++, 20, 1, Spec.of()));
        boolean mutant = pick(h, n++, 3) == 0;
        out.add(errand(QuestKind.CULL, day, n++, mutant ? 70 : 25, mutant ? 1 : 5 + (int) pick(h, n, 4), Spec.of("where", mutant ? "mutant" : "backrooms")));
        // Bounty and Brew.
        int heads = 2 + (int) pick(h, n++, 3);
        out.add(errand(QuestKind.BOUNTY, day, n++, 15 + heads * 10, heads, Spec.of()));
        Rarity br = new Rarity[]{Rarity.UNCOMMON, Rarity.RARE, Rarity.RARE, Rarity.FABLED}[(int) pick(h, n++, 4)];
        String aspect = new String[]{"", "blessing", "elixir", "cleanse"}[(int) pick(h, n++, 4)];
        Spec bs = aspect.isEmpty() ? Spec.of("rarity", br.id()) : Spec.of("rarity", br.id(), "aspect", aspect);
        out.add(errand(QuestKind.BREW, day, n++, difficulty(br) + (aspect.isEmpty() ? 0 : 5), 1, bs));
        // The Plenum (Nether expansion step 3): read its gauges, strip the Blight's plating, cut a root.
        out.add(errand(QuestKind.GAUGES, day, n++, 30, NETHER_GAUGES, Spec.of()));
        out.add(errand(QuestKind.SALVAGE, day, n++, 40, 6 + (int) pick(h, n, 5), Spec.of()));
        out.add(errand(QuestKind.ROOT_CUT, day, n++, 60, 1, Spec.of()));
        // The Interstice (step 7): fibre off its Strands, handed in at the board.
        out.add(errand(QuestKind.FIBRE, day, n, 35, FIBRE_BASE + 4 * (int) pick(h, n, 4), Spec.of()));
        return out;
    }

    private static Board.Offer errand(QuestKind k, long day, int n, int difficulty, int goal, Spec s) {
        long id = mix(day * 131 + n * 7L + k.ordinal() * 1_000_003L) & Long.MAX_VALUE;
        return new Board.Offer(Board.key(k, Board.TargetType.ERRAND, id), k, Board.TargetType.ERRAND, id, "", 0, 0, 0, difficulty,
                Math.max(1, goal), 1, 1, s.toString());
    }

    /** A wild rune trap where it stands (its id from its place). */
    public static Board.Offer trap(String dim, int x, int y, int z, int difficulty) {
        long id = trapId(dim, x, y, z);
        return new Board.Offer(Board.key(QuestKind.DISARM, Board.TargetType.TRAP, id), QuestKind.DISARM, Board.TargetType.TRAP, id, dim, x, y, z,
                difficulty, 1, 1, 1, "");
    }

    public static long trapId(String dim, int x, int y, int z) {
        return mix(dim.hashCode() * 31L + (((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y & 0xFFF))) & Long.MAX_VALUE;
    }

    /** A structure where it stands. */
    public static Board.Offer delve(String structure, String dim, int x, int y, int z) {
        long id = mix(structure.hashCode() * 0x9E3779B97F4A7C15L ^ dim.hashCode() ^ ((long) x << 32 | (z & 0xFFFFFFFFL))) & Long.MAX_VALUE;
        return new Board.Offer(Board.key(QuestKind.DELVE, Board.TargetType.STRUCTURE, id), QuestKind.DELVE, Board.TargetType.STRUCTURE, id, dim, x, y,
                z, STRUCTURES.getOrDefault(structure, 30), 1, 1, 1, Spec.of("structure", structure).toString());
    }

    // --- names -------------------------------------------------------------------------------------------------------

    /** What an errand's target is called on the board. */
    public static String name(Board.Offer o) {
        Spec s = Spec.parse(o.spec());
        return switch (o.kind()) {
            case COMMISSION, FORGE -> article(cap(s.get("rarity")) + (s.get("rarity").equals("mythic") || s.get("rarity").equals("fabled") ? "" : " or better")
                    + (s.get("element").isEmpty() ? "" : " " + s.get("element")) + (s.get("role").isEmpty() ? "" : " " + s.get("role")) + " relic");
            case TEMPER -> "A relic at level " + s.get("level");
            case ARMOURER -> article(cap(s.get("quality")) + " or better " + s.get("category").replace("armor", "armour piece"));
            case REQUISITION -> "An artifact of " + words(s.get("material"));
            case CHART, DESCEND -> level(s.get("level"));
            case WAY_OUT -> "An EXIT door";
            case CULL -> s.get("where").equals("mutant") ? "A Mutant Facsimile" : "Facsimiles in the Backrooms";
            case DISARM -> "A wild rune trap";
            case DELVE -> article(words(s.get("structure").replaceFirst("^[a-z_]+:", "").replace("_remnant", "")));
            case BOUNTY -> "Elite relic bearers";
            case GAUGES -> "Gauges on three Mains";
            case SALVAGE -> "Blight plating on the Mains";
            case ROOT_CUT -> "A root under a Hive";
            case FIBRE -> "Strand fibre";
            case PLATING -> "Plating on the Strand to " + s.get("room");
            case BREW -> article(cap(s.get("rarity")) + " or better " + (s.get("aspect").isEmpty() ? "draught" : s.get("aspect") + " draught"));
            default -> "";
        };
    }

    public static String level(String id) {
        return switch (id) {
            case "lobby" -> "The Lobby";
            case "boiler_rooms" -> "The Boiler Rooms";
            case "pool_rooms" -> "The Pool Rooms";
            default -> "The " + cap(id);
        };
    }

    private static String words(String id) {
        return id.replace('_', ' ');
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String article(String s) {
        if (s.isEmpty()) return s;
        char c = Character.toLowerCase(s.charAt(0));
        return ("aeiou".indexOf(c) >= 0 ? "An " : "A ") + Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private static long pick(long h, int n, int bound) {
        return Math.floorMod(mix(h + n * 0x632BE59BD9B4E019L), bound);
    }

    static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }
}
