package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Hotel (rf158): four storeys of the same red-carpeted corridor. Dark wood wainscot, damask paper, a brass
 * sconce at every turn, numbered doors all down both sides (nearly every one locked), now and then a lift
 * whose doors open onto somewhere else entirely, and in some regions a ballroom two storeys high, a balcony
 * round it and chandeliers hung over the gold carpet.
 *
 * <p>rf161: most dead ends off the corridors are guest rooms you can walk into, through a doorway at one end
 * of the wall: a double bed with a buttoned headboard against the back wall, a painting over it (or a mirror),
 * nightstands with fringed lamps, a wardrobe by the door, a marble fireplace burning with nobody to light it, an
 * armchair drawn up to it, a writing desk, a rug, a coffered ceiling and a chandelier. rf165: each room has its own
 * door, numbered (the numbers repeat), which opens; some are left ajar, some have a card on the handle.
 *
 * <p>rf172: some regions have an atrium instead of the ballroom, open through every storey under a glowing laylight,
 * balconies round it on each floor and a cross of chandeliers hung on long chains; its ground floor is the lobby
 * (marble, the reception desk with its bell and register, the pigeonholes of keys behind it, a queue of brass
 * stanchions, settees round a palm, a luggage cart nobody comes for). Lounges on any storey: a fireplace, settees and
 * armchairs on a rug, palms in the corners. And dumbwaiters in the corridor walls, which ding when something comes up.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of small cells (corridors, mostly); carpeted
 * stairs join each storey to the next in every region.
 */
public final class HotelLevel extends GridLevel {
    public static final int CELLS = 9, CELL = 6, MIN_CELL = 5, MAX_CELL = 8, FLOORS = 4, STOREY = 6, HEIGHT = 26;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 6, STAIR_OPEN = 1;
    static final int BALCONY = 2;
    /** The share of dead ends that are guest rooms (rf161). */
    static final double ROOMS = 0.8;
    /** The share of regions with an atrium (rf172), of storeys with a lounge, of corridor walls with a dumbwaiter. */
    static final double ATRIUMS = 0.35, LOUNGES = 0.4, DUMBWAITERS = 0.06;
    /** G8: the share of new-generation regions with a banquet hall on one storey. */
    static final double BANQUETS = 0.15;

    public enum Mood {
        /** Every sconce lit, the carpet clean. */
        GRAND(0.10, 0.10, 0.05, 0.03, 0.02, 20),
        /** Stains, dead bulbs. */
        FADED(0.10, 0.10, 0.35, 0.08, 0.15, 20),
        /** Nearly dark. */
        DARK(0.06, 0.05, 0.80, 0.06, 0.10, 8);

        final double braid, open, dead, flicker, stains;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, double stains, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.stains = stains;
            this.weight = weight;
        }
    }

    /** {@code ballroom}: the region's ballroom or, when {@code atrium}, its atrium (rf172); {@code lounge} this storey's lounge. */
    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Span ballroom, boolean atrium, Span lounge, Span banquet,
                  int epoch) implements Mazed {}

    public HotelLevel(long worldSeed) {
        super(worldSeed, "hotel", CELLS, CELL, MIN_CELL, MAX_CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    protected double borderBraid(int floor) {
        return 0.15;
    }

    @Override
    protected double borderOpen(int floor) {
        return 0.2;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    Storey storey(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        Span atrium = atrium(rx, rz, epoch, fl);
        Span ballroom = atrium != null ? atrium : span(rx, rz, epoch, fl, 3, 3, 2, 0.5, "ballroom");
        Span lounge = lounge(rx, rz, epoch, floor, fl, ballroom);
        Span banquet = banquet(rx, rz, epoch, fl, ballroom);
        if (banquet != null && !banquet.covers(floor)) banquet = null;
        if (banquet != null && lounge != null && lounge.cx0() <= banquet.cx1() && lounge.cx1() >= banquet.cx0()
                && lounge.cz0() <= banquet.cz1() && lounge.cz1() >= banquet.cz0()) lounge = null;   // the banquet takes its place
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        List<int[]> rooms = new ArrayList<>();
        if (ballroom != null && ballroom.covers(floor)) rooms.add(ballroom.cells());
        if (lounge != null) rooms.add(lounge.cells());
        if (banquet != null) rooms.add(banquet.cells());
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        // Generation step 3: a few crooked runs of cells opened into odd rooms, clear of the big rooms and the stairs.
        crooked(m, rand(rx, rz, epoch, floor, "crooked"), 2, rooms, up, down);
        // rf658: a lair atrium's lobby keeps its west, south and east walls (a doorway, not a gap), so the Night Manager's
        // ring doors have wall to stand in however the maze fell in a smaller region.
        if (atrium != null && floor == atrium.floor() && lair(rx, rz, epoch)) {
            for (int lz = atrium.cz0(); lz < atrium.cz1(); lz++) {
                if (atrium.cx0() > 0 && m[0][atrium.cx0() + lz * CELLS] == Edge.OPEN) m[0][atrium.cx0() + lz * CELLS] = Edge.DOOR;
                if (atrium.cx1() < CELLS && m[0][atrium.cx1() + lz * CELLS] == Edge.OPEN) m[0][atrium.cx1() + lz * CELLS] = Edge.DOOR;
            }
            for (int lx = atrium.cx0(); lx < atrium.cx1(); lx++)
                if (atrium.cz1() < CELLS && m[1][lx + atrium.cz1() * CELLS] == Edge.OPEN) m[1][lx + atrium.cz1() * CELLS] = Edge.DOOR;
        }
        return new Storey(m[0], m[1], mood, up, down, ballroom, atrium != null, lounge, banquet, epoch);
    }

    /**
     * Generation G8: the region's banquet hall, now and then (new generation only): four cells by two on one storey, clear of
     * the ballroom or atrium and the stairs (it takes the place of a lounge it would meet). One long table laid down its
     * middle with chairs all along both sides, an armchair at its head, nobody at the far end; a fireplace on the far wall,
     * palms in the corners, chandeliers over the table.
     */
    Span banquet(int rx, int rz, int epoch, Flight[] fl, Span ballroom) {
        return setPiece(rx, rz, epoch, fl, 4, 2, BANQUETS, "banquet", null, lair(rx, rz, epoch), ballroom);
    }

    /** A storey's lounge (rf172), if it has one: two cells square, clear of the hall and the stairs, a cell in from the border. */
    private Span lounge(int rx, int rz, int epoch, int floor, Flight[] flights, Span hall) {
        SeededRandom r = rand(rx, rz, epoch, floor, "lounge");
        if (!r.chance(LOUNGES)) return null;
        for (int attempt = 0; attempt < 12; attempt++) {
            int x0 = r.nextInt(1, CELLS - 3), z0 = r.nextInt(1, CELLS - 3);
            boolean clash = hall != null && hall.covers(floor) && x0 < hall.cx1() + 1 && x0 + 3 > hall.cx0() && z0 < hall.cz1() + 1 && z0 + 3 > hall.cz0();
            for (Flight fl : flights) {
                if (fl == null || fl.floor() < floor - 1 || fl.floor() > floor) continue;
                for (int z = z0 - 1; z <= z0 + 2; z++) for (int x = x0 - 1; x <= x0 + 2; x++) if (fl.touches(x, z)) clash = true;
            }
            if (!clash) return new Span(floor, 1, x0, z0, x0 + 2, z0 + 2);
        }
        return null;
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

    private static final int WAINSCOT = Tile.of(Tile.HOTEL_WALL, 1), CROWN = Tile.of(Tile.HOTEL_WALL, 3);

    private void column(Cache<Storey> cache, int f, int x, int z, Out out) {
        int b = base(f);
        int[] ax = locate(true, x), az = locate(false, z);
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        Storey st = cache.get(rx, rz, f);
        int ep = st.epoch();
        Mood mood = st.mood();
        Part part = part(ax, az);
        Span ball = st.ballroom();
        boolean in = inSpan(ball, f, ax, az, lxc, lzc);
        boolean upper = in && f > ball.floor(), gal = in && gallery(ball, rx, rz, x, z, BALCONY);
        boolean lobby = in && st.atrium() && f == ball.floor();
        boolean lounge = inSpan(st.lounge(), f, ax, az, lxc, lzc);
        boolean banquet = inSpan(st.banquet(), f, ax, az, lxc, lzc);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        int re = part == Part.INSIDE ? room(cache, f, ax[0], az[0]) : -1;
        int[] rl = re >= 0 ? roomLocal(re, ax, az) : null;
        if (downStep < STAIR_OPEN) {
            int floorTile;
            if (upper && !gal) floorTile = Tile.AIR;
            else if (rl != null) floorTile = rug(rl);
            else if (lobby) floorTile = lobbyFloor(spanLocal(ball, rx, rz, x, z));
            else if (lounge) floorTile = loungeFloor(spanLocal(st.lounge(), rx, rz, x, z));
            else floorTile = carpet(cache, st, f, x, z, ax, az, part, banquet || in && !st.atrium());
            out.set(x, b, z, floorTile);
        }
        if (upStep >= 0) {
            stairs(st.up(), upStep, b, x, z, out);
            return;
        }

        int wall = solid(cache, st, f, ax, az, part);
        if (wall != 0) {
            double stain = hash(ep, x, z, f, 41);
            int paper = Tile.of(Tile.HOTEL_WALL, stain < mood.stains ? 2 : 0);
            out.set(x, b + 1, z, WAINSCOT);
            out.set(x, b + 2, z, paper);
            out.set(x, b + 3, z, paper);
            out.set(x, b + 4, z, CROWN);
            if (wall == 3) {
                for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.AIR);
            } else if (wall >= 0 && (wall & 7) == RING_DOOR) {
                // rf289: a lair atrium's ring of numbered doors, all shut (the Night Manager comes and goes by them).
                int number = (int) (hash(ep, x, z, f, 47) * 4);
                out.set(x, b + 1, z, Tile.roomDoor(false, wall >> 3, false, true, false, number));
                out.set(x, b + 2, z, Tile.roomDoor(true, wall >> 3, false, true, false, number));
            } else if ((wall & 7) == 4) {
                // The room's own door (rf165): hinged against the room's side wall, now and then left open, and
                // now and then with a card on the handle asking you not to.
                int e = wall >> 3;
                boolean open = hash(ep, x, z, f, 45) < 0.3;
                boolean tag = !open && hash(ep, x, z, f, 46) < 0.25;
                int number = (int) (hash(ep, x, z, f, 47) * 4);
                out.set(x, b + 1, z, Tile.roomDoor(false, e, open, true, tag, number));
                out.set(x, b + 2, z, Tile.roomDoor(true, e, open, true, tag, number));
            } else if (wall == 1) {
                // Now and then a dumbwaiter's hatch at chest height (rf172), shut, or open with a tray in it.
                int dw = dumbwaiter(cache, st, f, ax, az, part);
                if (dw >= 0) {
                    boolean open = hash(ep, x, z, f, 52) < 0.3;
                    out.set(x, b + 2, z, Tile.piece(Tile.HOTEL_FIXTURE, dw, open ? Tile.LOBBY_DUMBWAITER_OPEN : Tile.LOBBY_DUMBWAITER));
                }
            } else if (wall < 0) {
                int code = -1 - wall, kind = code & 3, facing = (code >> 2) & 3, style = code >> 4;
                out.set(x, b + 1, z, Tile.door(false, facing, kind, style));
                out.set(x, b + 2, z, Tile.door(true, facing, kind, style));
            }
            ceiling(st, in, gal, f, ax, az, b, x, z, out);
            return;
        }
        for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, Tile.AIR);
        int railSide = st.down() == null ? -1 : rimSide(st.down(), rx, rz, x, z, STAIR_OPEN);
        if (railSide >= 0) out.set(x, b + 1, z, Tile.of(Tile.WOOD_RAIL, railSide));
        if (upper) {
            int edge = galleryEdge(ball, rx, rz, x, z, BALCONY);
            if (edge >= 0) out.set(x, b + 1, z, Tile.of(Tile.WOOD_RAIL, edge));
        }
        // Nothing stands in front of a way in or out (a room's door can open onto the lobby's or the lounge's edge).
        if ((lobby || lounge) && !byDoor(cache, f, x, z)) {
            if (lobby) lobby(st, spanLocal(ball, rx, rz, x, z), b, x, z, plainWallNorth(cache, f, x, z), out);
            else lounge(st, spanLocal(st.lounge(), rx, rz, x, z), b, x, z, out);
        }
        if (banquet) {
            int[] l = spanLocal(st.banquet(), rx, rz, x, z);
            if (!byDoor(cache, f, x, z)) banquet(st, l, b, x, z, out);
            ceiling(st, false, false, f, ax, az, b, x, z, out);
            boolean alongX = l[2] >= l[3];
            int along = alongX ? l[0] : l[1], across = alongX ? l[1] : l[0], len = alongX ? l[2] : l[3], wide = alongX ? l[3] : l[2];
            if (across == wide / 2 && along >= 3 && along <= len - 4 && (along - 3) % 4 == 1) {
                Mood m = st.mood();
                out.set(x, b + 5, z, Tile.of(Tile.CHANDELIER, lampState(hash(ep, x, z, f, 13), m.dead * 0.5, m.flicker)));
            }
            return;
        }
        if (rl != null) {
            furnish(st, re, rl, f, ax[0], az[0], b, x, z, out);
            roomCeiling(st, rl, f, b, x, z, out);
            return;
        }
        if (part == Part.INSIDE && !(upper && !gal)) {
            // A sconce in the middle of each full wall; none in a stairwell's cell, where it would light the flight's
            // underside (the decor audit).
            int against = againstWall(cache, f, ax, az);
            boolean flight = st.up() != null && st.up().touches(lxc, lzc) || st.down() != null && st.down().touches(lxc, lzc);
            if (against >= 0 && !flight) {
                int mid = (against == Tile.N || against == Tile.S) ? ax[2] / 2 : az[2] / 2;
                int pos = (against == Tile.N || against == Tile.S) ? ax[1] : az[1];
                if (pos == mid && hash(ep, ax[0], az[0], f, against, 72) < 0.85) {
                    int state = lampState(hash(ep, ax[0], az[0], f, against, 73), mood.dead, mood.flicker);
                    out.set(x, b + 3, z, Tile.of(Tile.SCONCE, ((against + 2) & 3) | (state << 2)));
                } else if (pos != mid && !lobby && !lounge && wallBehind(cache, f, x, z, against) == 1) {
                    // Generation step 7: a print, the evacuation plan, a fire alarm, an extinguisher, a clock.
                    int[] fit = wallFitting(hash(ep, x, z, f, 151), hash(ep, x, z, f, 152), 0.07, (against + 2) & 3, FITTINGS, FITTING_WEIGHTS);
                    if (fit != null) out.set(x, b + fit[1], z, fit[0]);
                }
            }
        }
        ceiling(st, in, gal, f, ax, az, b, x, z, out);
        if (in && st.atrium() && f > ball.floor() && !gal) chandeliers(st, ball, f, spanLocal(ball, rx, rz, x, z), b, x, z, out);
    }

    /** Whether a column has a doorway, an archway or a door in the wall line beside it. */
    private static final int[] FITTINGS = {Tile.OFF_PRINT, Tile.OFF_PLAN, Tile.OFF_ALARM, Tile.OFF_EXTINGUISHER, Tile.OFF_CLOCK},
            FITTING_WEIGHTS = {5, 3, 2, 2, 1};

    /**
     * The wall-line code beside (x, z) towards {@code side} (1 plain wall), or 0 when it's open floor or a wall line in
     * the next region (drawn at its own epoch).
     */
    private int wallBehind(Cache<Storey> cache, int f, int x, int z, int side) {
        int wx = x + (side == Tile.E ? 1 : side == Tile.W ? -1 : 0), wz = z + (side == Tile.S ? 1 : side == Tile.N ? -1 : 0);
        if (Math.floorDiv(wx, span()) != Math.floorDiv(x, span()) || Math.floorDiv(wz, span()) != Math.floorDiv(z, span())) return 0;
        // The region's own border line is drawn from the neighbour's side too (its doors): leave it bare.
        if (Math.floorMod(wx, span()) == 0 || Math.floorMod(wz, span()) == 0) return 0;
        int[] ax = locate(true, wx), az = locate(false, wz);
        Part part = part(ax, az);
        if (part == Part.INSIDE) return 0;
        Storey st = cache.get(Math.floorDiv(wx, span()), Math.floorDiv(wz, span()), f);
        int wall = solid(cache, st, f, ax, az, part);
        return wall == 1 && dumbwaiter(cache, st, f, ax, az, part) < 0 ? 1 : wall == 1 ? 2 : wall;
    }

    /** Whether plain wall (not a door, a doorway, a dumbwaiter's hatch or open air) stands north of a column: what the pigeonholes hang on. */
    private boolean plainWallNorth(Cache<Storey> cache, int f, int x, int z) {
        int[] ax = locate(true, x), az = locate(false, z - 1);
        Part part = part(ax, az);
        if (part == Part.INSIDE || Math.floorDiv(z - 1, span()) != Math.floorDiv(z, span())) return false;
        Storey st = cache.get(Math.floorDiv(x, span()), Math.floorDiv(z, span()), f);
        return solid(cache, st, f, ax, az, part) == 1 && dumbwaiter(cache, st, f, ax, az, part) < 0;
    }

    private boolean byDoor(Cache<Storey> cache, int f, int x, int z) {
        for (int d = 0; d < 4; d++) {
            int nx = x + (d == 1 ? 1 : d == 3 ? -1 : 0), nz = z + (d == 2 ? 1 : d == 0 ? -1 : 0);
            int[] ax = locate(true, nx), az = locate(false, nz);
            Part part = part(ax, az);
            if (part == Part.INSIDE) continue;
            int wall = solid(cache, cache.get(Math.floorDiv(nx, span()), Math.floorDiv(nz, span()), f), f, ax, az, part);
            if (wall < 0 || wall == 3 || (wall & 7) == 4 || (wall & 7) == RING_DOOR) return true;
        }
        return false;
    }

    /**
     * A wall-line column: 0 open, 1 wall, 3 an archway (open under the crown moulding), 4 a guest room's doorway (its
     * door's facing, the side the room opens on, in the bits from 3 up), rf289 {@link #RING_DOOR} a lair atrium's door
     * (its facing, into the atrium, likewise),
     * or negative for a door, {@code -1 - (kind | facing << 2 | style << 4)}: a room's door (most walls have one),
     * or now and then a lift.
     */
    private int solid(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int wall = wallLine(cache, st, f, ax, az, part);
        if (wall != 1 || part == Part.POST || part == Part.INSIDE) return wall;
        int ring = ringDoor(cache, st, f, ax, az, part);
        return ring >= 0 ? RING_DOOR | ring << 3 : wall;
    }

    /** Generation G1: a pillar in a plain corridor cell (not a guest room, the ballroom, the lounge or by the stairs). */
    private boolean pillar(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az) {
        if (!pillar(st.epoch(), f, ax, az, PILLARS)) return false;
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        if (inSpan(st.ballroom(), f, ax, az, lxc, lzc) || inSpan(st.lounge(), f, ax, az, lxc, lzc) || inSpan(st.banquet(), f, ax, az, lxc, lzc)) return false;
        if ((st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc))) return false;
        return room(cache, f, ax[0], az[0]) < 0;
    }

    static final double PILLARS = 0.25;

    private int wallLine(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
            Span ball = st.ballroom();
            if (ball != null && ball.covers(f) && spanPost(ball, lx, lz)) return 0;
            if (spanPost(st.lounge(), lx, lz)) return 0;
            if (spanPost(st.banquet(), lx, lz)) return 0;
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.5 ? 1 : 0;
        }
        if (part == Part.INSIDE) return pillar(cache, st, f, ax, az) ? 1 : 0;
        boolean alongZ = part == Part.WALL_Z;
        Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
        // A guest room's wall: its way out is a doorway at the end of the wall, and no other doors open into it.
        int before = alongZ ? room(cache, f, cx - 1, cz) : room(cache, f, cx, cz - 1), after = room(cache, f, cx, cz);
        int entrance = alongZ ? (before == Tile.E ? Tile.E : after == Tile.W ? Tile.W : -1)
                : (before == Tile.S ? Tile.S : after == Tile.N ? Tile.N : -1);
        if (entrance >= 0) {
            int[] l = roomLocal(entrance, ax, az);
            return l[1] == l[3] ? 4 | entrance << 3 : 1;
        }
        if (e == Edge.WALL && (before >= 0 || after >= 0)) return 1;
        if (e == Edge.OPEN) return 0;
        if (e == Edge.DOOR) {
            int d = along(border ? 0 : ep, cx, cz, f, alongZ, len);
            return pos == d || pos == d + 1 ? 3 : 1;
        }
        boolean lift = hash(ep, cx, cz, f, alongZ ? 43 : 44) < 0.03;
        int door = lift ? wallDoor(ep, cx, cz, f, alongZ, pos, len, 1.0, 0.04, 0.4) : wallDoor(ep, cx, cz, f, alongZ, pos, len, 0.55, 0.008, 0.015);
        if (door < 0) return 1;
        return -1 - (door | (lift ? Tile.STYLE_ELEVATOR : Tile.STYLE_HOTEL) << 4);
    }

    // ---- the Night Manager's lair (rf289, Backrooms bosses step 3) ------------------------------------------

    /** Regions are grouped this many to a side; one of each group is the group's lair region, open at this share of its epochs. */
    public static final int LAIR_GROUP = 4;
    public static final double LAIR_OPEN = 0.6;
    /** A wall-line code: one of the numbered doors round a lair atrium's lobby ({@link #solid}). */
    static final int RING_DOOR = 6;

    /** Whether a region holds the Night Manager's lair at an epoch: its atrium, always drawn there then. */
    public boolean lair(int rx, int rz, int epoch) {
        return LevelPlan.lairRegion(seed, rx, rz, epoch, LAIR_GROUP, LAIR_OPEN);
    }

    /**
     * The region's atrium (rf172), or null: three cells square, open through every storey, clear of the flights. A lair
     * region (rf289) always has one: the same roll with the chance taken out, so an atrium that was there anyway stays as
     * it was, and if the flights crowd that one out, the first place it fits from a seeded start.
     */
    Span atrium(int rx, int rz, int epoch, Flight[] fl) {
        boolean lair = lair(rx, rz, epoch);
        Span s = span(rx, rz, epoch, fl, 3, 3, FLOORS, lair ? 1 : ATRIUMS, "atrium");
        if (s == null && lair) s = lairAtrium(rx, rz, epoch, fl, 1);
        if (s == null && lair) s = lairAtrium(rx, rz, epoch, fl, 0);
        if (s == null && lair) s = lairAtrium(rx, rz, epoch, fl, -1);   // rf658: smaller regions, the border ring too
        return s;
    }

    /** A lair's atrium where the roll found none: every place tried in turn, kept {@code ring} cells clear of the flights. */
    private Span lairAtrium(int rx, int rz, int epoch, Flight[] fl, int ring) {
        // ring -1: up against the region's near (west, north) edge as well (rf658), touching nothing; never the far one,
        // whose wall is the next region's.
        int edge = ring < 0 ? 0 : 1, places = CELLS - 3 - edge, start = rand(rx, rz, epoch, 0, "lair atrium").nextInt(places * places);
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

    /**
     * rf289: the lair's arena: the atrium from its lobby floor to the laylight, its wall ring included (so a stage can
     * pull the doors out of it), the balconies of every storey inside.
     */
    @Override
    public int[] lairArena(int rx, int rz, int epoch) {
        if (!lair(rx, rz, epoch)) return null;
        Span a = atrium(rx, rz, epoch, flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1));
        if (a == null) return null;
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span(), oz = rz * span();
        return new int[] {ox + cx[a.cx0()], base(a.floor()), oz + cz[a.cz0()], ox + cx[a.cx1()], base(FLOORS - 1) + STOREY - 1,
                oz + cz[a.cz1()]};
    }

    /**
     * The side a lair atrium's ring door at this wall-line column opens on (into the atrium), or -1 for plain wall: one
     * in the middle of each cell's length of the lobby's west, south and east walls (the reception desk keeps the north),
     * where plain corridor lies behind the wall.
     */
    private int ringDoor(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        Span s = st.ballroom();
        if (s == null || !st.atrium() || f != s.floor() || !lair(Math.floorDiv(ax[0], CELLS), Math.floorDiv(az[0], CELLS), st.epoch())) return -1;
        int lx = Math.floorMod(ax[0], CELLS), lz = Math.floorMod(az[0], CELLS);
        boolean alongZ = part == Part.WALL_Z;
        int pos = alongZ ? az[1] : ax[1], len = alongZ ? az[2] : ax[2];
        // rf658: the middle of the cell's length, or the nearest plain wall to it (a doorway or a lift may have the middle).
        int at = -1;
        for (int k = 0; k < len && at < 0; k++) {
            int q = len / 2 + ((k & 1) == 0 ? k / 2 : -(k + 1) / 2);
            if (q < 2 || q > len - 3) continue;   // clear of the corridor's side walls behind it
            int[] bx2 = alongZ ? ax : new int[] {ax[0], q, ax[2]}, bz2 = alongZ ? new int[] {az[0], q, az[2]} : az;
            if (wallLine(cache, st, f, bx2, bz2, part) == 1) at = q;
        }
        if (pos != at) return -1;
        int side, bx = ax[0], bz = az[0];
        if (alongZ && lz >= s.cz0() && lz < s.cz1() && lx == s.cx0()) {
            side = Tile.E;
            bx--;
        } else if (alongZ && lz >= s.cz0() && lz < s.cz1() && lx == s.cx1()) {
            side = Tile.W;
        } else if (!alongZ && lx >= s.cx0() && lx < s.cx1() && lz == s.cz1()) {
            side = Tile.N;
        } else {
            return -1;
        }
        return corridor(cache, f, bx, bz) ? side : -1;
    }

    /**
     * rf289: the lair atrium's ring doors, each {x, y, z, side}: the lobby floor's column in front of the door (at feet
     * height) and the side it opens on. Empty where the region holds no lair.
     */
    public List<int[]> lairDoors(int rx, int rz, int epoch) {
        List<int[]> out = new ArrayList<>();
        int[] a = lairArena(rx, rz, epoch);
        if (a == null) return out;
        Cache<Storey> cache = new Cache<>((x, z) -> epoch, this::storey);
        int f = cache.get(rx, rz, 0).ballroom().floor();
        for (int x = a[0]; x <= a[3]; x++) {
            for (int z = a[2]; z <= a[5]; z++) {
                if (x != a[0] && x != a[3] && z != a[2] && z != a[5]) continue;
                int[] ax = locate(true, x), az = locate(false, z);
                Part part = part(ax, az);
                if (part == Part.POST || part == Part.INSIDE) continue;
                int wall = solid(cache, cache.get(rx, rz, f), f, ax, az, part);
                if (wall < 0 || (wall & 7) != RING_DOOR) continue;
                int side = wall >> 3;
                int fx = x + (side == Tile.E ? 1 : side == Tile.W ? -1 : 0), fz = z + (side == Tile.S ? 1 : side == Tile.N ? -1 : 0);
                out.add(new int[] {fx, base(f) + 1, fz, side});
            }
        }
        return out;
    }

    /** The side a guest room opens on (its one way out), or -1 if cell (cx, cz) isn't one. */
    private int room(Cache<Storey> cache, int f, int cx, int cz) {
        int rx = Math.floorDiv(cx, CELLS), rz = Math.floorDiv(cz, CELLS), lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
        Storey st = cache.get(rx, rz, f);
        Span ball = st.ballroom();
        if (ball != null && ball.covers(f) && ball.in(lx, lz)) return -1;
        if (st.lounge() != null && st.lounge().in(lx, lz)) return -1;
        if (st.banquet() != null && st.banquet().in(lx, lz)) return -1;
        if (st.up() != null && st.up().touches(lx, lz) || st.down() != null && st.down().touches(lx, lz)) return -1;
        if (hash(st.epoch(), cx, cz, f, 101) >= ROOMS) return -1;
        // rf658: no guest room against a lair atrium's lobby (west, south or east): that wall is for its ring doors.
        if (ball != null && st.atrium() && f == ball.floor() && lair(rx, rz, st.epoch())
                && (lz >= ball.cz0() && lz < ball.cz1() && (lx == ball.cx0() - 1 || lx == ball.cx1()) || lx >= ball.cx0() && lx < ball.cx1() && lz == ball.cz1()))
            return -1;
        int e = deadEnd(cache, f, cx, cz);
        if (e < 0) return -1;
        // Its doorway must open onto plain corridor (not a stairwell's rails, not over the ballroom's drop).
        int nx = cx + (e == Tile.E ? 1 : e == Tile.W ? -1 : 0), nz = cz + (e == Tile.S ? 1 : e == Tile.N ? -1 : 0);
        Storey ns = cache.get(Math.floorDiv(nx, CELLS), Math.floorDiv(nz, CELLS), f);
        int nlx = Math.floorMod(nx, CELLS), nlz = Math.floorMod(nz, CELLS);
        if (ns.up() != null && ns.up().touches(nlx, nlz) || ns.down() != null && ns.down().touches(nlx, nlz)) return -1;
        if (ns.ballroom() != null && ns.ballroom().covers(f) && ns.ballroom().in(nlx, nlz)) return -1;
        return e;
    }

    /**
     * A guest room's furniture at one of its columns ({@code l} its {@link #roomLocal}). The bed's head is to the
     * back wall with a painting over it and a nightstand each side; the wardrobe stands in the corner by the
     * doorway's far side, the fireplace halfway down that side wall with an armchair facing it, the desk across.
     */
    private void furnish(Storey st, int e, int[] l, int f, int cx, int cz, int b, int x, int z, Out out) {
        int d = l[0], a = l[1], depth = l[2], width = l[3], ep = st.epoch();
        int low = (e + 3) & 3, high = (e + 1) & 3;
        int c = (width - 2) / 2 + 1, m = (depth + 1) / 2;
        Mood mood = st.mood();
        if (d >= depth - 1 && (a == c || a == c + 1)) {
            int half = a == c ? 0 : 1;
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, e, half + (d == depth ? 0 : 2)));
            if (d == depth) {
                int art = (int) (hash(ep, cx, cz, f, 102) * 5);
                out.set(x, b + 3, z, Tile.piece(Tile.HOTEL_PAINTING, e, 2 * art + half));
            }
        } else if (d == depth && (a == c - 1 || a == c + 2)) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, e, Tile.FURN_NIGHTSTAND));
            out.set(x, b + 2, z, Tile.of(Tile.HOTEL_LAMP, lampState(hash(ep, cx, cz, f, a, 103), mood.dead, mood.flicker)));
        } else if (d == 1 && a == 1) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, high, Tile.FURN_WARDROBE));
            out.set(x, b + 2, z, Tile.piece(Tile.HOTEL_FURNITURE, high, Tile.FURN_WARDROBE_TOP));
        } else if (d == m && a == 1) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, high, Tile.FURN_FIREPLACE));
        } else if (d == m && a == 3 && width >= 5) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, low, Tile.FURN_ARMCHAIR));
        } else if (d == 2 && a == width && width >= 5 && depth >= 5) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, low, Tile.FURN_DESK));
        }
    }

    /** A guest room's floor: a rug in the middle (its border a block wide), fitted green carpet round it. */
    private static int rug(int[] l) {
        int d = l[0], a = l[1], depth = l[2], width = l[3];
        if (d < 1 || d > depth - 2 || a < 2 || a > width - 1) return Tile.of(Tile.HOTEL_CARPET, 6);
        boolean edge = d == 1 || d == depth - 2 || a == 2 || a == width - 1;
        return Tile.of(Tile.HOTEL_CARPET, edge && depth > 4 && width > 4 ? 5 : 4);
    }

    /** A guest room's coffered ceiling, a chandelier in the middle. */
    private void roomCeiling(Storey st, int[] l, int f, int b, int x, int z, Out out) {
        int t = Tile.of(Tile.HOTEL_CEILING, 2);
        if (l[0] == (l[2] + 1) / 2 && l[1] == (l[3] + 1) / 2) {
            Mood m = st.mood();
            t = Tile.of(Tile.CHANDELIER, lampState(hash(st.epoch(), x, z, f, 104), m.dead, m.flicker));
        }
        out.set(x, b + 5, z, t);
    }

    /** Red carpet, worn down the middle of the corridors and stained here and there; gold in the ballroom. */
    private int carpet(Cache<Storey> cache, Storey st, int f, int x, int z, int[] ax, int[] az, Part part, boolean ballroom) {
        int ep = st.epoch();
        if (ballroom) return Tile.of(Tile.HOTEL_CARPET, 3);
        double r = hash(ep, x, z, f, 31);
        if (r < st.mood().stains * 0.4) return Tile.of(Tile.HOTEL_CARPET, 2);
        boolean middle = ax[1] == ax[2] / 2 || az[1] == az[2] / 2;
        if (part == Part.INSIDE && middle && ways(cache, f, ax[0], az[0]) >= 2 && hash(ep, x, z, f, 32) < 0.5) {
            return Tile.of(Tile.HOTEL_CARPET, hash(ep, x, z, f, 33) < 0.5 ? 1 : 7); // two worn patches (rf172)
        }
        return Tile.of(Tile.HOTEL_CARPET, 0);
    }

    private void ceiling(Storey st, boolean in, boolean gal, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        Span ball = st.ballroom();
        if (in && !ball.top(f)) {
            out.set(x, b + 5, z, gal ? Tile.of(Tile.HOTEL_CEILING, 0) : Tile.AIR);
            return;
        }
        int t = Tile.of(Tile.HOTEL_CEILING, 0);
        if (in && !gal && st.atrium()) {
            t = Tile.of(Tile.HOTEL_CEILING, 3); // the laylight over the atrium: light from nowhere in particular
        } else if (in && !gal) {
            int[] l = spanLocal(ball, Math.floorDiv(x, span()), Math.floorDiv(z, span()), x, z);
            if (l[0] % 4 == 3 && l[1] % 4 == 3) {
                Mood m = st.mood();
                t = Tile.of(Tile.CHANDELIER, lampState(hash(st.epoch(), x, z, f, 13), m.dead * 0.5, m.flicker));
            }
        } else if (ax[1] == ax[2] / 2 && az[1] == az[2] / 2) {
            t = Tile.of(Tile.HOTEL_CEILING, 1);
        }
        out.set(x, b + 5, z, t);
    }

    /** Carpeted stairs: wood under them, the storey above cut away from the first step on. */
    private void stairs(Flight fl, int step, int b, int x, int z, Out out) {
        int facing = fl.alongX() ? Tile.E : Tile.S;
        for (int y = b + 1; y <= b + 6; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + step) t = WAINSCOT;
            else if (y == b + 1 + step) t = Tile.of(Tile.HOTEL_STAIR, facing);
            else if (step < STAIR_OPEN && y == b + 5) t = Tile.of(Tile.HOTEL_CEILING, 0);
            else if (step < STAIR_OPEN && y == b + 6) t = Tile.of(Tile.HOTEL_CARPET, 0);
            out.set(x, y, z, t);
        }
    }

    /** A corridor wall's dumbwaiter (rf172): the way its hatch faces (onto plain corridor), or -1 for none. */
    private int dumbwaiter(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        if (part != Part.WALL_X && part != Part.WALL_Z) return -1;
        boolean alongZ = part == Part.WALL_Z;
        int cx = ax[0], cz = az[0];
        if ((alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f)) != Edge.WALL) return -1;
        int pos = alongZ ? az[1] : ax[1], len = alongZ ? az[2] : ax[2];
        // Beside the wall's middle, where the sconce is.
        if (pos != len / 2 - 1 || pos < 1) return -1;
        if (hash(st.epoch(), cx, cz, f, alongZ ? 48 : 49) >= DUMBWAITERS) return -1;
        boolean back = hash(st.epoch(), cx, cz, f, alongZ ? 50 : 51) < 0.5;
        for (int i = 0; i < 2; i++, back = !back) {
            int tx = back && alongZ ? cx - 1 : cx, tz = back && !alongZ ? cz - 1 : cz;
            if (corridor(cache, f, tx, tz)) return alongZ ? (back ? Tile.W : Tile.E) : (back ? Tile.N : Tile.S);
        }
        return -1;
    }

    /** Whether a cell is plain corridor: not a guest room, the hall, a lounge or a stairwell. */
    private boolean corridor(Cache<Storey> cache, int f, int cx, int cz) {
        if (room(cache, f, cx, cz) >= 0) return false;
        Storey st = cache.get(Math.floorDiv(cx, CELLS), Math.floorDiv(cz, CELLS), f);
        int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
        if (st.ballroom() != null && st.ballroom().covers(f) && st.ballroom().in(lx, lz)) return false;
        if (st.lounge() != null && st.lounge().in(lx, lz)) return false;
        return !(st.up() != null && st.up().touches(lx, lz) || st.down() != null && st.down().touches(lx, lz));
    }

    /** The lobby's floor (rf172): marble, a rug under the settees round the palm. */
    private static int lobbyFloor(int[] l) {
        int cu = l[2] / 2, cv = l[3] / 2 + 1;
        int du = Math.abs(l[0] - cu), dv = Math.abs(l[1] - cv);
        if (du <= 3 && dv <= 3) return Tile.of(Tile.HOTEL_CARPET, du == 3 || dv == 3 ? 5 : 4);
        return Tile.of(Tile.HOTEL_CARPET, 8);
    }

    /**
     * The lobby on an atrium's ground floor (rf172; {@code l} the column's span-local place): the reception desk across
     * the north side with the bell and the register in its middle, pigeonholes of keys on the wall behind it, a queue of
     * stanchions in front, a palm in the middle with settees and armchairs round it, palms in the corners, a luggage cart.
     */
    private void lobby(Storey st, int[] l, int b, int x, int z, boolean wallNorth, Out out) {
        int u = l[0], v = l[1], w = l[2], d = l[3];
        int cu = w / 2, cv = d / 2 + 1;
        int desk0 = cu - 3, desk1 = cu + 2;
        if (v == 2 && u >= desk0 && u <= desk1) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FIXTURE, Tile.S, u == cu ? Tile.LOBBY_DESK_BELL : Tile.LOBBY_DESK));
        } else if (v == 0 && u >= desk0 + 1 && u <= desk1 - 1) {
            if (wallNorth) out.set(x, b + 2, z, Tile.piece(Tile.HOTEL_FIXTURE, Tile.S, Tile.LOBBY_KEYS));
        } else if (v == 4 && u >= desk0 && u <= desk1 && cv - 2 > 5) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FIXTURE, Tile.S, Tile.LOBBY_STANCHION));
        } else if (u == cu && v == cv || (u == 0 || u == w - 1) && (v == 0 || v == d - 1)) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FIXTURE, Tile.S, Tile.LOBBY_PALM));
            out.set(x, b + 2, z, Tile.piece(Tile.HOTEL_FIXTURE, (int) (hash(st.epoch(), x, z, 61) * 4), Tile.LOBBY_PALM_TOP));
        } else if (Math.abs(u - cu) <= 1 && (v == cv - 2 || v == cv + 2)) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FIXTURE, v < cv ? Tile.S : Tile.N, Tile.LOBBY_SETTEE));
        } else if (v == cv && (u == cu - 2 || u == cu + 2)) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, u < cu ? Tile.E : Tile.W, Tile.FURN_ARMCHAIR));
        } else if (u == desk1 + 3 && v == 3 && hash(st.epoch(), x, z, 62) < 0.8) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FIXTURE, Tile.W, Tile.LOBBY_LUGGAGE));
        }
    }

    /** A lounge's floor (rf172): the corridor carpet, a rug in the middle. */
    private static int loungeFloor(int[] l) {
        int du = Math.abs(l[0] - l[2] / 2), dv = Math.abs(l[1] - (l[3] / 2 + 1));
        if (du <= 2 && dv <= 2) return Tile.of(Tile.HOTEL_CARPET, du == 2 || dv == 2 ? 5 : 4);
        return Tile.of(Tile.HOTEL_CARPET, 0);
    }

    /**
     * A lounge (rf172): a fireplace in the middle of its north wall with an armchair either side of the hearth, a settee
     * facing it across the rug, palms in the corners, a writing desk against the east wall.
     */
    /** G8: a banquet hall's fit-out ({@code l} the column's span-local place), along its long side. */
    private void banquet(Storey st, int[] l, int b, int x, int z, Out out) {
        boolean alongX = l[2] >= l[3];
        int along = alongX ? l[0] : l[1], across = alongX ? l[1] : l[0], len = alongX ? l[2] : l[3], wide = alongX ? l[3] : l[2];
        int mid = wide / 2, toHead = alongX ? Tile.W : Tile.N, toFoot = (toHead + 2) & 3;
        int fromLow = alongX ? Tile.S : Tile.E, fromHigh = (fromLow + 2) & 3;
        if (across == mid && along >= 3 && along <= len - 4) {
            out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, Tile.N, Tile.FIX_TABLE));
        } else if (Math.abs(across - mid) == 1 && along >= 3 && along <= len - 4) {
            out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, across < mid ? fromLow : fromHigh, Tile.FIX_CHAIR));
        } else if (across == mid && along == 2) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, toFoot, Tile.FURN_ARMCHAIR));
        } else if (across == mid && along == len - 1) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, toHead, Tile.FURN_FIREPLACE));
        } else if ((along == 0 || along == len - 1) && (across == 0 || across == wide - 1)) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FIXTURE, Tile.S, Tile.LOBBY_PALM));
            out.set(x, b + 2, z, Tile.piece(Tile.HOTEL_FIXTURE, (int) (hash(st.epoch(), x, z, 63) * 4), Tile.LOBBY_PALM_TOP));
        }
    }

    private void lounge(Storey st, int[] l, int b, int x, int z, Out out) {
        int u = l[0], v = l[1], w = l[2], d = l[3];
        int cu = w / 2, cv = d / 2 + 1;
        if (v == 0 && u == cu) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, Tile.S, Tile.FURN_FIREPLACE));
        } else if (v == 2 && (u == cu - 2 || u == cu + 2)) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, Tile.N, Tile.FURN_ARMCHAIR));
        } else if (v == cv + 1 && Math.abs(u - cu) <= 1) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FIXTURE, Tile.N, Tile.LOBBY_SETTEE));
        } else if ((u == 0 || u == w - 1) && (v == 0 || v == d - 1)) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FIXTURE, Tile.S, Tile.LOBBY_PALM));
            out.set(x, b + 2, z, Tile.piece(Tile.HOTEL_FIXTURE, (int) (hash(st.epoch(), x, z, 63) * 4), Tile.LOBBY_PALM_TOP));
        } else if (u == w - 1 && v == cv && d >= 7) {
            out.set(x, b + 1, z, Tile.piece(Tile.HOTEL_FURNITURE, Tile.W, Tile.FURN_DESK));
        }
    }

    /**
     * An atrium's chandeliers (rf172): a cross of five hung on chains from the laylight down through the void, the
     * middle one lowest, all of them a storey and a half over the lobby floor.
     */
    private void chandeliers(Storey st, Span s, int f, int[] l, int b, int x, int z, Out out) {
        int cu = l[2] / 2, cv = l[3] / 2;
        int du = Math.abs(l[0] - cu), dv = Math.abs(l[1] - cv);
        boolean centre = du == 0 && dv == 0;
        if (!(centre || du == 2 && dv == 0 || du == 0 && dv == 2)) return;
        int top = s.top(f) ? b + 4 : b + 5;
        int lamp = f == s.floor() + 1 ? (centre ? b + 2 : b + 3) : Integer.MIN_VALUE;
        for (int y = b; y <= top; y++) {
            if (y < lamp) continue;
            out.set(x, y, z, y == lamp ? Tile.of(Tile.CHANDELIER, Tile.HUNG | lampState(hash(st.epoch(), x, z, f, 64), st.mood().dead * 0.5, st.mood().flicker))
                    : Tile.of(Tile.CHAIN, 0));
        }
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "Hotel: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
