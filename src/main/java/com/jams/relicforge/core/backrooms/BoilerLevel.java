package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Boiler Rooms: tight brick service corridors five storeys deep, pipes along the top of every wall,
 * caged bulbs, steam vents in the floor that blow when you least want them to, and now and then a boiler
 * hall: two storeys tall, a riveted boiler glowing in the middle, a grated catwalk round the top.
 *
 * <p>rf161, rf164: and in most regions a processing plant, one storey of wet quarry tile under sodium lamps:
 * conveyor lines running its length with nobody at them, each fed out of a chute in the ceiling, through a band
 * saw and under a press that stamps on its own clock, into a curtained hatch. What they make has no name: pale
 * lumps halved and pressed into bricks, milky orbs pressed into tins. Between the lines an overhead rail hangs
 * wrapped forms, some dipped into scalding vats; a strip curtain divides the floor. The machinery catches
 * whatever brushes it.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of small cells; steel stairs join each storey to
 * the next in every region. It's hot down here (the game side drains your hunger a little).
 */
public final class BoilerLevel extends GridLevel {
    public static final int CELLS = 12, CELL = 5, MIN_CELL = 4, MAX_CELL = 7, FLOORS = 5, STOREY = 6, HEIGHT = 32;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 6, STAIR_OPEN = 1;
    /** A hall's cell rectangle (square, cells a side) and the catwalk's width round its top. */
    static final int HALL = 3, CATWALK = 2;
    /** The share of regions with a processing plant (rf161 machine shops, rf164 plants). */
    static final double SHOPS = 0.7;

    public enum Mood {
        /** Corridors and pipes. */
        PIPEWORK(0.12, 0.10, 0.25, 0.10, 0.012, 30),
        /** A real maze, barely lit. */
        TIGHT(0.04, 0.05, 0.45, 0.10, 0.010, 14),
        /** Vents everywhere, and the boilers roaring. */
        HOT(0.15, 0.15, 0.20, 0.15, 0.04, 10),
        /** The bulbs are out. */
        DARK(0.10, 0.10, 0.80, 0.10, 0.012, 8);

        final double braid, open, dead, flicker, vents;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, double vents, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.vents = vents;
            this.weight = weight;
        }
    }

    /** A boiler hall: a cell rectangle (region-local, end exclusive) on storey {@code floor} and the one above. */
    record Hall(int floor, int cx0, int cz0, int cx1, int cz1) {
        boolean covers(int f) {
            return f == floor || f == floor + 1;
        }

        boolean in(int lx, int lz) {
            return lx >= cx0 && lx < cx1 && lz >= cz0 && lz < cz1;
        }
    }

    /** A processing plant (rf161 machine shop, rf164): a cell rectangle (region-local, end exclusive) on storey {@code floor}. */
    record Shop(int floor, int cx0, int cz0, int cx1, int cz1) {
        boolean in(int lx, int lz) {
            return lx >= cx0 && lx < cx1 && lz >= cz0 && lz < cz1;
        }
    }

    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Hall hall, Shop shop, int epoch) implements Mazed {}

    public BoilerLevel(long worldSeed) {
        super(worldSeed, "boiler_rooms", CELLS, CELL, MIN_CELL, MAX_CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    protected double borderBraid(int floor) {
        return 0.12;
    }

    @Override
    protected double borderOpen(int floor) {
        return 0.1;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    /** The region's hall, if it has one: clear of its flights and a cell in from its border. */
    Hall hall(int rx, int rz, int epoch, Flight[] flights) {
        SeededRandom r = rand(rx, rz, epoch, 0, "hall");
        if (!r.chance(0.6)) return null;
        for (int attempt = 0; attempt < 12; attempt++) {
            int f = r.nextInt(FLOORS - 1);
            int x0 = r.nextInt(1, CELLS - HALL), z0 = r.nextInt(1, CELLS - HALL);
            Hall h = new Hall(f, x0, z0, x0 + HALL, z0 + HALL);
            boolean clash = false;
            for (Flight fl : flights) {
                if (fl == null || !(fl.floor() >= f - 1 && fl.floor() <= f + 1)) continue;
                for (int z = z0 - 1; z <= z0 + HALL; z++) for (int x = x0 - 1; x <= x0 + HALL; x++) if (fl.touches(x, z)) clash = true;
            }
            if (!clash) return h;
        }
        return null;
    }

    /** The region's plant, if it has one: clear of its flights and its hall, a cell in from its border. */
    Shop shop(int rx, int rz, int epoch, Flight[] flights, Hall hall) {
        SeededRandom r = rand(rx, rz, epoch, 0, "shop");
        if (!r.chance(SHOPS)) return null;
        for (int attempt = 0; attempt < 12; attempt++) {
            int f = r.nextInt(FLOORS);
            int w = r.chance(0.5) ? 3 : 2, d = 5 - w;
            int x0 = r.nextInt(1, CELLS - w), z0 = r.nextInt(1, CELLS - d);
            Shop s = new Shop(f, x0, z0, x0 + w, z0 + d);
            boolean clash = hall != null && hall.covers(f) && x0 < hall.cx1() + 1 && x0 + w + 1 > hall.cx0() && z0 < hall.cz1() + 1 && z0 + d + 1 > hall.cz0();
            for (Flight fl : flights) {
                if (fl == null || !(fl.floor() >= f - 1 && fl.floor() <= f)) continue;
                for (int z = z0 - 1; z <= z0 + d; z++) for (int x = x0 - 1; x <= x0 + w; x++) if (fl.touches(x, z)) clash = true;
            }
            if (!clash) return s;
        }
        return null;
    }

    Storey storey(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        Hall hall = hall(rx, rz, epoch, fl);
        Shop shop = shop(rx, rz, epoch, fl, hall);
        if (shop != null && shop.floor() != floor) shop = null;
        if (hall != null && !hall.covers(floor)) hall = null;
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        List<int[]> rooms = new ArrayList<>();
        if (hall != null) rooms.add(new int[] {hall.cx0(), hall.cz0(), hall.cx1(), hall.cz1()});
        if (shop != null) rooms.add(new int[] {shop.cx0(), shop.cz0(), shop.cx1(), shop.cz1()});
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        return new Storey(m[0], m[1], mood, up, down, hall, shop, epoch);
    }

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        Cache<Storey> cache = new Cache<>(epochs, this::storey);
        for (int z = z0; z < z0 + sizeZ; z++) {
            for (int x = x0; x < x0 + sizeX; x++) {
                for (int f = 0; f < FLOORS; f++) column(cache, f, x, z, out);
                for (int y = base(FLOORS); y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
            }
        }
    }

    private int brick(int ep, int x, int z, int f, Mood mood) {
        double r = hash(ep, x, z, f, 21);
        return Tile.of(Tile.BRICK, r < (mood == Mood.HOT ? 0.3 : 0.12) ? 1 : r > 0.94 ? 2 : 0);
    }

    private void column(Cache<Storey> cache, int f, int x, int z, Out out) {
        int b = base(f);
        int[] ax = locate(true, x), az = locate(false, z);
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        Storey st = cache.get(rx, rz, f);
        int ep = st.epoch();
        Mood mood = st.mood();
        int cx = ax[0], cz = az[0];
        Part part = part(ax, az);
        Hall hall = st.hall();
        boolean inHall = hall != null && hall.in(lxc, lzc) && !(part != Part.INSIDE && (onHallEdge(hall, ax, az, lxc, lzc)));
        Shop shop = st.shop();
        boolean inShop = shop != null && shop.in(lxc, lzc) && !(part != Part.INSIDE && ((ax[1] == 0 && lxc == shop.cx0()) || (az[1] == 0 && lzc == shop.cz0())));
        int[] sl = inShop ? rectLocal(shop.cx0(), shop.cz0(), shop.cx1(), shop.cz1(), rx, rz, x, z) : null;

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);

        // The floor block (the stairs from below own it where they come up through it; a hall's upper storey
        // is open to the one below but for its catwalk).
        if (downStep < STAIR_OPEN) {
            int floorTile;
            if (inHall && hall.floor() + 1 == f) floorTile = catwalk(hall, rx, rz, x, z) ? Tile.GRATE : Tile.AIR;
            else if (inShop) floorTile = plantFloor(sl);
            else floorTile = floorTile(ep, x, z, f, mood, part);
            out.set(x, b, z, floorTile);
        }
        if (upStep >= 0) {
            stairs(st.up(), upStep, b, x, z, out);
            return;
        }
        // The boiler rises into a hall's upper storey: the storey below draws it.
        if (inHall && hall.floor() + 1 == f && inBoiler(hall, rx, rz, x, z)) return;
        boolean rail = st.down() != null && flightRim(st.down(), rx, rz, x, z, STAIR_OPEN);

        // Walls.
        int wall = solid(cache, st, f, ax, az, part, x, z);
        if (wall != 0) {
            for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, brick(ep, x, z, f + y, mood));
            if (wall == 3) {
                for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.AIR);
            }
            if (wall < 0) { // a door in the wall
                int kind = (-1 - wall) & 3, facing = (-1 - wall) >> 2;
                out.set(x, b + 1, z, Tile.door(false, facing, kind, Tile.STYLE_BOILER));
                out.set(x, b + 2, z, Tile.door(true, facing, kind, Tile.STYLE_BOILER));
            }
            ceiling(st, inHall, hall, f, x, z, b, ep, out, false);
            return;
        }
        for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, Tile.AIR);
        if (inHall && hall.floor() == f) {
            int boiler = boiler(hall, rx, rz, ax, az, lxc, lzc, b, x, z, out);
            if (boiler > 0) {
                ceiling(st, true, hall, f, x, z, b, ep, out, true);
                return;
            }
        }
        if (inHall && hall.floor() + 1 == f) {
            int railFacing = catwalkRail(hall, rx, rz, x, z);
            if (railFacing >= 0) out.set(x, b + 1, z, Tile.of(Tile.RAILING, railFacing));
        }
        int side = rail ? railSide(st.down(), rx, rz, x, z) : -1;
        if (side >= 0) out.set(x, b + 1, z, Tile.of(Tile.RAILING, side));
        if (inShop && plant(ep, f, sl, rx, rz, b, x, z, out)) return;
        if (part == Part.INSIDE && !(inHall && hall.floor() + 1 == f)) {
            // Along the walls: pipes at the top, a caged bulb, a valve.
            int against = against(cache, f, ax, az);
            if (against >= 0) {
                int faces = (against + 2) & 3;
                if (hash(ep, cx, cz, f, against, 71) < 0.8) out.set(x, b + 4, z, Tile.of(Tile.PIPES, faces));
                int mid = (against == Tile.N || against == Tile.S) ? ax[2] / 2 : az[2] / 2;
                int pos = (against == Tile.N || against == Tile.S) ? ax[1] : az[1];
                if (pos == mid && hash(ep, cx, cz, f, against, 72) < 0.75) {
                    double roll = hash(ep, cx, cz, f, against, 73);
                    int state = roll < mood.dead ? Tile.LAMP_DEAD : roll < mood.dead + mood.flicker ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
                    out.set(x, b + 3, z, Tile.of(Tile.CAGED_LAMP, faces | (state << 2)));
                } else if (pos == mid + 1 && hash(ep, cx, cz, f, against, 74) < 0.2) {
                    out.set(x, b + 2, z, Tile.of(Tile.VALVE, faces));
                }
            }
        }
        ceiling(st, inHall, hall, f, x, z, b, ep, out, false);
    }

    /** Whether a hall's wall-line column is on its outer edge (and so stays wall). */
    private static boolean onHallEdge(Hall h, int[] ax, int[] az, int lxc, int lzc) {
        return (ax[1] == 0 && lxc == h.cx0()) || (az[1] == 0 && lzc == h.cz0());
    }

    private void ceiling(Storey st, boolean inHall, Hall hall, int f, int x, int z, int b, int ep, Out out, boolean boiler) {
        // A hall's lower storey has no ceiling (the upper storey's floor is the catwalk); otherwise concrete.
        if (inHall && hall.floor() == f) {
            if (!boiler) out.set(x, b + 5, z, Tile.AIR);
            return;
        }
        double r = hash(ep, x, z, f, 81);
        out.set(x, b + 5, z, Tile.of(Tile.CONCRETE, r < 0.2 ? 1 : 0));
    }

    /** The floor: stained concrete, a drain now and then, a steam vent in the corridors. */
    private int floorTile(int ep, int x, int z, int f, Mood mood, Part part) {
        double r = hash(ep, x, z, f, 91);
        if (part == Part.INSIDE && r < mood.vents) return Tile.of(Tile.STEAM_VENT, 0);
        if (r > 0.985) return Tile.of(Tile.BOILER_FLOOR, 2);
        return Tile.of(Tile.BOILER_FLOOR, hash(ep, x, z, f, 92) < 0.25 ? 1 : 0);
    }

    /**
     * Whether a column is wall: 0 open, 1 wall, 3 a doorway (wall with an opening under its lintel), or
     * negative for a door in it ({@code -1 - (kind | facing << 2)}; a locked door facing north is
     * code 0, so the -1 keeps it from reading as open).
     */
    private int solid(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part, int x, int z) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
            Hall h = st.hall();
            if (h != null && lx > h.cx0() && lx < h.cx1() && lz > h.cz0() && lz < h.cz1()) return 0; // inside a hall
            Shop s = st.shop();
            if (s != null && lx > s.cx0() && lx < s.cx1() && lz > s.cz0() && lz < s.cz1()) return 0; // inside a shop
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.5 ? 1 : 0;
        }
        if (part == Part.INSIDE) return 0;
        boolean alongZ = part == Part.WALL_Z;
        Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
        if (e == Edge.OPEN) return 0;
        if (e == Edge.DOOR) {
            int d = along(border ? 0 : ep, cx, cz, f, alongZ, len);
            return pos == d || pos == d + 1 ? 3 : 1;
        }
        if (hash(ep, cx, cz, f, alongZ ? 5 : 6) < 0.03 && pos == along(ep, cx, cz, f, alongZ, len)) {
            double roll = hash(ep, cx, cz, f, alongZ ? 7 : 8);
            int kind = roll < 0.07 ? 1 : roll < 0.32 ? 2 : 0;
            boolean back = hash(ep, cx, cz, f, alongZ ? 15 : 16) < 0.5;
            int facing = alongZ ? (back ? Tile.W : Tile.E) : (back ? Tile.N : Tile.S);
            return -1 - (kind | facing << 2);
        }
        return 1;
    }

    /** Which wall (a Tile direction) a cell's inside column stands against, or -1; a full wall only, west/north first. */
    private int against(Cache<Storey> cache, int f, int[] ax, int[] az) {
        int cx = ax[0], cz = az[0];
        if (ax[1] == 1 && west(cache, cx, cz, f) == Edge.WALL) return Tile.W;
        if (az[1] == 1 && north(cache, cx, cz, f) == Edge.WALL) return Tile.N;
        if (ax[1] == ax[2] - 1 && west(cache, cx + 1, cz, f) == Edge.WALL) return Tile.E;
        if (az[1] == az[2] - 1 && north(cache, cx, cz + 1, f) == Edge.WALL) return Tile.S;
        return -1;
    }

    /** Hall-local block offsets {x, z, width, depth} of a column (from the hall's first inside block). */
    private int[] hallLocal(Hall h, int rx, int rz, int x, int z) {
        return rectLocal(h.cx0(), h.cz0(), h.cx1(), h.cz1(), rx, rz, x, z);
    }

    /** Block offsets {x, z, width, depth} of a column in a cell rectangle (from its first inside block). */
    private int[] rectLocal(int cx0, int cz0, int cx1, int cz1, int rx, int rz, int x, int z) {
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span() + cx[cx0] + 1, oz = rz * span() + cz[cz0] + 1;
        int w = cx[cx1] - cx[cx0] - 1, d = cz[cz1] - cz[cz0] - 1;
        return new int[] {x - ox, z - oz, w, d};
    }

    /**
     * Where a plant column ({@code l} its {@link #rectLocal}) stands on the plant's lines: {u along the lines, v across,
     * U, V the plant's length and breadth, the row (v - 1) / 4, the lane in the row (0 the belt, 2 the rail, 1 and 3
     * walkways), the line's direction (a Tile direction), p the column's place down its line from the feed end}.
     * The lines run the plant's long way.
     */
    private static int[] plantLocal(int[] l) {
        boolean alongX = l[2] >= l[3];
        int u = alongX ? l[0] : l[1], v = alongX ? l[1] : l[0], U = alongX ? l[2] : l[3], V = alongX ? l[3] : l[2];
        int row = Math.floorDiv(v - 1, 4), lane = Math.floorMod(v - 1, 4);
        boolean forward = Math.floorMod(row, 2) == 0;
        int dir = alongX ? (forward ? Tile.E : Tile.W) : (forward ? Tile.S : Tile.N);
        int p = forward ? u : U - 1 - u;
        if (lane == 0 && v > V - 3) lane = 1; // no line without a walkway past it
        if (lane == 2 && v > V - 2) lane = 1;
        return new int[] {u, v, U, V, row, lane, dir, p};
    }

    /** Where down a line (its p) the band saw stands, and the press (never under the strip curtain at U / 2). */
    private static int bladeAt(int U) {
        return 1 + (U - 3) * 3 / 10;
    }

    private static int pressAt(int U, int dir) {
        int p = 1 + (U - 3) * 7 / 10;
        boolean forward = dir == Tile.E || dir == Tile.S;
        int u = forward ? p : U - 1 - p;
        return u == U / 2 ? p + 1 : p;
    }

    /** The goods a feed chute drops (the same chute always the same goods): the lump or the orb. */
    public static int chuteGoods(int x, int y, int z) {
        long n = x * 3129871L ^ z * 116129781L ^ y;
        n = n * n * 42317861L + n * 11L;
        return ((n >> 16) & 3) == 0 ? Tile.GOODS_ORB : Tile.GOODS_LUMP;
    }

    /** What a band saw makes of goods, and what a press does. */
    public static int cut(int goods) {
        return goods == Tile.GOODS_LUMP ? Tile.GOODS_HALVED : goods;
    }

    public static int press(int goods) {
        return goods == Tile.GOODS_LUMP || goods == Tile.GOODS_HALVED ? Tile.GOODS_BRICK : goods == Tile.GOODS_ORB ? Tile.GOODS_TIN : goods;
    }

    /** The plant's floor: wet quarry tile, a drip gutter under the rail, keep-clear paint beside the saw and the press. */
    private static int plantFloor(int[] l) {
        int[] q = plantLocal(l);
        int lane = q[5], p = q[7], U = q[2];
        if (lane == 2 && p >= 1 && p <= U - 2) return Tile.of(Tile.BOILER_FLOOR, 6);
        if ((lane == 1 || lane == 3) && p >= 1 && p <= U - 2) {
            // Beside the saw or under the press on the belt next to this walkway.
            boolean alongX = l[2] >= l[3];
            int[] n = l.clone();
            n[alongX ? 1 : 0] += lane == 1 ? -1 : 1;
            int[] m = plantLocal(n);
            if (m[5] == 0 && (m[7] == bladeAt(U) || m[7] == pressAt(U, m[6]))) return Tile.of(Tile.BOILER_FLOOR, 4);
        }
        return Tile.of(Tile.BOILER_FLOOR, 5);
    }

    /**
     * The processing plant at a column (rf164): conveyor lines running the plant's length, each fed from a chute in
     * the ceiling, through a band saw and under a press into a curtained hatch; between the lines an overhead rail
     * with wrapped forms hung from it, scalding vats under some; a strip curtain across the middle; sodium lamps.
     * Returns whether it finished the column (a lamp in the ceiling); else the column goes on as usual.
     */
    private boolean plant(int ep, int f, int[] l, int rx, int rz, int b, int x, int z, Out out) {
        int[] q = plantLocal(l);
        int u = q[0], v = q[1], U = q[2], row = q[4], lane = q[5], dir = q[6], p = q[7];
        boolean line = p >= 1 && p <= U - 2;
        boolean curtain = u == U / 2 && v >= 0 && v < q[3];
        if (lane == 0 && line) {
            int blade = bladeAt(U), press = pressAt(U, dir);
            if (p == U - 2) {
                out.set(x, b + 1, z, Tile.piece(Tile.PROCESS, dir, Tile.LINE_END));
                out.set(x, b + 2, z, Tile.piece(Tile.PROCESS, dir, Tile.LINE_END_TOP));
            } else {
                out.set(x, b + 1, z, Tile.piece(Tile.PROCESS, dir, p == blade ? Tile.LINE_BLADE : Tile.LINE_BELT));
                // Goods already on their way: what they are by now depends on what they have passed.
                if (p > 1 && hash(ep, x, z, f, 121) < 0.3) {
                    int fx = x, fz = z; // the feed end of this line
                    int back = (dir + 2) & 3;
                    fx += (back == Tile.E ? 1 : back == Tile.W ? -1 : 0) * (p - 1);
                    fz += (back == Tile.S ? 1 : back == Tile.N ? -1 : 0) * (p - 1);
                    int g = chuteGoods(fx, b + 4, fz);
                    if (p >= blade) g = cut(g);
                    if (p > press) g = press(g);
                    out.set(x, b + 2, z, Tile.of(Tile.PRODUCT, g));
                }
                if (p == 1) out.set(x, b + 4, z, Tile.piece(Tile.PROCESS, dir, Tile.LINE_CHUTE));
                if (p == press) {
                    out.set(x, b + 3, z, Tile.piece(Tile.MACHINE, dir, Tile.MACH_PRESS_RAM));
                    out.set(x, b + 4, z, Tile.piece(Tile.MACHINE, dir, Tile.MACH_PRESS_HEAD));
                }
            }
            if (curtain) {
                out.set(x, b + 3, z, Tile.piece(Tile.PROCESS, dir, Tile.LINE_CURTAIN));
                out.set(x, b + 4, z, Tile.piece(Tile.PROCESS, dir, Tile.LINE_CURTAIN));
            }
            return false;
        }
        if (lane == 2 && line && v >= 1) {
            int railDir = dir;
            out.set(x, b + 4, z, Tile.piece(Tile.PROCESS, railDir, Tile.LINE_RAIL));
            if (curtain) {
                for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.piece(Tile.PROCESS, railDir, Tile.LINE_CURTAIN));
                return false;
            }
            if (p == U - 2 && hash(ep, x, z, f, 122) < 0.6) {
                // Finished goods nobody comes for: papered parcels, labelled tins, stacked by the hatch.
                int g = hash(ep, x, z, f, 123) < 0.5 ? Tile.GOODS_PARCEL : Tile.GOODS_LABELLED;
                out.set(x, b + 1, z, Tile.of(Tile.PRODUCT, g));
                if (hash(ep, x, z, f, 124) < 0.6) out.set(x, b + 2, z, Tile.of(Tile.PRODUCT, g));
                return false;
            }
            if (Math.floorMod(p, 2) == 0 && hash(ep, x, z, f, 125) < 0.75) {
                int turn = hash(ep, x, z, f, 126) < 0.5 ? railDir : (railDir + 1) & 3;
                out.set(x, b + 3, z, Tile.piece(Tile.PROCESS, turn, Tile.LINE_FORM));
                out.set(x, b + 2, z, Tile.piece(Tile.PROCESS, turn, Tile.LINE_FORM_LOW));
                if (hash(ep, x, z, f, 127) < 0.25) out.set(x, b + 1, z, Tile.piece(Tile.PROCESS, railDir, Tile.LINE_VAT));
            }
            return false;
        }
        if (lane == 1 && p == 1 && Math.floorMod(v - 1, 4) == 1 && v <= q[3] - 2) {
            // The motor that drives the line: an open flywheel beside its feed end.
            out.set(x, b + 1, z, Tile.piece(Tile.MACHINE, dir, Tile.MACH_FLYWHEEL));
            return false;
        }
        if (curtain) {
            for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, Tile.piece(Tile.PROCESS, dir, Tile.LINE_CURTAIN));
            return false;
        }
        if ((lane == 1 || lane == 3) && Math.floorMod(u, 5) == 2 && u > 0 && u < U - 1) {
            out.set(x, b + 5, z, Tile.of(Tile.SODIUM_LAMP, lampState(hash(ep, x, z, f, 112), 0.2, 0.15)));
            return true;
        }
        return false;
    }

    /** Whether a column of a hall's upper storey is catwalk (the ring round its walls). */
    private boolean catwalk(Hall h, int rx, int rz, int x, int z) {
        int[] l = hallLocal(h, rx, rz, x, z);
        return l[0] < CATWALK || l[0] >= l[2] - CATWALK || l[1] < CATWALK || l[1] >= l[3] - CATWALK;
    }

    private boolean inBoiler(Hall h, int rx, int rz, int x, int z) {
        int[] l = hallLocal(h, rx, rz, x, z);
        int u = l[0] - (l[2] / 2 - 1), v = l[1] - (l[3] / 2 - 1);
        return u >= 0 && u <= 2 && v >= 0 && v <= 2;
    }

    /** The boiler in a hall's middle: shell, rivet bands, the firebox, a flue up through the storey above. */
    private int boiler(Hall h, int rx, int rz, int[] ax, int[] az, int lxc, int lzc, int b, int x, int z, Out out) {
        int[] l = hallLocal(h, rx, rz, x, z);
        int w = l[2], d = l[3];
        int bx0 = w / 2 - 1, bz0 = d / 2 - 1;
        int u = l[0] - bx0, v = l[1] - bz0;
        if (u < 0 || u > 2 || v < 0 || v > 2) return 0;
        int facing = Tile.S;
        int top = b + 8;
        for (int y = b + 1; y <= top; y++) {
            int kind = (y - b) % 3 == 0 ? Tile.BOILER_BAND : Tile.BOILER_SHELL;
            if (u == 1 && v == 2 && (y == b + 1 || y == b + 2)) kind = Tile.BOILER_FIREBOX;
            out.set(x, y, z, Tile.of(Tile.BOILER, kind | (facing << 3)));
        }
        // The flue: from the boiler's top through to the ceiling of the storey above.
        for (int y = top + 1; y <= b + 10; y++) out.set(x, y, z, u == 1 && v == 1 ? Tile.of(Tile.BOILER, Tile.BOILER_FLUE) : Tile.AIR);
        out.set(x, b + 11, z, u == 1 && v == 1 ? Tile.of(Tile.BOILER, Tile.BOILER_FLUE) : Tile.of(Tile.CONCRETE, 1));
        return 1;
    }

    /** Steel stairs: one block a step, brick under them, the storey above cut away from step 1 on. */
    private void stairs(Flight fl, int step, int b, int x, int z, Out out) {
        int facing = fl.alongX() ? Tile.E : Tile.S; // you climb toward +x or +z
        for (int y = b + 1; y <= b + 6; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + step) t = Tile.of(Tile.BRICK, 0);
            else if (y == b + 1 + step) t = Tile.of(Tile.STEEL_STAIR, facing);
            else if (step < STAIR_OPEN && y == b + 5) t = Tile.of(Tile.CONCRETE, 0);
            else if (step < STAIR_OPEN && y == b + 6) t = Tile.of(Tile.BOILER_FLOOR, 0);
            out.set(x, y, z, t);
        }
    }

    /** The side a rail stands on round a stairwell's opening: the side toward the hole. */
    private int railSide(Flight fl, int rx, int rz, int x, int z) {
        for (int d = 0; d < 4; d++) {
            int dx = d == Tile.E ? 1 : d == Tile.W ? -1 : 0, dz = d == Tile.S ? 1 : d == Tile.N ? -1 : 0;
            if (flightStep(fl, rx, rz, x + dx, z + dz) >= STAIR_OPEN) return d;
        }
        return -1; // a corner: no rail of its own
    }

    /** The catwalk rail's side (toward the drop) on a hall's upper storey, or -1. */
    private int catwalkRail(Hall h, int rx, int rz, int x, int z) {
        if (!catwalk(h, rx, rz, x, z)) return -1;
        for (int d = 0; d < 4; d++) {
            int dx = d == Tile.E ? 1 : d == Tile.W ? -1 : 0, dz = d == Tile.S ? 1 : d == Tile.N ? -1 : 0;
            int[] l = hallLocal(h, rx, rz, x + dx, z + dz);
            boolean inside = l[0] >= 0 && l[0] < l[2] && l[1] >= 0 && l[1] < l[3];
            if (inside && !catwalk(h, rx, rz, x + dx, z + dz)) return d;
        }
        return -1;
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "Boiler Rooms: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
