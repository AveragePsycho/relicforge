package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Pool Rooms' fittings (rf176), the {@code POOL_} parts of {@link Tile}. A diving board's tip is springy: land on it
 * and it throws you back up, a little higher each time, and it takes the fall out of whatever lands on it. The lifeguard
 * chairs are always empty; now and then, near one, a whistle. The lane ropes float on the water and the lamps hung over
 * it are nothing to bump into; the lamps in the tank walls light the water from under it.
 */
public class PoolFixtureBlock extends BackroomsFurnitureBlock {
    /** How high a springboard can throw you (blocks per tick, up). */
    static final double MAX_BOUNCE = 1.25;

    private static final VoxelShape BOARD = Block.box(3, 12, 0, 13, 15, 16);

    public PoolFixtureBlock(Properties properties) {
        super(properties, new int[] {0, 0, 0, 0, 0, 0, 0, 0, 13, 15},
                Shapes.or(BOARD, Block.box(4, 0, 4, 12, 12, 12)), // the stand under the board's root
                BOARD, // board
                BOARD, // the springy tip
                Block.box(1, 0, 1, 15, 16, 15), // the chair's legs
                Block.box(2, 0, 2, 14, 14, 14), // its seat
                Block.box(1, 0, 0, 15, 9, 16), // lounger
                Block.box(6, 0, 0, 10, 2, 16), // lane rope, running north-south like its model
                Shapes.block(), // porthole
                Shapes.block(), // lamp
                Block.box(2, 4, 2, 14, 16, 14)); // pendant lamp
    }

    /**
     * The wall-set porthole and lamp hide what's against them, as a wall does; nothing else does (Jams, after rf373: with
     * the block never occluding, water in the Abyss drew its flowing side face over every one set in a wall out there).
     */
    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        int piece = piece(state);
        return piece == Tile.POOL_PORTHOLE || piece == Tile.POOL_LAMP ? Shapes.block() : Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int piece = piece(state);
        return piece == Tile.POOL_ROPE || piece == Tile.POOL_PENDANT ? Shapes.empty() : super.getCollisionShape(state, level, pos, context);
    }

    @Override
    public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float distance) {
        if (piece(state) == Tile.POOL_BOARD_TIP && !entity.isSuppressingBounce()) entity.causeFallDamage(distance, 0.0f, level.damageSources().fall());
        else super.fallOn(level, state, pos, entity, distance);
    }

    @Override
    public void updateEntityAfterFallOn(BlockGetter level, Entity entity) {
        BlockState state = level.getBlockState(entity.getOnPos());
        Vec3 v = entity.getDeltaMovement();
        if (state.getBlock() == this && piece(state) == Tile.POOL_BOARD_TIP && !entity.isSuppressingBounce() && v.y < -0.1) {
            // Back up with all of the fall and a little more: jump on it again and again to go higher.
            entity.setDeltaMovement(v.x, Math.min(MAX_BOUNCE, -v.y + 0.12), v.z);
            if (level instanceof Level l) l.playSound(null, entity.getOnPos(), SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS,
                    0.7f, 0.5f + (float) Math.min(0.5, -v.y * 0.4));
        } else {
            super.updateEntityAfterFallOn(level, entity);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int piece = piece(state);
        Vec3 c = Vec3.atCenterOf(pos);
        if (piece == Tile.POOL_CHAIR_TOP && random.nextInt(900) == 0) {
            // Two short blasts of a whistle, from no one.
            level.playLocalSound(c.x, c.y, c.z, SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.BLOCKS, 0.6f, 1.9f, false);
            level.playLocalSound(c.x, c.y, c.z, SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.BLOCKS, 0.6f, 2.0f, true);
        } else if (piece == Tile.POOL_BOARD_TIP && random.nextInt(400) == 0) {
            level.playLocalSound(c.x, c.y, c.z, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.25f, 0.5f, false);
        }
    }
}
