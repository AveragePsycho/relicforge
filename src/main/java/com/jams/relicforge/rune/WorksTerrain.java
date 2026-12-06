package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The works core's view of a level (Runeworks): frame blocks are the {@code relicforge:works/crude}, {@code tempered}
 * and {@code resonant} block tags (a block in several counts as the best); containers count as solid, so grooves run
 * up to them and ports can be carved on them. Unloaded blocks are {@link Kind#OTHER}: a shape across a chunk border
 * waits for both sides. Used by clients too, to draw grooves joining.
 */
public final class WorksTerrain implements Terrain {
    public static final TagKey<Block> CRUDE = TagKey.create(Registries.BLOCK, RelicForge.id("works/crude"));
    public static final TagKey<Block> TEMPERED = TagKey.create(Registries.BLOCK, RelicForge.id("works/tempered"));
    public static final TagKey<Block> RESONANT = TagKey.create(Registries.BLOCK, RelicForge.id("works/resonant"));

    private final Level level;

    public WorksTerrain(Level level) {
        this.level = level;
    }

    public Level level() {
        return level;
    }

    public static BlockPos pos(Cell c) {
        return new BlockPos(c.x(), c.y(), c.z());
    }

    public static Cell cell(BlockPos p) {
        return new Cell(p.getX(), p.getY(), p.getZ());
    }

    public static Side side(Direction d) {
        return Side.values()[d.ordinal()];
    }

    public static Direction dir(Side s) {
        return Direction.values()[s.ordinal()];
    }

    public static Cell.Face face(BlockPos p, Direction d) {
        return new Cell.Face(cell(p), side(d));
    }

    /** A frame block's tier, 0 Crude to 2 Resonant, or -1. */
    public static int tierOf(BlockState s) {
        if (s.is(RESONANT)) return 2;
        if (s.is(TEMPERED)) return 1;
        if (s.is(CRUDE)) return 0;
        return -1;
    }

    @Override
    public Kind kind(Cell c) {
        BlockPos p = pos(c);
        if (!level.isLoaded(p)) return Kind.OTHER;
        BlockState s = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, p); // a coupled port is still its stone
        if (tierOf(s) >= 0) return Kind.FRAME;
        if (s.getBlock() instanceof TrapDoorBlock) return Kind.GRATE;
        if (s.getFluidState().is(FluidTags.WATER) && s.getFluidState().isSource() && s.getCollisionShape(level, p).isEmpty()) return Kind.WATER;
        if (s.hasBlockEntity() || s.isCollisionShapeFullBlock(level, p)) return Kind.SOLID;
        if (s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty()) return Kind.AIR;
        return Kind.OTHER;
    }

    @Override
    public boolean heat(Cell c) {
        BlockPos p = pos(c);
        if (!level.isLoaded(p)) return false;
        BlockState s = level.getBlockState(p);
        if (s.getFluidState().is(FluidTags.LAVA)) return true;
        if (s.is(Blocks.MAGMA_BLOCK) || s.is(net.minecraft.tags.BlockTags.FIRE)) return true;
        return s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT);
    }

    @Override
    public boolean hatch(Cell c) {
        BlockPos p = pos(c);
        return level.isLoaded(p) && level.getBlockState(p).getBlock() instanceof com.jams.relicforge.plenum.MainHatchBlock;
    }

    @Override
    public boolean table(Cell c) {
        BlockPos p = pos(c);
        return level.isLoaded(p) && level.getBlockState(p).is(com.jams.relicforge.registry.ModBlocks.INLAY_BENCH.get());
    }

    @Override
    public int chill(Cell c) {
        BlockPos p = pos(c);
        if (!level.isLoaded(p)) return 0;
        BlockState s = level.getBlockState(p);
        if (s.is(Blocks.BLUE_ICE)) return 4;
        if (s.is(Blocks.PACKED_ICE)) return 3;
        if (s.is(Blocks.ICE)) return 2;
        return kind(c) == Kind.WATER ? 1 : 0;
    }

    @Override
    public int tier(Cell c) {
        BlockPos p = pos(c);
        return level.isLoaded(p) ? tierOf(com.jams.relicforge.block.coupling.CouplingBlock.seen(level, p)) : -1;
    }
}
