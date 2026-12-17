package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.bloom.BloomTurning;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.entity.RisenCopy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Bloom growth block (outbreak thread G): it stands on, hangs from or clings to one face, drops off when that goes, burns
 * like dry leaves and drops nothing. Placed only by the city dressing ({@link BloomDressing}); nothing about it ticks.
 * {@link #ASHEN} swaps the overgrown colours for the ashen city's.
 */
public abstract class GrowthBlock extends Block {
    public static final BooleanProperty ASHEN = BooleanProperty.create("ashen");
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 1, 3);

    protected GrowthBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ASHEN);
    }

    /** The side the block holds on by. */
    protected abstract Direction support(BlockState state);

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction d = support(state);
        BlockPos p = pos.relative(d);
        return holds(level, p, level.getBlockState(p), d.getOpposite());
    }

    /** Whether the block at {@code p} can hold growth on its {@code face}. */
    static boolean holds(BlockGetter level, BlockPos p, BlockState s, Direction face) {
        return !s.isAir() && s.isFaceSturdy(level, p, face, SupportType.CENTER);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        if (dir == support(state) && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, dir, other, level, pos, otherPos);
    }

    @Override
    public boolean isFlammable(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return true;
    }

    @Override
    public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 100;
    }

    @Override
    public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 60;
    }

    /** Whether {@code e} is one of the Bloom's own, which pass through growth without disturbing it. */
    public static boolean bloomed(Entity e) {
        if (e instanceof com.jams.relicforge.entity.BloomedLike || e instanceof RisenCopy) return true;
        return e instanceof Mob m && BloomTurning.turned(m);
    }

    /** Whether {@code e} disturbs growth by walking into it: a living thing that is not the Bloom's. */
    static boolean disturbs(Entity e) {
        return e instanceof LivingEntity l && l.isAlive() && !l.isSpectator() && !bloomed(e);
    }

    /** {@code north} (a shape against the north side) turned to face {@code d}. */
    static VoxelShape turned(double x0, double y0, double z0, double x1, double y1, double z1, Direction d) {
        return switch (d) {
            case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
            case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
            case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }
}
