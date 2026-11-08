package com.jams.relicforge.block.forge;

import com.jams.relicforge.item.MoldItem;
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
 * rf750: the Casting Table, where the mold sits. Use it with a mold to set the mold (swapping the one there); with an
 * empty hand to cast into it (the Casting Forge's game opens); sneaking with an empty hand to take the mold back. rf779:
 * a casting still setting in the mold is taken out first by an empty hand (it would leave by itself in a moment).
 */
public class CastingTableBlock extends HeldItemsBlock {
    public CastingTableBlock(Properties properties, double[][] boxes) {
        super(properties, boxes);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CastingTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state,
            net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide() || type != com.jams.relicforge.registry.ModBlockEntities.CASTING_TABLE.get()) return null;
        return (l, p, s, be) -> CastingTableBlockEntity.serverTick(l, p, s, (CastingTableBlockEntity) be);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof CastingTableBlockEntity table)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack held = player.getMainHandItem();
        ItemStack mold = table.get(0);
        // relic forging rework: a matrix sits there too; rf767: and an Exo Schematic, cast into its module.
        if (held.getItem() instanceof MoldItem || held.getItem() instanceof com.jams.relicforge.item.MatrixItem
                || held.getItem() instanceof com.jams.relicforge.item.IngotMoldItem // rf772
                || com.jams.relicforge.workshop.HearthPlan.schematic(held)) {
            table.set(0, held.split(1));
            if (!mold.isEmpty() && !player.getInventory().add(mold)) player.drop(mold, false);
            level.playSound(null, pos, SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 0.7f, 1.2f);
            return InteractionResult.CONSUME;
        }
        if (!held.isEmpty()) return InteractionResult.PASS;
        if (!table.get(CastingTableBlockEntity.CAST).isEmpty()) {
            ItemStack cast = table.takeCast();
            if (!player.getInventory().add(cast)) player.drop(cast, false);
            level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.6f, 1.4f);
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown()) {
            if (mold.isEmpty()) return InteractionResult.PASS;
            player.setItemInHand(hand, mold);
            table.set(0, ItemStack.EMPTY);
            level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.6f, 1.2f);
            return InteractionResult.CONSUME;
        }
        if (player instanceof ServerPlayer sp) CastingService.open(sp, pos);
        return InteractionResult.CONSUME;
    }
}
