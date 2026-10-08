package com.jams.relicforge.core.backrooms;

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
 * <p>Each storey of each region is a {@link GridLevel} maze of small cells (corridors, mostly); carpeted
 * stairs join each storey to the next in every region.
 */
public final class HotelLevel extends GridLevel {
    public static final int CELLS = 10, CELL = 6, MIN_CELL = 5, MAX_CELL = 8, FLOORS = 4, STOREY = 6, HEIGHT = 26;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 6, STAIR_OPEN = 1;
    static final int BALCONY = 2;
    /** The share of dead ends that are guest rooms (rf161). */
    static final double ROOMS = 0.8;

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

    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Span ballroom, int epoch) implements Mazed {}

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
        Span ballroom = span(rx, rz, epoch, fl, 3, 3, 2, 0.5, "ballroom");
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        List<int[]> rooms = ballroom != null && ballroom.covers(floor) ? List.of(ballroom.cells()) : List.of();
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        return new Storey(m[0], m[1], mood, up, down, ballroom, epoch);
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

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        int re = part == Part.INSIDE ? room(cache, f, ax[0], az[0]) : -1;
        int[] rl = re >= 0 ? roomLocal(re, ax, az) : null;
        if (downStep < STAIR_OPEN) out.set(x, b, z, upper && !gal ? Tile.AIR : rl != null ? rug(rl) : carpet(cache, st, f, x, z, ax, az, part, in));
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
            } else if ((wall & 7) == 4) {
                // The room's own door (rf165): hinged against the room's side wall, now and then left open, and
                // now and then with a card on the handle asking you not to.
                int e = wall >> 3;
                boolean open = hash(ep, x, z, f, 45) < 0.3;
                boolean tag = !open && hash(ep, x, z, f, 46) < 0.25;
                int number = (int) (hash(ep, x, z, f, 47) * 4);
                out.set(x, b + 1, z, Tile.roomDoor(false, e, open, true, tag, number));
                out.set(x, b + 2, z, Tile.roomDoor(true, e, open, true, tag, number));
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
        if (rl != null) {
            furnish(st, re, rl, f, ax[0], az[0], b, x, z, out);
            roomCeiling(st, rl, f, b, x, z, out);
            return;
        }
        if (part == Part.INSIDE && !(upper && !gal)) {
            // A sconce in the middle of each full wall.
            int against = againstWall(cache, f, ax, az);
            if (against >= 0) {
                int mid = (against == Tile.N || against == Tile.S) ? ax[2] / 2 : az[2] / 2;
                int pos = (against == Tile.N || against == Tile.S) ? ax[1] : az[1];
                if (pos == mid && hash(ep, ax[0], az[0], f, against, 72) < 0.85) {
                    int state = lampState(hash(ep, ax[0], az[0], f, against, 73), mood.dead, mood.flicker);
                    out.set(x, b + 3, z, Tile.of(Tile.SCONCE, ((against + 2) & 3) | (state << 2)));
                }
            }
        }
        ceiling(st, in, gal, f, ax, az, b, x, z, out);
    }

    /**
     * A wall-line column: 0 open, 1 wall, 3 an archway (open under the crown moulding), 4 a guest room's doorway (its
     * door's facing, the side the room opens on, in the bits from 3 up),
     * or negative for a door, {@code -1 - (kind | facing << 2 | style << 4)}: a room's door (most walls have one),
     * or now and then a lift.
     */
    private int solid(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
            Span ball = st.ballroom();
            if (ball != null && ball.covers(f) && spanPost(ball, lx, lz)) return 0;
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.5 ? 1 : 0;
        }
        if (part == Part.INSIDE) return 0;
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

    /** The side a guest room opens on (its one way out), or -1 if cell (cx, cz) isn't one. */
    private int room(Cache<Storey> cache, int f, int cx, int cz) {
        int rx = Math.floorDiv(cx, CELLS), rz = Math.floorDiv(cz, CELLS), lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
        Storey st = cache.get(rx, rz, f);
        Span ball = st.ballroom();
        if (ball != null && ball.covers(f) && ball.in(lx, lz)) return -1;
        if (st.up() != null && st.up().touches(lx, lz) || st.down() != null && st.down().touches(lx, lz)) return -1;
        if (hash(st.epoch(), cx, cz, f, 101) >= ROOMS) return -1;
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
            return Tile.of(Tile.HOTEL_CARPET, 1);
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
        if (in && !gal) {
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

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "Hotel: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
