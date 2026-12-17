package com.jams.relicforge.core.site;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Overworld sites (create-tier plan 06, 2026-11-15; audit question 4 A): small ruins that teach by being looked at, with
 * no text. Phase A is the Abandoned Smithy: a stone and timber smithy whose stations stand as a working smithy's do, in a
 * closed room on a stone floor, until one roof corner and half a side wall fell in. Mend the wall and it works again.
 *
 * <p>Each site is built intact first ({@link #smithyIntact}) and then ruined by a pure function of the fallen corner and a
 * seed ({@link #ruin}): blocks come down only near that corner, lie under the gap as slabs and stairs, and moss creeps in
 * from that side. Deterministic from the variant number. {@code tools/sites} writes each variant's template.
 */
public final class SitePlans {
    private SitePlans() {}

    /** How many Abandoned Smithy templates there are. */
    public static final int SMITHY_VARIANTS = 3;
    /** The block entity tag that has a shelf set out a stranger's half-finished job when the site loads (T5). */
    public static final String SITE_JOB = "SiteJob";
    /** The barrel's loot table. */
    public static final String SMITHY_LOOT = "relicforge:chests/site_smithy";

    // The smithy in its own frame ("house" coordinates): walls on x 0..W and z 0..D, the front (door) on z 0, the floor on
    // y 1 over a cobblestone foundation on y 0 (the layer the jigsaw sinks into the ground). The template adds two blocks
    // all round, for the roof's overhang and the rubble under it, so a house block at (x, z) is the template's (x + 2, z + 2).
    static final int W = 10, D = 8, FLOOR = 1, BEAM = 4, RIDGE = 9, CHIMNEY_TOP = 12, DOOR_X = 5, CHIMNEY_X = 5, OFF = 2;
    /** The template's size: 15 across, 13 tall (the chimney), 13 deep. */
    public static final int SIZE_X = W + 1 + 2 * OFF, SIZE_Y = CHIMNEY_TOP + 1, SIZE_Z = D + 1 + 2 * OFF;

    /** The fallen corner, as the two wall lines that meet there (house coordinates: x 0 or W, z 0 or D). */
    public record Corner(int x0, int z0) {
        /** How far in from the fallen side wall (0 on it, -1 under the overhang outside it). */
        int dx(int hx) {
            return x0 == 0 ? hx : W - hx;
        }

        /** How far in from the fallen front or back wall. */
        int dz(int hz) {
            return z0 == 0 ? hz : D - hz;
        }

        /** The other side's interior column (the dry side). */
        int dryX() {
            return x0 == 0 ? W - 1 : 1;
        }
    }

    /** Which corner fell in variant {@code v}: front left, back right, front right. */
    public static Corner smithyCorner(int v) {
        return switch (Math.floorMod(v, SMITHY_VARIANTS)) {
            case 0 -> new Corner(0, 0);
            case 1 -> new Corner(W, D);
            default -> new Corner(W, 0);
        };
    }

    /** Variant 1 keeps a shelf where the others keep a Quench Trough. */
    public static boolean smithyShelf(int v) {
        return Math.floorMod(v, SMITHY_VARIANTS) == 1;
    }

    /** Variants 1 and 2 are brick between the timbers; variant 0 is cobblestone. */
    public static boolean smithyBrick(int v) {
        return Math.floorMod(v, SMITHY_VARIANTS) != 0;
    }

    /** The template's name: {@code sites/abandoned_smithy_<v>}. */
    public static String smithyName(int v) {
        return "abandoned_smithy_" + Math.floorMod(v, SMITHY_VARIANTS);
    }

    /** The Abandoned Smithy as it is found. */
    public static SitePlan smithy(int v) {
        return ruin(smithyIntact(v), smithyCorner(v), 0x5A17_1150_0000L + Math.floorMod(v, SMITHY_VARIANTS));
    }

    /** The template position of a house block. */
    static int tx(int hx) {
        return hx + OFF;
    }

    static int tz(int hz) {
        return hz + OFF;
    }

    /** The roof's height over house row {@code hz}: eaves on 4 outside the walls, a step a row up to the ridge on 9. */
    static int roofY(int hz) {
        return 5 + Math.min(hz, D - hz);
    }

    /** Timber posts: the corners and every three or four blocks, so the infill runs are 2, 3, 2 across and 3, 3 deep. */
    static boolean post(int hx, int hz) {
        boolean xWall = hz == 0 || hz == D, zWall = hx == 0 || hx == W;
        if (xWall && (hx == 0 || hx == 3 || hx == 7 || hx == W)) return true;
        return zWall && (hz == 0 || hz == 4 || hz == D);
    }

    static boolean wallLine(int hx, int hz) {
        return hx >= 0 && hx <= W && hz >= 0 && hz <= D && (hx == 0 || hx == W || hz == 0 || hz == D);
    }

    /** The smithy whole: a valid workshop room by the mod's own rule (SitePlanTest). */
    public static SitePlan smithyIntact(int v) {
        SitePlan p = new SitePlan(smithyName(v) + "_intact", SIZE_X, SIZE_Y, SIZE_Z);
        Corner c = smithyCorner(v);
        String infill = smithyBrick(v) ? "bricks" : "cobblestone";
        // The air inside first, so the land and anything grown there is cleared; everything else is set over it.
        for (int hx = 1; hx < W; hx++) for (int hz = 1; hz < D; hz++)
            for (int y = FLOOR + 1; y < roofY(hz); y++) h(p, hx, y, hz, "air");
        // Foundation and floor: the floor is one stone edge to edge (it is the footing).
        for (int hx = 0; hx <= W; hx++) for (int hz = 0; hz <= D; hz++) {
            h(p, hx, 0, hz, "cobblestone");
            if (!wallLine(hx, hz)) h(p, hx, FLOOR, hz, "stone_bricks");
        }
        // Walls: dark oak posts, a stone brick plinth, the infill, a spruce beam on top.
        for (int hx = 0; hx <= W; hx++) for (int hz = 0; hz <= D; hz++) {
            if (!wallLine(hx, hz)) continue;
            for (int y = FLOOR; y <= BEAM; y++) {
                if (post(hx, hz)) h(p, hx, y, hz, "dark_oak_log", "axis", "y");
                else if (y == FLOOR) h(p, hx, y, hz, "stone_bricks");
                else if (y == BEAM) h(p, hx, y, hz, "spruce_log", "axis", hz == 0 || hz == D ? "x" : "z");
                else h(p, hx, y, hz, infill);
            }
        }
        // The door (front, middle) with a step up to it, and a window each side of each side wall.
        h(p, DOOR_X, FLOOR + 1, 0, "air");
        h(p, DOOR_X, FLOOR + 2, 0, "air");
        h(p, DOOR_X, FLOOR, -1, "stone_brick_stairs", "facing", "south", "half", "bottom", "shape", "straight", "waterlogged", "false");
        for (int hx : new int[]{0, W}) for (int hz : new int[]{2, D - 2}) h(p, hx, FLOOR + 2, hz, "air");
        // The gable ends, spruce boards up under the roof.
        for (int hx : new int[]{0, W}) for (int hz = 1; hz < D; hz++)
            for (int y = BEAM + 1; y < roofY(hz); y++) h(p, hx, y, hz, "spruce_planks");
        // The roof: spruce stairs a row a step, a slab ridge, an overhang of one all round.
        for (int hz = -1; hz <= D + 1; hz++) for (int hx = -1; hx <= W + 1; hx++) {
            int y = roofY(hz);
            if (hz == D / 2) h(p, hx, y, hz, "spruce_slab", "type", "bottom", "waterlogged", "false");
            else h(p, hx, y, hz, "spruce_stairs", "facing", hz < D / 2 ? "south" : "north", "half", "bottom", "shape", "straight",
                    "waterlogged", "false");
        }
        // The chimney: a brick breast in the back wall, a hood over the forge, the stack four rows above the roof line.
        for (int y = FLOOR; y <= CHIMNEY_TOP; y++) h(p, CHIMNEY_X, y, D, "bricks");
        for (int y = FLOOR + 1; y <= BEAM; y++) {
            h(p, CHIMNEY_X - 1, y, D, "bricks");
            h(p, CHIMNEY_X + 1, y, D, "bricks");
        }
        for (int hx = CHIMNEY_X - 1; hx <= CHIMNEY_X + 1; hx++) h(p, hx, BEAM, D - 1, "bricks");
        // The stations as a working smithy keeps them: the Reheating Forge under its hood, the Forge Anvil and its bed in
        // front of it, the hammer rack on the back wall and the trough (or a shelf) on the dry side, a barrel in the dry corner.
        int dryX = c.dryX();
        String dryFacing = dryX > W / 2 ? "west" : "east";
        rf(p, CHIMNEY_X, FLOOR + 1, D - 1, "bellows_furnace", "facing", "north", "tier", "crude");
        rf(p, CHIMNEY_X, FLOOR + 1, D / 2, "forge_anvil", "facing", "north", "tier", "crude");
        rf(p, CHIMNEY_X - 1, FLOOR + 1, D / 2, "anvil_bed", "facing", "north");
        rf(p, dryX > W / 2 ? CHIMNEY_X + 2 : CHIMNEY_X - 2, FLOOR + 1, D - 1, "hammer_rack", "facing", "north");
        if (smithyShelf(v)) rf(p, dryX, FLOOR + 1, D / 2, "forge_shelf", "facing", dryFacing);
        else rf(p, dryX, FLOOR + 1, D / 2, "quench_trough", "facing", dryFacing, "tier", "crude");
        // Workshop guidance T5 (Jams 2026-12-17): a stranger's job left on a shelf beside the anvil, a cold cast with its
        // Traveller (the shelf fills it in when the site loads: workshop.SiteJobs), so the first forging finishes someone's work.
        p.container(tx(CHIMNEY_X + 1), FLOOR + 1, tz(D / 2), "relicforge:forge_shelf",
                Map.of("id", "relicforge:forge_shelf", SITE_JOB, "1"), "facing", "north");
        // Where the missing stations stood: a scorched square where a grinding mill was, a ring of spent candles where a
        // font stood. The route reads off the floor.
        int sx = dryX > W / 2 ? W - 2 : 2;
        h(p, sx, FLOOR, D - 2, "polished_blackstone");
        int fx = dryX > W / 2 ? 7 : 3, fz = 2;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            h(p, fx + d[0], FLOOR + 1, fz + d[1], "white_candle", "candles", "1", "lit", "false", "waterlogged", "false");
        p.container(tx(dryX), FLOOR + 1, tz(c.z0() == 0 ? D - 1 : 1), "minecraft:barrel",
                Map.of("id", "minecraft:barrel", "LootTable", SMITHY_LOOT), "facing", "up", "open", "false");
        // A worn rug of two wools round the anvil: a brown border round a red middle under the anvil, two border tiles worn away.
        SeededRandom wear = new SeededRandom(0x0A06_5EEDL + Math.floorMod(v, SMITHY_VARIANTS));
        List<int[]> border = new ArrayList<>();
        for (int hx = 3; hx <= W - 3; hx++) for (int hz = 3; hz <= D - 3; hz++) {
            if (p.at(tx(hx), FLOOR + 1, tz(hz)) != null && !p.at(tx(hx), FLOOR + 1, tz(hz)).air()) continue;
            boolean edge = hx == 3 || hx == W - 3 || hz == 3 || hz == D - 3;
            h(p, hx, FLOOR + 1, hz, edge ? "brown_carpet" : "red_carpet");
            if (edge) border.add(new int[]{hx, hz});
        }
        for (int i = 0; i < 2 && !border.isEmpty(); i++) {
            int[] at = border.remove(wear.nextInt(border.size()));
            h(p, at[0], FLOOR + 1, at[1], "air");
        }
        return p;
    }

    /** Whether template column {@code (x, z)} is in the collapse region of corner {@code c}: where a ruin may differ. */
    public static boolean inCollapse(Corner c, int x, int z) {
        int dx = c.dx(x - OFF), dz = c.dz(z - OFF);
        return dx >= -OFF && dx <= REACH_X && dz >= -OFF && dz <= REACH_Z;
    }

    /** How far in from the fallen corner the collapse reaches: four columns in, six rows along. */
    static final int REACH_X = 4, REACH_Z = 6;

    /** The roof tears along a diagonal from the corner: a column comes down when it is near enough, a little ragged. */
    private static boolean torn(int dx, int dz, SeededRandom rnd) {
        return dx <= REACH_X && dz <= REACH_Z && dx + 0.75 * dz <= 4.5 + 0.5 * (rnd.nextInt(3) - 1);
    }

    /**
     * The smithy ruined at corner {@code c}: the roof over that corner and half the side wall come down (the wall in a slope,
     * lowest at the corner), the timber and stone lie under the gap as slabs, stairs and a fallen beam, and moss, mossy
     * stone, coarse dirt and podzol creep in from that side. Nothing outside {@link #inCollapse} changes.
     */
    public static SitePlan ruin(SitePlan intact, Corner c, long seed) {
        SitePlan r = intact.copy(intact.name().replace("_intact", ""));
        SeededRandom rnd = new SeededRandom(seed);
        // Which roof columns tore away: decided once a column, so the tear is clean top to bottom.
        java.util.Map<Long, Boolean> tear = new java.util.HashMap<>();
        List<SitePlan.Block> fallen = new ArrayList<>();
        for (SitePlan.Block b : intact.blocks()) {
            if (b.air() || !inCollapse(c, b.x(), b.z())) continue;
            int hx = b.x() - OFF, hz = b.z() - OFF, dx = c.dx(hx), dz = c.dz(hz);
            boolean down = false;
            if (roof(b)) down = tear.computeIfAbsent(((long) hx << 32) ^ (hz & 0xFFFFFFFFL), k -> torn(dx, dz, rnd));
            else if (b.y() > BEAM && (hx == 0 || hx == W)) down = dx == 0 && dz <= 4; // the gable over the fallen half
            else if (b.y() >= FLOOR && b.y() <= BEAM && wallLine(hx, hz)) {
                if (dx == 0 && dz <= 4) down = b.y() > FLOOR + dz * 3 / 4;    // the side wall, in a slope
                else if (dz == 0 && dx <= 3) down = b.y() > FLOOR + dx;       // the front or back wall beside the corner
            }
            if (!down) continue;
            r.set(b.x(), b.y(), b.z(), SitePlan.AIR);
            fallen.add(b);
        }
        // The wall's top beam lies on the ground outside, where it came down.
        for (int dz = 1; dz <= 3; dz++) r.set(tx(c.x0() == 0 ? -2 : W + 2), FLOOR, tz(c.z0() == 0 ? dz : D - dz), "spruce_log", "axis", "z");
        // The rest lies under the gap: on the floor inside, on the ground outside the fallen side wall, spreading out
        // where a spot is already taken.
        for (SitePlan.Block b : fallen) {
            if (!rnd.chance(0.75)) continue;
            int hx = b.x() - OFF, hz = b.z() - OFF;
            int sx = 0, sz = 0; // which way it spreads
            if (c.dx(hx) <= 0) sx = c.x0() == 0 ? -1 : 1;
            else if (c.dz(hz) <= 0) sz = c.z0() == 0 ? -1 : 1;
            if (c.dx(hx) == 0 || c.dz(hz) == 0) {
                // Off a wall line: inward or outward.
                if (rnd.chance(0.45)) {
                    sx = -sx;
                    sz = -sz;
                }
                hx += sx;
                hz += sz;
            }
            if (sx == 0 && sz == 0) sx = rnd.chance(0.5) ? 1 : -1;
            for (int tries = 0; tries < 3; tries++, hx += sx, hz += sz) {
                int lx = tx(hx), lz = tz(hz);
                if (!r.inside(lx, 0, lz) || !inCollapse(c, lx, lz) || wallLine(hx, hz)) break;
                boolean inside = hx > 0 && hx < W && hz > 0 && hz < D;
                int y = inside ? FLOOR + 1 : FLOOR;
                SitePlan.Block there = r.at(lx, y, lz);
                if (there != null && !there.air()) continue;
                rubble(r, lx, y, lz, b, rnd);
                break;
            }
        }
        // Moss creeps in from the fallen side: thickest at the corner, gone by the middle of the room.
        for (SitePlan.Block b : r.blocks()) {
            if (!inCollapse(c, b.x(), b.z())) continue;
            int hx = b.x() - OFF, hz = b.z() - OFF;
            double near = 1 - (Math.max(0, c.dx(hx)) + Math.max(0, c.dz(hz))) / 8.0;
            if (near <= 0) continue;
            String id = b.id();
            boolean floor = b.y() == FLOOR && hx > 0 && hx < W && hz > 0 && hz < D;
            if (floor && c.dx(hx) <= 1 && c.dz(hz) <= 2 && rnd.chance(0.6 * near)) {
                if (rnd.chance(0.5)) r.set(b.x(), b.y(), b.z(), "coarse_dirt");
                else r.set(b.x(), b.y(), b.z(), "podzol", "snowy", "false");
            } else if (id.equals("minecraft:stone_bricks") && rnd.chance(0.55 * near)) {
                r.set(b.x(), b.y(), b.z(), rnd.chance(0.8) ? "mossy_stone_bricks" : "cracked_stone_bricks");
            } else if (id.equals("minecraft:cobblestone") && b.y() > 0 && rnd.chance(0.55 * near)) {
                r.set(b.x(), b.y(), b.z(), "mossy_cobblestone");
            } else if (b.air() && b.y() == FLOOR + 1 && floorUnder(r, b) && rnd.chance(0.35 * near)) {
                r.set(b.x(), b.y(), b.z(), "moss_carpet");
            } else if (id.endsWith("_carpet") && !id.equals("minecraft:moss_carpet") && rnd.chance(0.4 * near)) {
                r.set(b.x(), b.y(), b.z(), "moss_carpet");
            }
        }
        return r;
    }

    private static boolean floorUnder(SitePlan r, SitePlan.Block b) {
        String under = r.id(b.x(), b.y() - 1, b.z());
        return under != null && (under.endsWith("stone_bricks") || under.equals("minecraft:coarse_dirt") || under.equals("minecraft:podzol"));
    }

    private static boolean roof(SitePlan.Block b) {
        return b.y() >= BEAM && (b.id().equals("minecraft:spruce_stairs") || b.id().equals("minecraft:spruce_slab"));
    }

    private static final String[] FACINGS = {"north", "east", "south", "west"};

    /** A fallen block's rubble: what it was made of, broken down to a slab, a stair on its side or a lying beam. */
    private static void rubble(SitePlan r, int x, int y, int z, SitePlan.Block from, SeededRandom rnd) {
        String id = from.id().substring(from.id().indexOf(':') + 1);
        String facing = FACINGS[rnd.nextInt(4)];
        String[] stair = {"facing", facing, "half", "bottom", "shape", "straight", "waterlogged", "false"};
        String[] slab = {"type", "bottom", "waterlogged", "false"};
        switch (id) {
            case "spruce_stairs", "spruce_slab", "spruce_planks" -> {
                if (rnd.chance(0.6)) r.set(x, y, z, "spruce_slab", slab);
                else r.set(x, y, z, "spruce_stairs", stair);
            }
            case "spruce_log", "dark_oak_log" -> {
                if (rnd.chance(0.5)) r.set(x, y, z, id, "axis", rnd.chance(0.5) ? "x" : "z");
                else r.set(x, y, z, id.equals("spruce_log") ? "spruce_slab" : "dark_oak_slab", slab);
            }
            default -> {
                String stem = switch (id) {
                    case "bricks" -> "brick";
                    case "stone_bricks" -> "stone_brick";
                    default -> "cobblestone";
                };
                double roll = rnd.nextDouble();
                if (roll < 0.6) r.set(x, y, z, stem + "_slab", slab);
                else if (roll < 0.9) r.set(x, y, z, stem + "_stairs", stair);
                else r.set(x, y, z, stem.equals("brick") ? "bricks" : "mossy_cobblestone");
            }
        }
    }

    private static void h(SitePlan p, int hx, int y, int hz, String id, String... props) {
        p.set(tx(hx), y, tz(hz), id, props);
    }

    private static void rf(SitePlan p, int hx, int y, int hz, String id, String... props) {
        p.set(tx(hx), y, tz(hz), "relicforge:" + id, props);
    }
}
