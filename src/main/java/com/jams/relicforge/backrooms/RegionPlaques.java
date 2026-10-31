package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Puts a {@link RegionPlaqueBlock} over every doorway in the borders between Backrooms regions (secrets step 1, S22 A).
 * When a chunk loads, the border lines through it are walked storey by storey; a doorway is a run of open columns in
 * the border wall (air, or a door) with wall either side, and its plaque replaces the lintel over its middle. Borders
 * never move, so a doorway found once is there for good, and a lintel that is already a plaque is left alone; old
 * chunks get theirs the first time they load. The Abyss has no walls to speak of and gets none.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RegionPlaques {
    private RegionPlaques() {}

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (!VisibleShifts.shifts(level)) return;
        ChunkPos cp = chunk.getPos();
        level.getServer().tell(new TickTask(level.getServer().getTickCount(), () -> {
            if (!level.hasChunk(cp.x, cp.z)) return;
            rehang(level, level.getChunk(cp.x, cp.z));
            place(level, cp);
        }));
    }

    /** Whether a plaque at {@code pos} stands on a border line of its axis (rf633: a relayout can leave one off it). */
    static boolean onBorder(LevelPlan plan, BlockPos pos, BlockState plaque) {
        boolean alongZ = plaque.getValue(RegionPlaqueBlock.AXIS) == Direction.Axis.X;
        return Math.floorMod(alongZ ? pos.getX() : pos.getZ(), plan.span()) == 0;
    }

    /** Plaques over every doorway on the border lines through one chunk; how many were put up. */
    public static int place(ServerLevel level, ChunkPos cp) {
        LevelPlan plan = BackroomsLevels.plan(level);
        if (plan == null) return 0;
        int span = plan.span(), n = 0;
        for (int i = 0; i < 16; i++) {
            int x = cp.getMinBlockX() + i;
            if (Math.floorMod(x, span) == 0) n += line(level, plan, x, cp.getMinBlockZ(), true);
            int z = cp.getMinBlockZ() + i;
            if (Math.floorMod(z, span) == 0) n += line(level, plan, z, cp.getMinBlockX(), false);
        }
        return n;
    }

    /**
     * One border line's 16 blocks in a chunk: {@code at} is the line's x (alongZ, a border between regions west and
     * east) or z; {@code from} where the chunk starts along it.
     */
    private static int line(ServerLevel level, LevelPlan plan, int at, int from, boolean alongZ) {
        int h = plan.height(), span = plan.span(), n = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = 1; y < h - 3; y++) {
            int run = 0;
            for (int i = 0; i <= 16; i++) {
                int along = from + i;
                boolean open = i < 16 && Math.floorMod(along, span) != 0 && doorway(level, m, at, y, along, alongZ);
                if (open) {
                    run++;
                    continue;
                }
                if (run > 0 && run <= 9) {
                    int first = along - run, mid = first + (run - 1) / 2;
                    // walls either side of the run, so it's a doorway and not open plan
                    if (wall(level, pos(at, y, first - 1, alongZ)) && wall(level, pos(at, y, along, alongZ))) {
                        BlockPos lintel = lintel(level, pos(at, y, mid, alongZ), pos(at, y, first - 1, alongZ));
                        if (lintel != null && (flush(level, lintel, alongZ) ? hang(level, lintel.below(), alongZ) : plaque(level, lintel, alongZ))) n++;
                        // Secrets step 4: now and then a Staff Lift in the wall beside a Lobby doorway.
                        if (lintel != null) com.jams.relicforge.secret.StaffLifts.beside(level, at, y, first, alongZ);
                    }
                }
                run = 0;
            }
        }
        return n;
    }

    /**
     * The lintel over a doorway whose feet are at {@code feet}: the first solid block above the opening (doorways run two
     * to five blocks tall, up to nine wide), and only if it's the same wall as the jamb beside the doorway at that height. A doorway
     * open to the ceiling has no lintel (the block over it is ceiling, not wall) and gets no plaque.
     */
    private static BlockPos lintel(ServerLevel level, BlockPos feet, BlockPos jamb) {
        for (int up = 2; up <= 5; up++) {
            BlockPos p = feet.above(up);
            if (passable(level, p)) continue;
            BlockState s = level.getBlockState(p), beside = level.getBlockState(jamb.above(up));
            return s.getBlock() == beside.getBlock() && wall(level, p) ? p : null;
        }
        return null;
    }

    private static BlockPos pos(int at, int y, int along, boolean alongZ) {
        return alongZ ? new BlockPos(at, y, along) : new BlockPos(along, y, at);
    }

    /** Feet and head open (air or a door) over a solid floor. */
    private static boolean doorway(ServerLevel level, BlockPos.MutableBlockPos m, int at, int y, int along, boolean alongZ) {
        BlockPos feet = pos(at, y, along, alongZ);
        return passable(level, feet) && passable(level, feet.above()) && wall(level, feet.below());
    }

    private static boolean passable(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isAir() || hanging(s) || s.is(BlockTags.DOORS) || s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock;
    }

    private static boolean wall(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isSolidRender(level, p) || s.is(ModBlocks.REGION_PLAQUE.get());
    }

    private static boolean hanging(BlockState s) {
        return s.is(ModBlocks.REGION_PLAQUE.get()) && s.getValue(RegionPlaqueBlock.HANGING);
    }

    /**
     * rf664: whether a lintel sits flush with the ceiling: a face of it is covered, or the ceiling runs on level with its
     * top on either side. A plate there would be buried or read as a block stuck to the ceiling, so it hangs instead.
     */
    static boolean flush(ServerLevel level, BlockPos lintel, boolean alongZ) {
        for (Direction face : alongZ ? new Direction[] {Direction.WEST, Direction.EAST} : new Direction[] {Direction.NORTH, Direction.SOUTH}) {
            BlockPos side = lintel.relative(face);
            if (!passable(level, side) || wall(level, side.above())) return true;
        }
        return false;
    }

    /** Hangs a small plaque at {@code p} (the air under a flush lintel); false if there's no room or one hangs there. */
    private static boolean hang(ServerLevel level, BlockPos p, boolean alongZ) {
        if (!level.getBlockState(p).isAir()) return false;
        level.setBlock(p, ModBlocks.REGION_PLAQUE.get().defaultBlockState().setValue(RegionPlaqueBlock.HANGING, true)
                .setValue(RegionPlaqueBlock.AXIS, alongZ ? Direction.Axis.X : Direction.Axis.Z), Block.UPDATE_CLIENTS);
        return true;
    }

    /** rf664: plaques set into flush lintels before hanging ones existed give the wall back and hang under it. */
    static void rehang(ServerLevel level, LevelChunk chunk) {
        for (BlockPos p : new java.util.ArrayList<>(chunk.getBlockEntities().keySet())) {
            BlockState s = level.getBlockState(p);
            if (!s.is(ModBlocks.REGION_PLAQUE.get()) || s.getValue(RegionPlaqueBlock.HANGING)) continue;
            if (!(level.getBlockEntity(p) instanceof RegionPlaqueBlockEntity be) || be.look().isAir()) continue;
            boolean alongZ = s.getValue(RegionPlaqueBlock.AXIS) == Direction.Axis.X;
            if (!flush(level, p, alongZ) || !level.getBlockState(p.below()).isAir()) continue;
            level.setBlock(p, be.look(), Block.UPDATE_CLIENTS);
            hang(level, p.below(), alongZ);
        }
    }

    /** Swaps the lintel at {@code p} for a plaque; false if it isn't a plain full wall block (or is one already). */
    private static boolean plaque(ServerLevel level, BlockPos p, boolean alongZ) {
        BlockState was = level.getBlockState(p);
        if (was.is(ModBlocks.REGION_PLAQUE.get()) || !was.isSolidRender(level, p) || level.getBlockEntity(p) != null) return false;
        BlockState plaque = ModBlocks.REGION_PLAQUE.get().defaultBlockState()
                .setValue(RegionPlaqueBlock.AXIS, alongZ ? Direction.Axis.X : Direction.Axis.Z);
        level.setBlock(p, plaque, Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(p) instanceof RegionPlaqueBlockEntity be) be.setLook(was);
        return true;
    }
}
