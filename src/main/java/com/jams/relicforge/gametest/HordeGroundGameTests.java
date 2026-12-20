package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.command.HordeProbeCommand;
import com.jams.relicforge.core.horde.CityField;
import com.jams.relicforge.core.horde.FarFigures;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.horde.StreetHeight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Where the Bloom's crowd stands on a real level (R1, Jams 2026-12-19): bodies on slabs, carpet and stairs stand on
 * their tops (they walked a block up, hovering half a block over slabs); far figures a player walks up to become walking
 * bodies on their own spots (they vanished); a platform in the sky over a counted cell gets no figures (frozen figures
 * at Y300 stood on a test yard's floor left in the sky). Each in its own batch: the horde is one per level.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class HordeGroundGameTests {
    private HordeGroundGameTests() {}

    /** Strips across the bodies' way, 6 wide each: bottom slabs, top slabs, carpet, stairs; the player past them. */
    @GameTest(template = "testbench_empty", timeoutTicks = 400, batch = "horde_ground_slabs")
    public static void bodiesStandOnSlabsCarpetAndStairs(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        // In open sky (y 230, clear of the walk-up tests' plots at 200): on the test server's own level the plot was
        // sometimes under the world's terrain, and a block falling into the cleared space stood bodies a block high.
        BlockPos plot = t.absolutePos(new BlockPos(0, 1, 0));
        BlockPos o = new BlockPos(plot.getX() - 16, Math.min(230, level.getMaxBuildHeight() - 16), plot.getZ() - 16);
        for (int x = 0; x < 44; x++)
            for (int z = 0; z < 32; z++) {
                level.setBlock(o.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
                for (int y = 0; y < 10; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
        BlockState bottom = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM),
                top = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP),
                carpet = Blocks.WHITE_CARPET.defaultBlockState(),
                stairs = Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        BlockState[] strip = {bottom, top, carpet, stairs};
        // Feet height over the plot floor on each strip: half a block, a block, carpet (not solid: the floor, within 1/16), a block.
        double[] feet = {0.5, 1, 0, 1};
        for (int s = 0; s < 4; s++)
            for (int x = 4 + s * 8; x < 10 + s * 8; x++)
                for (int z = 0; z < 32; z++) level.setBlock(o.offset(x, 0, z), strip[s], 2);
        ServerPlayer p = MockPlayers.inLevel(t);
        p.teleportTo(level, o.getX() + 41.5, o.getY(), o.getZ() + 16.5, 0, 0);
        HordeService.Instance in = HordeService.start(level, o.getY() - 3, o.getY() + 8,
                new AABB(o.getX() - 2, o.getY() - 3, o.getZ() - 2, o.getX() + 46, o.getY() + 8, o.getZ() + 34));
        // Night, whatever the test server's clock says (it runs unthrottled, so a run can cross dusk): by day most bodies
        // shamble at half speed and too few would cross the strips in 300 ticks.
        in.alwaysNight = true;
        Runnable cleanup = () -> {
            HordeService.stop(level);
            level.getServer().getPlayerList().remove(p);
        };
        Horde h = in.director.horde;
        for (int cx = o.getX() >> 4; cx <= (o.getX() + 43) >> 4; cx++)
            for (int cz = o.getZ() >> 4; cz <= (o.getZ() + 31) >> 4; cz++) in.director.nav.build(cx, cz);
        for (int k = 0; k < 12; k++) {
            int id = h.add(o.getX() + 1.5f, o.getY(), o.getZ() + 4.5f + 2 * k, 0x1000L + k, in.director.tune.health);
            if (id < 0) { cleanup.run(); throw fail("no nav for agent " + k); }
            h.setState(id, Horde.CHASE);
        }
        int[] checked = new int[4];
        double[] worst = new double[4];
        it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap lastY = new it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap();
        t.onEachTick(guard(cleanup, () -> {
            var nav = in.director.nav;
            for (int i = 0; i < h.size(); i++) {
                // A body on a pile (bodies bunched on one spot heap up, by design) stands higher.
                float was = lastY.containsKey(h.id(i)) ? lastY.get(h.id(i)) : Float.NaN;
                lastY.put(h.id(i), h.y(i));
                // Only bodies standing (not rising onto or settling off a step or a slumping heap this tick).
                if (!h.valid(i) || nav.pile(h.node(i)) > 0.01f || !(Math.abs(h.y(i) - was) < 1e-3)) continue;
                double lx = h.x(i) - o.getX();
                for (int s = 0; s < 4; s++) {
                    // Well inside the strip (the body eases between heights at its edges).
                    if (lx < 6.3 + s * 8 || lx > 7.7 + s * 8) continue;
                    double off = Math.abs(h.y(i) - (o.getY() + feet[s]));
                    worst[s] = Math.max(worst[s], off);
                    checked[s]++;
                    if (off > 1 / 16.0 + 1e-3)
                        throw fail("a body on " + strip[s].getBlock().getName().getString() + " stands at " + h.y(i)
                                + ", " + off + " off its top " + (o.getY() + feet[s]));
                }
            }
        }));
        t.runAfterDelay(300, guard(cleanup, () -> {
            for (int s = 0; s < 4; s++)
                if (checked[s] < 5) throw fail("too few bodies crossed strip " + s + ": " + checked[s] + " (crowd went where?)");
            cleanup.run();
            t.succeed();
        }));
    }

    /**
     * A player walks in from 120 blocks (6 blocks a second) on a counted cell at night. Every figure the cell stops
     * drawing has a walking body within 1.5 blocks of where it stood, and no figure is still drawn within 40 blocks of
     * the player. The server's figure spots are the ones a client reads (the same street heights in the same band).
     */
    @GameTest(template = "testbench_empty", timeoutTicks = 2400, batch = "horde_ground_figures")
    public static void figuresYouWalkUpToBecomeBodies(GameTestHelper t) {
        walkUp(t, false);
    }

    /**
     * As above with a deck 6 blocks over half the counted cell (Jams's playtest 2026-12-19: figures under a canopy never
     * became bodies; read alone, a column under it gave the deck's top as its street). Every spot is on the street, some
     * under the deck, server and client agree, and every figure steps out on its spot.
     */
    @GameTest(template = "testbench_empty", timeoutTicks = 2400, batch = "horde_ground_roof")
    public static void figuresUnderARoofBecomeBodies(GameTestHelper t) {
        walkUp(t, true);
    }

    private static void walkUp(GameTestHelper t, boolean roof) {
        ServerLevel level = t.getLevel();
        // Built in open sky over the plot (y 200), out of every other test's way and above the world's terrain: the test
        // server's plot is sometimes under it (heightmap 63 over a plot at -60), where falling blocks and fluids from
        // the cut-open stone changed the street during the run ("server and client read different figure spots").
        BlockPos plot = t.absolutePos(new BlockPos(0, 1, 0));
        BlockPos o = new BlockPos(plot.getX() - 16, Math.min(200, level.getMaxBuildHeight() - 24), plot.getZ() - 16);
        int x0 = Math.floorDiv(o.getX(), 32) * 32 - 32, z0 = Math.floorDiv(o.getZ(), 32) * 32;
        java.util.List<long[]> forced = new java.util.ArrayList<>();
        for (int cx = x0 >> 4; cx <= (x0 + 175) >> 4; cx++)
            for (int cz = (z0 - 8) >> 4; cz <= (z0 + 39) >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                forced.add(new long[]{cx, cz});
            }
        for (int x = x0; x < x0 + 176; x++)
            for (int z = z0 - 8; z < z0 + 40; z++) {
                level.setBlock(new BlockPos(x, o.getY() - 1, z), Blocks.STONE.defaultBlockState(), 2);
                // The air over it up past the band: the test server's plot is sometimes under the world's terrain
                // (heightmap 63 over a floor at -12 in run 50578822277), and then the floor was inside stone with no
                // stand anywhere ("server and client never read the same figure spots (server 0, client 0)").
                for (int y = o.getY(); y <= o.getY() + 10; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
        if (roof)
            for (int x = x0 + 128; x < x0 + 160; x++)
                for (int z = z0; z < z0 + 16; z++) level.setBlock(new BlockPos(x, o.getY() + 5, z), Blocks.STONE.defaultBlockState(), 2);
        ServerPlayer p = MockPlayers.inLevel(t);
        double[] px = {x0 + 2.5};
        double pz = z0 + 16.5;
        p.teleportTo(level, px[0], o.getY(), pz, 0, 0);
        HordeService.Instance in = HordeService.start(level, o.getY() - 3, o.getY() + 8,
                new AABB(x0 - 2, o.getY() - 3, z0 - 10, x0 + 178, o.getY() + 8, z0 + 42));
        in.alwaysNight = true;
        long cell = CityField.key((x0 + 128) / 32, z0 / 32);   // x0 + 128 .. x0 + 159: 112-157 blocks from the start
        // Only the one cell: the count's night drift between cells (a few bodies every 5 s, far off) is by design.
        in.city().addCell((x0 + 128) / 32, z0 / 32, 0);
        in.city().add(cell, 30);
        Runnable cleanup = () -> {
            HordeService.stop(level);
            level.getServer().getPlayerList().remove(p);
            for (long[] c : forced) level.setChunkForced((int) c[0], (int) c[1], false);
        };
        Horde h = in.director.horde;
        int[] lastShown = {-1};
        double[][][] lastAt = {new double[0][]};
        int[] stepped = {0}, waited = {0}, walked = {0}, near = new int[64];
        String[] diag = {""};
        t.onEachTick(guard(cleanup, () -> {
            boolean night = in.director.nightNow();
            int[] spots = in.director.figureSpots(cell);
            // The client's own read of the spots (StreetHeight within the band the far packet carries).
            boolean[] whole = {true};
            int[] client = FarFigures.spots(cell, (x, z, top) -> StreetHeight.at(level, x, z, in.terrainMinY(), in.terrainMaxY(), top), whole);
            boolean same = whole[0] && spots.length > 0 && java.util.Arrays.equals(spots, client);
            if (lastShown[0] < 0) {
                // The forced chunks finish loading first; until then the player waits (a part-read cell is read again
                // every 20 ticks). Chunk loading runs on wall time and the test server ticks unthrottled (and is busiest
                // when this batch runs first, beside 28 others): 100 ticks was ~1.5 s, too short on a loaded runner.
                if (!same && ++waited[0] < 1200) return;
                if (!same) throw fail("server and client never read the same figure spots (server " + spots.length / 3
                        + ", client " + client.length / 3 + ", client whole " + whole[0] + "; at the cell: " + column(level, x0 + 140, z0 + 10, o.getY() - 1)
                        + ", band " + in.terrainMinY() + ".." + in.terrainMaxY() + ", street " + StreetHeight.at(level, x0 + 140, z0 + 10,
                        in.terrainMinY(), in.terrainMaxY()) + ")");
                if (roof) {
                    int under = 0;
                    for (int i = 0; i < spots.length; i += 3) {
                        if (spots[i + 1] != o.getY()) throw fail("a figure spot at " + spots[i] + "," + spots[i + 2]
                                + " stands at " + spots[i + 1] + ", not on the street at " + o.getY());
                        if (spots[i + 2] < z0 + 16) under++;
                    }
                    if (under == 0) throw fail("no figure spot under the deck");
                }
            } else if (whole[0] && !same) throw fail("server and client read different figure spots");
            int shown = FarFigures.shown(in.city().count(cell), night);
            if (lastShown[0] >= 0)
                for (int f = shown; f < lastShown[0]; f++) {
                    double[] a = lastAt[0][f];
                    // Nearer than clients draw figures (FarCrowd.INNER 24): nobody saw it, its body may come out anywhere out of sight.
                    if (Math.hypot(a[0] - px[0], a[2] - pz) < 24) continue;
                    // Its body: the kind the cell's figures are drawn as (the stamp the far packet carries) over its dress.
                    long want = FarFigures.rawSeed(FarFigures.hash(cell, f)) | (long) (in.cellStamp(cell) & 0xFFFF) << 48;
                    double best = 99, mine = 99;
                    long bestSeed = 0;
                    for (int i = 0; i < h.size(); i++) {
                        double d = Math.hypot(h.x(i) - a[0], h.z(i) - a[2]);
                        if (d < best) { best = d; bestSeed = h.seed(i); }
                        if (h.seed(i) == want) mine = Math.min(mine, d);
                    }
                    // On the stand nearest its spot: its own column's stand is within 0.71, but a spot over a block with no
                    // stand (a wall top, a kerb edge) takes the nearest within two columns (up to ~2.9), plus a tick of walking.
                    if (mine > 3.0) {
                        double[] now = FarFigures.place(cell, f, spots, night, in.director.figureClock());
                        throw fail("figure " + f + " went " + (int) Math.hypot(a[0] - px[0], a[2] - pz) + " blocks off with no body of"
                                + " its kind on its spot (its own " + mine + ", nearest any " + best + "; shown " + lastShown[0] + " -> "
                                + shown + ", night " + night + ", at " + a[0] + "," + a[2] + " now " + (now == null ? "-" : now[0] + "," + now[2])
                                + "; wanted seed " + Long.toHexString(want) + ", nearest's " + Long.toHexString(bestSeed)
                                + "; director before " + diag[0] + " now " + diag(in, cell) + ")");
                    }
                    stepped[0]++;
                }
            double[][] at = new double[shown][];
            long time = in.director.figureClock();
            for (int f = 0; f < shown; f++) {
                at[f] = FarFigures.place(cell, f, spots, night, time);
                if (at[f] == null) throw fail("figure " + f + " has no spot");
                double d = Math.hypot(at[f][0] - px[0], at[f][2] - pz);
                // Drawn (24+) within 40 blocks: figurePass (every 5 ticks, 16-72 blocks) must take it within 10 ticks. A figure
                // that has just come back (a body folded into the count) gets the same 10 ticks.
                near[f] = d < 40 && d >= 24 ? near[f] + 1 : 0;
                if (near[f] > 10) throw fail("figure " + f + " still drawn " + (int) d + " blocks from the player (shown "
                        + lastShown[0] + " -> " + shown + "; no stand " + in.director.figureNoStand + ", nav built "
                        + in.director.figureNavBuilds + ", near out " + in.director.figureNearOut + ")");
            }
            for (int f = shown; f < near.length; f++) near[f] = 0;
            diag[0] = diag(in, cell);
            lastShown[0] = shown;
            lastAt[0] = at;
            // The player walks east (~500 ticks), then 100 more; counted from the first matching read, not the test's start.
            if (px[0] < x0 + 150) {
                px[0] += 0.3;
                p.teleportTo(level, px[0], o.getY(), pz, -90, 0);
            }
            if (++walked[0] == 600) {
                if (stepped[0] < 20) throw fail("only " + stepped[0] + " of 30 figures stepped out");
                cleanup.run();
                t.succeed();
            }
        }));
    }

    /** A column, for a failure message: the floor block, the motion heightmap, the chunk's state. */
    private static String column(ServerLevel level, int x, int z, int floorY) {
        return "floor y " + floorY + " " + level.getBlockState(new BlockPos(x, floorY, z)).getBlock().getName().getString()
                + ", heightmap " + level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z)
                + ", chunk loaded " + level.hasChunk(x >> 4, z >> 4) + ", build " + level.getMinBuildHeight() + ".." + level.getMaxBuildHeight();
    }

    /** What the director did, for a failure message: counts and its counters. */
    private static String diag(HordeService.Instance in, long cell) {
        var d = in.director;
        return "[count " + in.city().count(cell) + ", agents " + d.horde.size() + ", made " + d.materializedTotal + ", handoffs "
                + d.figureHandoffs + ", near out " + d.figureNearOut + ", no stand " + d.figureNoStand + ", marching " + d.marching()
                + ", marches " + d.marches().size() + ", promoted " + d.promotedTotal + ", folded " + d.foldedTotal + "]";
    }

    /**
     * Y300 repro: a slab platform 200 blocks over a counted cell (as a test yard laid while flying is left). The nav
     * band is the street's; no far figure may stand on the platform, every one stands on the street. The probe command
     * finds a figure on the line to it.
     */
    @GameTest(template = "testbench_empty", timeoutTicks = 100, batch = "horde_ground_sky")
    public static void aPlatformInTheSkyGetsNoFigures(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        BlockPos o = t.absolutePos(new BlockPos(0, 1, 0)).offset(-16, 0, -16);
        int x0 = Math.floorDiv(o.getX(), 32) * 32, z0 = Math.floorDiv(o.getZ(), 32) * 32;
        int sky = Math.min(o.getY() + 200, level.getMaxBuildHeight() - 4);
        BlockState slab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        for (int x = x0; x < x0 + 32; x++)
            for (int z = z0; z < z0 + 32; z++) {
                level.setBlock(new BlockPos(x, o.getY() - 1, z), Blocks.STONE.defaultBlockState(), 2);
                for (int y = 0; y < 4; y++) level.setBlock(new BlockPos(x, o.getY() + y, z), Blocks.AIR.defaultBlockState(), 2);
                level.setBlock(new BlockPos(x, sky, z), slab, 2);
            }
        HordeService.Instance in = HordeService.start(level, o.getY() - 3, o.getY() + 8,
                new AABB(x0 - 2, o.getY() - 3, z0 - 2, x0 + 34, o.getY() + 8, z0 + 34));
        Runnable cleanup = () -> {
            HordeService.stop(level);
            for (int x = x0; x < x0 + 32; x++)
                for (int z = z0; z < z0 + 32; z++) level.setBlock(new BlockPos(x, sky, z), Blocks.AIR.defaultBlockState(), 2);
        };
        try {
            in.alwaysNight = true;
            long cell = CityField.key(x0 / 32, z0 / 32);
            in.city().addCell(x0 / 32, z0 / 32, 0);
            in.city().add(cell, 30);
            int[] spots = in.director.figureSpots(cell);
            if (spots.length == 0) throw fail("no street spots read under the platform");
            for (int i = 0; i < spots.length; i += 3)
                if (spots[i + 1] != o.getY()) throw fail("a figure spot at y " + spots[i + 1] + ", not on the street at " + o.getY());
            // The probe, looking along the street at a figure from 20 blocks.
            double[] f = FarFigures.place(cell, 0, spots, in.director.nightNow(), in.director.figureClock());
            Vec3 eye = new Vec3(f[0] - 20, f[1] + 1, f[2]);
            List<String> lines = HordeProbeCommand.lines(level, in, eye, new Vec3(1, 0, 0), null);
            if (lines.stream().noneMatch(s -> s.startsWith("Far figure"))) throw fail("the probe saw no figure: " + lines);
        } catch (RuntimeException e) {
            cleanup.run();
            throw e;
        }
        cleanup.run();
        t.succeed();
    }

    private static GameTestAssertException fail(String m) {
        return new GameTestAssertException(m);
    }

    private static Runnable guard(Runnable cleanup, Runnable step) {
        return () -> {
            try {
                step.run();
            } catch (RuntimeException e) {
                cleanup.run();
                throw e;
            }
        };
    }
}
