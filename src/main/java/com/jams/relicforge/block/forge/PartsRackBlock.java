package com.jams.relicforge.block.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Assemblies step 3: the Parts Rack, a room part of the Assembly Bench. Components and fittings hang on its six pegs
 * where everyone can see them, and the bench offers what hangs there to whoever works at it: a shared workshop's parts
 * bin. Use it holding a component or fitting to hang it; with an empty hand to take the last one down.
 */
public class PartsRackBlock extends StationPartBlock implements EntityBlock {
    public PartsRackBlock(Properties properties, double[][] boxes, String part) {
        super(properties, boxes, part);
    }

    /** What hangs on a rack: a component or a fitting. */
    public static boolean hangs(ItemStack s) {
        return s.getItem() instanceof com.jams.relicforge.item.ComponentItem || s.getItem() instanceof com.jams.relicforge.item.FittingItem;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PartsRackBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof HeldItemsBlockEntity be) be.dropAll();
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof PartsRackBlockEntity rack)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty()) {
            if (!hangs(held)) return InteractionResult.PASS;
            for (int i = 0; i < rack.slots(); i++) {
                if (rack.get(i).isEmpty()) {
                    rack.set(i, held.split(1));
                    level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 1.2f);
                    return InteractionResult.CONSUME;
                }
            }
            level.playSound(null, pos, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.6f, 0.7f); // full
            return InteractionResult.CONSUME;
        }
        for (int i = rack.slots() - 1; i >= 0; i--) {
            if (rack.get(i).isEmpty()) continue;
            player.setItemInHand(hand, rack.get(i));
            rack.set(i, ItemStack.EMPTY);
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1f);
            if (player instanceof ServerPlayer sp) sp.inventoryMenu.broadcastChanges();
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }
}
