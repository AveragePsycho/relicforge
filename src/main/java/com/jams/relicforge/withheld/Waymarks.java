package com.jams.relicforge.withheld;

import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.WaymarkRules;
import com.jams.relicforge.block.PremisesWallBlock;
import com.jams.relicforge.dome.WallFace;
import com.jams.relicforge.plenum.PlenumRegistry;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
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
 * lean its way, put up as their ground loads (for Vaults built before this, too). The Dome Footing: weights fallen out
 * of its counterweight, bedded in the ground with their high ends toward it, bigger the nearer (2026-12-10; they were
 * lines up to nothing by stubs of fallen rib, see {@link #takeDownLines}). The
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
        PLACERS.put(Suite.RIGGING, Waymarks::weight);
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

    /** Whether the ground at {@code p} is the land's own (a mark beds into it): earth, sand, gravel, stone, snow. */
    static boolean natural(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(Blocks.SNOW_BLOCK) || s.is(BlockTags.TERRACOTTA);
    }

    /** V1: a weight fallen out of the counterweight, bedded a block deep, its end toward the Vault tipped up. */
    static boolean weight(ServerLevel level, int x, int z, Direction toward, int tier) {
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos ground = new BlockPos(x, gy - 1, z);
        if (gy <= level.getMinBuildHeight() + 2 || !natural(level, ground)) return false;
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).settledNear(x, z, 16)) return false;
        PremisesWallBlock wall = ModBlocks.PREMISES_WALL.get();
        int len = 3 + 2 * (WaymarkRules.COUNT - 1 - tier), wide = tier <= 1 ? 3 : 2;
        Direction across = toward.getClockWise();
        for (int k = 0; k < len; k++)
            for (int a = 0; a < wide; a++) {
                BlockPos col = ground.relative(toward, k - len / 2).relative(across, a - wide / 2);
                int fy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ()) - 1;
                if (Math.abs(fy - ground.getY()) > 2) continue;
                BlockPos bed = new BlockPos(col.getX(), fy, col.getZ());
                if (natural(level, bed)) level.setBlock(bed, wall.part(WallFace.Part.CONCRETE), Block.UPDATE_CLIENTS);
                int rise = k >= len - 2 ? 1 : 0;
                for (int dy = 1; dy <= rise; dy++) put(level, bed.above(dy), wall.part(WallFace.Part.CONCRETE));
                put(level, bed.above(rise + 1), wall.part(WallFace.Part.LEDGE));
            }
        return true;
    }

    /**
     * Takes down the first build's V1 marks round {@code door} (its old door): each line's chain and the mossy stone it
     * stood on, and the stub of rib beside it.
     */
    public static void takeDownLines(ServerLevel level, BlockPos door) {
        for (WaymarkRules.Mark m : WaymarkRules.marks(level.getSeed(), Suite.RIGGING.ordinal())) {
            int x = door.getX() + m.dx(), z = door.getZ() + m.dz();
            if (!level.hasChunksAt(x - 8, z - 8, x + 8, z + 8)) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            int y = top - 1;
            while (y > top - 20 && level.getBlockState(new BlockPos(x, y, z)).is(Blocks.CHAIN)) level.setBlock(new BlockPos(x, y--, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            BlockPos foot = new BlockPos(x, y, z);
            if (y < top - 1 && level.getBlockState(foot).is(Blocks.MOSSY_STONE_BRICKS)) level.setBlock(foot, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            int[] t = m.toward();
            Direction toward = Direction.fromDelta(t[0], 0, t[1]);
            if (m.tier() > 1 || toward == null) continue;
            for (int k = 1; k <= 5; k++) {
                BlockPos c = foot.relative(toward, k);
                int fy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ());
                for (int dy = fy - 1; dy >= fy - 4; dy--) {
                    BlockPos p = new BlockPos(c.getX(), dy, c.getZ());
                    BlockState st = level.getBlockState(p);
                    if (!st.is(Blocks.STONE_BRICKS) && !st.is(Blocks.MOSSY_STONE_BRICKS) && !st.is(Blocks.CRACKED_STONE_BRICKS)) break;
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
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
