package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Parkade: an endless underground car park, six decks deep. Grey concrete under sodium light, square
 * columns on an eight-block bay grid with their feet striped and bay signs that never count in order,
 * painted stalls with a dead car here and there, oil stains, and ramps that take you up and down a deck.
 *
 * <p>rf161: the cars are life size (three by five, cabin and all, in stalls four wide on ten-block bays) and
 * the top deck is a roof with nothing over it: open parking under a dark that never ends, columns five blocks
 * square every second bay going up past where the light gives out, lamps strapped to their sides.
 *
 * <p>Each deck of each region is a {@link GridLevel} maze of bays. Most of it is open floor between columns
 * (moods decide how much of it is walled off); walls sometimes hold a steel stairwell door, locked like
 * every other door, though now and then one opens (to another level, or the way out). Each region has a
 * ramp from every deck to the next: half a block a step, ten steps, the deck above cut away over it and
 * kerbed round.
 *
 * <p>The polish pass fits the decks out ({@link Tile#PARKADE_FIXTURE}): wheel stops at the heads of empty stalls, sprinkler
 * mains and jet fans under the ceiling, exit signs hung over the lanes, fire extinguisher cabinets and convex mirrors on the
 * columns, a pay station between two bollards here and there, cones, and now and then a shopping trolley someone left. The
 * roof and the Attendant's lair are left as they were.
 */
public final class ParkadeLevel extends GridLevel {
    public static final int CELLS = 7, CELL = 10, FLOORS = 7, STOREY = 5, HEIGHT = 128;
    /** The roof: the top deck. Its fog hangs further off than the decks' below. */
    public static final int ROOF = FLOORS - 1, ROOF_Y = ROOF * STOREY;
    public static final float ROOF_FOG = 64;
    /** The roof's giant columns: five blocks square, round every second post each way. */
    static final int COLOSSUS = 2;
    /** Ramps: four wide, ten steps of half a block (one deck). Where the deck above is cut away (step 1 on: stepping up onto step 2 your head passes under step 1). */
    static final int RAMP_WIDTH = 4, RAMP_RUN = 10, RAMP_OPEN = 1;

    public enum Mood {
        /** Open decks, a few walls, most lamps lit. */
        OPEN(0.92, 0.9, 0.15, 0.06, 0.25, 30),
        /** Walled-off bays: closer to a maze. */
        WALLED(0.30, 0.55, 0.20, 0.08, 0.25, 14),
        /** The lamps are mostly out. */
        DARK(0.85, 0.85, 0.75, 0.10, 0.25, 10),
        /** More cars than anyone left here. */
        FULL(0.90, 0.9, 0.15, 0.05, 0.55, 8);

        final double braid, open, dead, flicker, cars;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, double cars, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.cars = cars;
            this.weight = weight;
        }
    }

    /**
     * rf282: the Attendant's lairs (Backrooms bosses). One region in each four by four is its group's, open at 60% of
     * its epochs ({@link LevelPlan#lairRegion}); there the roof deck is the arena: the region's whole roof inside the
     * column lines round its edge, the ramp from the deck below coming up through it.
     */
    public static final int LAIR_GROUP = 4;
    public static final double LAIR_OPEN = 0.6;
    /** Blocks round a lair's roof left out of the arena (its edge's column line); how far over the deck the arena reaches (no ceiling). */
    static final int LAIR_MARGIN = 1, LAIR_HEADROOM = 8;
    /** A lair's roof is kept nice: fewer bays left as lanes, fuller stalls, every lamp lit, no oil, no cracks. */
    static final double LAIR_CARS = 0.85, LAIR_LANES = 0.15;
    /** The ticket booth: three blocks square in the middle of a lane bay (offsets 4 to 6 across the cell). */
    static final int BOOTH_LO = 4, BOOTH_HI = 6;

    /** A region deck: its maze, its mood, the ramp up from it and the one arriving from below; on a lair's roof, the booth's cell. */
    record Deck(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, int epoch, boolean lair, int[] booth, Span full) implements Mazed {}

    public ParkadeLevel(long worldSeed) {
        super(worldSeed, "parkade", CELLS, CELL, CELL, CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    protected double borderBraid(int floor) {
        return floor == ROOF ? 1 : 0.85;
    }

    @Override
    protected double borderOpen(int floor) {
        return floor == ROOF ? 1 : 0.85;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    Deck deck(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, RAMP_WIDTH, RAMP_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        // The roof has no walls: open parking as far as you can see.
        double braid = floor == ROOF ? 1 : mood.braid, open = floor == ROOF ? 1 : mood.open;
        Span full = fullBays(rx, rz, epoch, fl);
        if (full != null && !full.covers(floor)) full = null;
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(braid, open, full == null ? List.of() : List.of(full.cells()), forced));
        boolean lair = floor == ROOF && lair(rx, rz, epoch);
        return new Deck(m[0], m[1], mood, up, down, epoch, lair, lair ? booth(rx, rz, epoch, down) : null, full);
    }

    /** G8: the share of new-generation regions with a full block of bays on one deck (not the roof). */
    static final double FULL_BAYS = 0.2;
    private static final int[] DECKS = {0, 1, 2, 3, 4, 5};

    /**
     * Generation G8: a full block of bays, now and then (new generation only): three bays square on one deck under the roof,
     * walls between them gone, every bay stalls nosed the same way and every stall taken, by cars all the same colour, in a
     * car park where nothing else is.
     */
    Span fullBays(int rx, int rz, int epoch, Flight[] fl) {
        return setPiece(rx, rz, epoch, fl, 3, 3, FULL_BAYS, "full bays", DECKS, false);
    }

    /** Whether a cell (region-local) is in its deck's full block of bays. */
    private static boolean inFull(Deck deck, int lx, int lz) {
        return deck.full() != null && deck.full().in(lx, lz);
    }

    /** rf282: whether the region's roof is the Attendant's lair at an epoch. */
    public boolean lair(int rx, int rz, int epoch) {
        return LevelPlan.lairRegion(seed, rx, rz, epoch, LAIR_GROUP, LAIR_OPEN);
    }

    /**
     * rf282: the lair's arena, the region's roof inside its edge, from the deck to {@link #LAIR_HEADROOM} over it (open
     * sky: the giant columns stand in it, and the ramp from below, which may be anywhere in the region, comes up into it).
     */
    @Override
    public int[] lairArena(int rx, int rz, int epoch) {
        if (!lair(rx, rz, epoch)) return null;
        int x0 = rx * span(), z0 = rz * span(), lo = LAIR_MARGIN, hi = span() - LAIR_MARGIN;
        return new int[] {x0 + lo, base(ROOF), z0 + lo, x0 + hi, base(ROOF) + LAIR_HEADROOM, z0 + hi};
    }

    /** The lair's ticket booth: {local cell x, local cell z, open side}, in a middle cell the ramp doesn't touch. */
    private int[] booth(int rx, int rz, int epoch, Flight down) {
        SeededRandom r = rand(rx, rz, epoch, ROOF, "booth");
        List<int[]> cells = new ArrayList<>();
        for (int lz = 2; lz <= CELLS - 3; lz++) for (int lx = 2; lx <= CELLS - 3; lx++) {
            if (down == null || !down.touches(lx, lz)) cells.add(new int[] {lx, lz});
        }
        if (cells.isEmpty()) return null;
        int[] c = cells.get(r.nextInt(cells.size()));
        return new int[] {c[0], c[1], r.nextInt(4)};
    }

    /** Whether (x, z) is under the lair's booth. */
    private boolean inBooth(Deck deck, int[] ax, int[] az) {
        int[] bo = deck.booth();
        return bo != null && Math.floorMod(ax[0], CELLS) == bo[0] && Math.floorMod(az[0], CELLS) == bo[1]
                && ax[1] >= BOOTH_LO && ax[1] <= BOOTH_HI && az[1] >= BOOTH_LO && az[1] <= BOOTH_HI;
    }

    /**
     * A block column of the ticket booth: striped corner posts, a counter with a window over it on three sides and a
     * bay letter over that, the fourth side open, a sodium lamp hanging inside, a concrete lid.
     */
    private void booth(Deck deck, int ep, int[] ax, int[] az, int b, int x, int z, Out out) {
        int i = ax[1] - BOOTH_LO, j = az[1] - BOOTH_LO, open = deck.booth()[2];
        boolean edgeX = i != 1, edgeZ = j != 1;
        out.set(x, b + 4, z, Tile.of(Tile.CONCRETE, 0));
        if (edgeX && edgeZ) {
            for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.of(Tile.PILLAR, y == b + 1 ? 1 : 0));
        } else if (!edgeX && !edgeZ) {
            out.set(x, b + 3, z, Tile.of(Tile.SODIUM_LAMP, Tile.LAMP_ON));
        } else {
            int side = edgeZ ? (j == 0 ? Tile.N : Tile.S) : (i == 0 ? Tile.W : Tile.E);
            if (side == open) {
                out.set(x, b + 3, z, Tile.of(Tile.CONCRETE, 0));
            } else {
                out.set(x, b + 1, z, Tile.of(Tile.CONCRETE, 0));
                out.set(x, b + 2, z, Tile.of(Tile.STOREFRONT, 0));
                out.set(x, b + 3, z, Tile.of(Tile.PILLAR, 2 + (int) (hash(ep, ax[0], az[0], ROOF, 91, side) * 8)));
            }
        }
    }

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        Cache<Deck> cache = new Cache<>(epochs, this::deck);
        for (int z = z0; z < z0 + sizeZ; z++) {
            for (int x = x0; x < x0 + sizeX; x++) {
                // Over the roof there is nothing at all (the columns go up through it).
                for (int y = base(ROOF) + 4; y < HEIGHT; y++) out.set(x, y, z, Tile.AIR);
                for (int f = 0; f < FLOORS; f++) column(cache, f, x, z, out);
            }
        }
    }

    private void column(Cache<Deck> cache, int f, int x, int z, Out out) {
        int b = base(f);
        int[] ax = locate(true, x), az = locate(false, z);
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        Deck deck = cache.get(rx, rz, f);
        int ep = deck.epoch();
        int cx = ax[0], cz = az[0];
        Part part = part(ax, az);
        if (f == ROOF && roof(deck, rx, rz, ep, x, z, ax, az, b, out)) return;

        // The ramp arriving from the deck below owns this deck's floor block where it comes up through it.
        int downStep = deck.down() == null ? -1 : flightStep(deck.down(), rx, rz, x, z);
        if (downStep < RAMP_OPEN) out.set(x, b, z, floor(ep, x, z, f, ax, az, deck));

        int upStep = deck.up() == null ? -1 : flightStep(deck.up(), rx, rz, x, z);
        if (upStep >= 0) {
            ramp(upStep, b, x, z, out);
            return;
        }
        // Kerbs round the hole a ramp from below comes up through.
        boolean kerb = deck.down() != null && flightRim(deck.down(), rx, rz, x, z, RAMP_OPEN);

        int wallTop = -1;
        int tile = Tile.AIR;
        switch (part) {
            case POST -> {
                for (int y = b + 1; y < b + 4; y++) out.set(x, y, z, pillar(ep, cx, cz, f, y - b));
                out.set(x, b + 4, z, Tile.of(Tile.CONCRETE, stain(ep, x, z, f)));
                return;
            }
            case WALL_X, WALL_Z -> {
                boolean alongZ = part == Part.WALL_Z;
                Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
                int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
                boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
                if (e == Edge.WALL) {
                    wallTop = b + 3;
                    tile = Tile.of(Tile.CONCRETE, stain(ep, x, z, f));
                    // A stairwell door now and then. They look alike; one in four goes somewhere.
                    if (hash(ep, cx, cz, f, alongZ ? 5 : 6) < 0.07 && pos == along(ep, cx, cz, f, alongZ, len) + 1) {
                        double roll = hash(ep, cx, cz, f, alongZ ? 7 : 8);
                        int kind = roll < 0.06 ? 1 : roll < 0.30 ? 2 : 0;
                        boolean back = hash(ep, cx, cz, f, alongZ ? 15 : 16) < 0.5;
                        int facing = alongZ ? (back ? Tile.W : Tile.E) : (back ? Tile.N : Tile.S);
                        out.set(x, b + 1, z, Tile.door(false, facing, kind, Tile.STYLE_STAIRWELL));
                        out.set(x, b + 2, z, Tile.door(true, facing, kind, Tile.STYLE_STAIRWELL));
                        out.set(x, b + 3, z, Tile.of(Tile.CONCRETE, 0));
                        out.set(x, b + 4, z, Tile.of(Tile.CONCRETE, 0));
                        return;
                    }
                } else if (e == Edge.DOOR) {
                    // A gap three wide between wall ends.
                    int d = along(border ? 0 : ep, cx, cz, f, alongZ, len);
                    if (pos < d || pos > d + 2) {
                        wallTop = b + 3;
                        tile = Tile.of(Tile.CONCRETE, stain(ep, x, z, f));
                    }
                }
            }
            default -> {}
        }
        if (wallTop > 0) {
            for (int y = b + 1; y <= wallTop; y++) out.set(x, y, z, tile);
            out.set(x, b + 4, z, Tile.of(Tile.CONCRETE, stain(ep, x, z, f)));
            return;
        }
        // Open floor: maybe a car, a kerb, a lamp overhead.
        int[] car = part == Part.INSIDE ? car(ep, cx, cz, f, ax, az, deck, x, z) : null;
        for (int y = b + 1; y < b + 4; y++) out.set(x, y, z, Tile.AIR);
        if (car != null) {
            out.set(x, b + 1, z, car[0]);
            if (car[1] >= 0) out.set(x, b + 2, z, car[1]);
        }
        if (kerb) out.set(x, b + 1, z, Tile.of(Tile.CONCRETE, 0));
        if (f == ROOF && deck.lair() && inBooth(deck, ax, az)) booth(deck, ep, ax, az, b, x, z, out);
        if (f == ROOF) return;
        if (!kerb && downStep < 0) fittings(cache, deck, f, rx, rz, x, z, ax, az, part, car != null, b, out);
        int ceiling = Tile.of(Tile.CONCRETE, stain(ep, x, z, f));
        if (part == Part.INSIDE && ax[1] == ax[2] / 2 && az[1] == az[2] / 2) {
            double roll = hash(ep, cx, cz, f, 13);
            int state = roll < deck.mood().dead ? Tile.LAMP_DEAD : roll < deck.mood().dead + deck.mood().flicker ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
            ceiling = Tile.of(Tile.SODIUM_LAMP, state);
        }
        out.set(x, b + 4, z, ceiling);
    }

    /**
     * A deck's fittings at an open floor column (polish pass; not the roof). Under the ceiling: a sprinkler main along every
     * bay's second row, a jet fan in some lanes, an exit sign hung over others. On the floor: a wheel stop at the head of each
     * empty stall, a cone or a trolley now and then in a lane. Beside a column (on its wall lines, where they're open): a fire
     * extinguisher's cabinet or a convex mirror at head height, now and then a pay station between two bollards. Nothing goes
     * where a ramp comes up or by a kerb (the ramp's own columns never reach here).
     */
    private void fittings(Cache<Deck> cache, Deck deck, int f, int rx, int rz, int x, int z, int[] ax, int[] az, Part part, boolean car,
                          int b, Out out) {
        int ep = deck.epoch(), cx = ax[0], cz = az[0];
        if (rampBeside(deck, rx, rz, x, z)) return;
        if (az[1] == 2 && part != Part.POST) out.set(x, b + 3, z, Tile.piece(Tile.PARKADE_FIXTURE, Tile.E, Tile.PK_PIPE));
        if (part == Part.INSIDE) {
            int side = stallSide(ep, cx, cz, f, deck, rx, rz);
            if (side >= 0) {
                int[] la = stallLocal(side, ax, az);
                int across = la[1], inStall = (across - 2) % (Tile.CAR_WIDTH + 1);
                if (!car && la[0] == 1 && across >= 2 && inStall == 1 && (across - 2) / (Tile.CAR_WIDTH + 1) <= 1) {
                    out.set(x, b + 1, z, Tile.piece(Tile.PARKADE_FIXTURE, side, Tile.PK_WHEELSTOP));
                }
                return;
            }
            // A lane: the fan or the sign over it, off the lamp in the middle; a cone or a trolley on the floor.
            int mx = ax[2] / 2, mz = az[2] / 2;
            double r = hash(ep, cx, cz, f, 93);
            if (ax[1] == mx && az[1] == mz + 3) {
                if (r < 0.35) out.set(x, b + 3, z, Tile.piece(Tile.PARKADE_FIXTURE, Tile.N, Tile.PK_FAN));
                else if (r < 0.6) out.set(x, b + 3, z, Tile.piece(Tile.PARKADE_FIXTURE, hash(ep, cx, cz, f, 94) < 0.5 ? Tile.N : Tile.S, Tile.PK_EXIT));
            }
            double q = hash(ep, x, z, f, 95);
            if (ax[1] >= 2 && az[1] >= 3 && ax[1] <= ax[2] - 2 && az[1] <= az[2] - 2 && !(ax[1] == mx && az[1] == mz)) {
                if (q < 0.004) out.set(x, b + 1, z, Tile.piece(Tile.PARKADE_FIXTURE, (int) (hash(ep, x, z, f, 96) * 4), Tile.PK_TROLLEY));
                else if (q < 0.01) out.set(x, b + 1, z, Tile.piece(Tile.PARKADE_FIXTURE, (int) (hash(ep, x, z, f, 96) * 4), Tile.PK_CONE));
            }
            return;
        }
        // A wall line's column one or two from a post (open there: walls return before this). The pay station and its
        // bollard only stand where the whole line is open, never in a gap between wall ends.
        boolean alongX = part == Part.WALL_X;
        int pos = alongX ? ax[1] : az[1], len = alongX ? ax[2] : az[2];
        int off = Math.min(pos, len - pos);
        if (off > 2) return;
        boolean low = pos <= 2;
        int away = alongX ? (low ? Tile.E : Tile.W) : (low ? Tile.S : Tile.N);
        int postX = alongX && !low ? cx + 1 : cx, postZ = !alongX && !low ? cz + 1 : cz;
        double r = hash(ep, postX, postZ, f, away, 97);
        boolean open = (alongX ? north(cache, cx, cz, f) : west(cache, cx, cz, f)) == Edge.OPEN;
        if (off == 1 && r < 0.18) {
            out.set(x, b + 2, z, Tile.piece(Tile.PARKADE_FIXTURE, away, Tile.PK_EXTINGUISHER));
        } else if (off == 1 && r < 0.26) {
            out.set(x, b + 2, z, Tile.piece(Tile.PARKADE_FIXTURE, away, Tile.PK_MIRROR));
        } else if (r >= 0.26 && r < 0.31 && open) {
            out.set(x, b + 1, z, Tile.piece(Tile.PARKADE_FIXTURE, away, off == 1 ? Tile.PK_PAY : Tile.PK_BOLLARD));
        }
    }

    /** Whether a ramp's run or its rim on this deck is at or beside (x, z): fittings keep clear of the ramps. */
    private boolean rampBeside(Deck deck, int rx, int rz, int x, int z) {
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            for (Flight fl : new Flight[] {deck.up(), deck.down()}) {
                if (fl == null) continue;
                if (flightStep(fl, rx, rz, x + dx, z + dz) >= 0 || flightRim(fl, rx, rz, x + dx, z + dz, RAMP_OPEN)) return true;
            }
        }
        return false;
    }

    /** A ramp column: half a block a step, concrete under it, the decks above cut away from step 2 on. */
    private void ramp(int step, int b, int x, int z, Out out) {
        int half = step + 1; // half blocks above the deck
        int full = half / 2;
        for (int y = b + 1; y <= b + 5; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + full) t = Tile.of(Tile.CONCRETE, 0);
            else if (y == b + 1 + full && (half & 1) == 1) t = Tile.of(Tile.CONCRETE_SLAB, 0);
            else if (step < RAMP_OPEN && y == b + 4) t = Tile.of(Tile.CONCRETE, 0);
            else if (step < RAMP_OPEN && y == b + 5) t = Tile.of(Tile.PARKADE_FLOOR, Tile.MARK_NONE);
            out.set(x, y, z, t);
        }
    }

    private int stain(int ep, int x, int z, int f) {
        double r = hash(ep, x, z, f, 21);
        return r < 0.08 ? 1 : r < 0.11 ? 2 : 0;
    }

    /** A column block: striped foot, sometimes a bay sign at eye height. */
    private int pillar(int ep, int cx, int cz, int f, int ly) {
        if (ly == 1) return Tile.of(Tile.PILLAR, 1);
        if (ly == 2 && hash(ep, cx, cz, f, 31) < 0.5) return Tile.of(Tile.PILLAR, 2 + (int) (hash(ep, cx, cz, f, 32) * 8));
        return Tile.of(Tile.PILLAR, 0);
    }

    /**
     * How a bay's cars sit: nose in against one side ({@code side}, a Tile direction), stalls three wide
     * across that side, four deep. Returns the side, or -1 for a driving lane.
     */
    private int stallSide(int ep, int cx, int cz, int f, Deck deck, int rx, int rz) {
        int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
        if (deck.up() != null && deck.up().touches(lx, lz)) return -1;
        if (deck.down() != null && deck.down().touches(lx, lz)) return -1;
        if (deck.booth() != null && deck.booth()[0] == lx && deck.booth()[1] == lz) return -1;
        if (inFull(deck, lx, lz)) return (int) (hash(ep, rx, rz, f, deck.full().cx0(), deck.full().cz0(), 197) * 4);
        if (hash(ep, cx, cz, f, 41) < (deck.lair() ? LAIR_LANES : 0.35)) return -1;
        int side = (int) (hash(ep, cx, cz, f, 42) * 4);
        if (f == ROOF) {
            // Nose away from the bay's giant column (every bay has one corner on it), or the column would stand in the stalls.
            boolean east = Math.floorMod(cx + 1, COLOSSUS) == 0, south = Math.floorMod(cz + 1, COLOSSUS) == 0;
            int awayX = east ? Tile.W : Tile.E, awayZ = south ? Tile.N : Tile.S;
            side = hash(ep, cx, cz, f, 43) < 0.5 ? awayX : awayZ;
        }
        return side;
    }

    /** Painted lines, oil and cracks, arrows down the lanes. */
    private int floor(int ep, int x, int z, int f, int[] ax, int[] az, Deck deck) {
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int side = ax[1] == 0 || az[1] == 0 ? -1 : stallSide(ep, ax[0], az[0], f, deck, rx, rz);
        double r = hash(ep, x, z, f, 51);
        if (side >= 0) {
            // Stall lines run in from the side the cars face, five deep, every four blocks across.
            int[] la = stallLocal(side, ax, az);
            int depth = la[0], across = la[1];
            if (depth >= 1 && depth <= Tile.CAR_LENGTH && (across - 1) % (Tile.CAR_WIDTH + 1) == 0) {
                return Tile.of(Tile.PARKADE_FLOOR, side == Tile.N || side == Tile.S ? Tile.MARK_LINE_Z : Tile.MARK_LINE_X);
            }
        } else if (ax[1] == ax[2] / 2 && az[1] == az[2] / 2 && ax[1] != 0 && hash(ep, ax[0], az[0], f, 52) < 0.3) {
            return Tile.of(Tile.PARKADE_FLOOR, Tile.MARK_ARROW + (int) (hash(ep, ax[0], az[0], f, 53) * 4));
        }
        if (deck.lair()) return Tile.of(Tile.PARKADE_FLOOR, Tile.MARK_NONE);
        if (r < 0.025) return Tile.of(Tile.PARKADE_FLOOR, Tile.MARK_OIL);
        if (r < 0.04) return Tile.of(Tile.PARKADE_FLOOR, Tile.MARK_CRACK);
        return Tile.of(Tile.PARKADE_FLOOR, Tile.MARK_NONE);
    }

    /** {depth from the stall side (1 = against it), offset across the side (1 = first block)}. */
    private static int[] stallLocal(int side, int[] ax, int[] az) {
        return switch (side) {
            case Tile.N -> new int[] {az[1], ax[1]};
            case Tile.S -> new int[] {az[2] - az[1], ax[2] - ax[1]};
            case Tile.W -> new int[] {ax[1], az[2] - az[1]};
            default -> new int[] {ax[2] - ax[1], az[1]};
        };
    }

    /**
     * The car blocks at (x, z), {body, cabin or -1}, or null. Cars sit in stalls four wide, nose to the stall
     * side: three wide, five long, the cabin over the middle three rows.
     */
    private int[] car(int ep, int cx, int cz, int f, int[] ax, int[] az, Deck deck, int x, int z) {
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int side = stallSide(ep, cx, cz, f, deck, rx, rz);
        if (side < 0) return null;
        int[] la = stallLocal(side, ax, az);
        int depth = la[0], across = la[1];
        if (depth < 1 || depth > Tile.CAR_LENGTH || across < 2) return null;
        int stall = (across - 2) / (Tile.CAR_WIDTH + 1), inStall = (across - 2) % (Tile.CAR_WIDTH + 1);
        if (inStall >= Tile.CAR_WIDTH || stall > 1) return null;
        boolean full = inFull(deck, Math.floorMod(cx, CELLS), Math.floorMod(cz, CELLS));
        if (!full && hash(ep, cx, cz, f, 61, stall) >= (deck.lair() ? LAIR_CARS : deck.mood().cars)) return null;
        int colour = full ? (int) (hash(ep, rx, rz, f, 198) * 4) : (int) (hash(ep, cx, cz, f, 62, stall) * 4);
        // The car faces the stall side. stallLocal counts "across" from the left as you look toward that side,
        // so it is the car's own left to right, and depth runs back from its nose.
        int l = depth - 1;
        return new int[] {Tile.car(side, inStall, l, 0, colour), Tile.carCabin(l) ? Tile.car(side, inStall, l, 1, colour) : -1};
    }

    /**
     * The roof's own blocks at (x, z): the giant columns, five square round every second post each way, and the
     * lamp posts on the others. Returns whether it drew the column (else it is open roof, drawn as a deck).
     */
    private boolean roof(Deck deck, int rx, int rz, int ep, int x, int z, int[] ax, int[] az, int b, Out out) {
        int[] px = nearPost(ax), pz = nearPost(az);
        if (px == null || pz == null) return false;
        int postX = px[0], postZ = pz[0], dx = px[1], dz = pz[1];
        boolean giant = Math.floorMod(postX, COLOSSUS) == 0 && Math.floorMod(postZ, COLOSSUS) == 0 && !rampNear(deck, postX, postZ);
        if (giant) {
            if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) {
                out.set(x, b, z, Tile.of(Tile.CONCRETE, 0));
                for (int y = b + 1; y < HEIGHT; y++) out.set(x, y, z, colossus(ep, postX, postZ, dx, dz, y - b));
                return true;
            }
            // Lamps strapped to the middle of each face, every few storeys up.
            if ((Math.abs(dx) == 3 && dz == 0) || (Math.abs(dz) == 3 && dx == 0)) {
                if (!floorOnly(out, deck, rx, rz, ep, x, z, ax, az, b)) return false;
                int faces = dx == 3 ? Tile.E : dx == -3 ? Tile.W : dz == 3 ? Tile.S : Tile.N;
                // The lowest lamp faces whatever stands on the roof beside the column: none if that's a wall line (it
                // would light the back of a wall a block off, the decor audit).
                int[] fx = locate(true, x + Integer.signum(dx)), fz = locate(false, z + Integer.signum(dz));
                boolean walled = part(fx, fz) != Part.INSIDE;
                for (int y = b + 4; y < HEIGHT - 4; y += 9) {
                    double r = hash(ep, postX, postZ, y, 71 + faces);
                    if (y > b + 4 && r < 0.35 || y == b + 4 && walled) continue;
                    int state = deck.lair() || r >= 0.12 ? Tile.LAMP_ON : r < 0.06 ? Tile.LAMP_DEAD : Tile.LAMP_FLICKER;
                    out.set(x, y, z, Tile.of(Tile.CAGED_LAMP, faces | (state << 2)));
                }
                return true;
            }
            return false;
        }
        if (dx != 0 || dz != 0) {
            // A lamp each side of a lamp post, up at its top.
            if (Math.abs(dx) + Math.abs(dz) != 1 || rampNear(deck, postX, postZ)) return false;
            if (!floorOnly(out, deck, rx, rz, ep, x, z, ax, az, b)) return false;
            int faces = dx == 1 ? Tile.E : dx == -1 ? Tile.W : dz == 1 ? Tile.S : Tile.N;
            // Not into a roof wall that runs up to the post (the decor audit).
            int[] fx = locate(true, x + dx), fz = locate(false, z + dz);
            if (part(fx, fz) != Part.INSIDE) return false;
            double r = hash(ep, postX, postZ, ROOF, 75 + faces);
            int state = deck.lair() ? Tile.LAMP_ON : r < deck.mood().dead * 0.5 ? Tile.LAMP_DEAD : r < 0.5 * deck.mood().dead + deck.mood().flicker ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
            out.set(x, b + 4, z, Tile.of(Tile.CAGED_LAMP, faces | (state << 2)));
            return true;
        }
        // A lamp post: a column five high.
        out.set(x, b, z, Tile.of(Tile.CONCRETE, 0));
        for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, pillar(ep, ax[0], az[0], ROOF, y - b));
        out.set(x, b + 5, z, Tile.of(Tile.CONCRETE, 0));
        return true;
    }

    /** Draws a bare stretch of roof at (x, z) (floor and air): false if the ramp from below owns it. */
    private boolean floorOnly(Out out, Deck deck, int rx, int rz, int ep, int x, int z, int[] ax, int[] az, int b) {
        if (deck.down() != null && (flightStep(deck.down(), rx, rz, x, z) >= 0 || flightRim(deck.down(), rx, rz, x, z, RAMP_OPEN))) return false;
        out.set(x, b, z, floor(ep, x, z, ROOF, ax, az, deck));
        for (int y = b + 1; y < b + 4; y++) out.set(x, y, z, Tile.AIR);
        return true;
    }

    /** {the nearest post's index along an axis, the offset from it}, or null if more than three off it. */
    private static int[] nearPost(int[] a) {
        if (a[1] <= 3) return new int[] {a[0], a[1]};
        if (a[2] - a[1] <= 3) return new int[] {a[0] + 1, a[1] - a[2]};
        return null;
    }

    /** Whether the ramp up onto the roof touches any bay round a post (no giant column there). */
    private boolean rampNear(Deck deck, int postX, int postZ) {
        if (deck.down() == null) return false;
        int lx = Math.floorMod(postX, CELLS), lz = Math.floorMod(postZ, CELLS);
        for (int i = -2; i <= 1; i++) for (int j = -2; j <= 1; j++) if (deck.down().touches(lx + i, lz + j)) return true;
        return false;
    }

    /** A block of a giant column: banded with stripes at its foot, numbered high up where nobody reads it, stained. */
    private int colossus(int ep, int postX, int postZ, int dx, int dz, int ly) {
        boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
        if (!edge) return Tile.of(Tile.CONCRETE, 0);
        if (ly == 1) return Tile.of(Tile.PILLAR, 1);
        if (ly == 2 && (dx == 0 || dz == 0) && hash(ep, postX, postZ, ROOF, 81) < 0.6) return Tile.of(Tile.PILLAR, 2 + (int) (hash(ep, postX, postZ, ROOF, 82) * 8));
        if (ly % 18 == 0 && (dx == 0 || dz == 0)) return Tile.of(Tile.PILLAR, 2 + (int) (hash(ep, postX, postZ, ly, 83) * 8));
        double r = hash(ep, postX * 7 + dx, postZ * 7 + dz, ly, 84);
        return r < 0.1 ? Tile.of(Tile.CONCRETE, 1 + (r < 0.03 ? 1 : 0)) : Tile.of(Tile.PILLAR, 0);
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        String lair = f == ROOF && lair(rx, rz, ep) ? ", the Attendant's lair" : "";
        return "Parkade: deck " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + lair + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
