package com.jams.relicforge.core.rune.works;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the shape a module's keystone completes (Runeworks). Shapes are parametric: a Crushing Wheel is any disc
 * of frame blocks 3, 5 or 7 across, a Wash Basin any flat pool of water walled and floored with them, and so on.
 * Bigger only means faster ({@link WorksRules#rate}); it never changes what the module does. Every module's
 * keystone is a frame block itself, and the module works at the lowest tier among its blocks.
 */
public final class Shapes {
    private Shapes() {}

    /** Largest pool a Wash Basin may hold, grates a Sifter may have, and hollow a Cistern may enclose. */
    public static final int MAX_WATER = 24, MAX_GRATES = 9, MAX_HOLLOW = 125, MAX_ANCHOR_HOLLOW = 343;
    /** A Kiln's flue: at least this tall to draw, and no taller counts. */
    public static final int MIN_FLUE = 3, MAX_FLUE = 6;
    /** The smallest inside of an Anchor, each way. */
    public static final int ANCHOR_INSIDE = 3;
    /** Most cells a Reaper's field may have (9 by 9). */
    public static final int MAX_FIELD = 81;
    /** A Reliquary's pillars: at least this tall, and no taller counts; how far each stands from the centre. */
    public static final int MIN_PILLAR = 2, MAX_PILLAR = 4, PILLAR_REACH = 2;
    /** A Concord's pillars (Emblems): how far out from the plinth they stand, the tallest that counts, the fewest it needs. */
    public static final int CONCORD_REACH = 2, CONCORD_TALLEST = 5, CONCORD_FEWEST = 3;
    /** Most blocks a Press's ram may have, and most cells inside a Cauldron's bowl. */
    public static final int MAX_RAM = 9, MAX_BOWL = 9;
    /** A Still's column: at least this tall, and no taller counts. */
    public static final int MIN_STILL = 3, MAX_STILL = 6;

    /**
     * What a keystone completes.
     *
     * @param problem null when it's whole, else a key under {@code works.relicforge.problem}
     * @param blocks  the frame blocks it's made of (the keystone among them)
     * @param space   what it works in: a basin's water, a sifter's grates, a kiln's flue, a hollow's inside, a press's gap,
     *                a mould's mouth, a chiller's core, a cauldron's bowl
     * @param size    how big: a wheel's or millstone's width, a basin's water, a sifter's grates, a flue's height, a hollow's
     *                volume, a ram's blocks, a chiller's cold (1 water to 4 blue ice), a still's height, a bowl's cells
     * @param tier    0 Crude, 1 Tempered, 2 Resonant: its weakest block's
     */
    public record Shape(ModuleKind kind, String problem, Set<Cell> blocks, Set<Cell> space, int size, int tier) {
        public boolean ok() {
            return problem == null;
        }

        static Shape broken(ModuleKind kind, String problem) {
            return new Shape(kind, problem, Set.of(), Set.of(), 0, 0);
        }
    }

    public static Shape find(ModuleKind kind, Terrain t, Cell key, Side face) {
        if (!t.frame(key)) return Shape.broken(kind, "not_frame");
        return switch (kind) {
            case CRUSH -> wheel(t, key, face);
            case WASH -> basin(t, key, face);
            case SIFT -> sifter(t, key);
            case KILN -> kiln(t, key, face);
            case CISTERN -> hollow(kind, t, key, face, MAX_HOLLOW);
            case ANCHOR -> anchor(t, key, face);
            case MILL -> mill(t, key, face);
            case PRESS -> press(t, key, face);
            case MOULD -> mould(t, key, face);
            case CHILL -> chiller(t, key);
            case STILL -> still(t, key, face);
            case CAULDRON -> cauldron(t, key, face);
            case ETCHER -> etcher(t, key, face);
            case RELIQUARY -> reliquary(t, key, face);
            case BORE -> bore(t, key, face);
            case TAP -> tap(t, key, face);
            case TENDER -> tender(t, key, face);
            // A Ticker is its keystone alone; its writ runs on whatever frame wall it's carved into.
            case TICKER -> made(ModuleKind.TICKER, new LinkedHashSet<>(Set.of(key)), Set.of(), 1, t);
            case CONSERVATOR -> plinth(t, key, face);
            case GOVERNOR -> governor(t, key, face);
            case REAPER -> reaper(t, key, face);
            case CONCORD -> concord(t, key, face);
            case GATEHOUSE -> gatehouse(ModuleKind.GATEHOUSE, t, key, face, MIN_GATE_W, MIN_GATE_H);
            case LODESTAR -> lodestar(t, key, face);
            case ORRERY -> orrery(t, key, face);
            case WELLSPRING -> wellspring(t, key, face);
            case REACTOR -> reactor(t, key, face);
            case SPIRE -> column(ModuleKind.SPIRE, t, key, face, MIN_SPIRE);
            case WARD -> column(ModuleKind.WARD, t, key, face, MIN_WARD);
            case QUICKENING -> clock(t, key, face);
            case GARDEN -> garden(t, key, face);
            case DEMESNE -> gatehouse(ModuleKind.DEMESNE, t, key, face, MIN_GATE_W, MIN_GATE_H);
            case CHOIR -> choir(t, key, face);
            case BREACH -> breach(t, key, face);
            case APOTHEOSIS -> crucible(t, key, face);
            case WITNESS -> witness(t, key, face);
        };
    }

    private static Shape made(ModuleKind kind, Set<Cell> blocks, Set<Cell> space, int size, Terrain t) {
        int tier = 2;
        for (Cell c : blocks) tier = Math.min(tier, Math.max(0, t.tier(c)));
        return new Shape(kind, null, Collections.unmodifiableSet(blocks), Collections.unmodifiableSet(space), size, tier);
    }

    /** The two directions across a face, square to each other. */
    static Side[] axes(Side face) {
        List<Side> across = face.across();
        Side a = across.get(0), b = null;
        for (Side s : across) if (s != a && s != a.opposite()) b = s;
        return new Side[] {a, b};
    }

    /** Whether offset (u, v) from a wheel's hub lies in a disc of radius r (3 wide is the full square). */
    public static boolean inDisc(int u, int v, int r) {
        return u * u + v * v <= r * r + r;
    }

    // --- Crushing Wheel ------------------------------------------------------------------------------

    private static Shape wheel(Terrain t, Cell key, Side face) {
        Side[] ax = axes(face);
        for (int r = 3; r >= 1; r--) {
            Set<Cell> disc = new LinkedHashSet<>();
            boolean whole = true;
            for (int u = -r; u <= r && whole; u++) {
                for (int v = -r; v <= r && whole; v++) {
                    if (!inDisc(u, v, r)) continue;
                    Cell c = key.step(ax[0], u).step(ax[1], v);
                    if (!t.frame(c)) whole = false;
                    else disc.add(c);
                }
            }
            if (whole) return made(ModuleKind.CRUSH, disc, Set.of(), 2 * r + 1, t);
        }
        return Shape.broken(ModuleKind.CRUSH, "crush_disc");
    }

    // --- Mana Governor (Create integration) ------------------------------------------------------------

    /**
     * A flat disc of frame blocks 5 or 3 across in the plane of the carved face, the keystone at its hub, with a frame axle
     * behind the hub. A Create shaft set against the keystone face is what it turns.
     */
    private static Shape governor(Terrain t, Cell key, Side face) {
        Cell axle = key.step(face.opposite());
        if (!t.frame(axle)) return Shape.broken(ModuleKind.GOVERNOR, "governor_axle");
        Side[] ax = axes(face);
        for (int r = 2; r >= 1; r--) {
            Set<Cell> disc = new LinkedHashSet<>();
            boolean whole = true;
            for (int u = -r; u <= r && whole; u++) {
                for (int v = -r; v <= r && whole; v++) {
                    if (!inDisc(u, v, r)) continue;
                    Cell c = key.step(ax[0], u).step(ax[1], v);
                    if (!t.frame(c)) whole = false;
                    else disc.add(c);
                }
            }
            if (whole) {
                disc.add(axle);
                return made(ModuleKind.GOVERNOR, disc, Set.of(), disc.size(), t);
            }
        }
        return Shape.broken(ModuleKind.GOVERNOR, "governor_disc");
    }

    // --- Wash Basin ----------------------------------------------------------------------------------

    private static Shape basin(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.WASH, "wash_side");
        Cell start = key.step(face.opposite());
        if (t.kind(start) != Terrain.Kind.WATER) return Shape.broken(ModuleKind.WASH, "wash_water");
        Set<Cell> water = flood(start, Side.FLAT, c -> t.kind(c) == Terrain.Kind.WATER, MAX_WATER);
        if (water == null) return Shape.broken(ModuleKind.WASH, "wash_big");
        if (water.size() < 2) return Shape.broken(ModuleKind.WASH, "wash_small");
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        for (Cell w : water) {
            Cell below = w.step(Side.DOWN);
            if (!t.frame(below)) return Shape.broken(ModuleKind.WASH, "wash_floor");
            blocks.add(below);
            for (Side s : Side.FLAT) {
                Cell n = w.step(s);
                if (water.contains(n)) continue;
                if (!t.frame(n)) return Shape.broken(ModuleKind.WASH, "wash_walls");
                blocks.add(n);
            }
        }
        return made(ModuleKind.WASH, blocks, water, water.size(), t);
    }

    // --- Tender --------------------------------------------------------------------------------------

    /** A Tender's column: at least this tall, and no taller counts. */
    public static final int MIN_TENDER = 2, MAX_TENDER = 4;

    /**
     * A Tender (design automation/writ-language): a column of 2 to 4 frame blocks, open above, carved on a side of its
     * lowest block. It must be Tempered or better. Its size is its height; its space the open block above it.
     */
    private static Shape tender(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.TENDER, "tender_side");
        if (t.frame(key.step(Side.DOWN))) return Shape.broken(ModuleKind.TENDER, "tender_foot");
        Set<Cell> blocks = new LinkedHashSet<>();
        int h = 0;
        while (h < MAX_TENDER && t.frame(key.step(Side.UP, h))) blocks.add(key.step(Side.UP, h++));
        if (h < MIN_TENDER) return Shape.broken(ModuleKind.TENDER, "tender_short");
        Cell above = key.step(Side.UP, h);
        if (t.frame(above)) return Shape.broken(ModuleKind.TENDER, "tender_tall");
        if (t.kind(above) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.TENDER, "tender_open");
        Shape made = made(ModuleKind.TENDER, blocks, Set.of(above), h, t);
        return made.tier() < Glyph.TEMPERED ? Shape.broken(ModuleKind.TENDER, "tender_tier") : made;
    }

    // --- Sifter --------------------------------------------------------------------------------------

    private static Shape sifter(Terrain t, Cell key) {
        Set<Cell> grates = new LinkedHashSet<>();
        for (Side s : Side.FLAT) {
            Cell n = key.step(s);
            if (t.kind(n) != Terrain.Kind.GRATE || grates.contains(n)) continue;
            Set<Cell> mesh = flood(n, Side.FLAT, c -> t.kind(c) == Terrain.Kind.GRATE, MAX_GRATES - grates.size());
            if (mesh == null) return Shape.broken(ModuleKind.SIFT, "sift_big");
            grates.addAll(mesh);
        }
        if (grates.isEmpty()) return Shape.broken(ModuleKind.SIFT, "sift_mesh");
        for (Cell g : grates) if (t.kind(g.step(Side.DOWN)) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.SIFT, "sift_drop");
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        return made(ModuleKind.SIFT, blocks, grates, grates.size(), t);
    }

    // --- Kiln ----------------------------------------------------------------------------------------

    private static Shape kiln(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.KILN, "kiln_side");
        Cell base = key.step(face.opposite());
        if (t.kind(base) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.KILN, "kiln_flue");
        Cell floor = base.step(Side.DOWN);
        if (!t.frame(floor)) return Shape.broken(ModuleKind.KILN, "kiln_floor");
        Set<Cell> blocks = new LinkedHashSet<>();
        Set<Cell> flue = new LinkedHashSet<>();
        blocks.add(floor);
        for (int h = 0; h < MAX_FLUE; h++) {
            Cell c = base.step(Side.UP, h);
            if (t.kind(c) != Terrain.Kind.AIR) break;
            List<Cell> walls = new ArrayList<>(4);
            for (Side s : Side.FLAT) walls.add(c.step(s));
            if (!walls.stream().allMatch(t::frame)) break;
            blocks.addAll(walls);
            flue.add(c);
        }
        if (flue.size() < MIN_FLUE) return Shape.broken(ModuleKind.KILN, "kiln_short");
        return made(ModuleKind.KILN, blocks, flue, flue.size(), t);
    }

    // --- Millstone -----------------------------------------------------------------------------------

    /** A flat disc 5 or 3 across, keystone on top at its hub, on a frame spindle under the hub with nothing else under it. */
    private static Shape mill(Terrain t, Cell key, Side face) {
        if (face != Side.UP) return Shape.broken(ModuleKind.MILL, "mill_top");
        Cell spindle = key.step(Side.DOWN);
        if (!t.frame(spindle)) return Shape.broken(ModuleKind.MILL, "mill_spindle");
        for (int r = 2; r >= 1; r--) {
            Set<Cell> disc = new LinkedHashSet<>();
            boolean whole = true;
            for (int u = -r; u <= r && whole; u++) {
                for (int v = -r; v <= r && whole; v++) {
                    if (!inDisc(u, v, r)) continue;
                    Cell c = key.step(Side.EAST, u).step(Side.SOUTH, v);
                    if (!t.frame(c)) whole = false;
                    else if (!c.equals(key) && t.kind(c.step(Side.DOWN)) != Terrain.Kind.AIR) whole = false;
                    else disc.add(c);
                }
            }
            if (whole) {
                disc.add(spindle);
                return made(ModuleKind.MILL, disc, Set.of(), 2 * r + 1, t);
            }
        }
        return Shape.broken(ModuleKind.MILL, "mill_disc");
    }

    // --- Press ---------------------------------------------------------------------------------------

    /** A ram of frame blocks (the keystone among them), each over a one-block gap and a frame bed. */
    private static Shape press(Terrain t, Cell key, Side face) {
        if (face == Side.DOWN) return Shape.broken(ModuleKind.PRESS, "press_face");
        java.util.function.Predicate<Cell> ram = c -> t.frame(c) && t.kind(c.step(Side.DOWN)) == Terrain.Kind.AIR;
        if (!ram.test(key)) return Shape.broken(ModuleKind.PRESS, "press_gap");
        Set<Cell> rams = flood(key, Side.FLAT, ram, MAX_RAM);
        if (rams == null) return Shape.broken(ModuleKind.PRESS, "press_big");
        Set<Cell> blocks = new LinkedHashSet<>(rams), gap = new LinkedHashSet<>();
        for (Cell r : rams) {
            Cell bed = r.step(Side.DOWN, 2);
            if (!t.frame(bed)) return Shape.broken(ModuleKind.PRESS, "press_bed");
            blocks.add(bed);
            gap.add(r.step(Side.DOWN));
        }
        return made(ModuleKind.PRESS, blocks, gap, rams.size(), t);
    }

    // --- Mould ---------------------------------------------------------------------------------------

    /** One frame block carved on top, open above: the item framed on it is what it casts. */
    private static Shape mould(Terrain t, Cell key, Side face) {
        if (face != Side.UP) return Shape.broken(ModuleKind.MOULD, "mould_top");
        Cell mouth = key.step(Side.UP);
        if (t.kind(mouth) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.MOULD, "mould_open");
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        return made(ModuleKind.MOULD, blocks, Set.of(mouth), 1, t);
    }

    // --- Chiller -------------------------------------------------------------------------------------

    /** A flat ring of eight frame blocks round a core of water or ice, the keystone one of the ring. */
    private static Shape chiller(Terrain t, Cell key) {
        boolean core = false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                Cell centre = new Cell(key.x() + dx, key.y(), key.z() + dz);
                int cold = t.chill(centre);
                if (cold <= 0) continue;
                core = true;
                Set<Cell> ring = new LinkedHashSet<>();
                boolean whole = true;
                for (int ux = -1; ux <= 1 && whole; ux++) {
                    for (int uz = -1; uz <= 1 && whole; uz++) {
                        if (ux == 0 && uz == 0) continue;
                        Cell c = new Cell(centre.x() + ux, centre.y(), centre.z() + uz);
                        if (!t.frame(c)) whole = false;
                        else ring.add(c);
                    }
                }
                if (whole) return made(ModuleKind.CHILL, ring, Set.of(centre), cold, t);
            }
        }
        return Shape.broken(ModuleKind.CHILL, core ? "chill_ring" : "chill_core");
    }

    // --- Still ---------------------------------------------------------------------------------------

    /** A column of frame blocks 3 to 6 tall rising from the keystone, carved on the side at its foot. */
    private static Shape still(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.STILL, "still_side");
        Set<Cell> column = new LinkedHashSet<>();
        for (int h = 0; h < MAX_STILL; h++) {
            Cell c = key.step(Side.UP, h);
            if (!t.frame(c)) break;
            column.add(c);
        }
        if (column.size() < MIN_STILL) return Shape.broken(ModuleKind.STILL, "still_short");
        return made(ModuleKind.STILL, column, Set.of(), column.size(), t);
    }

    /** The faces of a Still's column looking out to the side: where its coil of conduits is carved. */
    public static Set<Cell.Face> coilFaces(Shape s) {
        Set<Cell.Face> out = new LinkedHashSet<>();
        for (Cell b : s.blocks()) for (Side side : Side.FLAT) out.add(b.face(side));
        return out;
    }

    // --- Cauldron ------------------------------------------------------------------------------------

    /** A bowl one deep: up to nine cells of air or water, floored and walled with frame blocks, keystone on its outer wall. */
    private static Shape cauldron(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.CAULDRON, "cauldron_side");
        Cell start = key.step(face.opposite());
        java.util.function.Predicate<Cell> inside = c -> t.kind(c) == Terrain.Kind.AIR || t.kind(c) == Terrain.Kind.WATER;
        if (!inside.test(start)) return Shape.broken(ModuleKind.CAULDRON, "cauldron_open");
        Set<Cell> bowl = flood(start, Side.FLAT, inside, MAX_BOWL);
        if (bowl == null) return Shape.broken(ModuleKind.CAULDRON, "cauldron_big");
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        for (Cell b : bowl) {
            Cell below = b.step(Side.DOWN);
            if (!t.frame(below)) return Shape.broken(ModuleKind.CAULDRON, "cauldron_floor");
            blocks.add(below);
            for (Side s : Side.FLAT) {
                Cell n = b.step(s);
                if (bowl.contains(n)) continue;
                if (!t.frame(n)) return Shape.broken(ModuleKind.CAULDRON, "cauldron_walls");
                blocks.add(n);
            }
        }
        return made(ModuleKind.CAULDRON, blocks, bowl, bowl.size(), t);
    }

    // --- Etcher --------------------------------------------------------------------------------------

    /** An Inscription Table behind the keystone, with frame blocks stood on at least three of its four sides (the keystone one). */
    private static Shape etcher(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.ETCHER, "etcher_side");
        Cell table = key.step(face.opposite());
        if (!t.table(table)) return Shape.broken(ModuleKind.ETCHER, "etcher_table");
        Set<Cell> blocks = new LinkedHashSet<>();
        for (Side s : Side.FLAT) {
            Cell c = table.step(s);
            if (t.frame(c)) blocks.add(c);
        }
        if (blocks.size() < 3) return Shape.broken(ModuleKind.ETCHER, "etcher_stand");
        return made(ModuleKind.ETCHER, blocks, Set.of(table), blocks.size(), t);
    }

    // --- Reliquary -----------------------------------------------------------------------------------

    /**
     * Four frame pillars {@link #PILLAR_REACH} from a centre block on its four sides, all from the same level, the keystone
     * at the foot of one and carved facing the centre. Its size is its shortest pillar.
     */
    private static Shape reliquary(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.RELIQUARY, "reliquary_side");
        Cell centre = key.step(face, PILLAR_REACH);
        Terrain.Kind ck = t.kind(centre);
        if (ck != Terrain.Kind.SOLID && ck != Terrain.Kind.FRAME) return Shape.broken(ModuleKind.RELIQUARY, "reliquary_centre");
        Set<Cell> blocks = new LinkedHashSet<>();
        int shortest = MAX_PILLAR;
        for (Side s : Side.FLAT) {
            Cell foot = centre.step(s, PILLAR_REACH);
            int h = 0;
            while (h < MAX_PILLAR && t.frame(foot.step(Side.UP, h))) blocks.add(foot.step(Side.UP, h++));
            if (h < MIN_PILLAR) return Shape.broken(ModuleKind.RELIQUARY, "reliquary_pillars");
            shortest = Math.min(shortest, h);
        }
        return made(ModuleKind.RELIQUARY, blocks, Set.of(centre), shortest, t);
    }

    // --- Concord (Emblems) ---------------------------------------------------------------------------

    /** One of a Concord's pillars: where it stands and how tall it is (0 where there's none). */
    public record Pillar(Cell foot, int height) {
        public Cell top() {
            return foot.step(Side.UP, Math.max(0, height - 1));
        }
    }

    /** The eight places round a plinth a Concord's pillars may stand, clockwise from north. */
    private static final int[][] RING = {{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};

    /** The pillars standing round {@code plinth}, clockwise from north, each as tall as its frame blocks go (up to {@link #CONCORD_TALLEST}). */
    public static List<Pillar> concordPillars(Terrain t, Cell plinth) {
        List<Pillar> out = new ArrayList<>();
        for (int[] r : RING) {
            Cell foot = plinth.add(r[0] * CONCORD_REACH, 0, r[1] * CONCORD_REACH);
            int h = 0;
            while (h < CONCORD_TALLEST && t.frame(foot.step(Side.UP, h))) h++;
            if (h > 0) out.add(new Pillar(foot, h));
        }
        return out;
    }

    /** Pillars a Concord of each tier may have: Crude 3, Tempered 4, Resonant 6 (Emblems, Q11). */
    public static int concordPillarCap(int tier) {
        return tier >= 2 ? 6 : tier == 1 ? 4 : 3;
    }

    /**
     * A plinth carved on top, ringed by 3 to 6 frame pillars {@link #CONCORD_REACH} out (on its sides or corners) from
     * the plinth's own level; its tier caps how many. A relic framed on each pillar's top, the blank framed on the
     * plinth. Its size is its pillars; their tops are what it works in, clockwise from north.
     */
    private static Shape concord(Terrain t, Cell key, Side face) {
        if (face != Side.UP) return Shape.broken(ModuleKind.CONCORD, "concord_top");
        List<Pillar> pillars = concordPillars(t, key);
        if (pillars.size() < CONCORD_FEWEST) return Shape.broken(ModuleKind.CONCORD, "concord_pillars");
        Set<Cell> blocks = new LinkedHashSet<>(), tops = new LinkedHashSet<>();
        blocks.add(key);
        for (Pillar p : pillars) {
            for (int h = 0; h < p.height(); h++) blocks.add(p.foot().step(Side.UP, h));
            tops.add(p.top());
        }
        Shape s = made(ModuleKind.CONCORD, blocks, tops, pillars.size(), t);
        if (pillars.size() > concordPillarCap(s.tier())) return Shape.broken(ModuleKind.CONCORD, "concord_tier");
        return s;
    }

    // --- Bore ----------------------------------------------------------------------------------------

    /** A flat ring of frame blocks round an open hole 3 or 1 wide, the keystone one of the ring, carved on top. Size: the hole's width. */
    private static Shape bore(Terrain t, Cell key, Side face) {
        if (face != Side.UP) return Shape.broken(ModuleKind.BORE, "bore_top");
        boolean hole = false;
        for (int w : new int[] {3, 1}) {
            int h = w / 2, ring = h + 1;
            for (int cx = -ring; cx <= ring; cx++) {
                for (int cz = -ring; cz <= ring; cz++) {
                    // The keystone must sit on the ring round a hole centred at (cx, cz) from it.
                    if (Math.max(Math.abs(cx), Math.abs(cz)) != ring) continue;
                    Cell centre = new Cell(key.x() + cx, key.y(), key.z() + cz);
                    Set<Cell> space = new LinkedHashSet<>(), blocks = new LinkedHashSet<>();
                    boolean open = true;
                    int rim = 0, framed = 0;
                    for (int dx = -ring; dx <= ring && open; dx++) {
                        for (int dz = -ring; dz <= ring && open; dz++) {
                            Cell c = new Cell(centre.x() + dx, centre.y(), centre.z() + dz);
                            if (Math.max(Math.abs(dx), Math.abs(dz)) <= h) {
                                if (t.kind(c) != Terrain.Kind.AIR) open = false;
                                else space.add(c);
                            } else {
                                rim++;
                                if (t.frame(c)) {
                                    framed++;
                                    blocks.add(c);
                                }
                            }
                        }
                    }
                    if (!open) continue;
                    if (framed == rim) return made(ModuleKind.BORE, blocks, space, w, t);
                    // Most of a ring round an open hole: it's the ring that's short.
                    if (framed * 2 >= rim) hole = true;
                }
            }
        }
        return Shape.broken(ModuleKind.BORE, hole ? "bore_ring" : "bore_hole");
    }

    // --- Plenum Tap ----------------------------------------------------------------------------------

    /** A flat ring of 8 frame blocks round a Main's hatch, the keystone one of the ring, carved on top. Space: the hatch. */
    private static Shape tap(Terrain t, Cell key, Side face) {
        if (face != Side.UP) return Shape.broken(ModuleKind.TAP, "tap_top");
        boolean hatch = false;
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                if (cx == 0 && cz == 0) continue;
                Cell centre = new Cell(key.x() - cx, key.y(), key.z() - cz);
                if (!t.hatch(centre)) continue;
                hatch = true;
                Set<Cell> blocks = new LinkedHashSet<>();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) continue;
                        Cell c = new Cell(centre.x() + dx, centre.y(), centre.z() + dz);
                        if (t.frame(c)) blocks.add(c);
                    }
                }
                if (blocks.size() == 8) return made(ModuleKind.TAP, blocks, Set.of(centre), 1, t);
            }
        }
        return Shape.broken(ModuleKind.TAP, hatch ? "tap_ring" : "tap_hatch");
    }

    /** The hatch a formed Tap rings, or null. */
    public static Cell tapHatch(Shape s) {
        if (!s.ok() || s.kind() != ModuleKind.TAP || s.space().isEmpty()) return null;
        return s.space().iterator().next();
    }

    // --- Reaper --------------------------------------------------------------------------------------

    /** A frame ring round a flat field of up to {@link #MAX_FIELD} cells, the keystone one of the ring, carved on its outer side. */
    private static Shape reaper(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.REAPER, "reaper_side");
        Cell start = key.step(face.opposite());
        if (t.frame(start)) return Shape.broken(ModuleKind.REAPER, "reaper_field");
        Set<Cell> field = flood(start, Side.FLAT, c -> !t.frame(c), MAX_FIELD);
        if (field == null) return Shape.broken(ModuleKind.REAPER, "reaper_ring");
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        for (Cell f : field) for (Side s : Side.FLAT) if (!field.contains(f.step(s))) blocks.add(f.step(s));
        return made(ModuleKind.REAPER, blocks, field, field.size(), t);
    }

    // --- Gatehouse (grand works, rf401) ----------------------------------------------------------------

    /** A Gatehouse's opening: at least this wide and tall inside, and no more than {@link #MAX_GATE} either way. */
    public static final int MIN_GATE_W = 3, MIN_GATE_H = 4, MAX_GATE = 9;

    /**
     * An upright frame round an open rectangle, 3 by 4 to 9 by 9 inside, the keystone on its lintel (its top bar) carved
     * on the frame's front or back. The opening is its space, front to back along the keystone's side; the four sides of
     * the frame are its blocks (the corners may be anything). Its size is the opening's cells.
     */
    private static Shape gatehouse(ModuleKind kind, Terrain t, Cell key, Side face, int minW, int minH) {
        if (face.vertical()) return Shape.broken(kind, "gate_face");
        Side across = gateAcross(face);
        Cell start = key.step(Side.DOWN);
        if (t.kind(start) != Terrain.Kind.AIR) return Shape.broken(kind, "gate_lintel");
        Set<Cell> opening = flood(start, List.of(Side.UP, Side.DOWN, across, across.opposite()),
                c -> t.kind(c) == Terrain.Kind.AIR, MAX_GATE * MAX_GATE);
        if (opening == null) return Shape.broken(kind, "gate_big");
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, y0 = Integer.MAX_VALUE, y1 = Integer.MIN_VALUE;
        for (Cell c : opening) {
            int u = along(c, across);
            lo = Math.min(lo, u);
            hi = Math.max(hi, u);
            y0 = Math.min(y0, c.y());
            y1 = Math.max(y1, c.y());
        }
        int w = hi - lo + 1, h = y1 - y0 + 1;
        if (w * h != opening.size() || y1 != key.y() - 1) return Shape.broken(kind, "gate_square");
        if (w > MAX_GATE || h > MAX_GATE) return Shape.broken(kind, "gate_big");
        if (w < minW || h < minH) return Shape.broken(kind, "gate_small");
        Set<Cell> blocks = new LinkedHashSet<>();
        for (Cell c : opening) {
            for (Side s : List.of(Side.UP, Side.DOWN, across, across.opposite())) {
                Cell n = c.step(s);
                if (opening.contains(n)) continue;
                if (!t.frame(n)) return Shape.broken(kind, "gate_frame");
                blocks.add(n);
            }
        }
        return made(kind, blocks, opening, opening.size(), t);
    }

    /** A Lodestar Gate's opening (rf403): at least this wide and tall inside. */
    public static final int MIN_LODE_W = 5, MIN_LODE_H = 6;
    /** How far above its keystone the Lodestar's core block stands, and its three rings' radii (d7, d9, d11). */
    public static final int LODE_RISE = 6;
    public static final int[] LODE_RINGS = {3, 4, 5};

    /**
     * A Lodestar Gate (rf403): a Gatehouse frame with a 5x6 opening or bigger, and above its keystone the Lodestar, an
     * armillary of three rings of frame blocks round a core block {@link #LODE_RISE} up: radius 3 standing in the
     * frame's plane, radius 4 standing square to it, radius 5 lying flat. Its tier is its frame's (the rings may be
     * any frame block); the core block holds the Lattice Ingots and the Hegemon Kernel in item frames.
     */
    private static Shape lodestar(Terrain t, Cell key, Side face) {
        Shape frame = gatehouse(ModuleKind.LODESTAR, t, key, face, MIN_LODE_W, MIN_LODE_H);
        if (!frame.ok()) {
            return "gate_small".equals(frame.problem()) ? Shape.broken(ModuleKind.LODESTAR, "lode_small") : frame;
        }
        Cell core = lodestarCore(key);
        if (!t.frame(core)) return Shape.broken(ModuleKind.LODESTAR, "lode_core");
        Set<Cell> blocks = new LinkedHashSet<>(frame.blocks());
        blocks.add(core);
        for (Cell c : lodestarRings(key, face)) {
            if (!t.frame(c)) return Shape.broken(ModuleKind.LODESTAR, "lode_ring");
            blocks.add(c);
        }
        return new Shape(ModuleKind.LODESTAR, null, Collections.unmodifiableSet(blocks), frame.space(), frame.size(), frame.tier());
    }

    /** Where a Lodestar's core block stands for a keystone at {@code key}. */
    public static Cell lodestarCore(Cell key) {
        return key.step(Side.UP, LODE_RISE);
    }

    /** Every cell of a Lodestar's three rings, for a keystone at {@code key} carved on {@code face}. */
    public static Set<Cell> lodestarRings(Cell key, Side face) {
        Cell core = lodestarCore(key);
        Side across = gateAcross(face), normal = face.vertical() ? Side.SOUTH : across == Side.EAST ? Side.SOUTH : Side.EAST;
        Side[][] planes = {{across, Side.UP}, {normal, Side.UP}, {across, normal}};
        Set<Cell> out = new LinkedHashSet<>();
        for (int i = 0; i < 3; i++) {
            Side a = planes[i][0], b = planes[i][1];
            for (int[] uv : ring(LODE_RINGS[i])) {
                out.add(new Cell(core.x() + a.dx * uv[0] + b.dx * uv[1], core.y() + a.dy * uv[0] + b.dy * uv[1],
                        core.z() + a.dz * uv[0] + b.dz * uv[1]));
            }
        }
        return out;
    }

    /** A Scrying Orrery's floor ring radii (its dome 9 to 15 across). */
    public static final int MIN_ORRERY_R = 4, MAX_ORRERY_R = 7;

    /**
     * A Scrying Orrery (rf404): its keystone carved on top of a frame plinth, round it at the same height a whole ring
     * of frame blocks 9, 11, 13 or 15 across (the biggest whole one counts). Its glass dome, lenses and seat are the
     * game's to check ({@link #orreryDome}). Its size is the ring's radius.
     */
    private static Shape orrery(Terrain t, Cell key, Side face) {
        if (face != Side.UP) return Shape.broken(ModuleKind.ORRERY, "orrery_face");
        for (int r = MAX_ORRERY_R; r >= MIN_ORRERY_R; r--) {
            Set<Cell> blocks = new LinkedHashSet<>();
            blocks.add(key);
            boolean whole = true;
            for (int[] uv : ring(r)) {
                Cell c = new Cell(key.x() + uv[0], key.y(), key.z() + uv[1]);
                if (!t.frame(c)) {
                    whole = false;
                    break;
                }
                blocks.add(c);
            }
            if (!whole) continue;
            Set<Cell> inside = new LinkedHashSet<>();
            for (int u = -r; u <= r; u++) {
                for (int v = -r; v <= r; v++) {
                    if ((u != 0 || v != 0) && Math.sqrt(u * u + v * v) < r - 0.5) inside.add(new Cell(key.x() + u, key.y(), key.z() + v));
                }
            }
            return made(ModuleKind.ORRERY, blocks, inside, r, t);
        }
        return Shape.broken(ModuleKind.ORRERY, "orrery_ring");
    }

    /** An Orrery's glass dome over a floor ring of radius {@code r} round {@code key}: the half shell above the ring. */
    public static Set<Cell> orreryDome(Cell key, int r) {
        Set<Cell> out = new LinkedHashSet<>();
        for (int u = -r - 1; u <= r + 1; u++) {
            for (int v = -r - 1; v <= r + 1; v++) {
                for (int y = 1; y <= r + 1; y++) {
                    if (Math.abs(Math.sqrt(u * u + v * v + y * y) - r) < 0.5) out.add(new Cell(key.x() + u, key.y() + y, key.z() + v));
                }
            }
        }
        return out;
    }

    /** A Ley Wellspring's shaft: 3 to 5 across each way, 16 to 64 deep. */
    public static final int MIN_WELL_W = 3, MAX_WELL_W = 5, MIN_WELL_DEPTH = 16, MAX_WELL_DEPTH = 64;

    /**
     * A Ley Wellspring's Tap (rf405): a well shaft, its keystone carved on the inside of its wall at the top. The shaft
     * is open (air or water) 3 to 5 across each way, walled all round with frame blocks from the keystone's row down,
     * with a frame floor 16 to 64 below. Its size is its depth.
     */
    private static Shape wellspring(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.WELLSPRING, "well_side");
        java.util.function.Predicate<Cell> open = c -> t.kind(c) == Terrain.Kind.AIR || t.kind(c) == Terrain.Kind.WATER;
        Cell start = key.step(face);
        if (!open.test(start)) return Shape.broken(ModuleKind.WELLSPRING, "well_open");
        Set<Cell> top = flood(start, Side.FLAT, open, MAX_WELL_W * MAX_WELL_W);
        if (top == null) return Shape.broken(ModuleKind.WELLSPRING, "well_wide");
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (Cell c : top) {
            x0 = Math.min(x0, c.x()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); z1 = Math.max(z1, c.z());
        }
        int w = x1 - x0 + 1, d = z1 - z0 + 1;
        if (w * d != top.size()) return Shape.broken(ModuleKind.WELLSPRING, "well_square");
        if (Math.max(w, d) > MAX_WELL_W) return Shape.broken(ModuleKind.WELLSPRING, "well_wide");
        if (Math.min(w, d) < MIN_WELL_W) return Shape.broken(ModuleKind.WELLSPRING, "well_narrow");
        Set<Cell> blocks = new LinkedHashSet<>(), inside = new LinkedHashSet<>();
        blocks.add(key);
        int depth = 0;
        for (int y = key.y(); ; y--) {
            int opens = 0, frames = 0;
            for (Cell c : top) {
                Cell here = new Cell(c.x(), y, c.z());
                if (open.test(here)) opens++;
                else if (t.frame(here)) frames++;
            }
            if (frames == top.size()) {
                for (Cell c : top) blocks.add(new Cell(c.x(), y, c.z()));
                break;
            }
            if (opens != top.size()) return Shape.broken(ModuleKind.WELLSPRING, "well_floor");
            if (++depth > MAX_WELL_DEPTH) return Shape.broken(ModuleKind.WELLSPRING, "well_deep");
            for (Cell c : top) {
                inside.add(new Cell(c.x(), y, c.z()));
                for (Side s : Side.FLAT) {
                    if (top.contains(new Cell(c.x() + s.dx, key.y(), c.z() + s.dz))) continue;
                    Cell n = new Cell(c.x() + s.dx, y, c.z() + s.dz);
                    if (!t.frame(n)) return Shape.broken(ModuleKind.WELLSPRING, "well_walls");
                    blocks.add(n);
                }
            }
        }
        if (depth < MIN_WELL_DEPTH) return Shape.broken(ModuleKind.WELLSPRING, "well_shallow");
        return made(ModuleKind.WELLSPRING, blocks, inside, depth, t);
    }

    /** The middle of a Wellspring's shaft (where it taps the ley), or null while it isn't formed. */
    public static Cell wellTap(Shape s) {
        if (!s.ok() || s.kind() != ModuleKind.WELLSPRING || s.space().isEmpty()) return null;
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1, y1 = Integer.MIN_VALUE;
        for (Cell c : s.space()) {
            x0 = Math.min(x0, c.x()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); z1 = Math.max(z1, c.z());
            y1 = Math.max(y1, c.y());
        }
        return new Cell(Math.floorDiv(x0 + x1, 2), y1, Math.floorDiv(z0 + z1, 2));
    }

    /** A Stormspire's least and greatest height; an Aegis Ward's spire's least (rf408). */
    public static final int MIN_SPIRE = 24, MAX_SPIRE = 96, MIN_WARD = 9;

    /**
     * A Stormspire (rf407): its keystone carved on a side of the foot of a column of frame blocks at least 24 tall
     * (counted from the keystone up); an Aegis Ward's spire (rf408) the same, at least 9 tall. Its lightning rod, climbing conduits and ground stakes are the game's to check.
     * Its size is its height.
     */
    private static Shape column(ModuleKind kind, Terrain t, Cell key, Side face, int least) {
        if (face.vertical()) return Shape.broken(kind, "spire_side");
        if (t.frame(key.step(Side.DOWN))) return Shape.broken(kind, "spire_foot");
        Set<Cell> blocks = new LinkedHashSet<>();
        int h = 0;
        while (h < MAX_SPIRE && t.frame(key.step(Side.UP, h))) blocks.add(key.step(Side.UP, h++));
        if (h < least) return Shape.broken(kind, kind == ModuleKind.WARD ? "ward_short" : "spire_short");
        return made(kind, blocks, Set.of(), h, t);
    }

    /** A Lode Garden's inside: 3 to 9 each way (a vault 5 to 11 across). */
    public static final int MIN_GARDEN = 3, MAX_GARDEN = 9;

    /**
     * A Lode Garden (rf410): a cube vault of frame blocks round an inside 3 to 9 each way, filled (with stone, mostly:
     * the game's to say which blocks ore grows in), its keystone carved on the outside of a wall. Its size is the
     * inside's width.
     */
    private static Shape garden(Terrain t, Cell key, Side face) {
        Cell start = key.step(face.opposite());
        java.util.function.Predicate<Cell> in = c -> {
            Terrain.Kind k = t.kind(c);
            return k == Terrain.Kind.SOLID || k == Terrain.Kind.AIR || k == Terrain.Kind.WATER;
        };
        if (!in.test(start)) return Shape.broken(ModuleKind.GARDEN, "garden_inside");
        int most = MAX_GARDEN * MAX_GARDEN * MAX_GARDEN;
        Set<Cell> inside = flood(start, List.of(Side.values()), in, most);
        if (inside == null) return Shape.broken(ModuleKind.GARDEN, "garden_leak");
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (Cell c : inside) {
            x0 = Math.min(x0, c.x()); y0 = Math.min(y0, c.y()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); y1 = Math.max(y1, c.y()); z1 = Math.max(z1, c.z());
        }
        int n = x1 - x0 + 1;
        if (n != y1 - y0 + 1 || n != z1 - z0 + 1 || n < MIN_GARDEN || inside.size() != n * n * n) {
            return Shape.broken(ModuleKind.GARDEN, "garden_cube");
        }
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        for (Cell c : inside) {
            for (Side s : Side.values()) {
                Cell w = c.step(s);
                if (inside.contains(w)) continue;
                if (!t.frame(w)) return Shape.broken(ModuleKind.GARDEN, "garden_walls");
                blocks.add(w);
            }
        }
        return made(ModuleKind.GARDEN, blocks, inside, n, t);
    }

    /** A Breach Engine's shaft: 3 to 7 across inside its ring (a ring 5 to 9 across). */
    public static final int MIN_BREACH = 3, MAX_BREACH = 7;

    /**
     * A Breach Engine (rf415): a square ring of frame blocks (corners too) round an open shaft 3 to 7 across, its
     * keystone carved on the top of a ring block. The game side checks the shaft runs down to the bottom of the world.
     * Its space is the shaft's mouth, its size the shaft's width.
     */
    private static Shape breach(Terrain t, Cell key, Side face) {
        if (face != Side.UP) return Shape.broken(ModuleKind.BREACH, "breach_face");
        String why = "breach_mouth";
        // Into the mouth: straight in from a side block, or slantwise from a corner.
        List<Cell> starts = new ArrayList<>();
        for (Side s : Side.FLAT) starts.add(key.step(s));
        for (Cell d : List.of(new Cell(1, 0, 1), new Cell(1, 0, -1), new Cell(-1, 0, 1), new Cell(-1, 0, -1))) {
            starts.add(new Cell(key.x() + d.x(), key.y(), key.z() + d.z()));
        }
        for (Cell start : starts) {
            if (t.kind(start) != Terrain.Kind.AIR) continue;
            Set<Cell> mouth = flood(start, Side.FLAT, c -> t.kind(c) == Terrain.Kind.AIR, MAX_BREACH * MAX_BREACH);
            if (mouth == null) continue;
            int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
            for (Cell c : mouth) {
                x0 = Math.min(x0, c.x()); z0 = Math.min(z0, c.z());
                x1 = Math.max(x1, c.x()); z1 = Math.max(z1, c.z());
            }
            int n = x1 - x0 + 1;
            if (n != z1 - z0 + 1 || n * n != mouth.size() || n < MIN_BREACH) {
                why = "breach_square";
                continue;
            }
            Set<Cell> ring = new LinkedHashSet<>();
            boolean whole = true;
            for (int x = x0 - 1; x <= x1 + 1 && whole; x++) {
                for (int z = z0 - 1; z <= z1 + 1; z++) {
                    if (x >= x0 && x <= x1 && z >= z0 && z <= z1) continue;
                    Cell c = new Cell(x, key.y(), z);
                    if (!t.frame(c)) {
                        whole = false;
                        break;
                    }
                    ring.add(c);
                }
            }
            if (!whole) {
                why = "breach_ring";
                continue;
            }
            return made(ModuleKind.BREACH, ring, mouth, n, t);
        }
        return Shape.broken(ModuleKind.BREACH, why);
    }

    /** An Apotheosis Engine's crucible: 7 to 13 across inside (walls 9 to 15 across), 20 to 40 tall above its floor. */
    public static final int MIN_CRUCIBLE = 7, MAX_CRUCIBLE = 13, MIN_CRUCIBLE_H = 20, MAX_CRUCIBLE_H = 40;

    /**
     * An Apotheosis Engine (fabled-mythic/apotheosis-engine): a square crucible of frame blocks, a frame floor under an open
     * inside 7 to 13 across, walled all round (corners too) from the floor up 20 to 40 rows; rows past 40 don't count. Its
     * keystone is carved on the outside of the lowest wall row. Its space is its inside (so the wall faces looking in stay
     * plain), its size the inside's volume (bigger draws its Mana faster).
     */
    private static Shape crucible(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_side");
        Cell start = key.step(face.opposite());
        if (t.kind(start) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_inside");
        Set<Cell> bottom = flood(start, Side.FLAT, c -> t.kind(c) == Terrain.Kind.AIR, MAX_CRUCIBLE * MAX_CRUCIBLE);
        if (bottom == null) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_wide");
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (Cell c : bottom) {
            x0 = Math.min(x0, c.x()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); z1 = Math.max(z1, c.z());
        }
        int n = x1 - x0 + 1;
        if (n != z1 - z0 + 1 || n * n != bottom.size()) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_square");
        if (n < MIN_CRUCIBLE) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_narrow");
        Set<Cell> blocks = new LinkedHashSet<>(), inside = new LinkedHashSet<>();
        for (Cell c : bottom) {
            Cell under = c.step(Side.DOWN);
            if (!t.frame(under)) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_floor");
            blocks.add(under);
        }
        int h = 0;
        for (int y = key.y(); h < MAX_CRUCIBLE_H; y++) {
            Set<Cell> ring = new LinkedHashSet<>();
            boolean whole = true;
            for (int x = x0 - 1; x <= x1 + 1 && whole; x++) {
                for (int z = z0 - 1; z <= z1 + 1; z++) {
                    if (x >= x0 && x <= x1 && z >= z0 && z <= z1) continue;
                    Cell c = new Cell(x, y, z);
                    if (!t.frame(c)) {
                        whole = false;
                        break;
                    }
                    ring.add(c);
                }
            }
            if (!whole) break;
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    Cell in = new Cell(x, y, z);
                    if (t.kind(in) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_inside");
                    inside.add(in);
                }
            }
            blocks.addAll(ring);
            h++;
        }
        if (h == 0) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_walls");
        if (h < MIN_CRUCIBLE_H) return Shape.broken(ModuleKind.APOTHEOSIS, "crucible_short");
        return made(ModuleKind.APOTHEOSIS, blocks, inside, n * n * h, t);
    }

    /**
     * A Witness Spire (Transcendent, core.rank.EmpyreanArray): a solid 3 by 3 column of frame blocks standing
     * {@link EmpyreanArray#WITNESS_MIN} rows or more ({@link EmpyreanArray#WITNESS_MAX} counted), its keystone carved in the
     * middle of one side of its lowest row. Its size is its height.
     */
    private static Shape witness(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.WITNESS, "witness_side");
        Cell mid = key.step(face.opposite());
        if (!t.frame(mid)) return Shape.broken(ModuleKind.WITNESS, "witness_core");
        Side[] ax = axes(face);
        Side across = ax[0].vertical() ? ax[1] : ax[0];
        Set<Cell> blocks = new LinkedHashSet<>();
        int h = 0;
        for (; h < com.jams.relicforge.core.rank.EmpyreanArray.WITNESS_MAX; h++) {
            Set<Cell> row = new LinkedHashSet<>();
            boolean whole = true;
            for (int u = -1; u <= 1 && whole; u++) {
                for (int v = -1; v <= 1; v++) {
                    Cell c = mid.step(Side.UP, h).step(face, u).step(across, v);
                    if (!t.frame(c)) {
                        whole = false;
                        break;
                    }
                    row.add(c);
                }
            }
            if (!whole) break;
            blocks.addAll(row);
        }
        if (h == 0) return Shape.broken(ModuleKind.WITNESS, "witness_core");
        if (h < com.jams.relicforge.core.rank.EmpyreanArray.WITNESS_MIN) return Shape.broken(ModuleKind.WITNESS, "witness_short");
        return made(ModuleKind.WITNESS, blocks, Set.of(), h, t);
    }

    /** A formed Apotheosis Engine's crucible's inside: x0, x1, z0, z1, its floor's y (the lowest open row), its top row's y. */
    public static int[] crucibleBox(Shape s) {
        int x0 = Integer.MAX_VALUE, z0 = x0, y0 = x0, x1 = Integer.MIN_VALUE, z1 = x1, y1 = x1;
        for (Cell c : s.space()) {
            x0 = Math.min(x0, c.x()); z0 = Math.min(z0, c.z()); y0 = Math.min(y0, c.y());
            x1 = Math.max(x1, c.x()); z1 = Math.max(z1, c.z()); y1 = Math.max(y1, c.y());
        }
        return new int[] {x0, x1, z0, z1, y0, y1};
    }

    /** The inside's width and height of a formed Apotheosis Engine's crucible. */
    public static int[] crucibleSize(Shape s) {
        if (s.space().isEmpty()) return new int[] {0, 0};
        int[] b = crucibleBox(s);
        return new int[] {b[1] - b[0] + 1, b[5] - b[4] + 1};
    }

    /** A Reliquary Choir's floor: at least 5 by 11, at most 9 by 25; 2 to 8 stalls, each a pillar 3 or more tall. */
    public static final int CHOIR_W = 5, CHOIR_L = 11, CHOIR_MAX_W = 9, CHOIR_MAX_L = 25, CHOIR_PILLAR = 3, MIN_STALLS = 2, MAX_STALLS = 8;

    /**
     * A Reliquary Choir (rf413): a nave floor of frame blocks, a full rectangle 5 to 9 wide and 11 to 25 long, its
     * keystone carved on the top of a floor block at one short end (the altar). Stalls are frame pillars at least
     * {@link #CHOIR_PILLAR} tall standing on the floor's two long edges, 2 to 8 of them. Its space is the stalls' top
     * blocks (a relic framed anywhere on a pillar is sung), its size the stalls.
     */
    private static Shape choir(Terrain t, Cell key, Side face) {
        if (face != Side.UP) return Shape.broken(ModuleKind.CHOIR, "choir_face");
        Set<Cell> floor = flood(key, Side.FLAT, t::frame, CHOIR_MAX_W * CHOIR_MAX_L);
        if (floor == null) return Shape.broken(ModuleKind.CHOIR, "choir_big");
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (Cell c : floor) {
            x0 = Math.min(x0, c.x()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); z1 = Math.max(z1, c.z());
        }
        int dx = x1 - x0 + 1, dz = z1 - z0 + 1;
        int w = Math.min(dx, dz), l = Math.max(dx, dz);
        if (dx * dz != floor.size() || w < CHOIR_W || l < CHOIR_L || w > CHOIR_MAX_W || l > CHOIR_MAX_L) {
            return Shape.broken(ModuleKind.CHOIR, "choir_floor");
        }
        boolean alongZ = dz >= dx;
        if (alongZ ? key.z() != z0 && key.z() != z1 : key.x() != x0 && key.x() != x1) return Shape.broken(ModuleKind.CHOIR, "choir_altar");
        Set<Cell> blocks = new LinkedHashSet<>(floor);
        Set<Cell> tops = new LinkedHashSet<>();
        for (Cell c : floor) {
            boolean edge = alongZ ? c.x() == x0 || c.x() == x1 : c.z() == z0 || c.z() == z1;
            if (!edge) continue;
            List<Cell> pillar = new ArrayList<>();
            Cell up = c.step(Side.UP);
            while (pillar.size() < 32 && t.frame(up)) {
                pillar.add(up);
                up = up.step(Side.UP);
            }
            if (pillar.size() < CHOIR_PILLAR) continue;
            if (t.frame(up)) return Shape.broken(ModuleKind.CHOIR, "choir_tall");
            blocks.addAll(pillar);
            tops.add(pillar.get(pillar.size() - 1));
        }
        if (tops.size() < MIN_STALLS) return Shape.broken(ModuleKind.CHOIR, "choir_stalls");
        if (tops.size() > MAX_STALLS) return Shape.broken(ModuleKind.CHOIR, "choir_many");
        return made(ModuleKind.CHOIR, blocks, tops, tops.size(), t);
    }

    /** A Quickening Engine's pendulum shaft: 12 to 48 tall. */
    public static final int MIN_CLOCK = 12, MAX_CLOCK = 48;

    /**
     * A Quickening Engine (rf409): a clock tower round a pendulum shaft, an open column one block across walled all
     * round with frame blocks, on a frame floor and under a frame cap (the pendulum hangs from it); its keystone carved
     * on the inside of the shaft's wall at the bottom. Its size is the shaft's height.
     */
    private static Shape clock(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.QUICKENING, "clock_side");
        Cell start = key.step(face);
        if (t.kind(start) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.QUICKENING, "clock_open");
        if (!t.frame(start.step(Side.DOWN))) return Shape.broken(ModuleKind.QUICKENING, "clock_floor");
        Set<Cell> blocks = new LinkedHashSet<>(), inside = new LinkedHashSet<>();
        blocks.add(start.step(Side.DOWN));
        int h = 0;
        Cell c = start;
        while (t.kind(c) == Terrain.Kind.AIR) {
            if (++h > MAX_CLOCK) return Shape.broken(ModuleKind.QUICKENING, "clock_tall");
            for (Side s : Side.FLAT) {
                if (!t.frame(c.step(s))) return Shape.broken(ModuleKind.QUICKENING, "clock_walls");
                blocks.add(c.step(s));
            }
            inside.add(c);
            c = c.step(Side.UP);
        }
        if (!t.frame(c)) return Shape.broken(ModuleKind.QUICKENING, "clock_cap");
        blocks.add(c);
        if (h < MIN_CLOCK) return Shape.broken(ModuleKind.QUICKENING, "clock_short");
        return made(ModuleKind.QUICKENING, blocks, inside, h, t);
    }

    /** A Kernel Reactor's inside: 3 or 5 each way (a shell 5 or 7 across). */
    public static final int MIN_REACTOR = 3, MAX_REACTOR = 5;

    /**
     * A Kernel Reactor (rf406): a cube shell of frame blocks round an empty inside 3 or 5 each way, a frame pedestal
     * at the middle of its floor; its keystone carved on the outside of the middle of a side or its top. Its size is the inside's
     * width. The other sides' and top's middles ({@link #reactorFaces}) carry conduits, the game's to check.
     */
    private static Shape reactor(Terrain t, Cell key, Side face) {
        if (face == Side.DOWN) return Shape.broken(ModuleKind.REACTOR, "reactor_middle");
        Cell start = key.step(face.opposite());
        if (t.kind(start) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.REACTOR, "reactor_open");
        int most = MAX_REACTOR * MAX_REACTOR * MAX_REACTOR;
        Set<Cell> inside = flood(start, List.of(Side.values()), c -> t.kind(c) == Terrain.Kind.AIR, most);
        if (inside == null) return Shape.broken(ModuleKind.REACTOR, "reactor_leak");
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (Cell c : inside) {
            x0 = Math.min(x0, c.x()); y0 = Math.min(y0, c.y()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); y1 = Math.max(y1, c.y()); z1 = Math.max(z1, c.z());
        }
        int n = x1 - x0 + 1;
        if (n != y1 - y0 + 1 || n != z1 - z0 + 1 || (n != MIN_REACTOR && n != MAX_REACTOR)) return Shape.broken(ModuleKind.REACTOR, "reactor_cube");
        Cell pedestal = new Cell(x0 + n / 2, y0, z0 + n / 2);
        if (inside.size() != n * n * n - 1 || inside.contains(pedestal) || !t.frame(pedestal)) {
            return Shape.broken(ModuleKind.REACTOR, "reactor_pedestal");
        }
        Cell mid = new Cell(x0 + n / 2, y0 + n / 2, z0 + n / 2);
        if (!key.equals(mid.step(face, n / 2 + 1))) return Shape.broken(ModuleKind.REACTOR, "reactor_middle");
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        blocks.add(pedestal);
        for (Cell c : inside) {
            for (Side s : Side.values()) {
                Cell w = c.step(s);
                if (inside.contains(w) || w.equals(pedestal)) continue;
                if (!t.frame(w)) return Shape.broken(ModuleKind.REACTOR, "reactor_walls");
                blocks.add(w);
            }
        }
        return made(ModuleKind.REACTOR, blocks, inside, n, t);
    }

    /** The middle of a formed Reactor's inside. */
    public static Cell reactorMiddle(Shape s) {
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0;
        for (Cell c : s.space()) {
            x0 = Math.min(x0, c.x()); y0 = Math.min(y0, c.y()); z0 = Math.min(z0, c.z());
        }
        int h = s.size() / 2;
        return new Cell(x0 + h, y0 + h, z0 + h);
    }

    /** The pedestal its Kernel sits on: the middle of its floor. */
    public static Cell reactorPedestal(Shape s) {
        Cell m = reactorMiddle(s);
        return m.step(Side.DOWN, s.size() / 2);
    }

    /** The middle of a formed Reactor's four sides and top, outward: its keystone's and the four that carry conduits. */
    public static List<Cell.Face> reactorFaces(Shape s) {
        Cell m = reactorMiddle(s);
        List<Cell.Face> out = new ArrayList<>();
        for (Side side : Side.values()) if (side != Side.DOWN) out.add(m.step(side, s.size() / 2 + 1).face(side));
        return out;
    }

    /** A ring of radius {@code r}: the offsets within half a block of that distance from its middle. */
    public static List<int[]> ring(int r) {
        List<int[]> out = new ArrayList<>();
        for (int u = -r - 1; u <= r + 1; u++) {
            for (int v = -r - 1; v <= r + 1; v++) {
                if (Math.abs(Math.sqrt(u * u + v * v) - r) < 0.5) out.add(new int[] {u, v});
            }
        }
        return out;
    }

    /** The way along a Gatehouse's opening, for a keystone carved on {@code face}: square to it, round the horizontal. */
    public static Side gateAcross(Side face) {
        return face == Side.NORTH || face == Side.SOUTH ? Side.EAST : Side.SOUTH;
    }

    private static int along(Cell c, Side s) {
        return c.x() * s.dx + c.z() * s.dz;
    }

    /**
     * The faces a Gatehouse's ring of conduits is carved on: the top of its lintel and the outsides of its posts (the
     * sill sits on the ground). Every one must carry a conduit for the gate to open.
     */
    public static Set<Cell.Face> gateRing(Shape s, Side face) {
        Set<Cell.Face> out = new LinkedHashSet<>();
        if (!s.ok()) return out;
        Side across = gateAcross(face);
        for (Cell b : s.blocks()) {
            if (s.space().contains(b.step(Side.DOWN))) out.add(b.face(Side.UP));
            else if (s.space().contains(b.step(across.opposite()))) out.add(b.face(across));
            else if (s.space().contains(b.step(across))) out.add(b.face(across.opposite()));
        }
        return out;
    }

    /** Whether something hot stands under a Cauldron's floor or a Still's foot. */
    public static boolean heated(Shape s, Terrain t) {
        if (!s.ok()) return false;
        if (s.kind() == ModuleKind.STILL) {
            Cell foot = null;
            for (Cell b : s.blocks()) if (foot == null || b.y() < foot.y()) foot = b;
            return foot != null && t.heat(foot.step(Side.DOWN));
        }
        for (Cell b : s.space()) if (t.heat(b.step(Side.DOWN, 2))) return true;
        return false;
    }

    /** How many of a Cauldron's bowl cells hold water (a brew's base, for nothing). */
    public static int water(Shape s, Terrain t) {
        int n = 0;
        for (Cell b : s.space()) if (t.kind(b) == Terrain.Kind.WATER) n++;
        return n;
    }

    // --- Cistern and Anchor --------------------------------------------------------------------------

    private static Shape hollow(ModuleKind kind, Terrain t, Cell key, Side face, int limit) {
        Cell start = key.step(face.opposite());
        if (t.kind(start) != Terrain.Kind.AIR) return Shape.broken(kind, "hollow_none");
        Set<Cell> inside = flood(start, List.of(Side.values()), c -> t.kind(c) == Terrain.Kind.AIR, limit);
        if (inside == null) return Shape.broken(kind, "hollow_leak");
        Set<Cell> blocks = new LinkedHashSet<>();
        for (Cell c : inside) {
            for (Side s : Side.values()) {
                Cell n = c.step(s);
                if (inside.contains(n)) continue;
                if (!t.frame(n)) return Shape.broken(kind, "hollow_walls");
                blocks.add(n);
            }
        }
        return made(kind, blocks, inside, inside.size(), t);
    }

    // --- Conservator ----------------------------------------------------------------------------------

    /**
     * A Conservator (Vault dungeons step 2): a square plinth of frame blocks 3 or 5 across standing alone at the
     * keystone's height, an upright of frame on each of its corners, the keystone carved on any face but its underside.
     * Its size is the plinth's width; its space is the block over the plinth's middle (the box is drawn round the
     * plinth's middle, one below it).
     */
    private static Shape plinth(Terrain t, Cell key, Side face) {
        if (face == Side.DOWN) return Shape.broken(ModuleKind.CONSERVATOR, "conservator_face");
        int most = ConservatorRules.WIDE_PLINTH * ConservatorRules.WIDE_PLINTH;
        Set<Cell> flat = new LinkedHashSet<>();
        Deque<Cell> open = new ArrayDeque<>();
        open.add(key);
        flat.add(key);
        while (!open.isEmpty()) {
            Cell c = open.poll();
            for (Side s : new Side[] {Side.NORTH, Side.SOUTH, Side.EAST, Side.WEST}) {
                Cell n = c.step(s);
                if (flat.contains(n) || !t.frame(n)) continue;
                if (flat.size() >= most) return Shape.broken(ModuleKind.CONSERVATOR, "conservator_plinth");
                flat.add(n);
                open.add(n);
            }
        }
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (Cell c : flat) {
            x0 = Math.min(x0, c.x()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); z1 = Math.max(z1, c.z());
        }
        int w = x1 - x0 + 1, d = z1 - z0 + 1;
        if (w != d || (w != ConservatorRules.NARROW_PLINTH && w != ConservatorRules.WIDE_PLINTH) || flat.size() != w * d) {
            return Shape.broken(ModuleKind.CONSERVATOR, "conservator_plinth");
        }
        Set<Cell> blocks = new LinkedHashSet<>(flat);
        for (int[] corner : new int[][] {{x0, z0}, {x0, z1}, {x1, z0}, {x1, z1}}) {
            Cell up = new Cell(corner[0], key.y() + 1, corner[1]);
            if (!t.frame(up)) return Shape.broken(ModuleKind.CONSERVATOR, "conservator_uprights");
            blocks.add(up);
            for (int y = 2; y <= 3 && t.frame(up.add(0, y - 1, 0)); y++) blocks.add(up.add(0, y - 1, 0));
        }
        Cell middle = new Cell(x0 + w / 2, key.y() + 1, z0 + w / 2);
        return made(ModuleKind.CONSERVATOR, blocks, new LinkedHashSet<>(Set.of(middle)), w, t);
    }

    private static Shape anchor(Terrain t, Cell key, Side face) {
        Shape s = hollow(ModuleKind.ANCHOR, t, key, face, MAX_ANCHOR_HOLLOW);
        if (!s.ok()) return s;
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (Cell c : s.space()) {
            x0 = Math.min(x0, c.x()); y0 = Math.min(y0, c.y()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); y1 = Math.max(y1, c.y()); z1 = Math.max(z1, c.z());
        }
        int dx = x1 - x0 + 1, dy = y1 - y0 + 1, dz = z1 - z0 + 1;
        if (dx * dy * dz != s.space().size()) return Shape.broken(ModuleKind.ANCHOR, "anchor_box");
        if (Math.min(dx, Math.min(dy, dz)) < ANCHOR_INSIDE) return Shape.broken(ModuleKind.ANCHOR, "anchor_small");
        if (s.tier() < 2) return Shape.broken(ModuleKind.ANCHOR, "anchor_tier");
        return s;
    }

    /**
     * The faces of a hollow's walls that look outward (away from its inside): where an Anchor's ring of conduits
     * is carved.
     */
    public static Set<Cell.Face> outerFaces(Shape s, Terrain t) {
        Set<Cell.Face> out = new LinkedHashSet<>();
        for (Cell b : s.blocks()) {
            for (Side side : Side.values()) {
                Cell front = b.step(side);
                if (s.space().contains(front) || s.blocks().contains(front) || t.solid(front)) continue;
                out.add(b.face(side));
            }
        }
        return out;
    }

    /** Cells reachable from {@code start} through {@code ok} cells along {@code sides}; null if more than {@code limit}. */
    static Set<Cell> flood(Cell start, List<Side> sides, java.util.function.Predicate<Cell> ok, int limit) {
        Set<Cell> seen = new LinkedHashSet<>();
        Deque<Cell> todo = new ArrayDeque<>();
        seen.add(start);
        todo.add(start);
        while (!todo.isEmpty()) {
            Cell c = todo.poll();
            for (Side s : sides) {
                Cell n = c.step(s);
                if (seen.contains(n) || !ok.test(n)) continue;
                if (seen.size() >= limit) return null;
                seen.add(n);
                todo.add(n);
            }
        }
        return seen;
    }
}
