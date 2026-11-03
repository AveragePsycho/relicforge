package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * A mimic's disguise: a few blocks it pretends to be, made of what's around it. It looks over its
 * surroundings for a spot where a thing would belong (a doorway, a nook in a cave wall, a room's
 * edge, a gap between trees, a hall of pillars) and copies the materials it sees there, so the
 * disguise matches: the wall's own block, the forest's own wood, the stone the ore would grow in.
 * The more of its kind there is already (pillars among pillars, a tree among trees), the more it
 * likes the spot. Every disguise has one thing wrong with it ({@link Flaw}), so a careful player
 * can tell.
 *
 * @param form   what it's pretending to be
 * @param x      where it stands, relative to where it looked from (its feet go in this block)
 * @param blocks what it shows, relative to where it stands, as block states ({@code id[prop=value,...]})
 * @param facing which way it faces ({@code north}, {@code east}, {@code south} or {@code west})
 * @param flaw   what gives it away
 * @param score  how well it fits there (higher is better)
 */
public record Disguise(Form form, int x, int y, int z, List<Shown> blocks, String facing, Flaw flaw, double score) {

    /** One block of the disguise, relative to where it stands. */
    public record Shown(int x, int y, int z, String state) {}

    public enum Form {
        /** A column from floor to ceiling, of what the room's other pillars (or its ceiling) are made of. */
        PILLAR,
        /** The wall carrying on across a gap in it (a doorway, a squeeze in a cave): the corridor seems to end. */
        WALL,
        /** A door in a doorway, in a built wall. */
        DOOR,
        /** A seam of ore filling a nook in a rock wall, in the rock's own variant. */
        ORE_VEIN,
        /** A seat with its back to a built wall: stairs of the room's own material. */
        CHAIR,
        /** A barrel by a built wall (flipped: stood on its lid). */
        STORAGE,
        /** A young tree among trees, of their wood and leaves. */
        TREE,
        // The Abyss's (Abyss step 3): out in open water, hung from nothing, as everything there is.
        /** A buoy in its red and white bands, a length of chain hanging under it. */
        BUOY(true),
        /** A small boat floating upside down, its hull closed underneath. */
        LIFEBOAT(true),
        /** A lamp on a cable, lit, hanging in the dark. */
        LAMP(true),
        /** An office chair hanging on a cable, turning slowly. */
        HANGING_CHAIR(true),
        /** The worst one: a hull with a pocket of air under it. Put your head in it: it's water. Its bubbles don't rise. */
        AIR_POCKET(true),
        // The Plenum's (Nether step 2): plant against a Main's or a Valve Hall's wall. "Something in the pipework isn't a valve."
        /** A valve wheel on a stub of pipe. */
        VALVE,
        /** A pressure gauge stood against the wall. */
        GAUGE,
        /** A run of small pipe up the wall. */
        PIPE,
        /** A squat pressure drum. */
        DRUM,
        /** A heat seam glowing in a nook of the wall. */
        MAGMA,
        // The Interstice's (End step 5): on a Strand, or on the end stone round it.
        /** A binding stood proud on a Strand's top, in the Strand's own colours. */
        BINDING,
        /** A chorus plant growing out of the end stone. */
        CHORUS,
        /** An end rod stood on the floor. */
        END_ROD,
        // 2026-11-03 (threat package, idea 7): what players build.
        /**
         * One of the workstations it saw players set down near by (a crafting table, a furnace, a loom...), against a
         * built wall: one more than there were. Only copied, never made up: with none about, it never takes this form.
         */
        WORKSTATION;

        private final boolean water;

        Form() {
            this(false);
        }

        Form(boolean water) {
            this.water = water;
        }

        /** One of the Abyss's: it hides in open water, not on a floor. */
        public boolean water() {
            return water;
        }
    }

    /** The forms a mimic takes on land, and in the water. */
    public static final Set<Form> LAND = EnumSet.of(Form.PILLAR, Form.WALL, Form.DOOR, Form.ORE_VEIN, Form.CHAIR, Form.STORAGE, Form.TREE,
            Form.WORKSTATION),
            WATER = EnumSet.of(Form.BUOY, Form.LIFEBOAT, Form.LAMP, Form.HANGING_CHAIR, Form.AIR_POCKET),
            PLANT = EnumSet.of(Form.VALVE, Form.GAUGE, Form.PIPE, Form.DRUM, Form.MAGMA),
            STRAND = EnumSet.of(Form.BINDING, Form.CHORUS, Form.END_ROD);

    /** A shown cell that isn't a block: the air of an air pocket (drawn as the water's surface over it; really water). */
    public static final String POCKET = "relicforge:air_pocket";

    public enum Flaw {
        /** Swells and settles, a pixel each way, while nobody is looking at it. */
        BREATHES,
        /** Turns to face you again whenever you look away. */
        TURNS,
        /** One block is made of the wrong thing (a pillar block from elsewhere, ore in the wrong rock, leaves of another tree). */
        MISMATCH,
        /** Something is upside down or on its side (a door hung on the wrong side, a seat on the ceiling half, a log lying down). */
        FLIPPED
    }

    /** How far it looks: blocks out to each side, and down and up. */
    public static final int REACH = 6, DOWN = 3, UP = 3;

    /** The cells it fills as a hitbox: everything but a tree's leaves, and the water mimics' column (never an air pocket). */
    public List<Shown> body() {
        if (form != Form.TREE && !form.water()) return blocks;
        return blocks.stream().filter(b -> b.x == 0 && b.z == 0 && b.y >= 0 && !b.state.equals(POCKET)).toList();
    }

    /** How tall it stands, in blocks (its body's top). */
    public int height() {
        int h = 1;
        for (Shown b : body()) h = Math.max(h, b.y + 1);
        return h;
    }

    /**
     * Turned to face another way (a door or a seat turning to face you): its facing, and every block's turned by
     * the same amount (a seat's stairs face its back, not where it faces).
     */
    public Disguise facing(String to) {
        int from = dir(facing), by = dir(to) - from;
        if (from < 0 || dir(to) < 0) return this;
        List<Shown> b = new ArrayList<>();
        for (Shown s : blocks) {
            String st = s.state;
            for (int d = 0; d < 4; d++) {
                String key = "facing=" + DIR[d];
                if (st.contains(key + ",") || st.endsWith(key + "]")) {
                    st = st.replace(key, "facing=" + DIR[Math.floorMod(d + by, 4)]);
                    break;
                }
            }
            b.add(new Shown(s.x, s.y, s.z, st));
        }
        return new Disguise(form, x, y, z, b, to, flaw, score);
    }

    /** Which way it would turn to face something {@code dx, dz} away: a door only ever along its doorway, a seat any way. */
    public String towards(double dx, double dz) {
        boolean alongZ = facing.equals("north") || facing.equals("south");
        if (form == Form.DOOR) return alongZ ? (dz < 0 ? "north" : "south") : (dx < 0 ? "west" : "east");
        if (Math.abs(dz) >= Math.abs(dx)) return dz < 0 ? "north" : "south";
        return dx < 0 ? "west" : "east";
    }

    private static int dir(String name) {
        for (int d = 0; d < 4; d++) if (DIR[d].equals(name)) return d;
        return -1;
    }

    /** As a short JSON string, to sync and save (where it stands isn't kept: the mimic is there). */
    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("form", form.name());
        m.put("flaw", flaw.name());
        m.put("facing", facing);
        List<Object> bs = new ArrayList<>();
        for (Shown b : blocks) bs.add(List.of((double) b.x, (double) b.y, (double) b.z, b.state));
        m.put("blocks", bs);
        return Json.write(m);
    }

    /** Read back from {@link #toJson}; empty if it isn't one. */
    public static Optional<Disguise> fromJson(String text) {
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Shown> bs = new ArrayList<>();
            if (m.get("blocks") instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof List<?> e && e.size() == 4 && e.get(0) instanceof Number x && e.get(1) instanceof Number y
                            && e.get(2) instanceof Number z && e.get(3) instanceof String st) {
                        bs.add(new Shown(x.intValue(), y.intValue(), z.intValue(), st));
                    }
                }
            }
            if (bs.isEmpty()) return Optional.empty();
            return Optional.of(new Disguise(Form.valueOf((String) m.get("form")), 0, 0, 0, List.copyOf(bs), (String) m.get("facing"),
                    Flaw.valueOf((String) m.get("flaw")), 0));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    // north, east, south, west
    private static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};
    private static final String[] DIR = {"north", "east", "south", "west"};

    /**
     * The disguise it takes from here, if anywhere around fits one. Weighted towards the best
     * fitting spots, and towards nearer ones; the same surroundings and seed always give the same.
     */
    public static Optional<Disguise> pick(Surroundings w, long seed) {
        return pick(w, seed, LAND, d -> true);
    }

    /** The same, choosing only among {@code forms}, and only disguises {@code ok} accepts (the blocks exist, say). */
    public static Optional<Disguise> pick(Surroundings w, long seed, Set<Form> forms, Predicate<Disguise> ok) {
        List<Disguise> all = new ArrayList<>(candidates(w, seed).stream().filter(d -> forms.contains(d.form) && ok.test(d)).toList());
        if (all.isEmpty()) return Optional.empty();
        all.sort(Comparator.comparingDouble(Disguise::score).reversed());
        // Among its good options: the eight best, none under half as good as the best.
        double floor = all.get(0).score * 0.5;
        List<Disguise> best = all.subList(0, Math.min(8, all.size())).stream().filter(d -> d.score >= floor).toList();
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("disguise")));
        return Optional.ofNullable(r.pickWeighted(best, d -> (int) Math.round(d.score * 100)));
    }

    /** Every disguise that fits somewhere around, each scored. */
    public static List<Disguise> candidates(Surroundings w, long seed) {
        Seen seen = Seen.look(w);
        List<Disguise> out = new ArrayList<>();
        for (int y = -DOWN; y <= UP; y++) {
            for (int z = -REACH; z <= REACH; z++) {
                for (int x = -REACH; x <= REACH; x++) {
                    boolean land = w.empty(x, y, z) && w.solid(x, y - 1, z), water = !land && w.water(x, y, z);
                    if (!land && !water) continue;
                    double near = 1.0 / (1 + (Math.abs(x) + Math.abs(z) + Math.abs(y)) / 6.0);
                    SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.combine(Seeds.combine(x, y), z)));
                    for (Form f : Form.values()) {
                        if (f.water() != water) continue;
                        Disguise d = site(f, w, seen, x, y, z, r.fork(f.name()));
                        if (d != null && d.score > 0) out.add(new Disguise(d.form, d.x, d.y, d.z, d.blocks, d.facing, d.flaw, d.score * near));
                    }
                }
            }
        }
        return out;
    }

    /**
     * What its skin should look like when it moves about camouflaged instead of keeping still: the
     * block it's pressed closest against (the most common solid block within two of it).
     */
    public static String camo(Surroundings w) {
        Map<String, Integer> n = new HashMap<>();
        for (int y = -1; y <= 2; y++) {
            for (int z = -2; z <= 2; z++) {
                for (int x = -2; x <= 2; x++) {
                    if (w.solid(x, y, z)) n.merge(w.block(x, y, z), y == -1 ? 1 : 2, Integer::sum);
                }
            }
        }
        return top(n).orElse("minecraft:stone");
    }

    // ---------------------------------------------------------------- sites

    private static Disguise site(Form f, Surroundings w, Seen s, int x, int y, int z, SeededRandom r) {
        return switch (f) {
            case PILLAR -> pillar(w, s, x, y, z, r);
            case WALL, DOOR -> gap(f, w, s, x, y, z, r);
            case ORE_VEIN -> ore(w, s, x, y, z, r);
            case CHAIR, STORAGE -> seat(f, w, s, x, y, z, r);
            case TREE -> tree(w, s, x, y, z, r);
            case BUOY -> buoy(w, x, y, z, r);
            case LIFEBOAT -> boat(Form.LIFEBOAT, w, x, y, z, r);
            case AIR_POCKET -> boat(Form.AIR_POCKET, w, x, y, z, r);
            case LAMP, HANGING_CHAIR -> hung(f, w, x, y, z, r);
            case VALVE, GAUGE, PIPE, DRUM -> plant(f, w, x, y, z, r);
            case MAGMA -> seam(w, x, y, z, r);
            case BINDING -> binding(w, x, y, z, r);
            case CHORUS -> chorus(w, x, y, z, r);
            case END_ROD -> rod(w, x, y, z, r);
            case WORKSTATION -> station(w, s, x, y, z, r);
        };
    }

    /** Whether a block is the plant's own (a Main's steel, a Valve Hall's casing, a boiler). */
    static boolean plantWall(Surroundings w, int x, int y, int z) {
        String id = w.block(x, y, z);
        return w.solid(x, y, z) && (id.startsWith("relicforge:mainsteel_") || id.equals("relicforge:hall_casing") || id.equals("relicforge:boiler"));
    }

    /** Against one plant wall, open on the other three sides, with headroom: a valve, a gauge, a pipe run or a drum. */
    private static Disguise plant(Form f, Surroundings w, int x, int y, int z, SeededRandom r) {
        int tall = f == Form.GAUGE ? 1 : 2;
        if (air(w, x, y, z, tall + 1) < tall + 1) return null;
        int back = -1;
        for (int d = 0; d < 4; d++) {
            if (!w.solid(x + DX[d], y, z + DZ[d])) continue;
            if (back >= 0) return null;
            back = d;
        }
        if (back < 0 || !plantWall(w, x + DX[back], y, z + DZ[back])) return null;
        String out = DIR[(back + 2) % 4], in = DIR[back];
        List<Shown> b = new ArrayList<>();
        Flaw flaw;
        switch (f) {
            case VALVE -> {
                flaw = flaw(r, Flaw.BREATHES, Flaw.FLIPPED);
                boolean flip = flaw == Flaw.FLIPPED;
                b.add(new Shown(0, flip ? 1 : 0, 0, "relicforge:wall_pipes[facing=" + out + "]"));
                b.add(new Shown(0, flip ? 0 : 1, 0, "relicforge:valve_wheel[facing=" + out + "]"));
            }
            case GAUGE -> {
                flaw = flaw(r, Flaw.BREATHES, Flaw.TURNS);
                b.add(new Shown(0, 0, 0, "relicforge:main_gauge[facing=" + out + ",level=" + r.nextInt(5) + "]"));
            }
            case PIPE -> {
                flaw = flaw(r, Flaw.BREATHES, Flaw.FLIPPED);
                String face = flaw == Flaw.FLIPPED ? in : out;
                b.add(new Shown(0, 0, 0, "relicforge:wall_pipes[facing=" + face + "]"));
                b.add(new Shown(0, 1, 0, "relicforge:wall_pipes[facing=" + face + "]"));
            }
            default -> {
                flaw = flaw(r, Flaw.BREATHES, Flaw.FLIPPED);
                boolean flip = flaw == Flaw.FLIPPED;
                b.add(new Shown(0, 0, 0, "relicforge:boiler[facing=" + out + ",part=" + (flip ? 1 : 0) + "]"));
                b.add(new Shown(0, 1, 0, "relicforge:boiler[facing=" + out + ",part=" + (flip ? 0 : 1) + "]"));
            }
        }
        return new Disguise(f, x, y, z, b, out, flaw, 2.0);
    }

    /** A nook in a plant wall, closed in on three sides and over: a heat seam glowing there (or, wrong, a magma block). */
    private static Disguise seam(Surroundings w, int x, int y, int z, SeededRandom r) {
        int solid = 0, plant = 0;
        String facing = null;
        for (int d = 0; d < 4; d++) {
            int nx = x + DX[d], nz = z + DZ[d];
            if (w.solid(nx, y, nz)) {
                solid++;
                if (plantWall(w, nx, y, nz)) plant++;
            } else facing = DIR[d];
        }
        if (w.solid(x, y + 1, z)) {
            solid++;
            if (plantWall(w, x, y + 1, z)) plant++;
        }
        if (solid < 4 || plant < 3 || facing == null) return null;
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.MISMATCH);
        String block = flaw == Flaw.MISMATCH ? "minecraft:magma_block" : "relicforge:heat_seam";
        return new Disguise(Form.MAGMA, x, y, z, List.of(new Shown(0, 0, 0, block)), facing, flaw, 2.5);
    }

    // ---------------------------------------------------------------- the Interstice's

    /** On a Strand's top (its bundle under it), headroom over it: a binding in the bundle's own room and lay. */
    private static Disguise binding(Surroundings w, int x, int y, int z, SeededRandom r) {
        String under = w.state(x, y - 1, z);
        if (!under.startsWith("relicforge:strand_bundle") || air(w, x, y, z, 2) < 2) return null;
        String room = prop(under, "room"), axis = prop(under, "axis");
        if (room == null || axis == null) return null;
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.MISMATCH, Flaw.TURNS);
        // Wrong: a binding of another room's colours, or one wrapped across the Strand instead of round it.
        if (flaw == Flaw.MISMATCH) room = room.equals("annex") ? "lobby" : "annex";
        if (flaw == Flaw.TURNS) axis = axis.equals("x") ? "z" : "x";
        String shown = "relicforge:strand_binding[axis=" + axis + ",room=" + room + "]";
        return new Disguise(Form.BINDING, x, y, z, List.of(new Shown(0, 0, 0, shown)), axis.equals("x") ? "east" : "south", flaw, 2.5);
    }

    /** On bare end stone, open over it: a chorus plant two or three tall with its flower on top. */
    private static Disguise chorus(Surroundings w, int x, int y, int z, SeededRandom r) {
        if (!w.block(x, y - 1, z).equals("minecraft:end_stone") || air(w, x, y, z, 4) < 4) return null;
        int tall = 2 + r.nextInt(2);
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.FLIPPED);
        List<Shown> b = new ArrayList<>();
        for (int i = 0; i < tall; i++) {
            boolean flower = flaw == Flaw.FLIPPED ? i == 0 : i == tall - 1;
            b.add(new Shown(0, i, 0, flower ? "minecraft:chorus_flower[age=5]" : "minecraft:chorus_plant[down=" + (i > 0) + ",up=" + (i < tall - 1) + "]"));
        }
        return new Disguise(Form.CHORUS, x, y, z, b, "north", flaw, 1.5 + 0.2 * near(w, x, y, z, "minecraft:chorus_plant"));
    }

    /** On a floor of end stone or purpur: an end rod stood upright (or, wrong, hanging the wrong way up). */
    private static Disguise rod(Surroundings w, int x, int y, int z, SeededRandom r) {
        String floor = w.block(x, y - 1, z);
        if (!(floor.equals("minecraft:end_stone") || floor.startsWith("minecraft:purpur") || floor.equals("minecraft:end_stone_bricks"))
                || air(w, x, y, z, 2) < 2) return null;
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.FLIPPED);
        return new Disguise(Form.END_ROD, x, y, z, List.of(new Shown(0, 0, 0, "minecraft:end_rod[facing=" + (flaw == Flaw.FLIPPED ? "down" : "up") + "]")),
                "north", flaw, 1.2);
    }

    /** How many of {@code id} stand within two blocks round (x, y, z). */
    private static int near(Surroundings w, int x, int y, int z, String id) {
        int n = 0;
        for (int dy = -1; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) if (w.block(x + dx, y + dy, z + dz).equals(id)) n++;
        return Math.min(n, 5);
    }

    /** A property's value in a block state's text ({@code id[a=b,...]}), or null. */
    static String prop(String state, String key) {
        int i = state.indexOf('[');
        if (i < 0) return null;
        for (String kv : state.substring(i + 1, state.length() - 1).split(",")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(key)) return kv.substring(e + 1);
        }
        return null;
    }

    // ---------------------------------------------------------------- the Abyss's

    static final String PROP = "relicforge:abyss_prop[variant=";
    static final String CHAIN = PROP + "0,waterlogged=true]", HULL = PROP + "1,waterlogged=false]", GUNWALE = PROP + "2,waterlogged=true]",
            RED = PROP + "3,waterlogged=false]", WHITE = PROP + "4,waterlogged=false]", CABLE = PROP + "6,waterlogged=true]",
            BULB = PROP + "7,waterlogged=true]";

    /** Water all through the box (relative corners, inclusive). */
    private static boolean water(Surroundings w, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) if (!w.water(x, y, z)) return false;
        return true;
    }

    /** Things nearby it might hang among (chains, cables, hulls): a water mimic likes company too. */
    private static int company(Surroundings w, int x, int y, int z) {
        int n = 0;
        for (int dy = -3; dy <= 3; dy++) for (int dz = -4; dz <= 4; dz++) for (int dx = -4; dx <= 4; dx++) {
            if (w.block(x + dx, y + dy, z + dz).equals("relicforge:abyss_prop")) n++;
        }
        return Math.min(n, 12);
    }

    /** In open water, a block clear all round: a buoy (its bands in the wrong order, flipped), a chain hanging under it. */
    private static Disguise buoy(Surroundings w, int x, int y, int z, SeededRandom r) {
        if (!water(w, x - 1, y - 2, z - 1, x + 1, y + 3, z + 1)) return null;
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.FLIPPED);
        String a = flaw == Flaw.FLIPPED ? WHITE : RED, b = flaw == Flaw.FLIPPED ? RED : WHITE;
        List<Shown> out = List.of(new Shown(0, -2, 0, CHAIN), new Shown(0, -1, 0, CHAIN), new Shown(0, 0, 0, a), new Shown(0, 1, 0, b),
                new Shown(0, 2, 0, a));
        return new Disguise(Form.BUOY, x, y, z, out, "north", flaw, 1.0 + company(w, x, y, z) * 0.1);
    }

    /**
     * A small boat upside down (the mimic in the middle of its hull): three by three of hull with its gunwale round under it.
     * A lifeboat's underneath is hull (flipped: it floats the right way up, gunwale on top); an air pocket's is open in the
     * middle, a pocket of "air" under the hull.
     */
    private static Disguise boat(Form f, Surroundings w, int x, int y, int z, SeededRandom r) {
        if (!water(w, x - 2, y - 3, z - 2, x + 2, y + 1, z + 2)) return null;
        Flaw flaw = f == Form.AIR_POCKET ? Flaw.BREATHES : flaw(r, Flaw.BREATHES, Flaw.FLIPPED);
        int rim = flaw == Flaw.FLIPPED ? 1 : -1;
        List<Shown> out = new ArrayList<>();
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            out.add(new Shown(dx, 0, dz, HULL));
            boolean middle = dx == 0 && dz == 0;
            out.add(new Shown(dx, rim, dz, middle ? (f == Form.AIR_POCKET ? POCKET : HULL) : GUNWALE));
        }
        double score = (f == Form.AIR_POCKET ? 1.3 : 1.1) + company(w, x, y, z) * 0.1;
        return new Disguise(f, x, y, z, out, DIR[r.nextInt(4)], flaw, score);
    }

    /** Something hung on a cable from nothing: a lamp (lit, or one that should be dead but shines), or a chair that turns to you. */
    private static Disguise hung(Form f, Surroundings w, int x, int y, int z, SeededRandom r) {
        if (!water(w, x - 1, y - 1, z - 1, x + 1, y + 4, z + 1)) return null;
        String facing = DIR[r.nextInt(4)];
        List<Shown> out = new ArrayList<>();
        Flaw flaw;
        if (f == Form.LAMP) {
            flaw = flaw(r, Flaw.BREATHES, Flaw.MISMATCH);
            // (Mismatched, its cable is a chain halfway down.)
            out.add(new Shown(0, 0, 0, BULB));
            for (int i = 1; i <= 3; i++) out.add(new Shown(0, i, 0, flaw == Flaw.MISMATCH && i == 2 ? CHAIN : CABLE));
        } else {
            flaw = flaw(r, Flaw.BREATHES, Flaw.TURNS);
            out.add(new Shown(0, 0, 0, "relicforge:office_chair[facing=" + facing + ",waterlogged=true]"));
            for (int i = 1; i <= 3; i++) out.add(new Shown(0, i, 0, CABLE));
        }
        double score = (f == Form.LAMP ? 1.5 : 0.9) + company(w, x, y, z) * 0.1;
        return new Disguise(f, x, y, z, out, facing, flaw, score);
    }

    /** Floor to a ceiling 2 to 4 up, open on at least three sides all the way: where a pillar could stand. */
    private static Disguise pillar(Surroundings w, Seen s, int x, int y, int z, SeededRandom r) {
        int h = air(w, x, y, z, 5);
        if (h < 2 || h > 4 || !w.solid(x, y + h, z)) return null;
        for (int i = 0; i < h; i++) if (open(w, x, y + i, z) < 3) return null;
        String mat;
        double score;
        if (!s.pillars.isEmpty()) {
            mat = top(s.pillars).get();
            score = 2 + Math.min(4, s.pillarCount) * 1.5;
        } else {
            // A pillar where there are none: only out in the open (clear all round, diagonals too), under a real
            // ceiling (not a tree's crown), and not much liked.
            if (w.is(x, y + h, z, "leaves") || w.is(x, y + h, z, "log")) return null;
            for (int i = 0; i < h; i++) {
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if (w.solid(x + dx, y + i, z + dz)) return null;
            }
            mat = w.block(x, y + h, z);
            score = 0.3;
        }
        List<Shown> b = new ArrayList<>();
        for (int i = 0; i < h; i++) b.add(new Shown(0, i, 0, mat));
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.MISMATCH);
        if (flaw == Flaw.MISMATCH) {
            Optional<String> other = other(s.solids, mat);
            if (other.isPresent()) {
                int i = r.nextInt(h);
                b.set(i, new Shown(0, i, 0, other.get()));
            }
            else flaw = Flaw.BREATHES;
        }
        return new Disguise(Form.PILLAR, x, y, z, b, "north", flaw, score);
    }

    /**
     * A gap in a wall: solid either side along one line, open in front and behind, 2 or 3 high
     * under a lintel. The wall carries on across it; a 2-high gap in a built wall can be a door.
     */
    private static Disguise gap(Form f, Surroundings w, Seen s, int x, int y, int z, SeededRandom r) {
        int h = air(w, x, y, z, 4);
        if (h < 2 || h > 3 || !w.solid(x, y + h, z)) return null;
        for (int axis = 0; axis < 2; axis++) {
            // axis 0: the wall runs east-west (solid east and west, open north and south); axis 1 the other way.
            int sx = axis == 0 ? 1 : 0, sz = axis == 0 ? 0 : 1;
            boolean wall = true;
            for (int i = 0; i < h && wall; i++) {
                wall = w.solid(x + sx, y + i, z + sz) && w.solid(x - sx, y + i, z - sz)
                        && !w.solid(x + sz, y + i, z + sx) && !w.solid(x - sz, y + i, z - sx);
            }
            if (!wall) continue;
            boolean built = built(w, x + sx, y, z + sz) && built(w, x - sx, y, z - sz);
            String facing = axis == 0 ? (r.chance(0.5) ? "north" : "south") : (r.chance(0.5) ? "east" : "west");
            List<Shown> b = new ArrayList<>();
            if (f == Form.WALL) {
                for (int i = 0; i < h; i++) b.add(new Shown(0, i, 0, w.block(x + sx, y + i, z + sz)));
                Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.MISMATCH);
                if (flaw == Flaw.MISMATCH) {
                    Optional<String> other = other(s.solids, b.get(0).state);
                    if (other.isPresent()) b.set(h - 1, new Shown(0, h - 1, 0, other.get()));
                    else flaw = Flaw.BREATHES;
                }
                return new Disguise(Form.WALL, x, y, z, b, facing, flaw, built ? 1.5 : 1.0);
            }
            if (h != 2 || !built) return null;
            String id = top(s.doors).orElseGet(() -> {
                String m = w.block(x + sx, y, z + sz);
                return m.endsWith("_planks") ? m.substring(0, m.length() - "_planks".length()) + "_door" : "minecraft:oak_door";
            });
            // Flipped, it's hung on the wrong side: the hinge where the handle should be.
            Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.TURNS, Flaw.FLIPPED);
            String hinge = flaw == Flaw.FLIPPED ? "right" : "left";
            b.add(new Shown(0, 0, 0, id + "[facing=" + facing + ",half=lower,hinge=" + hinge + ",open=false]"));
            b.add(new Shown(0, 1, 0, id + "[facing=" + facing + ",half=upper,hinge=" + hinge + ",open=false]"));
            return new Disguise(Form.DOOR, x, y, z, b, facing, flaw, 3 + (s.doors.isEmpty() ? 0 : 2));
        }
        return null;
    }

    /** A nook in a rock wall (rock on at least four of its sides and over it): filled with a seam of ore. */
    private static Disguise ore(Surroundings w, Seen s, int x, int y, int z, SeededRandom r) {
        Map<String, Integer> rock = new HashMap<>();
        int solid = 0;
        String facing = null;
        for (int d = 0; d < 4; d++) {
            int nx = x + DX[d], nz = z + DZ[d];
            if (w.solid(nx, y, nz)) {
                solid++;
                if (w.is(nx, y, nz, "stone")) rock.merge(w.block(nx, y, nz), 1, Integer::sum);
            } else facing = DIR[d];
        }
        if (w.solid(x, y + 1, z)) {
            solid++;
            if (w.is(x, y + 1, z, "stone")) rock.merge(w.block(x, y + 1, z), 1, Integer::sum);
        }
        int rocky = rock.values().stream().mapToInt(Integer::intValue).sum();
        if (solid < 4 || rocky < 3 || facing == null) return null;
        String stone = top(rock).get();
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.MISMATCH);
        String ore = ore(flaw == Flaw.MISMATCH ? otherRock(stone) : stone, r);
        if (ore == null) return null;
        return new Disguise(Form.ORE_VEIN, x, y, z, List.of(new Shown(0, 0, 0, ore)), facing, flaw, 2.5);
    }

    /** Against one built wall, open on the other three sides, with headroom: a seat or a barrel. */
    private static Disguise seat(Form f, Surroundings w, Seen s, int x, int y, int z, SeededRandom r) {
        if (air(w, x, y, z, 2) < 2) return null;
        int back = -1;
        for (int d = 0; d < 4; d++) {
            if (!w.solid(x + DX[d], y, z + DZ[d])) continue;
            if (back >= 0) return null;
            back = d;
        }
        if (back < 0 || !built(w, x + DX[back], y, z + DZ[back])) return null;
        String wall = w.block(x + DX[back], y, z + DZ[back]);
        if (f == Form.STORAGE) {
            // Flipped, it stands on its lid (a barrel has no front to turn to you).
            Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.FLIPPED);
            String barrel = "minecraft:barrel[facing=" + (flaw == Flaw.FLIPPED ? "down" : "up") + ",open=false]";
            return new Disguise(Form.STORAGE, x, y, z, List.of(new Shown(0, 0, 0, barrel)), DIR[(back + 2) % 4], flaw, 0.8);
        }
        String stairs = top(s.stairs).orElseGet(() -> stairsOf(wall));
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.TURNS, Flaw.FLIPPED);
        String state = stairs + "[facing=" + DIR[back] + ",half=" + (flaw == Flaw.FLIPPED ? "top" : "bottom") + ",shape=straight]";
        return new Disguise(Form.CHAIR, x, y, z, List.of(new Shown(0, 0, 0, state)), DIR[(back + 2) % 4], flaw,
                1.5 + (s.stairs.isEmpty() ? 0 : 1));
    }

    /**
     * Against one built wall, open on the other three sides: one of the workstations it saw about, turned to face the
     * room, unlit if it was lit. Its flaw: it breathes, it turns to face you, or it's the wrong one (another of the
     * stations it saw, or a crafting table among furnaces).
     */
    private static Disguise station(Surroundings w, Seen s, int x, int y, int z, SeededRandom r) {
        if (s.stations.isEmpty() || air(w, x, y, z, 2) < 2) return null;
        int back = -1;
        for (int d = 0; d < 4; d++) {
            if (!w.solid(x + DX[d], y, z + DZ[d])) continue;
            if (back >= 0) return null;
            back = d;
        }
        if (back < 0 || !built(w, x + DX[back], y, z + DZ[back])) return null;
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.TURNS, Flaw.MISMATCH);
        String seen = top(s.stations).get();
        String state = flaw == Flaw.MISMATCH
                ? other(s.stations, seen).orElse(seen.startsWith("minecraft:crafting_table") ? "minecraft:furnace[facing=north,lit=false]" : "minecraft:crafting_table")
                : seen;
        state = state.replace("lit=true", "lit=false");
        String face = DIR[(back + 2) % 4];
        for (String d : DIR) state = state.replace("facing=" + d, "facing=" + face);
        int count = s.stations.values().stream().mapToInt(Integer::intValue).sum();
        return new Disguise(Form.WORKSTATION, x, y, z, List.of(new Shown(0, 0, 0, state)), face, flaw, 2.2 + Math.min(3, count) * 0.3);
    }

    /** On soil under open sky, with room for a trunk and a crown: a young tree of the wood about. */
    private static Disguise tree(Surroundings w, Seen s, int x, int y, int z, SeededRandom r) {
        if (!w.is(x, y - 1, z, "soil") || !w.sky(x, y, z)) return null;
        int trunk = r.nextInt(4, 6);
        if (air(w, x, y, z, trunk + 2) < trunk + 2) return null;
        for (int d = 0; d < 4; d++) if (w.solid(x + DX[d], y, z + DZ[d])) return null;
        String log = top(s.logs).orElse("minecraft:oak_log");
        String leaves = top(s.leaves).orElseGet(() -> log.endsWith("_log") ? log.substring(0, log.length() - 4) + "_leaves" : "minecraft:oak_leaves");
        Flaw flaw = flaw(r, Flaw.BREATHES, Flaw.MISMATCH, Flaw.FLIPPED);
        List<Shown> b = new ArrayList<>();
        int sideways = flaw == Flaw.FLIPPED ? r.nextInt(1, trunk - 1) : -1;
        for (int i = 0; i < trunk; i++) b.add(new Shown(0, i, 0, log + "[axis=" + (i == sideways ? "x" : "y") + "]"));
        String odd = flaw == Flaw.MISMATCH ? other(s.leaves, leaves).orElse(leaves.contains("birch") ? "minecraft:oak_leaves" : "minecraft:birch_leaves") : null;
        List<Shown> crown = new ArrayList<>();
        for (int ly = trunk - 2; ly <= trunk; ly++) {
            int rad = ly == trunk ? 1 : 2;
            for (int lz = -rad; lz <= rad; lz++) {
                for (int lx = -rad; lx <= rad; lx++) {
                    if (lx == 0 && lz == 0 && ly < trunk) continue;
                    if (Math.abs(lx) == rad && Math.abs(lz) == rad && (rad == 1 || r.chance(0.6))) continue;
                    if (!w.empty(x + lx, y + ly, z + lz)) continue;
                    crown.add(new Shown(lx, ly, lz, leaves + "[persistent=true]"));
                }
            }
        }
        if (odd != null && !crown.isEmpty()) {
            int at = r.nextInt(crown.size());
            Shown c = crown.get(at);
            crown.set(at, new Shown(c.x, c.y, c.z, odd + "[persistent=true]"));
        }
        b.addAll(crown);
        double score = s.logCount == 0 ? 0.6 : 2 + Math.min(4, s.logCount) * 0.75;
        return new Disguise(Form.TREE, x, y, z, b, DIR[r.nextInt(4)], flaw, score);
    }

    // ---------------------------------------------------------------- what it saw

    /** What it noticed around it in one look: the things it might hide among, and what they're made of. */
    private static final class Seen {
        final Map<String, Integer> pillars = new HashMap<>(), doors = new HashMap<>(), stairs = new HashMap<>(),
                logs = new HashMap<>(), leaves = new HashMap<>(), solids = new HashMap<>(), stations = new HashMap<>();
        int pillarCount, logCount;

        static Seen look(Surroundings w) {
            Seen s = new Seen();
            for (int z = -REACH; z <= REACH; z++) {
                for (int x = -REACH; x <= REACH; x++) {
                    boolean pillar = false, log = false;
                    for (int y = -DOWN; y <= UP + 2; y++) {
                        String id = w.block(x, y, z);
                        if (w.is(x, y, z, "door")) s.doors.merge(id, 1, Integer::sum);
                        if (w.is(x, y, z, "stairs")) s.stairs.merge(id, 1, Integer::sum);
                        if (w.is(x, y, z, "leaves")) s.leaves.merge(id, 1, Integer::sum);
                        if (w.is(x, y, z, "station")) s.stations.merge(w.state(x, y, z), 1, Integer::sum);
                        if (w.is(x, y, z, "log")) {
                            s.logs.merge(id, 1, Integer::sum);
                            log = true;
                        }
                        if (!w.solid(x, y, z)) continue;
                        if (built(w, x, y, z)) s.solids.merge(id, 1, Integer::sum);
                        // A free-standing column: this block and the one over it of the same thing, open all round (a door's jamb isn't).
                        if (y < UP + 2 && id.equals(w.block(x, y + 1, z)) && open(w, x, y, z) == 4 && open(w, x, y + 1, z) == 4
                                && !w.is(x, y, z, "log")) {
                            s.pillars.merge(id, 1, Integer::sum);
                            pillar = true;
                        }
                    }
                    if (pillar) s.pillarCount++;
                    if (log) s.logCount++;
                }
            }
            return s;
        }
    }

    // ---------------------------------------------------------------- helpers

    /** How many empty blocks there are going up from here, counting no further than max. */
    private static int air(Surroundings w, int x, int y, int z, int max) {
        int h = 0;
        while (h < max && w.empty(x, y + h, z)) h++;
        return h;
    }

    /** How many of its four sides are open. */
    private static int open(Surroundings w, int x, int y, int z) {
        int n = 0;
        for (int d = 0; d < 4; d++) if (!w.solid(x + DX[d], y, z + DZ[d])) n++;
        return n;
    }

    /** Made, not grown: solid, and not rock, soil or a tree. */
    private static boolean built(Surroundings w, int x, int y, int z) {
        return w.solid(x, y, z) && !w.is(x, y, z, "stone") && !w.is(x, y, z, "soil") && !w.is(x, y, z, "log") && !w.is(x, y, z, "leaves");
    }

    private static Optional<String> top(Map<String, Integer> counts) {
        return counts.entrySet().stream()
                .max(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).thenComparing(Map.Entry::getKey, Comparator.reverseOrder()))
                .map(Map.Entry::getKey);
    }

    /** The most common one that isn't {@code not}. */
    private static Optional<String> other(Map<String, Integer> counts, String not) {
        Map<String, Integer> m = new HashMap<>(counts);
        m.remove(not);
        return top(m);
    }

    private static Flaw flaw(SeededRandom r, Flaw... allowed) {
        return allowed[r.nextInt(allowed.length)];
    }

    /** Ore the rock would grow, leaning towards the tempting kinds; null for rock that grows none. */
    static String ore(String stone, SeededRandom r) {
        String[] kinds = {"diamond", "gold", "iron", "redstone", "lapis", "emerald", "copper", "coal"};
        int[] weight = {5, 4, 3, 2, 2, 1, 1, 1};
        String ns = "minecraft:";
        if (stone.equals(ns + "netherrack")) return ns + (r.chance(0.5) ? "nether_gold_ore" : "nether_quartz_ore");
        String prefix;
        if (stone.equals(ns + "deepslate") || stone.equals(ns + "tuff")) prefix = ns + "deepslate_";
        else if (stone.equals(ns + "stone") || stone.equals(ns + "andesite") || stone.equals(ns + "diorite") || stone.equals(ns + "granite")) prefix = ns;
        else return null;
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < kinds.length; i++) idx.add(i);
        int k = r.pickWeighted(idx, i -> weight[i]);
        return prefix + kinds[k] + "_ore";
    }

    /** Ore in the wrong rock: stone's ore below, deepslate's above. */
    private static String otherRock(String stone) {
        return stone.equals("minecraft:deepslate") || stone.equals("minecraft:tuff") ? "minecraft:stone" : "minecraft:deepslate";
    }

    /** Stairs to match a wall: planks to their stairs, bricks to brick stairs, anything else to oak. */
    static String stairsOf(String wall) {
        if (wall.endsWith("_planks")) return wall.substring(0, wall.length() - "_planks".length()) + "_stairs";
        if (wall.endsWith("_bricks")) return wall.substring(0, wall.length() - "_bricks".length()) + "_brick_stairs";
        if (wall.equals("minecraft:bricks")) return "minecraft:brick_stairs";
        return switch (wall) {
            case "minecraft:cobblestone", "minecraft:stone", "minecraft:sandstone", "minecraft:quartz_block", "minecraft:smooth_sandstone" ->
                    wall.replace("_block", "") + "_stairs";
            default -> "minecraft:oak_stairs";
        };
    }
}
