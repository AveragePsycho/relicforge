package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Parkade's fittings (polish pass), the {@code PK_} parts of {@link Tile}. A pay station beeps and wants a ticket you
 * haven't got; a trolley rattles when you shove it; the jet fans drone overhead. The exit signs glow (they point nowhere in
 * particular). Everything that hangs on a column or from the ceiling, and the wheel stops, are walked past, under or over.
 */
public class ParkadeFixtureBlock extends BackroomsFurnitureBlock {
    public ParkadeFixtureBlock(Properties properties) {
        super(properties, new int[] {0, 0, 3, 0, 8, 0, 0, 0, 0, 0},
                Block.box(1, 0, 6, 15, 3, 10), // wheel stop
                Block.box(4, 0, 4, 12, 12, 12), // cone
                Block.box(2, 0, 5, 14, 16, 16), // pay station
                Block.box(4, 0, 12, 12, 14, 16), // extinguisher cabinet
                Block.box(1, 5, 7, 15, 16, 9), // exit sign
                Block.box(1, 0, 1, 15, 15, 15), // trolley
                Block.box(3, 2, 10, 13, 12, 16), // mirror
                Block.box(6, 0, 6, 10, 16, 10), // bollard
                Block.box(6, 10, 0, 10, 16, 16), // sprinkler main (runs along z; laid facing east, so along x)
                Block.box(1, 6, 3, 15, 16, 13)); // jet fan
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int piece = piece(state);
        if (piece == Tile.PK_EXTINGUISHER || piece == Tile.PK_EXIT || piece == Tile.PK_MIRROR || piece == Tile.PK_PIPE || piece == Tile.PK_FAN) {
            return Shapes.empty();
        }
        return super.getCollisionShape(state, level, pos, context);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        int piece = piece(state);
        if (piece == Tile.PK_PAY) {
            if (!level.isClientSide) {
                // Insert ticket. Insert ticket.
                level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.5f, 1.4f);
                level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.5f, 0.9f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (piece == Tile.PK_TROLLEY) {
            if (!level.isClientSide) level.playSound(null, pos, SoundEvents.CHAIN_FALL, SoundSource.BLOCKS, 0.7f, 1.3f + level.random.nextFloat() * 0.2f);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    /** A jet fan's drone, close by. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (piece(state) == Tile.PK_FAN && random.nextInt(40) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.12f, 0.5f, false);
        }
    }
}
