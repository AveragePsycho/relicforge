package com.jams.relicforge.withheld;

import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.WaymarkRules;
import com.jams.relicforge.plenum.PlenumRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Waymarks in the world (rf797; {@link WaymarkRules}): round each Vault that stands in open land, four small things that
 * lean its way, put up as their ground loads (for Vaults built before this, too). The Dome Footing: lines made off to
 * the ground that go up to nothing, taller the nearer, each by a stub of fallen rib that rises toward the Footing. The
 * Blind Main: capped standpipes whose elbows point at it. The Unwoven Knot: purpur loom arms on the islands round it,
 * a rod on each pointing in. Nothing is said: they're only odd, and all odd the same way.
 */
public final class Waymarks {
    private Waymarks() {}

    /** Puts one mark up at x, z (any height) leaning along {@code toward}; false if the ground there won't take one. */
    interface Placer {
        boolean place(ServerLevel level, int x, int z, Direction toward, int tier);
    }

    private static final Map<Suite, Placer> PLACERS = new EnumMap<>(Suite.class);

    static {
        PLACERS.put(Suite.RIGGING, Waymarks::line);
        PLACERS.put(Suite.PIPEWORK, Waymarks::standpipe);
        PLACERS.put(Suite.CRADLE, Waymarks::loomArm);
    }

    static final int ALL = (1 << WaymarkRules.COUNT) - 1;

    /** Every built Vault's marks whose ground is loaded and that aren't up yet. */
    static void pass(MinecraftServer server) {
        Withheld d = Withheld.of(server);
        for (Map.Entry<Suite, Withheld.Spot> e : d.vaults.entrySet()) {
            Placer placer = PLACERS.get(e.getKey());
            int done = d.marks.getOrDefault(e.getKey(), 0);
            if (placer == null || done == ALL) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, e.getValue().dim()));
            if (level == null) continue;
            BlockPos door = e.getValue().pos();
            List<WaymarkRules.Mark> marks = WaymarkRules.marks(level.getSeed(), e.getKey().ordinal());
            for (int i = 0; i < marks.size(); i++) {
                if ((done & 1 << i) != 0) continue;
                WaymarkRules.Mark m = marks.get(i);
                int x = door.getX() + m.dx(), z = door.getZ() + m.dz();
                if (!level.hasChunksAt(x - 8, z - 8, x + 8, z + 8)) continue;
                int[] t = m.toward();
                placer.place(level, x, z, Direction.fromDelta(t[0], 0, t[1]), m.tier());
                done |= 1 << i;   // up, or its ground wouldn't take it: either way it isn't tried again
            }
            if (done != d.marks.getOrDefault(e.getKey(), 0)) {
                d.marks.put(e.getKey(), done);
                d.setDirty();
            }
        }
    }

    static boolean put(ServerLevel level, BlockPos p, BlockState s) {
        BlockState was = level.getBlockState(p);
        if (!level.isInWorldBounds(p) || !(was.isAir() || was.canBeReplaced()) || !was.getFluidState().isEmpty()) return false;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
        return true;
    }

    static BlockState brick(ServerLevel level, BlockPos p) {
        int r = Math.floorMod(p.getX() * 31 + p.getY() * 17 + p.getZ() * 13, 5);
        return (r == 0 ? Blocks.CRACKED_STONE_BRICKS : r < 3 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
    }

    /** V1: a line made off to a footing, up to nothing; by the nearer ones, a stub of rib rising toward the Footing. */
    static boolean line(ServerLevel level, int x, int z, Direction toward, int tier) {
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos ground = new BlockPos(x, gy - 1, z);
        BlockState under = level.getBlockState(ground);
        if (gy <= level.getMinBuildHeight() + 2 || !under.getFluidState().isEmpty() || !under.isFaceSturdy(level, ground, Direction.UP)) return false;
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).settledNear(x, z, 16)) return false;
        if (under.getDestroySpeed(level, ground) < 0) return false;
        level.setBlock(ground, Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
        int h = WaymarkRules.height(tier);
        BlockState chain = Blocks.CHAIN.defaultBlockState();
        for (int dy = 0; dy < h; dy++) if (!put(level, ground.above(1 + dy), chain)) break;
        if (tier <= 1) {
            int[] rise = {0, 0, 1, 1, 2};
            for (int k = 0; k < rise.length; k++) {
                BlockPos foot = ground.relative(toward, k + 1);
                int fy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, foot.getX(), foot.getZ());
                if (Math.abs(fy - gy) > 2) break;
                for (int dy = 0; dy <= rise[k]; dy++) {
                    BlockPos p = new BlockPos(foot.getX(), fy + dy, foot.getZ());
                    put(level, p, brick(level, p));
                }
            }
        }
        return true;
    }

    /** V3: a capped standpipe up out of the field, its elbow turned toward the Main. */
    static boolean standpipe(ServerLevel level, int x, int z, Direction toward, int tier) {
        int gy = com.jams.relicforge.withheld.pipework.BlindMain.ground(level, x, z);
        if (gy < 0) return false;
        BlockPos foot = new BlockPos(x, gy, z);
        BlockState plate = PlenumRegistry.PLATE.get().defaultBlockState(), band = PlenumRegistry.BAND.get().defaultBlockState();
        int h = 2 + (WaymarkRules.COUNT - 1 - tier);
        for (int dy = 0; dy < h; dy++) if (!put(level, foot.above(dy), plate)) return dy > 0;
        put(level, foot.above(h), band);
        put(level, foot.above(h).relative(toward), plate);
        put(level, foot.above(h).relative(toward, 2), band);
        return true;
    }

    /** V4: on an island's top, a purpur post with an arm out toward the Knot and a rod on the arm's end. */
    static boolean loomArm(ServerLevel level, int x, int z, Direction toward, int tier) {
        for (int[] o : new int[][] {{0, 0}, {6, 0}, {-6, 0}, {0, 6}, {0, -6}, {12, 0}, {-12, 0}, {0, 12}, {0, -12}}) {
            int px = x + o[0], pz = z + o[1];
            int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING, px, pz);
            if (gy <= level.getMinBuildHeight() + 1 || !level.getBlockState(new BlockPos(px, gy - 1, pz)).is(Blocks.END_STONE)) continue;
            BlockPos foot = new BlockPos(px, gy, pz);
            int h = 3 + (WaymarkRules.COUNT - 1 - tier);
            BlockState post = Blocks.PURPUR_PILLAR.defaultBlockState();
            for (int dy = 0; dy < h; dy++) put(level, foot.above(dy), post);
            put(level, foot.above(h - 1).relative(toward), Blocks.PURPUR_PILLAR.defaultBlockState().setValue(RotatedPillarBlock.AXIS, toward.getAxis()));
            put(level, foot.above(h - 1).relative(toward, 2), Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, toward));
            return true;
        }
        return false;
    }
}
