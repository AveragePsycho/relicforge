package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Pool Rooms: white tile on every surface, tall bright rooms joined by tiled arches, shallow pools set
 * into the floors, and no sound but water. Three storeys, each ten blocks tall.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of big cells, its doorways arches three wide.
 * Most cells have a pool a block deep; now and then one is a chute: its middle drops through the floor
 * in a tiled tube of water into the pool of the room beneath (swim down it, or back up). Tiled stairs join
 * each storey to the next in every region.
 *
 * <p>rf176: about half the regions have a hall ({@link #HALLS}), three or four cells square and open through the two
 * upper storeys, a gallery round the top: one great pool, its deep end sunk through the storey below as a tiled tank
 * you can walk round and look into through portholes; a diving tower with stairs and a board, springboards off the side
 * decks, a high board off the gallery, ladders, lane ropes, lifeguard chairs, loungers, lamps hung on chains over the
 * water and lit lamps in the tank walls under it. Rooms run bigger (up to three cells square) and many hold one big
 * pool (a lido) instead of a pool a cell; a lido may have an island with an empty lifeguard chair on it, a tiled archway
 * standing in the water, a stair climbing out of the water into the ceiling, or a springboard.
 */
public final class PoolLevel extends GridLevel {
    public static final int CELLS = 7, CELL = 8, MIN_CELL = 6, MAX_CELL = 11, FLOORS = 3, STOREY = 10, HEIGHT = 32;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 10, STAIR_OPEN = 5;
    /** An arch: three wide, open five blocks up, its haunches the sixth. */
    static final int ARCH = 3, ARCH_HIGH = 5;
    /** How often a region has a hall (rf176), and how often a big room holds one pool (on top of its mood's pools). */
    static final double HALLS = 0.5, LIDOS = 0.3;
    /** A hall: its gallery's width; how far its pool stands in from its walls (on the tower's side, the north, further). */
    static final int BALCONY = 2, INSET = 4, INSET_N = 6;

    public enum Mood {
        /** Bright, every light on. */
        BRIGHT(0.25, 0.30, 0.02, 0.02, 0.55, 30),
        /** Wide open halls of pools. */
        OPEN(0.70, 0.85, 0.05, 0.03, 0.70, 14),
        /** A tighter run of tiled rooms. */
        CORRIDORS(0.08, 0.05, 0.05, 0.03, 0.30, 10),
        /** Half the lights out, still water in the gloom. */
        DIM(0.25, 0.30, 0.45, 0.08, 0.55, 8);

        final double braid, open, dead, flicker, pools;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, double pools, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.pools = pools;
            this.weight = weight;
        }
    }

    /** A chute: region-local cell on storey {@code floor} whose pool drops into the one below. */
    record Chute(int floor, int cx, int cz) {}

    /**
     * {@code hall}: the region's hall (rf176), a span from storey 0 through all three (the bottom storey is the
     * undercroft round its tank), or null; {@code lidos}: this storey's big rooms that hold one pool.
     */
    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Chute chute, Chute chuteAbove, Span hall,
                  List<Span> lidos, Span lanes, int epoch) implements Mazed {}

    public PoolLevel(long worldSeed) {
        super(worldSeed, "pool_rooms", CELLS, CELL, MIN_CELL, MAX_CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    /**
     * The bottom storey stands a block up (rf176): with its floor at the world's floor, its pools had nothing under
     * them but the void.
     */
    @Override
    public int base(int floor) {
        return 1 + floor * STOREY;
    }

    @Override
    public int floorOf(int y) {
        return Math.max(0, Math.min(FLOORS - 1, Math.floorDiv(y - 1, STOREY)));
    }

    @Override
    protected double borderBraid(int floor) {
        return 0.4;
    }

    @Override
    protected double borderOpen(int floor) {
        return 0.4;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    /** The chute from storey {@code floor} down (floor 1 and up), clear of the region's stairs; or null. */
    Chute chute(int rx, int rz, int epoch, int floor, Flight[] fl, Span hall) {
        if (floor < 1) return null;
        var r = rand(rx, rz, epoch, floor, "chute");
        if (!r.chance(0.55)) return null;
        for (int attempt = 0; attempt < 10; attempt++) {
            int cx = r.nextInt(1, CELLS - 1), cz = r.nextInt(1, CELLS - 1);
            boolean clash = false;
            for (Flight f : fl) if (f != null && (f.floor() == floor || f.floor() == floor - 1 || f.floor() == floor - 2) && f.touches(cx, cz)) clash = true;
            if (hall != null && hall.in(cx, cz)) clash = true;
            if (!clash && cuts(true, rx)[cx + 1] - cuts(true, rx)[cx] >= 8 && cuts(false, rz)[cz + 1] - cuts(false, rz)[cz] >= 8) {
                return new Chute(floor, cx, cz);
            }
        }
        return null;
    }

    /**
     * The region's hall (rf176), or null: three or four cells each way, clear of every flight. A lair region (rf282)
     * always has one: the same roll with the chance taken out, so a hall that was there anyway stays as it was, and if
     * the flights crowd that one out, the smallest hall wherever it fits.
     */
    Span hall(int rx, int rz, int epoch, Flight[] fl) {
        var r = rand(rx, rz, epoch, 0, "hall size");
        int w = r.nextInt(3, 4), d = r.nextInt(3, 4);
        boolean lair = lair(rx, rz, epoch);
        Span s = span(rx, rz, epoch, fl, w, d, FLOORS, lair ? 1 : HALLS, "hall");
        if (s == null && lair) s = lairHall(rx, rz, epoch, fl, 1);
        if (s == null && lair) s = lairHall(rx, rz, epoch, fl, 0);
        if (s == null && lair) s = lairHall(rx, rz, epoch, fl, -1);   // rf658: smaller regions, the border ring too
        return s;
    }

    /**
     * A lair's smallest hall (three cells square) where the roll found none: every place the roll could pick tried in
     * turn from a seeded start, kept {@code ring} cells clear of the flights (the roll keeps one; none only at the last).
     */
    private Span lairHall(int rx, int rz, int epoch, Flight[] fl, int ring) {
        // ring -1: up against the region's near (west, north) edge as well (rf658), touching nothing; never the far one,
        // whose wall is the next region's.
        int edge = ring < 0 ? 0 : 1, places = CELLS - 3 - edge, start = rand(rx, rz, epoch, 0, "lair hall").nextInt(places * places);
        ring = Math.max(0, ring);
        for (int i = 0; i < places * places; i++) {
            int p = (start + i) % (places * places), x0 = edge + p % places, z0 = edge + p / places;
            boolean clash = false;
            for (Flight f : fl) {
                if (f == null) continue;
                for (int z = z0 - ring; z < z0 + 3 + ring; z++) for (int x = x0 - ring; x < x0 + 3 + ring; x++) clash |= f.touches(x, z);
            }
            if (!clash) return new Span(0, FLOORS, x0, z0, x0 + 3, z0 + 3);
        }
        return null;
    }

    // ---- the Lifeguard's lair (rf282, Backrooms bosses step 2) ------------------------------------------------

    /** Regions are grouped this many to a side; one of each group is the group's lair region, open at this share of its epochs. */
    public static final int LAIR_GROUP = 4;
    public static final double LAIR_OPEN = 0.6;

    /** Whether a region holds the Lifeguard's lair at an epoch: its hall, always drawn there then. */
    public boolean lair(int rx, int rz, int epoch) {
        return LevelPlan.lairRegion(seed, rx, rz, epoch, LAIR_GROUP, LAIR_OPEN);
    }

    /**
     * The lair's arena: the hall from its pool's storey (the deck) to the skylit ceiling, its wall ring included (so a
     * stage can strip the walls' tiles, and the rising water can be kerbed in at the arches). The deep end's tank goes
     * on down through the storey below, out of the box.
     */
    @Override
    public int[] lairArena(int rx, int rz, int epoch) {
        if (!lair(rx, rz, epoch)) return null;
        Span hall = hall(rx, rz, epoch, flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1));
        if (hall == null) return null;
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span(), oz = rz * span();
        return new int[] {ox + cx[hall.cx0()], base(1), oz + cz[hall.cz0()], ox + cx[hall.cx1()], base(FLOORS - 1) + STOREY - 1,
                oz + cz[hall.cz1()]};
    }

    /**
     * The middle of a lair hall's deep end at the bottom of its tank, {x, y, z}, from its arena box: where the
     * Lifeguard's Undertow drains to. (The tank's floor is the bottom storey's first block up; water from the next.)
     */
    public static int[] deepEnd(int[] arena) {
        int w = arena[3] - arena[0] - 1, d = arena[5] - arena[2] - 1;
        return new int[] {arena[0] + 1 + w / 2, 1 + 2, arena[2] + 1 + (INSET_N + deepTo(d) - 1) / 2};
    }

    Storey storey(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        Span hall = hall(rx, rz, epoch, fl);
        Chute chute = chute(rx, rz, epoch, floor, fl, hall);
        Chute above = floor + 1 < FLOORS ? chute(rx, rz, epoch, floor + 1, fl, hall) : null;
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        // Big rooms where it's open: two or three cells each way, pillars at the posts inside; many hold one pool.
        List<int[]> rooms = new ArrayList<>();
        List<Span> lidos = new ArrayList<>();
        if (hall != null) rooms.add(hall.cells());
        Span lanes = lanes(rx, rz, epoch, fl, hall);
        if (lanes != null && (!lanes.covers(floor) || chute != null && lanes.in(chute.cx(), chute.cz()))) lanes = null;
        if (lanes != null) rooms.add(lanes.cells());
        var r = rand(rx, rz, epoch, floor, "rooms");
        int n = mood == Mood.CORRIDORS ? 0 : r.nextInt(1, mood == Mood.OPEN ? 5 : 3);
        double big = mood == Mood.OPEN ? 0.6 : 0.35;
        for (int k = 0; k < n; k++) {
            int w = r.chance(big) ? 3 : 2, d = r.chance(big) ? 3 : 2;
            int x0 = r.nextInt(0, CELLS - w), z0 = r.nextInt(0, CELLS - d);
            Span room = new Span(floor, 1, x0, z0, x0 + w, z0 + d);
            if (hall != null && overlap(room, hall)) continue;
            if (lanes != null && overlap(room, lanes)) continue;   // G8: the lane pool keeps its room
            rooms.add(room.cells());
            boolean clear = r.chance(mood.pools + LIDOS);
            for (int z = z0; z < z0 + d; z++) for (int x = x0; x < x0 + w; x++) {
                for (Flight f : fl) if (f != null && (f.floor() == floor || f.floor() == floor - 1) && f.touches(x, z)) clear = false;
                if (chute != null && chute.cx() == x && chute.cz() == z || above != null && above.cx() == x && above.cz() == z) clear = false;
            }
            for (Span o : lidos) if (overlap(room, o)) clear = false;
            if (clear) lidos.add(room);
        }
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        // Generation step 3: a few crooked runs of cells opened into odd rooms, clear of the big rooms and the stairs.
        crooked(m, rand(rx, rz, epoch, floor, "crooked"), 3, rooms, up, down);
        return new Storey(m[0], m[1], mood, up, down, chute, above, hall, lidos, lanes, epoch);
    }

    /** G8: the share of new-generation regions with a lane pool on one storey. */
    static final double LANES = 0.2;

    /**
     * Generation G8: the lane pool, now and then (new generation only): five cells by one on one storey, clear of the hall and
     * the stairs, its walls between cells gone. One pool down nearly all its length, a deck round it, lane ropes the whole
     * way, and one lifeguard's chair at the far end, empty, facing back down the water.
     */
    Span lanes(int rx, int rz, int epoch, Flight[] fl, Span hall) {
        return setPiece(rx, rz, epoch, fl, 5, 1, LANES, "lanes", null, lair(rx, rz, epoch), hall);
    }

    /** G8: a lane pool's column ({@code l} span-local): its floor, water, ropes, the chair, and the ceiling's lights. */
    private void lanes(Storey st, int[] l, int f, int b, int x, int z, Out out) {
        boolean alongX = l[2] >= l[3];
        int along = alongX ? l[0] : l[1], across = alongX ? l[1] : l[0], len = alongX ? l[2] : l[3], wide = alongX ? l[3] : l[2];
        boolean water = across >= 1 && across <= wide - 2 && along >= 2 && along <= len - 3;
        out.set(x, b, z, water ? Tile.of(Tile.WATER, 0) : floorTile(st.epoch(), x, z, f));
        for (int y = b + 1; y <= b + 8; y++) out.set(x, y, z, Tile.AIR);
        if (water && across >= 2 && across <= wide - 3 && across % 2 == 0 && along >= 3 && along <= len - 4) {
            out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, alongX ? Tile.E : Tile.N, Tile.POOL_ROPE));
        } else if (along == len - 1 && across == wide / 2) {
            int face = alongX ? Tile.W : Tile.N;
            out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, face, Tile.POOL_CHAIR));
            out.set(x, b + 2, z, Tile.piece(Tile.POOL_FIXTURE, face, Tile.POOL_CHAIR_TOP));
        }
        out.set(x, b + 9, z, across == wide / 2 && along % 4 == 2 ? light(st.epoch(), x, z, f, st.mood()) : WHITE);
    }

    private static boolean overlap(Span a, Span b) {
        return a.cx0() < b.cx1() && b.cx0() < a.cx1() && a.cz0() < b.cz1() && b.cz0() < a.cz1();
    }

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        Cache<Storey> cache = new Cache<>(epochs, this::storey);
        for (int z = z0; z < z0 + sizeZ; z++) {
            for (int x = x0; x < x0 + sizeX; x++) {
                out.set(x, 0, z, Tile.FILLER);
                for (int f = 0; f < FLOORS; f++) column(cache, f, x, z, out);
                for (int y = base(FLOORS); y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
            }
        }
    }

    private static final int WHITE = Tile.of(Tile.POOL_TILE, 0);

    private void column(Cache<Storey> cache, int f, int x, int z, Out out) {
        int b = base(f);
        int[] ax = locate(true, x), az = locate(false, z);
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        Storey st = cache.get(rx, rz, f);
        int ep = st.epoch();
        Mood mood = st.mood();
        Part part = part(ax, az);
        int wall = wall(cache, st, f, ax, az, part);

        // The hall (rf176) furnishes its own inside, every storey of it.
        if (wall == 0 && inSpan(st.hall(), f, ax, az, lxc, lzc)) {
            hall(cache, st, f, spanLocal(st.hall(), rx, rz, x, z), rx, rz, b, x, z, out);
            return;
        }
        Span lido = null;
        for (Span s : st.lidos()) if (inSpan(s, f, ax, az, lxc, lzc)) lido = s;
        int[] ll = lido == null ? null : spanLocal(lido, rx, rz, x, z);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        boolean flightCell = (st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc));

        // The chute coming down from the storey above owns this column's ceiling and the tube under it.
        Chute above = st.chuteAbove();
        int tubeHere = above != null && above.cx() == lxc && above.cz() == lzc ? tube(ax, az) : 0;
        if (wall == 0 && tubeHere == 0 && inSpan(st.lanes(), f, ax, az, lxc, lzc)) {
            lanes(st, spanLocal(st.lanes(), rx, rz, x, z), f, b, x, z, out);
            return;
        }

        if (downStep < STAIR_OPEN) {
            boolean water = lido != null ? wall == 0 && lidoWater(st, lido, ll, f) : part == Part.INSIDE && !flightCell && pool(ep, ax, az, f, st, lxc, lzc);
            out.set(x, b, z, water ? Tile.of(Tile.WATER, 0) : floorTile(ep, x, z, f));
        }
        if (upStep >= 0) {
            stairs(st.up(), upStep, b, x, z, out);
            return;
        }
        boolean rail = st.down() != null && flightRim(st.down(), rx, rz, x, z, STAIR_OPEN);

        if (wall == 1) {
            for (int y = b + 1; y <= b + 9; y++) out.set(x, y, z, wallTile(y - b, ep, x, z, f));
            int door = door(cache, st, f, ax, az, part);
            if (door >= 0) {
                out.set(x, b + 1, z, Tile.door(false, door >> 2, door & 3, Tile.STYLE_POOL));
                out.set(x, b + 2, z, Tile.door(true, door >> 2, door & 3, Tile.STYLE_POOL));
            }
            return;
        }
        for (int y = b + 1; y <= b + 8; y++) out.set(x, y, z, Tile.AIR);
        if (wall >= 2) { // an arch: open to five up, a haunch above the side columns
            for (int y = b + ARCH_HIGH + 1; y <= b + 8; y++) out.set(x, y, z, wallTile(y - b, ep, x, z, f));
            int[] arch = archInfo(cache, st, f, ax, az, part);
            if (arch[0] != 1) out.set(x, b + ARCH_HIGH, z, Tile.of(Tile.POOL_STAIR, arch[1] | 4));
        }
        if (rail) out.set(x, b + 1, z, Tile.of(Tile.POOL_TILE, 0));
        // The chute from the storey above: a tiled tube of water hanging into this storey's pool.
        if (tubeHere == 2) {
            for (int y = b + 1; y <= b + 8; y++) out.set(x, y, z, WHITE);
        } else if (tubeHere == 1) {
            for (int y = b + 1; y <= b + 9; y++) out.set(x, y, z, Tile.of(Tile.WATER, 0));
            return;
        }
        if (lido != null) lidoPiece(cache, st, lido, ll, f, b, x, z, out);
        else if (part == Part.INSIDE && !flightCell && tubeHere == 0 && hasPool(ep, ax, az, f, st, lxc, lzc)) cellBoard(cache, st, f, ax, az, b, x, z, out);
        // Ceiling lights on a four-block grid.
        int ceiling = WHITE;
        if (part == Part.INSIDE && ax[1] % 4 == 2 && az[1] % 4 == 2) ceiling = light(ep, x, z, f, mood);
        out.set(x, b + 9, z, ceiling);
    }

    private int light(int ep, int x, int z, int f, Mood mood) {
        double roll = hash(ep, x, z, f, 13);
        int state = roll < mood.dead ? Tile.LAMP_DEAD : roll < mood.dead + mood.flicker ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
        return Tile.of(Tile.POOL_LIGHT, state);
    }

    // ---- the halls (rf176) ---------------------------------------------------------------------------------

    /**
     * Where a hall column is over its tank, from the hall-local place {@code u, v} in its {@code w} by {@code d} inside:
     * 1 the deep end, 2 the shallow end, 3 the shallow end's edge over the deep end's wall, 4 the deep end's wall
     * (round it), 5 the lip round the shallow end, 0 none of it.
     */
    static int basin(int u, int v, int w, int d) {
        int dv = deepTo(d);
        if (inPool(u, v, w, d)) {
            if (v < dv) return 1;
            return v == dv ? 3 : 2;
        }
        boolean nearDeep = false, nearPool = false;
        for (int du = -1; du <= 1; du++) for (int dw = -1; dw <= 1; dw++) {
            if (!inPool(u + du, v + dw, w, d)) continue;
            nearPool = true;
            if (v + dw < dv) nearDeep = true;
        }
        return nearDeep ? 4 : nearPool ? 5 : 0;
    }

    static boolean inPool(int u, int v, int w, int d) {
        return u >= INSET && u <= w - 1 - INSET && v >= INSET_N && v <= d - 1 - INSET;
    }

    /** The first row of a hall pool's shallow end. */
    static int deepTo(int d) {
        return INSET_N + (d - INSET_N - INSET) / 2;
    }

    /** The side (a Tile direction) of a hall column toward the deep end's water, or -1. */
    static int towardDeep(int u, int v, int w, int d) {
        if (basin(u + 1, v, w, d) == 1) return Tile.E;
        if (basin(u - 1, v, w, d) == 1) return Tile.W;
        if (basin(u, v + 1, w, d) == 1) return Tile.S;
        if (basin(u, v - 1, w, d) == 1) return Tile.N;
        return -1;
    }

    /** Where in a hall the high board stands out from the gallery. */
    static int highBoard(int w) {
        int cu = w / 2;
        return cu + Math.max(2, Math.min(4, w - 1 - INSET - cu));
    }

    private static final int BLUE = Tile.of(Tile.POOL_TILE, 2), STRIPE = Tile.of(Tile.POOL_TILE, 4), MOSAIC = Tile.of(Tile.POOL_TILE, 1);

    /** A hall pool's floor: blue, a dark lane stripe down the middle of each lane. */
    private static int poolBottom(int u, int v, int w, int d) {
        boolean lane = (u - INSET) % 4 == 2 && u < w - 1 - INSET && v > INSET_N && v < d - 2 - INSET;
        return lane ? STRIPE : BLUE;
    }

    private void hall(Cache<Storey> cache, Storey st, int f, int[] l, int rx, int rz, int b, int x, int z, Out out) {
        Span hall = st.hall();
        int u = l[0], v = l[1], w = l[2], d = l[3], ep = st.epoch();
        int level = f - hall.floor();
        int cu = w / 2, dv = deepTo(d), basin = basin(u, v, w, d);
        int pendant = pendant(u, v, w, d);
        if (level == 0) {
            // The undercroft: round and under the tank.
            out.set(x, b, z, floorTile(ep, x, z, f));
            for (int y = b + 1; y <= b + 8; y++) out.set(x, y, z, Tile.AIR);
            int ceiling = u % 4 == 2 && v % 4 == 2 ? light(ep, x, z, f, st.mood()) : WHITE;
            switch (basin) {
                case 1 -> { // the deep end: water from the tank's floor up
                    // Abyss step 1: the middle of the deep end's floor is a drain, and it goes a long way down. Not in
                    // the Lifeguard's lair (it would be a way out of the fight).
                    boolean drain = Math.abs(u - cu) <= 1 && Math.abs(v - (INSET_N + dv - 1) / 2) <= 1 && !lair(rx, rz, ep);
                    out.set(x, b + 1, z, drain ? Tile.of(Tile.DRAIN, 0) : poolBottom(u, v, w, d));
                    for (int y = b + 2; y <= b + 9; y++) out.set(x, y, z, Tile.of(Tile.WATER, 0));
                    int ladder = ladder(u, v, w, d);
                    if (ladder >= 0) for (int y = b + 2; y <= b + 9; y++) out.set(x, y, z, Tile.of(Tile.POOL_LADDER, ladder | Tile.WET));
                    return;
                }
                case 2 -> { // under the shallow end: its floor is the ceiling, its lamps shine both ways
                    out.set(x, b + 8, z, ceiling == WHITE ? poolBottom(u, v, w, d) : ceiling);
                    out.set(x, b + 9, z, Tile.of(Tile.WATER, 0));
                    return;
                }
                case 3, 4 -> { // the tank's wall (under the shallow end's edge, only up to its floor)
                    int top = basin == 3 ? b + 8 : b + 9;
                    for (int y = b + 1; y <= top; y++) out.set(x, y, z, WHITE);
                    if (basin == 3) out.set(x, b + 9, z, Tile.of(Tile.WATER, 0));
                    int in = towardDeep(u, v, w, d);
                    if (in >= 0) {
                        int along = in == Tile.E || in == Tile.W ? v : u;
                        if (along % 3 == 1) out.set(x, b + 4, z, Tile.piece(Tile.POOL_FIXTURE, (in + 2) & 3, Tile.POOL_PORTHOLE));
                        if (along % 4 == 3 && basin == 4) out.set(x, b + 6, z, Tile.piece(Tile.POOL_FIXTURE, in, Tile.POOL_LAMP));
                    }
                    return;
                }
                case 5 -> { // the lip round the shallow end
                    out.set(x, b + 8, z, MOSAIC);
                    out.set(x, b + 9, z, WHITE);
                    return;
                }
                default -> out.set(x, b + 9, z, ceiling);
            }
            return;
        }
        boolean gal = gallery(hall, rx, rz, x, z, BALCONY);
        if (level == 1) {
            // The pool's storey: the water, the decks round it, the tower and the boards.
            boolean water = basin >= 1 && basin <= 3;
            out.set(x, b, z, water ? Tile.of(Tile.WATER, 0) : basin >= 4 ? MOSAIC : floorTile(ep, x, z, f));
            for (int y = b + 1; y <= b + 9; y++) out.set(x, y, z, Tile.AIR);
            out.set(x, b + 9, z, gal ? ((u + v) % 4 == 1 ? light(ep, x, z, f, st.mood()) : WHITE) : Tile.AIR);
            if (water) {
                int ladder = ladder(u, v, w, d);
                if (ladder >= 0) out.set(x, b, z, Tile.of(Tile.POOL_LADDER, ladder | Tile.WET));
                if ((u - INSET) % 4 == 0 && u > INSET && u < w - 2 - INSET) out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, Tile.N, Tile.POOL_ROPE));
            }
            // The tower: a tiled block three wide with stairs up its west side, a board out over the deep end.
            if (v >= 2 && v <= 3 && u >= cu - 7 && u <= cu + 1) {
                int top = u >= cu - 1 ? 7 : u - (cu - 8);
                for (int y = b + 1; y < b + top; y++) out.set(x, y, z, WHITE);
                out.set(x, b + top, z, u >= cu - 1 ? WHITE : Tile.of(Tile.POOL_STAIR, Tile.E));
                if (u >= cu - 1) {
                    if (v == 2) out.set(x, b + 8, z, Tile.of(Tile.GLASS_RAIL, Tile.N));
                    else if (u != cu) out.set(x, b + 8, z, Tile.of(Tile.GLASS_RAIL, Tile.S));
                }
            }
            if (u == cu && v >= 4 && v <= INSET_N + 1) {
                out.set(x, b + 7, z, Tile.piece(Tile.POOL_FIXTURE, Tile.S, v == INSET_N + 1 ? Tile.POOL_BOARD_TIP : Tile.POOL_BOARD));
            }
            // Springboards off the side decks into the deep end.
            int vs = INSET_N + 2;
            if (v == vs && vs < dv - 1) {
                if (u >= 1 && u <= INSET) out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, Tile.E, u == 1 ? Tile.POOL_STAND : u == INSET ? Tile.POOL_BOARD_TIP : Tile.POOL_BOARD));
                if (u >= w - 1 - INSET && u <= w - 2) out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, Tile.W, u == w - 2 ? Tile.POOL_STAND : u == w - 1 - INSET ? Tile.POOL_BOARD_TIP : Tile.POOL_BOARD));
            }
            // Lifeguard chairs over the shallow end, loungers along the south deck.
            int vc = (dv + d - 1 - INSET) / 2;
            if (v == vc && (u == 1 || u == w - 2)) {
                int face = u == 1 ? Tile.E : Tile.W;
                out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, face, Tile.POOL_CHAIR));
                out.set(x, b + 2, z, Tile.piece(Tile.POOL_FIXTURE, face, Tile.POOL_CHAIR_TOP));
            }
            if ((v == d - 3 || v == d - 2) && u >= INSET && u <= w - 1 - INSET && (u - INSET) % 2 == 0 && hash(ep, x, f, 93) < 0.75) {
                out.set(x, b + 1, z, Tile.piece(Tile.LOUNGER, Tile.N, v == d - 3 ? Tile.LOUNGER_FOOT : Tile.LOUNGER_HEAD));
            }
            if (pendant > 0) {
                out.set(x, b + 7, z, Tile.piece(Tile.POOL_FIXTURE, Tile.N, Tile.POOL_PENDANT));
                out.set(x, b + 8, z, Tile.of(Tile.CHAIN, 0));
                out.set(x, b + 9, z, Tile.of(Tile.CHAIN, 0));
            }
            return;
        }
        // The top storey: the gallery round the walls, the high board, the skylit ceiling.
        out.set(x, b, z, gal ? floorTile(ep, x, z, f) : Tile.AIR);
        for (int y = b + 1; y <= b + 8; y++) out.set(x, y, z, Tile.AIR);
        int hb = highBoard(w);
        int edge = galleryEdge(hall, rx, rz, x, z, BALCONY);
        if (edge >= 0 && !(u == hb && v == BALCONY - 1)) out.set(x, b + 1, z, Tile.of(Tile.GLASS_RAIL, edge));
        if (u == hb && v >= BALCONY && v <= INSET_N + 1) {
            out.set(x, b, z, Tile.piece(Tile.POOL_FIXTURE, Tile.S, v == INSET_N + 1 ? Tile.POOL_BOARD_TIP : Tile.POOL_BOARD));
        }
        boolean sky = !gal && u % 3 == 1 && v % 3 == 1;
        out.set(x, b + 9, z, sky ? light(ep, x, z, f, st.mood()) : WHITE);
        if (pendant > 0) for (int y = b; y <= b + 8; y++) out.set(x, y, z, Tile.of(Tile.CHAIN, 0));
    }

    /** Whether a lamp hangs on a chain over a hall pool here: on a six-block grid over the water, clear of the boards. */
    static int pendant(int u, int v, int w, int d) {
        if (!inPool(u, v, w, d) || (u - INSET) % 6 != 3 || (v - INSET_N) % 6 != 3) return 0;
        int cu = w / 2, hb = highBoard(w);
        return Math.abs(u - cu) <= 1 || Math.abs(u - hb) <= 1 ? 0 : 1;
    }

    /** A hall pool's ladders: at the last row of the deep end, one each side, facing the water; or -1. */
    static int ladder(int u, int v, int w, int d) {
        if (v != deepTo(d) - 1) return -1;
        return u == INSET ? Tile.E : u == w - 1 - INSET ? Tile.W : -1;
    }

    // ---- lidos (rf176) -------------------------------------------------------------------------------------

    /** What a lido has: 0 just the pool, 1 an island with a lifeguard chair, 2 an archway in the water, 3 a stair into the ceiling, 4 a springboard. */
    private int lidoKind(Storey st, Span lido, int[] l, int f) {
        double r = hash(st.epoch(), lido.cx0(), lido.cz0(), f, 91);
        int w = l[2], d = l[3];
        if (r < 0.25) return w >= 13 && d >= 13 ? 1 : 0;
        if (r < 0.45) return w >= 11 && d >= 7 ? 2 : 0;
        if (r < 0.62) return w >= 13 ? 3 : 0;
        if (r < 0.85) return 4;
        return 0;
    }

    /** Whether a lido column (not a pillar) is water: two blocks in from its walls, bar the island. */
    private boolean lidoWater(Storey st, Span lido, int[] l, int f) {
        int u = l[0], v = l[1], w = l[2], d = l[3];
        if (u < 2 || u > w - 3 || v < 2 || v > d - 3) return false;
        int kind = lidoKind(st, lido, l, f), cu = w / 2, cv = d / 2;
        if (kind == 1 && Math.abs(u - cu) <= 1 && Math.abs(v - cv) <= 1) return false;
        if (kind == 2 && v == cv && (u == cu - 2 || u == cu + 2)) return false;
        if (kind == 3 && v == cv && u >= 3 && u <= 10) return false;
        return true;
    }

    private void lidoPiece(Cache<Storey> cache, Storey st, Span lido, int[] l, int f, int b, int x, int z, Out out) {
        int u = l[0], v = l[1], w = l[2], d = l[3], ep = st.epoch();
        int kind = lidoKind(st, lido, l, f), cu = w / 2, cv = d / 2;
        switch (kind) {
            case 1 -> { // an island, a lifeguard's chair on it watching nothing
                if (u == cu && v == cv) {
                    out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, Tile.S, Tile.POOL_CHAIR));
                    out.set(x, b + 2, z, Tile.piece(Tile.POOL_FIXTURE, Tile.S, Tile.POOL_CHAIR_TOP));
                }
            }
            case 2 -> { // a tiled archway standing in the water
                if (v == cv && Math.abs(u - cu) <= 2) {
                    boolean pier = Math.abs(u - cu) == 2;
                    for (int y = pier ? b + 1 : b + ARCH_HIGH + 1; y <= b + ARCH_HIGH + 1; y++) out.set(x, y, z, WHITE);
                    if (u == cu - 1) out.set(x, b + ARCH_HIGH, z, Tile.of(Tile.POOL_STAIR, Tile.W | 4));
                    if (u == cu + 1) out.set(x, b + ARCH_HIGH, z, Tile.of(Tile.POOL_STAIR, Tile.E | 4));
                }
            }
            case 3 -> { // a stair out of the water up into the ceiling
                if (v == cv && u >= 3 && u <= 10) {
                    int i = u - 3;
                    for (int y = b + 1; y <= b + i; y++) out.set(x, y, z, WHITE);
                    out.set(x, b + 1 + i, z, Tile.of(Tile.POOL_STAIR, Tile.E));
                }
            }
            case 4 -> { // a springboard off the north deck
                if (u == cu && v <= 2 && !byDoor(cache, f, x, z - v)) {
                    out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, Tile.S, v == 0 ? Tile.POOL_STAND : v == 2 ? Tile.POOL_BOARD_TIP : Tile.POOL_BOARD));
                }
            }
            default -> {}
        }
        // Loungers along the south side (two blocks, the head against the wall), wherever they don't stand in a doorway.
        if (v >= d - 2 && u >= 2 && u <= w - 3 && u % 3 == 1 && hash(ep, x, f, 94) < 0.6 && !byDoor(cache, f, x, z + d - 1 - v)) {
            out.set(x, b + 1, z, Tile.piece(Tile.LOUNGER, Tile.N, v == d - 2 ? Tile.LOUNGER_FOOT : Tile.LOUNGER_HEAD));
        }
    }

    /** A cell pool's springboard now and then: its stand on the deck by the north wall, its tip over the water. */
    private void cellBoard(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        if (ax[1] != ax[2] / 2 || az[1] < 1 || az[1] > 2 || ax[2] < 7 || hash(st.epoch(), ax[0], az[0], f, 95) >= 0.18) return;
        if (byDoor(cache, f, x, z - az[1] + 1)) return;
        out.set(x, b + 1, z, Tile.piece(Tile.POOL_FIXTURE, Tile.S, az[1] == 1 ? Tile.POOL_STAND : Tile.POOL_BOARD_TIP));
    }

    /** Whether a column has a door or an arch in the wall line beside it. */
    private boolean byDoor(Cache<Storey> cache, int f, int x, int z) {
        for (int k = 0; k < 4; k++) {
            int nx = x + (k == 1 ? 1 : k == 3 ? -1 : 0), nz = z + (k == 2 ? 1 : k == 0 ? -1 : 0);
            int[] ax = locate(true, nx), az = locate(false, nz);
            Part part = part(ax, az);
            if (part == Part.INSIDE) continue;
            Storey st = cache.get(Math.floorDiv(nx, span()), Math.floorDiv(nz, span()), f);
            int wall = wall(cache, st, f, ax, az, part);
            if (wall >= 2 || wall == 1 && door(cache, st, f, ax, az, part) >= 0) return true;
        }
        return false;
    }

    /**
     * 0 open, 1 wall, 2 an arch column. Posts are solid where any wall meets them, else a pillar half the time.
     */
    /**
     * Generation G1: a tiled pillar in a cell, standing in its pool if it has one; not in the hall, a lido, a chute's cell
     * or by the stairs.
     */
    private boolean pillar(Storey st, int f, int[] ax, int[] az) {
        if (!pillar(st.epoch(), f, ax, az, PILLARS)) return false;
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        if (inSpan(st.hall(), f, ax, az, lxc, lzc) || inSpan(st.lanes(), f, ax, az, lxc, lzc)) return false;
        for (Span s : st.lidos()) if (inSpan(s, f, ax, az, lxc, lzc)) return false;
        if ((st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc))) return false;
        for (Chute c : new Chute[] {st.chute(), st.chuteAbove()}) if (c != null && c.cx() == lxc && c.cz() == lzc) return false;
        return true;
    }

    static final double PILLARS = 0.3;

    private int wall(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            Span hall = st.hall();
            if (hall != null && spanPost(hall, Math.floorMod(cx, CELLS), Math.floorMod(cz, CELLS))) return 0;
            if (spanPost(st.lanes(), Math.floorMod(cx, CELLS), Math.floorMod(cz, CELLS))) return 0;
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.5 ? 1 : 0;
        }
        if (part == Part.INSIDE) return pillar(st, f, ax, az) ? 1 : 0;
        boolean alongZ = part == Part.WALL_Z;
        Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
        if (e == Edge.OPEN) return 0;
        if (e == Edge.WALL) return 1;
        int[] a = archInfo(cache, st, f, ax, az, part);
        return a[0] >= 0 ? 2 : 1;
    }

    /** A changing-room door in a full wall now and then: {@code kind | facing << 2}, or -1. */
    private int door(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        if (part != Part.WALL_X && part != Part.WALL_Z) return -1;
        boolean alongZ = part == Part.WALL_Z;
        int cx = ax[0], cz = az[0], ep = st.epoch();
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        if (hash(ep, cx, cz, f, alongZ ? 5 : 6) >= 0.08 || pos != along(ep, cx, cz, f, alongZ, len)) return -1;
        double roll = hash(ep, cx, cz, f, alongZ ? 7 : 8);
        int kind = roll < 0.07 ? 1 : roll < 0.32 ? 2 : 0;
        boolean back = hash(ep, cx, cz, f, alongZ ? 15 : 16) < 0.5;
        int facing = alongZ ? (back ? Tile.W : Tile.E) : (back ? Tile.N : Tile.S);
        return kind | facing << 2;
    }

    /** For an arch column: {0 west/north haunch, 1 middle, 2 east/south haunch, or -1 not in the arch; haunch facing}. */
    private int[] archInfo(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        boolean alongZ = part == Part.WALL_Z;
        int cx = ax[0], cz = az[0];
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
        int d = Math.min(along(border ? 0 : st.epoch(), cx, cz, f, alongZ, len - 1), Math.max(1, len - ARCH + 1));
        int i = pos - d;
        if (i < 0 || i >= ARCH) return new int[] {-1, 0};
        // A haunch is an upside-down stair facing into the arch.
        int facing = alongZ ? (i == 0 ? Tile.N : Tile.S) : (i == 0 ? Tile.W : Tile.E);
        return new int[] {i, facing};
    }

    private int wallTile(int ly, int ep, int x, int z, int f) {
        if (ly == 1) return Tile.of(Tile.POOL_TILE, 4); // the dark stripe at the foot of every wall
        double r = hash(ep, x, z, f, ly, 23);
        return Tile.of(Tile.POOL_TILE, r < 0.06 ? 1 : r < 0.09 ? 3 : 0);
    }

    /** The floor's tile: white, now and then mosaic or grimy. */
    private int floorTile(int ep, int x, int z, int f) {
        double r = hash(ep, x, z, f, 31);
        return Tile.of(Tile.POOL_TILE, r < 0.12 ? 1 : r < 0.15 ? 3 : 0);
    }

    /** Whether a cell has a pool, and this column is in it (inset two blocks from the cell's walls). */
    private boolean pool(int ep, int[] ax, int[] az, int f, Storey st, int lxc, int lzc) {
        if (!hasPool(ep, ax, az, f, st, lxc, lzc)) return false;
        return ax[1] >= 2 && ax[1] <= ax[2] - 2 && az[1] >= 2 && az[1] <= az[2] - 2;
    }

    /** Whether a cell has a pool (any column of it). */
    private boolean hasPool(int ep, int[] ax, int[] az, int f, Storey st, int lxc, int lzc) {
        boolean chute = st.chute() != null && st.chute().cx() == lxc && st.chute().cz() == lzc;
        boolean chuteBelow = st.chuteAbove() != null && st.chuteAbove().cx() == lxc && st.chuteAbove().cz() == lzc;
        if (!chute && !chuteBelow && hash(ep, ax[0], az[0], f, 41) >= st.mood().pools) return false;
        return ax[2] >= 6 && az[2] >= 6;
    }

    /** In a chute cell: 1 inside the tube (the middle two by two), 2 its tiled wall, 0 neither. */
    private static int tube(int[] ax, int[] az) {
        int mx = ax[2] / 2, mz = az[2] / 2;
        int u = ax[1] - mx, v = az[1] - mz;
        if (u >= 0 && u <= 1 && v >= 0 && v <= 1) return 1;
        if (u >= -1 && u <= 2 && v >= -1 && v <= 2) return 2;
        return 0;
    }

    /** Tiled stairs: a block a step, tile under them, the storey above cut away from step 5 on. */
    private void stairs(Flight fl, int step, int b, int x, int z, Out out) {
        int facing = fl.alongX() ? Tile.E : Tile.S;
        for (int y = b + 1; y <= b + 10; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + step) t = WHITE;
            else if (y == b + 1 + step) t = Tile.of(Tile.POOL_STAIR, facing);
            else if (step < STAIR_OPEN && (y == b + 9 || y == b + 10)) t = WHITE;
            out.set(x, y, z, t);
        }
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        Span hall = hall(rx, rz, ep, flights(rx, rz, ep, STAIR_WIDTH, STAIR_RUN, 1));
        return "Pool Rooms: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + (hall != null ? ", a hall at cells "
                + hall.cx0() + "," + hall.cz0() + " to " + hall.cx1() + "," + hall.cz1() : "") + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
