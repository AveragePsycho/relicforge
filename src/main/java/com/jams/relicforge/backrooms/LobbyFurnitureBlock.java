package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The Lobby's furniture (generation step 2), the {@code OFU_} parts of {@link Tile}: filing cabinets, water coolers,
 * vending machines, photocopiers, archive boxes, coat stands, bins, dead ferns. The vending machines hum
 * and glow; press one and something drops inside it that never comes out. The cooler glugs; a drawer slams.
 */
public class LobbyFurnitureBlock extends BackroomsFurnitureBlock {
    public LobbyFurnitureBlock(Properties properties) {
        super(properties, new int[] {0, 0, 4, 7, 0, 0, 0, 0, 0, 0},
                Block.box(2, 0, 4, 14, 16, 16), // filing cabinet
                Block.box(3.5, 0, 4.5, 12.5, 16, 13.5), // water cooler (its bottle stands on into the block over it)
                Block.box(1, 0, 3, 15, 16, 16), // vending machine
                Block.box(1, 0, 3, 15, 16, 16), // its top
                Block.box(1, 0, 3, 16, 12, 15), // photocopier
                Block.box(2, 0, 3.5, 14, 16, 15.5), // archive boxes
                Block.box(2, 0, 3.5, 14, 16, 15.5), // retired (was stacked chairs): archive boxes
                Block.box(5, 0, 5, 11, 16, 11), // coat stand
                Block.box(5, 0, 5, 11, 8, 11), // bin
                Block.box(4, 0, 4, 12, 13, 12)); // fern
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        int piece = piece(state);
        if (level.isClientSide) return piece == Tile.OFU_FILING || piece == Tile.OFU_VENDING || piece == Tile.OFU_COOLER ? InteractionResult.SUCCESS : InteractionResult.PASS;
        switch (piece) {
            case Tile.OFU_FILING -> level.playSound(null, pos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 1.5f);
            case Tile.OFU_VENDING -> {
                level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.5f, 1.2f);
                level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.4f, 0.8f);
            }
            case Tile.OFU_COOLER -> level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.35f, 0.7f);
            default -> {
                return InteractionResult.PASS;
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (piece(state) == Tile.OFU_VENDING_TOP && random.nextInt(40) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS,
                    0.05f, 1.6f, false);
        }
    }
}
