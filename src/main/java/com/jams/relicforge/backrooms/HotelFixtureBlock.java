package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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
 * The Hotel's public fittings (rf172), the {@code LOBBY_} parts of {@link Tile}. A dumbwaiter's hatch slides up or down
 * when you work it, and now and then dings and opens by itself: something has come up. Ring the reception desk's bell
 * and, sometimes, somewhere further off in the building, a bell rings back. The pigeonholes and the palm's fronds are
 * nothing to bump into.
 */
public class HotelFixtureBlock extends BackroomsFurnitureBlock {
    public HotelFixtureBlock(Properties properties) {
        super(properties, null,
                Shapes.block(), // dumbwaiter hatch (it's a block of the wall)
                Shapes.block(), // open
                Shapes.block(), // reception desk
                Shapes.block(), // with the bell
                Block.box(0, 0, 13, 16, 16, 16), // pigeonholes
                Block.box(0, 0, 2, 16, 9, 15), // settee
                Block.box(3, 0, 3, 13, 12, 13), // palm pot
                Block.box(1, 0, 1, 15, 16, 15), // fronds
                Block.box(1, 0, 3, 15, 16, 13), // luggage cart
                Block.box(6, 0, 6, 10, 15, 10)); // stanchion
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int piece = piece(state);
        return piece == Tile.LOBBY_KEYS || piece == Tile.LOBBY_PALM_TOP ? Shapes.empty() : super.getCollisionShape(state, level, pos, context);
    }

    private static boolean dumbwaiter(int piece) {
        return piece == Tile.LOBBY_DUMBWAITER || piece == Tile.LOBBY_DUMBWAITER_OPEN;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        int piece = piece(state);
        if (dumbwaiter(piece)) {
            if (!level.isClientSide) slide(state, (ServerLevel) level, pos, level.random);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (piece == Tile.LOBBY_DESK_BELL) {
            if (!level.isClientSide) {
                level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.8f, 1.6f);
                // Service. Sometimes somebody answers, somewhere you can't see.
                if (level.random.nextInt(3) == 0 && !level.getBlockTicks().hasScheduledTick(pos, this)) {
                    level.scheduleTick(pos, this, 40 + level.random.nextInt(60));
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    /** The hatch goes up (or down): the rope in the shaft, a ding when it arrives. */
    private void slide(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean open = piece(state) == Tile.LOBBY_DUMBWAITER;
        level.setBlock(pos, state.setValue(VARIANT, open ? Tile.LOBBY_DUMBWAITER_OPEN : Tile.LOBBY_DUMBWAITER), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7f, 0.6f + random.nextFloat() * 0.1f);
        level.playSound(null, pos, open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 0.8f);
        if (open) level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.6f, 1.9f);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return dumbwaiter(piece(state));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // Rarely: a delivery nobody ordered, or the hatch drawn down again.
        if (random.nextInt(20) == 0) slide(state, level, pos, random);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (piece(state) != Tile.LOBBY_DESK_BELL) return;
        // The answer: a bell like this one, a good way off, a little flat.
        double a = random.nextDouble() * Math.PI * 2, r = 14 + random.nextDouble() * 10;
        level.playSound(null, pos.getX() + Math.cos(a) * r, pos.getY() + 0.5, pos.getZ() + Math.sin(a) * r,
                SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.7f, 1.45f);
    }
}
