package com.jams.relicforge.core.interstice;

import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.random.SeededRandom;

/**
 * What each room's Seam looks like (Nether/End expansion 4.2): a patch of the room bleeding into the island's end stone
 * round the Stitch. A patch of damp carpet under a hanging scrap of ceiling and its one troffer; a stump of pipe hissing
 * steam; a hanging globe of the Abyss's water with something in it; a square of grass and a tree in daylight that
 * shouldn't be there. Shown, never told: no signs, no words.
 *
 * <p>Drawn in the patch's own frame: x across, z away from the Strand (the Stitch faces -z, toward it), y up from the
 * island's top (0 is the floor layer). {@link #toWorld} turns it to the Seam's facing; in states, {@code @N @E @S @W}
 * name the patch's own directions and {@code @X @Z} its axes, turned the same way.
 */
public final class SeamLooks {
    private SeamLooks() {}

    /** Where a look's blocks go, in world coordinates; a null state takes a block out again. */
    interface Put {
        void put(int x, int y, int z, String state);
    }

    /** Patch (dx, dz) to world offsets, for a Seam facing {@code facing} (0 north, clockwise). */
    public static int[] toWorld(int facing, int dx, int dz) {
        int x = dx, z = dz;
        for (int k = 0; k < facing; k++) {
            int t = x;
            x = -z;
            z = t;
        }
        return new int[] {x, z};
    }

    /** {@code state} with its patch directions and axes turned to the Seam's facing. */
    static String turn(String state, int facing) {
        if (state == null || state.indexOf('@') < 0) return state;
        String[] f = SeamPlan.FACINGS;
        return state.replace("@N", f[facing % 4]).replace("@E", f[(1 + facing) % 4]).replace("@S", f[(2 + facing) % 4])
                .replace("@W", f[(3 + facing) % 4]).replace("@X", facing % 2 == 0 ? "x" : "z").replace("@Z", facing % 2 == 0 ? "z" : "x");
    }

    /** A look, drawn in its frame. */
    private static final class Pen {
        final Frame s;
        final SeededRandom r;
        final Put out;
        final int depth;

        Pen(Frame s, SeededRandom r, Put out, int depth) {
            this.s = s;
            this.r = r;
            this.out = out;
            this.depth = depth;
        }

        void at(int dx, int dy, int dz, String state) {
            int[] w = toWorld(s.facing, dx, dz);
            out.put(s.ix + w[0], s.top + dy, s.iz + w[1], turn(state, s.facing));
        }

        /**
         * The floor patch: solid out to {@code half}, then bleeding off into the end stone in fingers (thinning with
         * distance, ragged by angle) for three blocks more.
         */
        void floor(java.util.function.Supplier<String> state, int half) {
            double p1 = r.nextDouble() * 6.283, p2 = r.nextDouble() * 6.283;
            for (int dx = -half - 3; dx <= half + 3; dx++) {
                for (int dz = -half - 3; dz <= half + 3; dz++) {
                    double d = Math.max(Math.abs(dx), Math.abs(dz)) + 0.35 * Math.min(Math.abs(dx), Math.abs(dz)) / Math.max(1, half);
                    double th = Math.atan2(dz, dx);
                    double reach = half - 0.5 + 1.6 * (0.5 + 0.5 * Math.sin(4 * th + p1)) + 1.2 * (0.5 + 0.5 * Math.sin(7 * th + p2));
                    double keep = d <= half - 1 ? 1 : d <= reach ? 0.9 - 0.25 * (d - half + 1) : d <= reach + 1 ? 0.25 : 0;
                    if (r.nextDouble() < keep) at(dx, 0, dz, state.get());
                }
            }
        }

        /** A wall along x at row {@code dz}, columns x0..x1, {@code h} high. */
        void wallX(int dz, int x0, int x1, int h, java.util.function.IntFunction<String> byHeight) {
            for (int dx = x0; dx <= x1; dx++) for (int y = 1; y <= h; y++) at(dx, y, dz, byHeight.apply(y));
        }

        /** A wall along z at column {@code dx}, rows z0..z1, {@code h} high. */
        void wallZ(int dx, int z0, int z1, int h, java.util.function.IntFunction<String> byHeight) {
            for (int dz = z0; dz <= z1; dz++) for (int y = 1; y <= h; y++) at(dx, y, dz, byHeight.apply(y));
        }

        /** A scrap of ceiling at height {@code y} over x0..x1, z0..z1, its corners and edge bitten away. */
        void ceiling(int y, int x0, int x1, int z0, int z1, java.util.function.Supplier<String> state) {
            for (int dx = x0; dx <= x1; dx++) {
                for (int dz = z0; dz <= z1; dz++) {
                    boolean rim = dx == x0 || dx == x1 || dz == z0 || dz == z1;
                    if (rim && r.nextDouble() < 0.45) continue;
                    at(dx, y, dz, state.get());
                }
            }
        }

        String pick(String... states) {
            return states[r.nextInt(states.length)];
        }
    }

    /** The bits of a Seam a look needs (a record of its own, so the looks don't reach into the Strand). */
    private record Frame(int ix, int top, int iz, int facing) {}

    static void draw(SeamPlan.Seam seam, SeededRandom r, int depth, Put out) {
        Pen p = new Pen(new Frame(seam.ix(), seam.top(), seam.iz(), seam.facing()), r, out, depth);
        String room = seam.room().id();
        switch (seam.room()) {
            case OVERWORLD -> overworld(p);
            case PLENUM -> plenum(p);
            case LOBBY -> lobby(p);
            case PARKADE -> parkade(p);
            case BOILER_ROOMS -> boilerRooms(p);
            case POOL_ROOMS -> poolRooms(p);
            case MALL -> mall(p);
            case HOTEL -> hotel(p);
            case SCHOOL -> school(p);
            case LIBRARY -> library(p);
            case ABYSS -> abyss(p);
            case ANNEX -> annex(p);
        }
        if (seam.room() == Room.ANNEX) return; // its gate is its way through
        // The Stitch, and room in front of it to stand and pull.
        for (int dz = -4; dz <= -2; dz++) for (int y = 1; y <= 3; y++) p.at(0, y, dz, null);
        p.at(0, 1, -2, "relicforge:stitch[facing=@N,half=lower,room=" + room + "]");
        p.at(0, 2, -2, "relicforge:stitch[facing=@N,half=upper,room=" + room + "]");
    }

    private static String fixture(String block, int part) {
        return "relicforge:" + block + "[facing=@N,variant=" + part + "]";
    }

    // ---- the rooms --------------------------------------------------------------------------------------------------

    /** Grass and a tree in a daylight from nowhere (light blocks over it), a few flowers. */
    private static void overworld(Pen p) {
        p.floor(() -> "minecraft:grass_block", 4);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) p.at(dx, -1, dz, "minecraft:dirt");
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (Math.abs(dx) <= 1 && dz <= -1) continue; // the way to the Stitch
                double roll = p.r.nextDouble();
                if (roll < 0.25) p.at(dx, 1, dz, "minecraft:grass");
                else if (roll < 0.31) p.at(dx, 1, dz, p.pick("minecraft:dandelion", "minecraft:poppy", "minecraft:oxeye_daisy", "minecraft:cornflower"));
            }
        }
        // the tree, behind the Stitch
        int h = 5 + p.r.nextInt(2);
        for (int y = 1; y <= h; y++) p.at(1, y, 2, "minecraft:oak_log[axis=y]");
        for (int dx = -1; dx <= 3; dx++) {
            for (int dz = 0; dz <= 4; dz++) {
                for (int y = h - 2; y <= h + 1; y++) {
                    int rx = Math.abs(dx - 1), rz = Math.abs(dz - 2), top = y - (h - 2);
                    if (rx == 2 && rz == 2 && p.r.nextDouble() < 0.6) continue;
                    if (top >= 2 && (rx == 2 || rz == 2)) continue;
                    if (rx == 0 && rz == 0 && y <= h) continue;
                    p.at(dx, y, dz, "minecraft:oak_leaves[persistent=true]");
                }
            }
        }
        // the daylight: light blocks just over the patch, so it's lit like noon in the dark
        for (int dx = -4; dx <= 4; dx += 2) for (int dz = -4; dz <= 4; dz += 2) p.at(dx, 7, dz, "minecraft:light[level=15]");
    }

    /** A Main's stump: a square pipe of blackstone and brass bands, broken off, hissing steam from its end. */
    private static void plenum(Pen p) {
        p.floor(() -> p.pick("minecraft:basalt[axis=y]", "minecraft:blackstone", "minecraft:polished_blackstone"), 4);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = 0; dz <= 4; dz++) {
                boolean corner = Math.abs(dx) == 2 && (dz == 0 || dz == 4);
                if (corner) continue;
                boolean shell = Math.abs(dx) == 2 || dz == 0 || dz == 4;
                int h = shell ? 3 + (int) Math.floorMod(dx * 7 + dz * 3, 3) : 2;
                for (int y = 1; y <= h; y++) {
                    String s = !shell ? "minecraft:magma_block" : y == 2 ? "minecraft:waxed_cut_copper" : p.pick("minecraft:polished_blackstone_bricks", "minecraft:cracked_polished_blackstone_bricks");
                    p.at(dx, y, dz, s);
                }
            }
        }
        p.at(0, 3, 2, "relicforge:steam_vent");
        p.at(-1, 3, 2, "relicforge:steam_vent");
        p.at(1, 3, 1, "relicforge:valve_wheel[facing=@N]");
        p.at(-2, 1, -1, "minecraft:chain[axis=y]");
        p.at(2, 1, -2, "relicforge:boiler_floor[variant=2]");
    }

    /** Level 0: damp carpet, a corner of yellow wall with a door that's only a door, a scrap of ceiling and one troffer. */
    private static void lobby(Pen p) {
        p.floor(() -> "relicforge:backrooms_carpet[damp=" + p.r.nextInt(3) + "]", 4);
        p.wallX(3, -3, 3, 3, y -> "relicforge:backrooms_wallpaper[axis=@X,decor=none,pattern=0,tear=" + (y == 3 ? p.r.nextInt(4) : 0)
                + ",trim=" + (y == 1 ? "base" : "none") + "]");
        p.wallZ(-3, 0, 2, 3, y -> "relicforge:backrooms_wallpaper[axis=@Z,decor=" + (y == 2 && p.r.nextDouble() < 0.4 ? "streak" : "none")
                + ",pattern=0,tear=" + (y == 3 ? p.r.nextInt(4) : 0) + ",trim=" + (y == 1 ? "base" : "none") + "]");
        p.at(1, 1, 3, "relicforge:office_door[exit=false,facing=@N,flipped=false,half=lower,pattern=0]");
        p.at(1, 2, 3, "relicforge:office_door[exit=false,facing=@N,flipped=false,half=upper,pattern=0]");
        p.at(-1, 2, 2, fixture("office_fixture", Tile.OFF_CLOCK));
        p.ceiling(4, -3, 3, -1, 3, () -> "relicforge:backrooms_ceiling[tile=" + p.pick("plain", "plain", "stained", "missing") + "]");
        p.at(0, 4, 1, "relicforge:fluorescent_panel[facing=down,flickers=true,lit=true,pattern=0]");
        p.at(-2, 1, 2, fixture("lobby_furniture", Tile.OFU_COOLER));
    }

    /** A deck's corner: painted concrete, a hazard-striped column, a wheel stop, a sodium lamp, and the exit sign. */
    private static void parkade(Pen p) {
        p.floor(() -> "relicforge:parkade_floor[variant=" + p.pick("0", "0", "0", "1", "4") + "]", 4);
        for (int y = 1; y <= 4; y++) {
            p.at(-2, y, 2, "relicforge:parkade_pillar[variant=" + (y == 1 ? 1 : y == 3 ? 2 + p.r.nextInt(8) : 0) + "]");
            p.at(-1, y, 2, "relicforge:parkade_pillar[variant=" + (y == 1 ? 1 : 0) + "]");
        }
        p.ceiling(5, -4, 2, 0, 4, () -> "relicforge:backrooms_concrete[variant=" + p.pick("0", "1", "2") + "]");
        p.at(0, 4, 2, "relicforge:sodium_lamp[lit=true]");
        p.at(2, 1, 3, fixture("parkade_fixture", Tile.PK_WHEELSTOP));
        p.at(-1, 3, 1, fixture("parkade_fixture", Tile.PK_EXIT));
        p.at(3, 1, 0, fixture("parkade_fixture", Tile.PK_CONE));
        p.at(1, 0, 1, "relicforge:oil_slick");
    }

    /** Sooty brick and a boiler's flank, pipes along the top, a caged lamp, a length of catwalk grate. */
    private static void boilerRooms(Pen p) {
        p.floor(() -> "relicforge:boiler_floor[variant=" + p.pick("0", "1", "1", "2") + "]", 4);
        p.wallX(3, -3, 3, 4, y -> "relicforge:boiler_brick[variant=" + p.pick("0", "1", "2") + "]");
        for (int dx = -3; dx <= 3; dx++) p.at(dx, 4, 2, "relicforge:wall_pipes[facing=@N]");
        p.at(1, 2, 2, "relicforge:caged_lamp[facing=@N,lit=true]");
        p.at(-2, 1, 2, "relicforge:boiler[facing=@N,part=0]");
        p.at(-2, 2, 2, "relicforge:boiler[facing=@N,part=1]");
        p.at(2, 1, 2, "relicforge:valve_wheel[facing=@N]");
        for (int dz = -1; dz <= 1; dz++) p.at(3, 0, dz, "relicforge:catwalk_grate[waterlogged=false]");
        p.at(-1, 1, 1, "relicforge:steam_vent");
    }

    /** Chlorine tile and a square of still water lit from under, a lifeguard chair, a pendant lamp. */
    private static void poolRooms(Pen p) {
        p.floor(() -> "relicforge:pool_tile[variant=" + p.pick("0", "0", "1") + "]", 4);
        for (int dx = -3; dx <= -1; dx++) {
            for (int dz = 0; dz <= 3; dz++) {
                p.at(dx, 0, dz, "minecraft:water");
                p.at(dx, -1, dz, dx == -2 && dz == 2 ? "relicforge:pool_light[lit=true]" : "relicforge:pool_tile[variant=0]");
            }
        }
        p.wallX(4, -3, 3, 3, y -> "relicforge:pool_tile[variant=" + (y == 3 ? 2 : 0) + "]");
        p.at(2, 1, 2, fixture("pool_fixture", Tile.POOL_CHAIR));
        p.at(2, 2, 2, fixture("pool_fixture", Tile.POOL_CHAIR_TOP));
        p.at(-2, 4, 1, fixture("pool_fixture", Tile.POOL_PENDANT));
        p.at(1, 1, 3, "relicforge:wet_tile");
    }

    /** Terrazzo, a dark shopfront with its shutter half down, a bench, a plastic palm, a wet-floor sign. */
    private static void mall(Pen p) {
        p.floor(() -> "relicforge:mall_tile[variant=" + p.pick("0", "0", "1", "2") + "]", 4);
        p.wallX(3, -3, 3, 4, y -> y == 4 ? "relicforge:mall_wall[variant=" + p.r.nextInt(4) + "]"
                : y == 3 ? "relicforge:shop_shutter[variant=0]" : "relicforge:storefront[variant=" + p.r.nextInt(3) + "]");
        p.at(-2, 1, 1, fixture("mall_decor", Tile.DECOR_BENCH));
        p.at(2, 1, 2, fixture("mall_decor", Tile.DECOR_PALM));
        p.at(2, 2, 2, fixture("mall_decor", Tile.DECOR_PALM_TOP));
        p.at(1, 1, -1, fixture("mall_decor", Tile.DECOR_WET_FLOOR));
        p.at(-1, 1, 2, fixture("mall_fixture", Tile.FIX_MANNEQUIN));
        p.at(-1, 2, 2, fixture("mall_fixture", Tile.FIX_MANNEQUIN_TOP));
    }

    /** Burgundy carpet, a papered corner with a lit sconce, a settee, a luggage trolley, a chandelier overhead. */
    private static void hotel(Pen p) {
        p.floor(() -> "relicforge:hotel_carpet[variant=" + p.pick("0", "0", "1") + "]", 4);
        p.wallX(3, -3, 3, 4, y -> "relicforge:hotel_wall[variant=" + (y == 1 ? 1 : 0) + "]");
        p.wallZ(3, -1, 2, 4, y -> "relicforge:hotel_wall[variant=" + (y == 1 ? 1 : 0) + "]");
        p.at(-1, 3, 2, "relicforge:hotel_sconce[facing=@N,lit=true]");
        p.at(-2, 1, 2, fixture("hotel_fixture", Tile.LOBBY_SETTEE));
        p.at(2, 1, 1, fixture("hotel_fixture", Tile.LOBBY_LUGGAGE));
        p.ceiling(5, -3, 3, 0, 3, () -> "relicforge:hotel_ceiling[variant=0]");
        p.at(0, 4, 1, "relicforge:chandelier[lit=true]");
    }

    /** Linoleum, a run of lockers, a chalkboard on a cream wall, a desk left out in the open. */
    private static void school(Pen p) {
        p.floor(() -> "relicforge:linoleum[variant=" + p.pick("0", "0", "2", "3") + "]", 4);
        p.wallX(3, -3, 3, 4, y -> "relicforge:school_wall[variant=" + (y <= 1 ? 1 : 0) + "]");
        for (int dx = -3; dx <= -1; dx++) p.at(dx, 1, 2, "relicforge:locker[facing=@N,variant=" + p.r.nextInt(4) + "]");
        p.at(1, 2, 2, "relicforge:chalkboard[facing=@N,variant=1]");
        p.at(2, 2, 2, "relicforge:chalkboard[facing=@N,variant=1]");
        p.at(2, 1, 0, fixture("school_fixture", Tile.SCH_DESK));
        p.at(-2, 3, 2, fixture("school_fixture", Tile.SCH_CLOCK));
    }

    /** Parquet, a run of stacks, a reading lamp lit on a table, a pile of books in the way. */
    private static void library(Pen p) {
        p.floor(() -> "relicforge:library_floor[variant=" + p.pick("0", "0", "1") + "]", 4);
        p.wallX(3, -3, 3, 4, y -> "relicforge:library_bookshelf[variant=" + p.r.nextInt(4) + "]");
        p.wallZ(-3, 0, 2, 3, y -> "relicforge:library_bookshelf[variant=" + p.r.nextInt(4) + "]");
        p.at(2, 1, 1, fixture("library_fixture", Tile.LIB_TABLE));
        p.at(2, 2, 1, "relicforge:reading_lamp[lit=true]");
        p.at(1, 1, 1, fixture("library_fixture", Tile.LIB_CHAIR));
        p.at(-1, 1, 1, fixture("library_fixture", Tile.LIB_PILE));
        p.at(-2, 1, 2, fixture("library_fixture", Tile.LIB_LADDER));
    }

    /**
     * Wet black stone, moss and standing black cable, and under the island a hanging globe of the Abyss's water with
     * something in it: a bare bulb still lit, and a gunwale's planking turning in the dark.
     */
    private static void abyss(Pen p) {
        p.floor(() -> p.pick("minecraft:mud", "minecraft:deepslate", "minecraft:deepslate", "minecraft:moss_block"), 4);
        // black cables standing up out of the floor, a bare bulb on one
        for (int dx = -3; dx <= 3; dx += 2) {
            if (p.r.nextDouble() < 0.35) continue;
            int h = 2 + p.r.nextInt(3);
            for (int y = 1; y <= h; y++) p.at(dx, y, 3, "relicforge:abyss_prop[variant=" + Tile.PROP_CABLE + ",waterlogged=false]");
            if (dx == -1) p.at(dx, h + 1, 3, "relicforge:abyss_prop[variant=" + Tile.PROP_BULB_DEAD + ",waterlogged=false]");
        }
        for (int dx = -3; dx <= 3; dx++) for (int dz = 0; dz <= 2; dz++) if (p.r.nextDouble() < 0.3) p.at(dx, 1, dz, "minecraft:moss_carpet");
        p.at(2, 1, -1, "relicforge:abyss_prop[variant=" + Tile.PROP_BUOY_RED + ",waterlogged=false]");
        p.at(2, 2, -1, "relicforge:abyss_prop[variant=" + Tile.PROP_BUOY_WHITE + ",waterlogged=false]");
        // the globe, hung on a chain under the island's belly
        int belly = -(p.depth + 4);
        for (int y = belly + 1; y <= -1; y++) p.at(0, y, 1, "minecraft:chain[axis=y]");
        int c = belly - 5;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > 4.3) continue;
                    p.at(dx, c + dy, 1 + dz, d > 3.4 ? "minecraft:glass" : "minecraft:water");
                }
            }
        }
        p.at(0, c + 4, 1, "minecraft:glass");
        p.at(0, c, 1, "relicforge:abyss_prop[variant=" + Tile.PROP_BULB + ",waterlogged=true]");
        p.at(1, c - 2, 2, "relicforge:abyss_prop[variant=" + Tile.PROP_GUNWALE + ",waterlogged=true]");
        p.at(-1, c - 3, 0, "minecraft:sea_pickle[pickles=3,waterlogged=true]");
    }

    /** Ribbed plating and lattice caging a Breach Gate: the Annex's Seam is sealed; only a Breach Key opens it. */
    private static void annex(Pen p) {
        p.floor(() -> "relicforge:blight_plating", 4);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -4; dz <= 0; dz++) {
                boolean post = Math.abs(dx) == 2 && (dz == -4 || dz == 0 || dz == -2);
                if (post) for (int y = 1; y <= 4; y++) p.at(dx, y, dz, "relicforge:blight_lattice[half=false]");
                if (Math.abs(dx) <= 2 && (dz == -4 || dz == 0)) p.at(dx, 4, dz, "relicforge:blight_lattice[half=true]");
            }
        }
        for (int dx = -2; dx <= 2; dx++) for (int dz = -3; dz <= -1; dz++) if (Math.abs(dx) == 2) p.at(dx, 4, dz, "relicforge:blight_lattice[half=true]");
        p.at(0, 0, -2, "relicforge:breach_gate[open=false]");
        p.at(-1, 0, 2, "relicforge:blight_conduit[lit=true]");
        p.at(1, 0, 2, "relicforge:blight_conduit[lit=true]");
        for (int y = 1; y <= 3; y++) p.at(0, y, 3, "relicforge:blight_lattice[half=false]");
    }
}
