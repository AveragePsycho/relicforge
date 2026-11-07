package com.jams.relicforge.block.forge;

import com.jams.relicforge.workshop.CastingService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * rf750: a Shelf by the Casting Forge. Use it with something the kiln can melt to stack it on the shelf (three stacks,
 * one kind each); use it with an empty hand to take the last stack back. The kiln is loaded from here, by hand, in the
 * casting screen.
 */
public class ShelfBlock extends HeldItemsBlock {
    public ShelfBlock(Properties properties, double[][] boxes) {
        super(properties, boxes);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ShelfBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof ShelfBlockEntity shelf)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty()) {
            if (!CastingService.meltable(held)) return InteractionResult.PASS;
            for (int i = 0; i < shelf.slots(); i++) {
                ItemStack s = shelf.get(i);
                if (!s.isEmpty() && ItemStack.isSameItemSameTags(s, held) && s.getCount() < s.getMaxStackSize()) {
                    int n = Math.min(held.getCount(), s.getMaxStackSize() - s.getCount());
                    s.grow(n);
                    held.shrink(n);
                    shelf.changed();
                    level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 1.3f);
                    return InteractionResult.CONSUME;
                }
            }
            for (int i = 0; i < shelf.slots(); i++) {
                if (shelf.get(i).isEmpty()) {
                    shelf.set(i, held.copy());
                    held.setCount(0);
                    level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 1.1f);
                    return InteractionResult.CONSUME;
                }
            }
            level.playSound(null, pos, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.6f, 0.7f); // full
            return InteractionResult.CONSUME;
        }
        for (int i = shelf.slots() - 1; i >= 0; i--) {
            if (shelf.get(i).isEmpty()) continue;
            player.setItemInHand(hand, shelf.get(i));
            shelf.set(i, ItemStack.EMPTY);
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1f);
            if (player instanceof ServerPlayer sp) sp.inventoryMenu.broadcastChanges();
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }
}
