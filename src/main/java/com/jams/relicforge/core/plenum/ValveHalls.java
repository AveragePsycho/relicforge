package com.jams.relicforge.core.plenum;

import java.util.ArrayList;
import java.util.List;

/**
 * Valve Halls (design 3.3): rare stacks of plant rooms hung under a Main, 13 across, reached down a ladder through a hole
 * in the Main's floor. From the top: boiler rooms and catwalks over a drop, then the valve wall (core.plenum.ValvePuzzle)
 * with a sealed door in its floor, and under it the control room (a dead console, the master wheel, a Plant Cache).
 * The control room's shell is casing nobody can break, so the seal is the only way in. Chunk-local like the Mains: a
 * chunk draws only its own columns ({@link #slice}). Pure.
 */
public final class ValveHalls {
    private ValveHalls() {}

    /** Share of Main stretches with a hall. */
    public static final double CHANCE = 0.3;
    /** Half its width (13 across), the height of one room (floor to floor), and how many rooms. */
    public static final int HALF = 6, ROOM = 5, MIN_ROOMS = 3, MAX_ROOMS = 5;
    /** Its lowest floor stays this high, over the lava sea. */
    public static final int FLOOR_MIN = 34;
    /**
     * Nether/End step 8 (design 4b.3): the Incinerator, a sealed arena under the control room (its fire bed up to the
     * control room's floor, {@link #INC} high), sunk into the lava sea in a casing box. Every hall has one whose bottom
     * stays over {@link #INC_MIN} (all of them: a hall's floor never goes under {@link #FLOOR_MIN}).
     * Casing all round, a soot-black grate over a fire bed, the soul sand sockets for three skulls at its far side, and
     * four flue wheels on its side walls, each under a gauge: two flues are fed by the Main, two are dead.
     */
    public static final int INC = 10, INC_MIN = 16;
    /** Flue wheels and gauges carry this plus their number (0 to 3) as their extra. */
    public static final int FLUE = 10, FLUES = 4;
    /** Where it hangs along its stretch: this far round the flange cycle, so no flange or pylon is in the way. */
    static final int AT = 36;

    /** What a room is for, top down. */
    public enum Theme { BOILER, CATWALK, VALVES, CONTROL }

    /** A hall's blocks. */
    public enum Part {
        /** Mainsteel plate; its brass band; casing (unbreakable plate, the control room's shell). */
        PLATE, BAND, CASING,
        /** Cleared. */
        AIR,
        /** A catwalk grate over the drop. */
        GRATE,
        /** A ladder down the shaft (facing away from its pillar). */
        LADDER,
        /** A boiler block; its extra is the boiler part (core.backrooms.Tile BOILER_*). */
        BOILER,
        /** A steam vent in a floor. */
        VENT,
        /** Pipes along the top of a wall. */
        PIPES,
        /** A valve wheel on a wall; its extra is its wheel number (the master wheel is {@link #MASTER}). */
        VALVE,
        /** A gauge set in a wall over its wheel; its extra is its wheel number (the master's reads the Main). */
        GAUGE,
        /** A caged lamp on an end wall (facing away from it). */
        LAMP,
        /** The sealed door in the valve room's floor. */
        SEAL,
        /** The Plant Cache (one, opened once by each player). */
        CACHE,
        /** The dead console. */
        CONSOLE,
        /** A pylon's top under a corner: carried down to the ground. */
        PYLON,
        /** The Incinerator's fire bed under its grate (step 8). */
        FIREBED,
        /** Soul sand: the Incinerator's skull sockets (the Wither's T). */
        SOCKET
    }

    /** The master wheel's number. */
    public static final int MASTER = -1;

    /** Where blocks go (facing: the way the part looks out, in world terms). */
    public interface Sink {
        void put(int x, int y, int z, Part part, Mains.Facing facing, int extra);
    }

    /**
     * A hall under the Main of {@code edge}: centred at (x, z), its roof at {@code top} (just under the Main's floor),
     * {@code rooms} rooms down, {@code valves} wheels on its valve wall.
     */
    public record Hall(Mains.Edge edge, int x, int z, int top, int rooms, int valves) {
        public int bottom() {
            return top - ROOM * rooms;
        }

        /** Room k's floor (k = 0 the top room). */
        public int floor(int k) {
            return top - ROOM * (k + 1);
        }

        public Theme theme(int k) {
            if (k == rooms - 1) return Theme.CONTROL;
            if (k == rooms - 2) return Theme.VALVES;
            return k % 2 == 0 ? Theme.BOILER : Theme.CATWALK;
        }

        /** Along and across its Main, from its centre, for a block at (x, z). */
        public int along(int bx, int bz) {
            return edge.axis() == 0 ? bx - x : bz - z;
        }

        public int across(int bx, int bz) {
            return edge.axis() == 0 ? bz - z : bx - x;
        }

        /** The block at (along, across) from its centre. */
        public int bx(int a, int b) {
            return edge.axis() == 0 ? x + a : x + b;
        }

        public int bz(int a, int b) {
            return edge.axis() == 0 ? z + b : z + a;
        }

        public boolean contains(int bx, int by, int bz) {
            return Math.abs(along(bx, bz)) <= HALF && Math.abs(across(bx, bz)) <= HALF && by >= base() && by <= top + 1;
        }

        /** Whether it has an Incinerator under its control room. */
        public boolean incinerator() {
            return bottom() - INC >= INC_MIN;
        }

        /** Its lowest block: the Incinerator's fire bed, or the control room's floor. */
        public int base() {
            return incinerator() ? bottom() - INC : bottom();
        }

        /** Whether (x, y, z) is inside the Incinerator (within its walls, over its fire bed, under its ceiling). */
        public boolean inIncinerator(double bx, double by, double bz) {
            if (!incinerator()) return false;
            double a = edge.axis() == 0 ? bx - x - 0.5 : bz - z - 0.5, b = edge.axis() == 0 ? bz - z - 0.5 : bx - x - 0.5;
            return Math.abs(a) < HALF && Math.abs(b) < HALF && by > base() && by < bottom();
        }

        /** The middle of the Incinerator's floor, standing on its grate ({x, y, z}). */
        public int[] incineratorMiddle() {
            return new int[] {x, base() + 2, z};
        }

        /** Flue wheel {@code i}'s block (0 to 3: two on each side wall). */
        public int[] flue(int i) {
            int a = i < 2 ? -(HALF - 1) : HALF - 1, b = i % 2 == 0 ? -2 : 2;
            return new int[] {bx(a, b), base() + 3, bz(a, b)};
        }

        /** Flue {@code i}'s gauge, in the wall over its wheel. */
        public int[] flueGauge(int i) {
            int a = i < 2 ? -HALF : HALF, b = i % 2 == 0 ? -2 : 2;
            return new int[] {bx(a, b), base() + 4, bz(a, b)};
        }

        /** Which flue wheel is at (x, y, z), or null. */
        public Integer flueAt(int bx, int by, int bz) {
            if (!incinerator()) return null;
            for (int i = 0; i < FLUES; i++) {
                int[] f = flue(i);
                if (f[0] == bx && f[1] == by && f[2] == bz) return i;
            }
            return null;
        }

        /** The flues the Main feeds (two of the four, a bit each), the same for the same world. */
        public int hotFlues(long seed) {
            long h = Mains.mix(seed ^ 0x464C5545L, edge.id(), 5);
            int first = (int) Math.floorMod(h, (long) FLUES), second = (first + 1 + (int) Math.floorMod(h >>> 8, (long) (FLUES - 1))) % FLUES;
            return 1 << first | 1 << second;
        }

        public long id() {
            return edge.id();
        }

        /** The along offsets of its wheels on the valve wall. */
        public int[] valveAlong() {
            return valves == 4 ? new int[] {-3, -1, 1, 3} : new int[] {-2, 0, 2};
        }

        /** Wheel {@code i}'s block ({x, y, z}); the master's for {@link #MASTER}. */
        public int[] valve(int i) {
            if (i == MASTER) return new int[] {bx(HALF - 1, 0), floor(rooms - 1) + 2, bz(HALF - 1, 0)};
            int a = valveAlong()[i];
            return new int[] {bx(a, -HALF + 1), floor(rooms - 2) + 2, bz(a, -HALF + 1)};
        }

        /** Gauge {@code i}'s block, over its wheel in the wall; the master's for {@link #MASTER}. */
        public int[] gauge(int i) {
            if (i == MASTER) return new int[] {bx(HALF, 0), floor(rooms - 1) + 3, bz(HALF, 0)};
            int a = valveAlong()[i];
            return new int[] {bx(a, -HALF), floor(rooms - 2) + 3, bz(a, -HALF)};
        }

        /** The sealed door's block. */
        public int[] seal() {
            return new int[] {bx(0, SHAFT), floor(rooms - 2), bz(0, SHAFT)};
        }

        /** The Plant Cache's block. */
        public int[] cache() {
            return new int[] {bx(-HALF + 2, HALF - 2), floor(rooms - 1) + 1, bz(-HALF + 2, HALF - 2)};
        }

        /** Which wheel is at (x, y, z), {@link #MASTER} for the master, or null. */
        public Integer wheelAt(int bx, int by, int bz) {
            for (int i = 0; i < valves; i++) {
                int[] v = valve(i);
                if (v[0] == bx && v[1] == by && v[2] == bz) return i;
            }
            int[] m = valve(MASTER);
            return m[0] == bx && m[1] == by && m[2] == bz ? MASTER : null;
        }

        public ValvePuzzle puzzle(long seed) {
            return ValvePuzzle.of(Mains.mix(seed ^ 0x48414C4CL, edge.id(), 3), valves);
        }
    }

    /** The shaft's across offset (its pillar is one further out). */
    static final int SHAFT = 2;

    /** The hall under an edge's Main, or null (most have none; a Main too low for three rooms has none). */
    public static Hall of(long seed, Mains.Edge e) {
        if (!Mains.present(seed, e)) return null;
        long h = Mains.mix(seed ^ 0x56484C4CL, e.id(), 1);
        if (((h >>> 11) * 0x1.0p-53) >= CHANCE) return null;
        Mains.Line l = Mains.lineOf(seed, e);
        boolean row = e.axis() == 0;
        int from = row ? Mains.pointX(seed, e.i()) + Mains.junctionHalf(seed, e.i(), e.j()) + 1
                : Mains.pointZ(seed, e.j()) + Mains.junctionHalf(seed, e.i(), e.j()) + 1;
        int to = row ? Mains.pointX(seed, e.i() + 1) - Mains.junctionHalf(seed, e.i() + 1, e.j()) - 1
                : Mains.pointZ(seed, e.j() + 1) - Mains.junctionHalf(seed, e.i(), e.j() + 1) - 1;
        int third = (to - from) / 3;
        int s = from + third;
        s += Math.floorMod(AT - s, Mains.FLANGE);
        if (s > to - third) return null;
        int top = l.y() - l.half() - 1;
        int rooms = Math.min(MAX_ROOMS, (top - FLOOR_MIN) / ROOM);
        if (rooms < MIN_ROOMS) return null;
        int valves = (h >>> 40 & 1) == 0 ? 3 : 4;
        return row ? new Hall(e, s, l.at(), top, rooms, valves) : new Hall(e, l.at(), s, top, rooms, valves);
    }

    /** Every hall whose box comes within {@code radius} of (x, z). */
    public static List<Hall> near(long seed, int x, int z, int radius) {
        List<Hall> out = new ArrayList<>();
        for (Mains.Edge e : Mains.edgesNear(seed, x, z, radius + HALF)) {
            Hall h = of(seed, e);
            if (h != null && Math.abs(h.x - x) <= radius + HALF && Math.abs(h.z - z) <= radius + HALF) out.add(h);
        }
        return out;
    }

    /** The hall with (x, y, z) in its box, or null. */
    public static Hall at(long seed, int x, int y, int z) {
        for (Hall h : near(seed, x, z, 1)) if (h.contains(x, y, z)) return h;
        return null;
    }

    /** Draws every hall's columns in chunk (cx, cz). */
    public static void slice(long seed, int cx, int cz, Sink sink) {
        int x0 = cx << 4, z0 = cz << 4;
        for (Hall h : near(seed, x0 + 8, z0 + 8, 8 + HALF)) {
            for (int x = Math.max(x0, h.x - HALF); x <= Math.min(x0 + 15, h.x + HALF); x++) {
                for (int z = Math.max(z0, h.z - HALF); z <= Math.min(z0 + 15, h.z + HALF); z++) {
                    int a = h.along(x, z), b = h.across(x, z);
                    for (int y = h.base() - 1; y <= h.top + 1; y++) draw(h, a, b, y, x, z, sink);
                }
            }
        }
    }

    private static void draw(Hall h, int a, int b, int y, int x, int z, Sink sink) {
        // Down from the Main: a hole in its floor over the shaft, the ladder on in it.
        if (y == h.top + 1) {
            if (a == 0 && b == SHAFT) sink.put(x, y, z, Part.LADDER, face(h, 0, -1), 0);
            return;
        }
        if (y < h.base()) {
            if (y == h.base() - 1 && Math.abs(a) == HALF && Math.abs(b) == HALF) sink.put(x, y, z, Part.PYLON, null, 0);
            return;
        }
        if (y < h.bottom()) {
            incinerator(h, a, b, y - h.base(), x, y, z, sink);
            return;
        }
        boolean wall = Math.abs(a) == HALF || Math.abs(b) == HALF;
        boolean slab = (h.top - y) % ROOM == 0;
        int m = (h.top - y) / ROOM;           // which slab (0 the roof), when slab
        int k = slab ? -1 : (h.top - y) / ROOM; // which room, when not
        boolean control = (slab ? m >= h.rooms - 1 : k == h.rooms - 1);
        if (wall) {
            boolean corner = Math.abs(a) == HALF && Math.abs(b) == HALF;
            // The control room's wall carries the master wheel's gauge (the Main's pressure).
            int[] g = h.gauge(MASTER);
            if (g[0] == x && g[1] == y && g[2] == z) {
                sink.put(x, y, z, Part.GAUGE, face(h, -1, 0), MASTER);
                return;
            }
            if (!slab && k == h.rooms - 2 && b == -HALF) {
                for (int i = 0; i < h.valves; i++) {
                    if (a == h.valveAlong()[i] && y == h.floor(k) + 3) {
                        sink.put(x, y, z, Part.GAUGE, face(h, 0, 1), i);
                        return;
                    }
                }
            }
            if (control) {
                sink.put(x, y, z, Part.CASING, null, 0);
                return;
            }
            sink.put(x, y, z, corner || slab ? Part.BAND : Part.PLATE, null, 0);
            return;
        }
        if (slab) {
            slab(h, a, b, m, x, y, z, sink);
            return;
        }
        room(h, k, a, b, y - h.floor(k), x, y, z, sink);
    }

    /** A floor/ceiling: the roof (m = 0) down to the bottom floor. */
    private static void slab(Hall h, int a, int b, int m, int x, int y, int z, Sink sink) {
        boolean shaft = a == 0 && b == SHAFT;
        if (m >= h.rooms - 1) {
            // The control room's ceiling and floor: casing, the seal over the shaft.
            // With an Incinerator under it, the ladder carries on down through the control room's floor.
            if (shaft && m == h.rooms && h.incinerator()) sink.put(x, y, z, Part.LADDER, face(h, 0, -1), 0);
            else sink.put(x, y, z, shaft && m == h.rooms - 1 ? Part.SEAL : Part.CASING, null, 0);
            return;
        }
        if (shaft) {
            sink.put(x, y, z, Part.LADDER, face(h, 0, -1), 0);
            return;
        }
        // The floor of a catwalk room (the slab under room m - 1): walkways only, the rest a drop.
        if (m >= 1 && h.theme(m - 1) == Theme.CATWALK) {
            boolean walk = Math.abs(a) <= 1 || Math.abs(b - SHAFT) <= 1;
            sink.put(x, y, z, walk ? Part.GRATE : Part.AIR, null, 0);
            return;
        }
        if (m >= 1 && h.theme(m - 1) == Theme.BOILER && Math.abs(a) == 3 && Math.abs(b) == 3 && !(a < 0 && b < 0)) {
            sink.put(x, y, z, Part.VENT, null, 0);
            return;
        }
        sink.put(x, y, z, Part.PLATE, null, 0);
    }

    /** Inside room {@code k}, {@code ry} up from its floor (1 to 4). */
    private static void room(Hall h, int k, int a, int b, int ry, int x, int y, int z, Sink sink) {
        if (a == 0 && b == SHAFT) {
            sink.put(x, y, z, Part.LADDER, face(h, 0, -1), 0);
            return;
        }
        if (a == 0 && b == SHAFT + 1) {
            sink.put(x, y, z, Part.PLATE, null, 0); // the shaft's pillar
            return;
        }
        Theme t = h.theme(k);
        Part p = Part.AIR;
        Mains.Facing f = null;
        int extra = 0;
        switch (t) {
            case BOILER -> {
                if (a >= -4 && a <= -2 && b >= -4 && b <= -2) {
                    p = Part.BOILER;
                    f = face(h, 0, 1);
                    // shell, a band every third, the firebox at the front middle
                    extra = a == -3 && b == -2 && ry <= 2 ? 2 : ry % 3 == 0 ? 1 : 0;
                }
            }
            case VALVES -> {
                if (b == -HALF + 1) {
                    for (int i = 0; i < h.valves; i++) {
                        if (a == h.valveAlong()[i] && ry == 2) {
                            p = Part.VALVE;
                            f = face(h, 0, 1);
                            extra = i;
                        }
                    }
                    if (p == Part.AIR && ry == 4) {
                        p = Part.PIPES;
                        f = face(h, 0, 1);
                    }
                }
            }
            case CONTROL -> {
                if (b == -HALF + 1 && a >= -2 && a <= 0 && ry == 1) {
                    p = Part.CONSOLE;
                    f = face(h, 0, 1);
                } else if (a == HALF - 1 && b == 0 && ry == 2) {
                    p = Part.VALVE;
                    f = face(h, -1, 0);
                    extra = MASTER;
                } else if (a == -HALF + 2 && b == HALF - 2 && ry == 1) {
                    p = Part.CACHE;
                    f = face(h, 0, -1);
                }
            }
            default -> {}
        }
        // Caged lamps high on the two end walls, facing in.
        if (p == Part.AIR && ry == 4 && Math.abs(a) == HALF - 1 && Math.abs(b) == 3) {
            p = Part.LAMP;
            f = face(h, a > 0 ? -1 : 1, 0);
        }
        sink.put(x, y, z, p, f, extra);
    }

    /** Inside the Incinerator, {@code ry} up from its fire bed (0) to under its ceiling. */
    private static void incinerator(Hall h, int a, int b, int ry, int x, int y, int z, Sink sink) {
        if (Math.abs(a) == HALF || Math.abs(b) == HALF) {
            for (int i = 0; i < FLUES; i++) {
                int[] g = h.flueGauge(i);
                if (g[0] == x && g[1] == y && g[2] == z) {
                    sink.put(x, y, z, Part.GAUGE, face(h, a > 0 ? -1 : 1, 0), FLUE + i);
                    return;
                }
            }
            sink.put(x, y, z, Part.CASING, null, 0);
            return;
        }
        if (ry == 0) {
            sink.put(x, y, z, Part.FIREBED, null, 0);
            return;
        }
        if (a == 0 && b == SHAFT) {
            sink.put(x, y, z, Part.LADDER, face(h, 0, -1), 0);
            return;
        }
        if (a == 0 && b == SHAFT + 1) {
            sink.put(x, y, z, Part.CASING, null, 0);
            return;
        }
        if (ry == 1) {
            sink.put(x, y, z, Part.GRATE, null, 0);
            return;
        }
        // The skull sockets: a T of soul sand toward the far wall, its stem on the grate.
        if (b == -3 && ((ry == 2 && a == 0) || (ry == 3 && Math.abs(a) <= 1))) {
            sink.put(x, y, z, Part.SOCKET, null, 0);
            return;
        }
        for (int i = 0; i < FLUES; i++) {
            int[] f = h.flue(i);
            if (f[0] == x && f[1] == y && f[2] == z) {
                sink.put(x, y, z, Part.VALVE, face(h, a > 0 ? -1 : 1, 0), FLUE + i);
                return;
            }
        }
        if (ry == INC - 2 && Math.abs(a) == HALF - 1 && Math.abs(b) == 3) {
            sink.put(x, y, z, Part.LAMP, face(h, a > 0 ? -1 : 1, 0), 0);
            return;
        }
        sink.put(x, y, z, Part.AIR, null, 0);
    }

    /** The world facing for a local direction (da along, db across). */
    static Mains.Facing face(Hall h, int da, int db) {
        if (h.edge.axis() == 0) {
            if (da > 0) return Mains.Facing.EAST;
            if (da < 0) return Mains.Facing.WEST;
            return db > 0 ? Mains.Facing.SOUTH : Mains.Facing.NORTH;
        }
        if (da > 0) return Mains.Facing.SOUTH;
        if (da < 0) return Mains.Facing.NORTH;
        return db > 0 ? Mains.Facing.EAST : Mains.Facing.WEST;
    }
}
