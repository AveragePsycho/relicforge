package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Mall (rf158): an abandoned shopping centre three storeys deep. Wide tiled concourses between dark shop
 * windows and pulled-down grilles, dead signs over every front, planters of dry soil, light panels mostly
 * out, and in most regions an atrium open through every storey: galleries with glass balustrades round it,
 * a dry-tiled fountain at the bottom still holding a little water.
 *
 * <p>rf161: the shops are fitted out now: clothes shops (rails, and mannequins along the back that turn to face
 * you while you aren't looking), arcades (cabinets still lit and chirping), food-counter eateries with tables,
 * and here and there a shop holding nothing but a crowd of mannequins. Big crossings are food courts; payphones
 * hang on the walls and sometimes ring; some atriums have a carousel instead of the fountain, its horses frozen
 * mid-gallop, a few notes playing now and then.
 *
 * <p>Polish pass: terrazzo floors, granite skirtings, a ceiling of its own; shop windows you see into (some
 * whitewashed, some cracked); each open front under its own two-block sign, its word (STYLE, GAMES, DINER, COPIES,
 * CLOSED) telling what the shop is, a few still lit; grilles with their bottom rail and housing. Concourses get
 * islands of benches, bins and planters (or a plastic palm), big crossings a directory whose map has more than one
 * "you are here"; the top storey's concourses and every atrium a skylight of a daylight nobody has seen; banners
 * hung in the atriums; fountains with a palm on an island, benches round them; wet-floor signs; escalators with
 * grooved steps on steel trusses.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of big cells, its ways through open shop fronts
 * or nothing at all; dead-end cells are the shops (carpet or wood inside). Dead escalators (steel steps) join
 * each storey to the next in every region.
 */
public final class MallLevel extends GridLevel {
    public static final int CELLS = 7, CELL = 9, MIN_CELL = 7, MAX_CELL = 12, FLOORS = 3, STOREY = 7, HEIGHT = 24;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 7, STAIR_OPEN = 2;
    /** The atrium's galleries: how far they stand out from its walls. */
    public static final int GALLERY = 2;

    /** What a shop sells (rf161). */
    enum Shop { EMPTY, CLOTHES, ARCADE, EATERY, MANNEQUINS }

    public enum Mood {
        /** Most panels still on. */
        LIT(0.35, 0.65, 0.15, 0.05, 20),
        /** Half dark. */
        DIM(0.30, 0.60, 0.50, 0.10, 20),
        /** Shut for good: hardly a light, every grille down. */
        CLOSED(0.20, 0.50, 0.85, 0.05, 8);

        final double braid, open, dead, flicker;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.weight = weight;
        }
    }

    /** {@code lair} (rf289): the region holds the Floorwalker's lair at this epoch (its atrium is dressed for it). */
    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Span atrium, Span store, int epoch, boolean lair) implements Mazed {}

    public MallLevel(long worldSeed) {
        super(worldSeed, "mall", CELLS, CELL, MIN_CELL, MAX_CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    protected double borderBraid(int floor) {
        return 0.45;
    }

    @Override
    protected double borderOpen(int floor) {
        return 0.6;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    /**
     * The region's atrium, or null. rf289: a lair region always has one, open through all three storeys (the same roll
     * with the chance taken out; if the flights crowd that out, the first place it fits from a seeded start).
     */
    Span atrium(int rx, int rz, int epoch, Flight[] fl) {
        boolean wide = rand(rx, rz, epoch, 0, "atrium-shape").chance(0.5);
        boolean lair = lair(rx, rz, epoch);
        int storeys = lair || rand(rx, rz, epoch, 0, "atrium-height").chance(0.6) ? FLOORS : 2;
        int w = wide ? 3 : 2, d = wide ? 2 : 3;
        Span s = span(rx, rz, epoch, fl, w, d, storeys, lair ? 1 : 0.75, "atrium");
        if (s == null && lair) s = lairAtrium(rx, rz, epoch, fl, w, d, 1);
        if (s == null && lair) s = lairAtrium(rx, rz, epoch, fl, w, d, 0);
        if (s == null && lair) s = lairAtrium(rx, rz, epoch, fl, w, d, -1);   // rf658: smaller regions, the border ring too
        return s;
    }

    // ---- the Floorwalker's lair (rf289, Backrooms bosses step 3) ------------------------------------------------

    /** Regions are grouped this many to a side; one of each group is the group's lair region, open at this share of its epochs. */
    public static final int LAIR_GROUP = 4;
    public static final double LAIR_OPEN = 0.6;

    /** Whether a region holds the Floorwalker's lair at an epoch: its atrium, always drawn there then, three storeys tall. */
    public boolean lair(int rx, int rz, int epoch) {
        return LevelPlan.lairRegion(seed, rx, rz, epoch, LAIR_GROUP, LAIR_OPEN);
    }

    /** A lair's atrium where the roll found none: every place tried in turn, kept {@code ring} cells clear of the flights. */
    private Span lairAtrium(int rx, int rz, int epoch, Flight[] fl, int w, int d, int ring) {
        // ring -1: up against the region's near (west, north) edge as well (rf658), touching nothing; never the far one,
        // whose wall is the next region's.
        int edge = ring < 0 ? 0 : 1;
        ring = Math.max(0, ring);
        int px = CELLS - w - edge, pz = CELLS - d - edge, start = rand(rx, rz, epoch, 0, "lair atrium").nextInt(px * pz);
        for (int i = 0; i < px * pz; i++) {
            int p = (start + i) % (px * pz), x0 = edge + p % px, z0 = edge + p / px;
            boolean clash = false;
            for (Flight f : fl) {
                if (f == null) continue;
                for (int z = z0 - ring; z < z0 + d + ring; z++) for (int x = x0 - ring; x < x0 + w + ring; x++) clash |= f.touches(x, z);
            }
            if (!clash) return new Span(0, FLOORS, x0, z0, x0 + w, z0 + d);
        }
        return null;
    }

    /**
     * The lair's arena: the atrium from its ground floor to the skylight, its wall ring included (the shop fronts round it,
     * which Closing Time shutters and a stage strips). Null where there's no lair.
     */
    @Override
    public int[] lairArena(int rx, int rz, int epoch) {
        if (!lair(rx, rz, epoch)) return null;
        Span at = atrium(rx, rz, epoch, flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1));
        if (at == null) return null;
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span(), oz = rz * span();
        return new int[] {ox + cx[at.cx0()], base(at.floor()), oz + cz[at.cz0()], ox + cx[at.cx1()],
                base(at.floor() + at.storeys() - 1) + STOREY - 1, oz + cz[at.cz1()]};
    }

    /**
     * A lair atrium's ground floor (rf289): the Floorwalker's mannequins. One every other block along the walls, facing in,
     * in front of the windows, grilles and plain wall (never a way through); and a loose crowd round the fountain or the
     * carousel, all facing it. True if it stood one here.
     */
    private boolean display(Cache<Storey> cache, Span at, int f, int rx, int rz, int x, int z, int b, Out out) {
        int[] l = spanLocal(at, rx, rz, x, z);
        int w = l[2], d = l[3];
        int wall = l[0] == 0 ? Tile.W : l[0] == w - 1 ? Tile.E : l[1] == 0 ? Tile.N : l[1] == d - 1 ? Tile.S : -1;
        if (wall >= 0) {
            int along = wall == Tile.W || wall == Tile.E ? l[1] : l[0], len = wall == Tile.W || wall == Tile.E ? d : w;
            if (along < 2 || along > len - 3 || along % 2 != 0) return false;
            int front = frontAt(cache, f, x + (wall == Tile.E ? 1 : wall == Tile.W ? -1 : 0), z + (wall == Tile.S ? 1 : wall == Tile.N ? -1 : 0));
            if (front < 1 || front > 3) return false;
            out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, (wall + 2) & 3, Tile.FIX_MANNEQUIN));
            out.set(x, b + 2, z, Tile.piece(Tile.MALL_FIXTURE, (wall + 2) & 3, Tile.FIX_MANNEQUIN_TOP));
            return true;
        }
        int u = l[0] - (w / 2 - 1), v = l[1] - (d / 2 - 1);
        int ring = Math.max(Math.max(-u, u - 1), Math.max(-v, v - 1));
        if (ring < 5 || l[0] < 3 || l[0] > w - 4 || l[1] < 3 || l[1] > d - 4 || Math.floorMod(u, 3) != 0 || Math.floorMod(v, 3) != 0) return false;
        int facing = Math.abs(u) >= Math.abs(v) ? (u > 0 ? Tile.W : Tile.E) : (v > 0 ? Tile.N : Tile.S);
        out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, facing, Tile.FIX_MANNEQUIN));
        out.set(x, b + 2, z, Tile.piece(Tile.MALL_FIXTURE, facing, Tile.FIX_MANNEQUIN_TOP));
        return true;
    }

    /** What stands in the wall line at a column on storey {@code f} ({@link #solid}'s answer), or 0 off the wall lines. */
    private int frontAt(Cache<Storey> cache, int f, int x, int z) {
        int[] ax = locate(true, x), az = locate(false, z);
        Part part = part(ax, az);
        if (part == Part.INSIDE) return 0;
        return solid(cache, cache.get(Math.floorDiv(x, span()), Math.floorDiv(z, span()), f), f, ax, az, part);
    }

    Storey storey(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        Span atrium = atrium(rx, rz, epoch, fl);
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        Span store = store(rx, rz, epoch, fl, atrium);
        if (store != null && !store.covers(floor)) store = null;
        List<int[]> rooms = new ArrayList<>();
        if (atrium != null && atrium.covers(floor)) rooms.add(atrium.cells());
        if (store != null) rooms.add(store.cells());
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        // Generation step 3: a few crooked runs of cells opened into odd rooms, clear of the big rooms and the stairs.
        crooked(m, rand(rx, rz, epoch, floor, "crooked"), 2, rooms, up, down);
        return new Storey(m[0], m[1], mood, up, down, atrium, store, epoch, lair(rx, rz, epoch));
    }

    /** G8: the share of new-generation regions with a department store on one storey. */
    static final double STORES = 0.2;

    /**
     * Generation G8: a department store, now and then (new generation only): three cells by two on one storey, clear of the
     * atrium and the escalators, its inside walls gone. A grid of mannequins on the shop floor, every one turned to face the
     * middle of the room, racks of clothes between them, a counter by the far wall; a clear way round the inside of its walls.
     */
    Span store(int rx, int rz, int epoch, Flight[] fl, Span atrium) {
        return setPiece(rx, rz, epoch, fl, 3, 2, STORES, "store", null, lair(rx, rz, epoch), atrium);
    }

    /** G8: a department store's fit-out at one inside column ({@code l} span-local). */
    private static void store(int[] l, int b, int x, int z, Out out) {
        int u = l[0], v = l[1], w = l[2], d = l[3];
        if (u < 3 || u > w - 4 || v < 3 || v > d - 4) return;
        int gu = u - 3, gv = v - 3;
        if (gv % 3 != 0) return;
        if (gu % 6 == 0) {
            int du = 2 * u - (w - 1), dv = 2 * v - (d - 1);
            int facing = Math.abs(du) >= Math.abs(dv) ? (du > 0 ? Tile.W : Tile.E) : (dv > 0 ? Tile.N : Tile.S);
            out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, facing, Tile.FIX_MANNEQUIN));
            out.set(x, b + 2, z, Tile.piece(Tile.MALL_FIXTURE, facing, Tile.FIX_MANNEQUIN_TOP));
        } else if (gu % 6 == 3) {
            out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, gv % 6 == 0 ? Tile.N : Tile.E, Tile.FIX_RACK));
        }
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

    private static final int PLASTER = Tile.of(Tile.MALL_WALL, 0), MULLION = Tile.of(Tile.MALL_WALL, 3),
            SKIRTING = Tile.of(Tile.MALL_WALL, Tile.MALL_SKIRTING), CLADDING = Tile.of(Tile.MALL_WALL, Tile.MALL_CLADDING),
            CEILING = Tile.of(Tile.MALL_WALL, Tile.MALL_CEILING);

    private void column(Cache<Storey> cache, int f, int x, int z, Out out) {
        int b = base(f);
        int[] ax = locate(true, x), az = locate(false, z);
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        Storey st = cache.get(rx, rz, f);
        int ep = st.epoch();
        Part part = part(ax, az);
        Span at = st.atrium();
        boolean in = inSpan(at, f, ax, az, lxc, lzc);
        boolean upper = in && f > at.floor(), gal = in && gallery(at, rx, rz, x, z, GALLERY);
        boolean store = inSpan(st.store(), f, ax, az, lxc, lzc);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        if (downStep < STAIR_OPEN) out.set(x, b, z, upper && !gal ? Tile.AIR : floorTile(cache, st, f, x, z, ax, az, part, in));
        if (upStep >= 0) {
            stairs(st.up(), upStep, rx, rz, b, x, z, out);
            return;
        }

        int wall = solid(cache, st, f, ax, az, part);
        if (wall != 0) {
            front(cache, st, wall, ax, az, part, f, b, x, z, out);
            ceiling(st, in, gal, f, ax, az, b, x, z, out);
            return;
        }
        for (int y = b + 1; y <= b + 5; y++) out.set(x, y, z, Tile.AIR);
        int railSide = st.down() == null ? -1 : rimSide(st.down(), rx, rz, x, z, STAIR_OPEN);
        if (railSide >= 0) out.set(x, b + 1, z, Tile.of(Tile.GLASS_RAIL, railSide));
        if (in) {
            if (upper) {
                int edge = galleryEdge(at, rx, rz, x, z, GALLERY);
                if (edge >= 0) out.set(x, b + 1, z, Tile.of(Tile.GLASS_RAIL, edge));
                else if (at.top(f)) banner(at, rx, rz, x, z, b, out);
            } else if (st.lair() && display(cache, at, f, rx, rz, x, z, b, out)) {
                // the Floorwalker's mannequins (rf289)
            } else if (hash(ep, rx, rz, at.floor(), 121) < 0.4) {
                carousel(at, rx, rz, x, z, b, out);
            } else {
                fountain(at, rx, rz, x, z, b, out);
            }
        } else if (store) {
            store(spanLocal(st.store(), rx, rz, x, z), b, x, z, out);
        } else if (part == Part.INSIDE && fitOut(cache, st, f, ax, az, b, x, z, out)) {
            // a shop's fittings, a food court, a payphone
        } else if (part == Part.INSIDE) {
            concourse(cache, st, f, ax, az, b, x, z, out);
        }
        ceiling(st, in, gal, f, ax, az, b, x, z, out);
    }

    /**
     * A shop's fittings, a food court's tables, a payphone on a concourse wall: true if it put something here
     * (the planter is left out then).
     */
    private boolean fitOut(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        int e = shopSide(cache, st, f, cx, cz);
        if (e >= 0) return shop(shop(ep, cx, cz, f), e, roomLocal(e, ax, az), ep, f, b, x, z, out);
        int ways = ways(cache, f, cx, cz);
        if (foodCourt(ways, ep, ax, az, f)) {
            // A food court: tables in a grid, a chair each side.
            int u = ax[1] - 1, v = az[1] - 1, w = ax[2] - 1, d = az[2] - 1;
            if (u < 1 || v < 1 || u > w - 2 || v > d - 2) return false;
            int tu = Math.floorMod(u - 1, 4), tv = Math.floorMod(v - 1, 3);
            if (tv != 0 || u - tu + 2 > w - 2) return false;
            if (tu == 1) out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, Tile.N, Tile.FIX_TABLE));
            else if (tu == 0) out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, Tile.E, Tile.FIX_CHAIR));
            else if (tu == 2) out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, Tile.W, Tile.FIX_CHAIR));
            else return false;
            return true;
        }
        int against = againstWall(cache, f, ax, az);
        if (against >= 0 && hash(ep, cx, cz, f, against, 132) < 0.12) {
            int mid = (against == Tile.N || against == Tile.S) ? ax[2] / 2 : az[2] / 2;
            int pos = (against == Tile.N || against == Tile.S) ? ax[1] : az[1];
            // On plaster only: not on a shop window, a grille, an open front or a door (the decor audit), and not facing into another wall.
            if (pos == mid + 2 && wallBehind(cache, f, x, z, against) == 1 && openInFront(cache, f, x, z, against)) {
                out.set(x, b + 2, z, Tile.piece(Tile.MALL_FIXTURE, (against + 2) & 3, Tile.FIX_PAYPHONE));
                return true;
            }
        }
        if (against >= 0) {
            int pos = (against == Tile.N || against == Tile.S) ? ax[1] : az[1];
            int len = (against == Tile.N || against == Tile.S) ? ax[2] : az[2];
            // Generation step 7: a poster, the mall plan, a fire alarm, an extinguisher, on plaster between the corners.
            if (pos >= 2 && pos <= len - 2 && wallBehind(cache, f, x, z, against) == 1 && openInFront(cache, f, x, z, against)) {
                int[] fit = wallFitting(hash(ep, x, z, f, 151), hash(ep, x, z, f, 152), 0.06, (against + 2) & 3, FITTINGS, FITTING_WEIGHTS);
                if (fit != null) {
                    out.set(x, b + fit[1], z, fit[0]);
                    return true;
                }
            }
        }
        return false;
    }

    private static final int[] FITTINGS = {Tile.OFF_POSTER, Tile.OFF_PLAN, Tile.OFF_ALARM, Tile.OFF_EXTINGUISHER},
            FITTING_WEIGHTS = {4, 3, 2, 2};

    /**
     * A concourse cell's furniture (the polish pass): at a big crossing now and then a directory with benches round it;
     * otherwise an island down the cell's middle (a bin, a bench, a planter or a plastic palm, a bench, a bin); now and
     * then a wet-floor sign by a wall.
     */
    private void concourse(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
        if (st.up() != null && st.up().touches(lx, lz) || st.down() != null && st.down().touches(lx, lz)) return;
        int ways = ways(cache, f, cx, cz);
        if (ways < 2 || foodCourt(ways, ep, ax, az, f)) return;
        if (ax[1] == 2 && az[1] == az[2] - 2 && hash(ep, cx, cz, f, 141) < 0.08) {
            out.set(x, b + 1, z, Tile.piece(Tile.MALL_DECOR, (int) (hash(ep, cx, cz, f, 142) * 4), Tile.DECOR_WET_FLOOR));
            return;
        }
        if (ax[2] < 7 || az[2] < 7) return;
        int u = ax[1] - ax[2] / 2, v = az[1] - az[2] / 2;
        if (ways >= 3 && ax[2] >= 9 && az[2] >= 9 && hash(ep, cx, cz, f, 143) < 0.5) {
            // A directory, a bench on each side facing away from it.
            int face = (int) (hash(ep, cx, cz, f, 144) * 4);
            if (u == 0 && v == 0) {
                out.set(x, b + 1, z, Tile.piece(Tile.MALL_DECOR, face, Tile.DECOR_DIRECTORY));
                out.set(x, b + 2, z, Tile.piece(Tile.MALL_DECOR, face, Tile.DECOR_DIRECTORY_TOP));
            } else if (Math.abs(u) + Math.abs(v) == 2 && (u == 0 || v == 0)) {
                out.set(x, b + 1, z, Tile.piece(Tile.MALL_DECOR, u > 0 ? Tile.E : u < 0 ? Tile.W : v > 0 ? Tile.S : Tile.N, Tile.DECOR_BENCH));
            }
            return;
        }
        if (hash(ep, cx, cz, f, 51) >= 0.6) return;
        // The island runs along the cell's longer side (either way in a square one).
        boolean alongX = ax[2] != az[2] ? ax[2] > az[2] : hash(ep, cx, cz, f, 145) < 0.5;
        int o = alongX ? u : v, across = alongX ? v : u, len = alongX ? ax[2] : az[2];
        // Clear of the end walls by two blocks (a door in one stays reachable).
        if (across != 0 || Math.abs(o) > Math.min(2, len / 2 - 2)) return;
        int side = alongX ? Tile.S : Tile.E;
        switch (Math.abs(o)) {
            case 0 -> {
                if (hash(ep, cx, cz, f, 146) < 0.35) {
                    out.set(x, b + 1, z, Tile.piece(Tile.MALL_DECOR, (int) (hash(ep, cx, cz, f, 147) * 4), Tile.DECOR_PALM));
                    out.set(x, b + 2, z, Tile.piece(Tile.MALL_DECOR, (int) (hash(ep, cx, cz, f, 147) * 4), Tile.DECOR_PALM_TOP));
                } else {
                    out.set(x, b + 1, z, Tile.of(Tile.PLANTER, 0));
                    out.set(x, b + 2, z, Tile.of(Tile.DEAD_PLANT, 0));
                }
            }
            // The benches face either side, one each, so nobody sits looking at anybody.
            case 1 -> out.set(x, b + 1, z, Tile.piece(Tile.MALL_DECOR, o > 0 ? side : (side + 2) & 3, Tile.DECOR_BENCH));
            default -> out.set(x, b + 1, z, Tile.piece(Tile.MALL_DECOR, side, Tile.DECOR_BIN));
        }
    }

    /** Whether a crossing (9 by 9 or more, three ways or more) is a food court. */
    private boolean foodCourt(int ways, int ep, int[] ax, int[] az, int f) {
        return ways >= 3 && ax[2] >= 9 && az[2] >= 9 && hash(ep, ax[0], az[0], f, 131) < 0.35;
    }

    /** The side a shop opens on (a dead end off the concourse, clear of the atrium and the escalators), or -1. */
    private int shopSide(Cache<Storey> cache, Storey st, int f, int cx, int cz) {
        int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
        Span at = st.atrium();
        if (at != null && at.covers(f) && at.in(lx, lz)) return -1;
        if (st.store() != null && st.store().in(lx, lz)) return -1;
        if (st.up() != null && st.up().touches(lx, lz) || st.down() != null && st.down().touches(lx, lz)) return -1;
        return deadEnd(cache, f, cx, cz);
    }

    Shop shop(int ep, int cx, int cz, int f) {
        double r = hash(ep, cx, cz, f, 133);
        return r < 0.22 ? Shop.EMPTY : r < 0.5 ? Shop.CLOTHES : r < 0.67 ? Shop.ARCADE : r < 0.9 ? Shop.EATERY : Shop.MANNEQUINS;
    }

    /** A shop's fittings at one of its columns ({@code l} its {@link #roomLocal}, {@code e} the side it opens on). */
    private boolean shop(Shop kind, int e, int[] l, int ep, int f, int b, int x, int z, Out out) {
        int d = l[0], a = l[1], depth = l[2], width = l[3];
        int low = (e + 3) & 3, high = (e + 1) & 3;
        switch (kind) {
            case CLOTHES -> {
                if (d == depth && a > 1 && a < width && a % 2 == 0) return mannequin(e, b, x, z, out);
                if (d >= 2 && d <= depth - 2 && d % 2 == 0 && a >= 2 && a <= width - 1 && a != (width + 1) / 2) {
                    out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, e, Tile.FIX_RACK));
                    return true;
                }
            }
            case ARCADE -> {
                int face = a == 1 ? high : a == width ? low : d == depth ? e : -1;
                if (face >= 0 && d >= 2) {
                    out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, face, Tile.FIX_ARCADE));
                    out.set(x, b + 2, z, Tile.piece(Tile.MALL_FIXTURE, face, Tile.FIX_ARCADE_TOP));
                    return true;
                }
            }
            case EATERY -> {
                if (d == depth - 1 && a < width) {
                    out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, e, Tile.FIX_COUNTER));
                    return true;
                }
                if (d >= 2 && d <= depth - 3 && Math.floorMod(d - 2, 3) == 0) {
                    int t = Math.floorMod(a - 2, 4);
                    if (a + (2 - t) > width - 1) return false;
                    if (t == 1) out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, e, Tile.FIX_TABLE));
                    else if (t == 0) out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, high, Tile.FIX_CHAIR));
                    else if (t == 2) out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, low, Tile.FIX_CHAIR));
                    else return false;
                    return true;
                }
            }
            case MANNEQUINS -> {
                // Nothing for sale: a crowd of them, all facing the way in.
                if (d >= 2 && d % 2 == 0 && a % 2 == 1) return mannequin(e, b, x, z, out);
            }
            default -> {}
        }
        return false;
    }

    private static boolean mannequin(int facing, int b, int x, int z, Out out) {
        out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, facing, Tile.FIX_MANNEQUIN));
        out.set(x, b + 2, z, Tile.piece(Tile.MALL_FIXTURE, facing, Tile.FIX_MANNEQUIN_TOP));
        return true;
    }

    /** A carousel on the atrium's floor: a mirrored drum in the middle, horses round it all galloping the same way. */
    private void carousel(Span at, int rx, int rz, int x, int z, int b, Out out) {
        int[] l = spanLocal(at, rx, rz, x, z);
        int u = l[0] - (l[2] / 2 - 1), v = l[1] - (l[3] / 2 - 1);
        if (u >= 0 && u <= 1 && v >= 0 && v <= 1) {
            // Its drum: painted panels, a band of each colour going up.
            for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.of(Tile.MALL_WALL, 2 | (((y - b + u + v) & 3) << 2)));
            return;
        }
        int ring = Math.max(Math.max(-u, u - 1), Math.max(-v, v - 1));
        if (ring != 2 || (u + v & 1) != 0) return;
        // Galloping round clockwise (seen from above): along the ring's side, the way round.
        int facing = v <= -2 && u < 3 ? Tile.E : u >= 3 && v < 3 ? Tile.S : v >= 3 && u > -2 ? Tile.W : Tile.N;
        out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, facing, Tile.FIX_HORSE));
    }

    /**
     * The atrium's floor: a tiled basin six by six, its water round an island with a plastic palm on it; benches facing
     * it on all four sides, palms or planters at the corners.
     */
    private void fountain(Span at, int rx, int rz, int x, int z, int b, Out out) {
        int[] l = spanLocal(at, rx, rz, x, z);
        int u = l[0] - (l[2] / 2 - 1), v = l[1] - (l[3] / 2 - 1);
        int ring = Math.max(Math.max(-u, u - 1), Math.max(-v, v - 1));
        if (ring == 0) {
            out.set(x, b + 1, z, Tile.of(Tile.MALL_TILE, 1));
            out.set(x, b + 2, z, Tile.piece(Tile.MALL_DECOR, (u + 2 * v) & 3, Tile.DECOR_PALM));
            out.set(x, b + 3, z, Tile.piece(Tile.MALL_DECOR, (u + 2 * v) & 3, Tile.DECOR_PALM_TOP));
        } else if (ring == 1) {
            out.set(x, b + 1, z, Tile.of(Tile.WATER, 0));
        } else if (ring == 2) {
            out.set(x, b + 1, z, Tile.of(Tile.MALL_TILE, 0));
        } else if (ring == 4 && (u == 0 || u == 1 || v == 0 || v == 1)) {
            // Benches facing the water from all four sides.
            out.set(x, b + 1, z, Tile.piece(Tile.MALL_DECOR, u < -1 ? Tile.E : u > 2 ? Tile.W : v < -1 ? Tile.S : Tile.N, Tile.DECOR_BENCH));
        } else if ((l[0] == 2 || l[0] == l[2] - 3) && (l[1] == 2 || l[1] == l[3] - 3)) {
            if ((l[0] + l[1] & 2) == 0) {
                out.set(x, b + 1, z, Tile.piece(Tile.MALL_DECOR, Tile.N, Tile.DECOR_PALM));
                out.set(x, b + 2, z, Tile.piece(Tile.MALL_DECOR, Tile.N, Tile.DECOR_PALM_TOP));
            } else {
                out.set(x, b + 1, z, Tile.of(Tile.PLANTER, 0));
                out.set(x, b + 2, z, Tile.of(Tile.DEAD_PLANT, 0));
            }
        }
    }

    /** Banners hung down the middle of an atrium's top storey, over the drop, every third block along its length. */
    private void banner(Span at, int rx, int rz, int x, int z, int b, Out out) {
        int[] l = spanLocal(at, rx, rz, x, z);
        boolean alongX = l[2] >= l[3];
        int along = alongX ? l[0] : l[1], mid = alongX ? l[3] / 2 : l[2] / 2, across = alongX ? l[1] : l[0];
        int len = alongX ? l[2] : l[3];
        if (across != mid || along < GALLERY + 2 || along > len - GALLERY - 3 || Math.floorMod(along - len / 2, 3) != 0) return;
        int facing = alongX ? Tile.E : Tile.S;
        out.set(x, b + 5, z, Tile.piece(Tile.MALL_DECOR, facing, Tile.DECOR_BANNER_TOP));
        out.set(x, b + 4, z, Tile.piece(Tile.MALL_DECOR, facing, Tile.DECOR_BANNER));
    }

    /** The wall-line code ({@link #solid}) of the column next to (x, z) towards {@code side}. */
    /**
     * Whether the column in front of something hung on the wall at {@code side} is open floor: inside a cell, not on an
     * escalator (its steel cladding would stand right in front of it).
     */
    private boolean openInFront(Cache<Storey> cache, int f, int x, int z, int side) {
        int fx = x - (side == Tile.E ? 1 : side == Tile.W ? -1 : 0), fz = z - (side == Tile.S ? 1 : side == Tile.N ? -1 : 0);
        if (part(locate(true, fx), locate(false, fz)) != Part.INSIDE) return false;
        int rx = Math.floorDiv(fx, span()), rz = Math.floorDiv(fz, span());
        // Only within its own region: what a region draws can't hang on a neighbour's epoch.
        if (rx != Math.floorDiv(x, span()) || rz != Math.floorDiv(z, span())) return false;
        Storey st = cache.get(rx, rz, f);
        return !(st.up() != null && flightStep(st.up(), rx, rz, fx, fz) >= 0 || st.down() != null && flightStep(st.down(), rx, rz, fx, fz) >= 0);
    }

    private int wallBehind(Cache<Storey> cache, int f, int x, int z, int side) {
        int wx = x + (side == Tile.E ? 1 : side == Tile.W ? -1 : 0), wz = z + (side == Tile.S ? 1 : side == Tile.N ? -1 : 0);
        // A wall line in the next region is drawn at its epoch: nothing this region hangs may depend on it.
        if (Math.floorDiv(wx, span()) != Math.floorDiv(x, span()) || Math.floorDiv(wz, span()) != Math.floorDiv(z, span())) return 0;
        int[] ax = locate(true, wx), az = locate(false, wz);
        return solid(cache, cache.get(Math.floorDiv(wx, span()), Math.floorDiv(wz, span()), f), f, ax, az, part(ax, az));
    }

    /**
     * A wall-line column: 0 open, 1 plaster, 2 a shop window, 3 a grille, 4 a shop's open front (two wide,
     * under its sign), or negative for a door ({@code -1 - (kind | facing << 2)}).
     */
    private int solid(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
            Span at = st.atrium();
            if (at != null && at.covers(f) && spanPost(at, lx, lz)) return 0;
            if (st.store() != null && spanPost(st.store(), lx, lz)) return 0;
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.3 ? 1 : 0;
        }
        if (part == Part.INSIDE) return 0;
        boolean alongZ = part == Part.WALL_Z;
        Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
        if (e == Edge.OPEN) return 0;
        if (e == Edge.DOOR) {
            int d = along(border ? 0 : ep, cx, cz, f, alongZ, len);
            return pos == d || pos == d + 1 ? 4 : 2;
        }
        double roll = hash(ep, cx, cz, f, alongZ ? 61 : 62);
        boolean shut = st.mood() == Mood.CLOSED;
        if (roll < (shut ? 0.15 : 0.45)) return 2;
        if (roll < 0.7) return 3;
        int door = wallDoor(ep, cx, cz, f, alongZ, pos, len, 0.25, 0.3);
        return door >= 0 ? -1 - door : 1;
    }

    private void front(Cache<Storey> cache, Storey st, int wall, int[] ax, int[] az, Part part, int f, int b, int x, int z, Out out) {
        boolean alongZ = part == Part.WALL_Z;
        int pos = alongZ ? az[1] : ax[1];
        int cx = ax[0], cz = az[0], ep = st.epoch();
        double stain = hash(ep, x, z, f, 63);
        int plaster = stain < 0.12 ? Tile.of(Tile.MALL_WALL, 1) : PLASTER;
        if (wall == 1 || part == Part.POST) {
            out.set(x, b + 1, z, SKIRTING);
            for (int y = b + 2; y <= b + 5; y++) out.set(x, y, z, plaster);
            return;
        }
        if (wall < 0) {
            for (int y = b + 3; y <= b + 5; y++) out.set(x, y, z, plaster);
            int kind = (-1 - wall) & 3, facing = (-1 - wall) >> 2;
            out.set(x, b + 1, z, Tile.door(false, facing, kind, Tile.STYLE_STAIRWELL));
            out.set(x, b + 2, z, Tile.door(true, facing, kind, Tile.STYLE_STAIRWELL));
            return;
        }
        // A shop front: its fascia above (the sign itself over the open front), plaster to the ceiling.
        int word = word(cache, st, f, cx, cz, alongZ);
        out.set(x, b + 5, z, plaster);
        if (wall == 4) {
            Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
            boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
            int d = e == Edge.DOOR ? along(border ? 0 : ep, cx, cz, f, alongZ, (alongZ ? az[2] : ax[2]) - 1) : pos;
            double lit = (st.mood() == Mood.LIT ? 0.5 : st.mood() == Mood.DIM ? 0.25 : 0.05) + (word == Tile.SIGN_GAMES ? 0.4 : 0);
            out.set(x, b + 4, z, Tile.mallSign(alongZ ? Tile.E : Tile.N, word, pos == d ? 0 : 1,
                    hash(border ? 0 : ep, cx, cz, f, alongZ ? 67 : 68) < lit));
            for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.AIR);
            return;
        }
        out.set(x, b + 4, z, Tile.of(Tile.MALL_WALL, 2 | (signColour(word) << 2)));
        if (wall == 3) {
            out.set(x, b + 1, z, Tile.of(Tile.SHUTTER, 1));
            out.set(x, b + 2, z, Tile.of(Tile.SHUTTER, 0));
            out.set(x, b + 3, z, Tile.of(Tile.SHUTTER, 2));
        } else if (pos % 4 == 0) {
            for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, MULLION);
        } else {
            out.set(x, b + 1, z, MULLION);
            // Closed shops whitewash their windows; now and then a pane is cracked, or a poster hangs behind it.
            boolean shut = st.mood() == Mood.CLOSED || word == Tile.SIGN_CLOSED;
            boolean white = hash(ep, cx, cz, f, alongZ ? 69 : 70) < (shut ? 0.45 : 0.06);
            for (int y = b + 2; y <= b + 3; y++) {
                double r = hash(ep, x, z, f + 3 * y, 66);
                int glass = white ? 2 : r < 0.03 ? 3 : r < 0.1 && y == b + 2 ? 1 : 0;
                out.set(x, y, z, Tile.of(Tile.STOREFRONT, glass));
            }
        }
    }

    /**
     * The word on a shop front's sign: what the shop behind it sells (if one of the two cells is a shop that opens
     * here), else whatever the front was once.
     */
    private int word(Cache<Storey> cache, Storey st, int f, int cx, int cz, boolean alongZ) {
        int bx = alongZ ? cx - 1 : cx, bz = alongZ ? cz : cz - 1;
        Shop s = shopAt(cache, f, cx, cz, alongZ ? Tile.W : Tile.N);
        if (s == null) s = shopAt(cache, f, bx, bz, alongZ ? Tile.E : Tile.S);
        if (s == null) {
            boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
            return (int) (hash(border ? 0 : st.epoch(), cx, cz, f, alongZ ? 64 : 65) * 4);
        }
        return switch (s) {
            case CLOTHES -> Tile.SIGN_STYLE;
            case ARCADE -> Tile.SIGN_GAMES;
            case EATERY -> Tile.SIGN_DINER;
            case MANNEQUINS -> Tile.SIGN_COPIES;
            default -> Tile.SIGN_CLOSED;
        };
    }

    /** The shop in world cell (cx, cz) if it opens on side {@code e}, else null. */
    private Shop shopAt(Cache<Storey> cache, int f, int cx, int cz, int e) {
        Storey s = cache.get(Math.floorDiv(cx, CELLS), Math.floorDiv(cz, CELLS), f);
        return shopSide(cache, s, f, cx, cz) == e ? shop(s.epoch(), cx, cz, f) : null;
    }

    /** A sign's fascia colour (red, blue, green, amber, and the closed ones grey-blue like the games). */
    static int signColour(int word) {
        return word == Tile.SIGN_CLOSED ? 1 : word;
    }

    /** Polished tile with a checked band round each concourse cell; carpet or wood in the shops. */
    private int floorTile(Cache<Storey> cache, Storey st, int f, int x, int z, int[] ax, int[] az, Part part, boolean atrium) {
        int ep = st.epoch();
        double r = hash(ep, x, z, f, 31);
        if (r < 0.03) return Tile.of(Tile.MALL_TILE, 3);
        if (atrium) {
            // The atrium's floor is checkered; its galleries cream, a slate band along the drop.
            Span at = st.atrium();
            int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
            if (f == at.floor()) return Tile.of(Tile.MALL_TILE, (x + z & 1) == 0 ? 1 : 0);
            return Tile.of(Tile.MALL_TILE, byDrop(at, rx, rz, x, z) ? 1 : 0);
        }
        if (part == Part.INSIDE && ways(cache, f, ax[0], az[0]) == 1) {
            return Tile.of(Tile.MALL_TILE, hash(ep, ax[0], az[0], f, 32) < 0.5 ? 4 : 5);
        }
        if (r < 0.1) return Tile.of(Tile.MALL_TILE, 2);
        boolean band = ax[1] <= 1 || az[1] <= 1 || ax[1] == ax[2] - 1 || az[1] == az[2] - 1;
        return Tile.of(Tile.MALL_TILE, band && (x + z & 1) == 0 ? 1 : 0);
    }

    /** Whether a gallery column has the drop next to it, corners too. */
    private boolean byDrop(Span at, int rx, int rz, int x, int z) {
        if (!gallery(at, rx, rz, x, z, GALLERY)) return false;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            int[] l = spanLocal(at, rx, rz, x + dx, z + dz);
            if (l[0] >= 0 && l[0] < l[2] && l[1] >= 0 && l[1] < l[3] && !gallery(at, rx, rz, x + dx, z + dz, GALLERY)) return true;
        }
        return false;
    }

    private void ceiling(Storey st, boolean in, boolean gal, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        if (in && !st.atrium().top(f)) {
            // Under a gallery: its ceiling, with a row of lamps lighting the storey below round the drop.
            int t = gal ? CEILING : Tile.AIR;
            if (gal && (ax[1] + az[1]) % 3 == 0) {
                Mood m = st.mood();
                t = Tile.of(Tile.MALL_LIGHT, lampState(hash(st.epoch(), x, z, f, 14), m.dead, m.flicker));
            }
            out.set(x, b + 6, z, t);
            return;
        }
        // An atrium's roof is all skylight over the drop; the top storey's concourses have a strip of it down the middle.
        if (in && !gal) {
            out.set(x, b + 6, z, Tile.piece(Tile.MALL_DECOR, Tile.N, Tile.DECOR_SKYLIGHT));
            return;
        }
        if (!in && skylight(st, f, ax, az)) {
            out.set(x, b + 6, z, Tile.piece(Tile.MALL_DECOR, Tile.N, Tile.DECOR_SKYLIGHT));
            return;
        }
        int t = CEILING;
        int grid = in ? 3 : 4;
        if (ax[1] != 0 && az[1] != 0 && ax[1] % grid == 2 && az[1] % grid == 2) {
            Mood m = st.mood();
            t = Tile.of(Tile.MALL_LIGHT, lampState(hash(st.epoch(), x, z, f, 13), m.dead, m.flicker));
        }
        out.set(x, b + 6, z, t);
    }

    /** A top-storey concourse's skylight strip: two blocks wide down the middle of a cell with ways on its long sides. */
    private boolean skylight(Storey st, int f, int[] ax, int[] az) {
        if (f != FLOORS - 1 || st.mood() == Mood.CLOSED || ax[1] == 0 || az[1] == 0) return false;
        int lx = Math.floorMod(ax[0], CELLS), lz = Math.floorMod(az[0], CELLS);
        if (st.up() != null && st.up().touches(lx, lz) || st.down() != null && st.down().touches(lx, lz)) return false;
        boolean alongX = ax[2] >= az[2];
        int across = alongX ? az[1] : ax[1], width = alongX ? az[2] : ax[2];
        return (across == width / 2 || across == width / 2 - 1 + (width & 1)) && hash(st.epoch(), ax[0], az[0], f, 151) < 0.7;
    }

    /** Dead escalators: grooved steps on a steel truss, the storey above cut away from step two on. */
    private void stairs(Flight fl, int step, int rx, int rz, int b, int x, int z, Out out) {
        int facing = fl.alongX() ? Tile.E : Tile.S;
        // Each lane's balustrade on the flight's outside: going east the low-z lane has it on its left; going south the
        // low-x lane has it on its right.
        boolean low = flightStep(fl, rx, rz, fl.alongX() ? x : x - 1, fl.alongX() ? z - 1 : z) < 0;
        int rail = low == fl.alongX() ? 0 : Tile.ESCALATOR_FAR;
        for (int y = b + 1; y <= b + 7; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + step) t = CLADDING;
            else if (y == b + 1 + step) t = Tile.of(Tile.STEEL_STAIR, facing | Tile.ESCALATOR | rail);
            else if (step < STAIR_OPEN && y == b + 6) t = CEILING;
            else if (step < STAIR_OPEN && y == b + 7) t = Tile.of(Tile.MALL_TILE, 0);
            out.set(x, y, z, t);
        }
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "Mall: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep
                + (lair(rx, rz, ep) ? ", lair" : "");
    }
}
