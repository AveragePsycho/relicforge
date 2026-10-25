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
 * What hangs on the Lobby's walls (generation step 1), the {@code OFF_} parts of {@link Tile}: all of it flat on the wall
 * and nothing to bump into. A light switch clicks and does nothing; a fire alarm's handle pulls down with a clack and a
 * bell that stops at once; the clock ticks if you stand close, though its hands never move.
 */
public class OfficeFixtureBlock extends BackroomsFurnitureBlock {
    public OfficeFixtureBlock(Properties properties) {
        super(properties, null,
                Block.box(3, 3, 15, 13, 13, 16), // clock
                Block.box(2, 0, 15.5, 14, 16, 16), // poster
                Block.box(3, 2, 15.25, 13, 14, 16), // print
                Block.box(1, 1, 15.25, 15, 13, 16), // corkboard
                Block.box(0, 1.5, 13.5, 16, 14, 16), // whiteboard and its tray
                Block.box(3, 2, 15.5, 13, 14, 16), // evacuation plan
                Block.box(5, 3, 13, 11, 11, 16), // fire alarm
                Block.box(5, 0, 10.75, 12, 14, 16), // extinguisher
                Block.box(5, 7, 15, 11, 12, 16), // thermostat
                Block.box(6, 3, 14.75, 10, 8, 16)); // light switch
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        int piece = piece(state);
        if (piece == Tile.OFF_SWITCH) {
            if (!level.isClientSide) level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.4f, 1.7f);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (piece == Tile.OFF_ALARM) {
            if (!level.isClientSide) {
                level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 1.4f);
                level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 0.5f, 2.0f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (piece(state) == Tile.OFF_CLOCK && random.nextInt(6) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS,
                    0.06f, 1.9f, false);
        }
    }
}
