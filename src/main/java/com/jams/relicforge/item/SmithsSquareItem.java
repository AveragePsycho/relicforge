package com.jams.relicforge.item;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/**
 * rf775: the Smith's Square. Used on a station, the Casting Forge or any block of a kiln, it shows the one who used it
 * where that station's parts could go and what counts ({@link com.jams.relicforge.workshop.Survey}). It reads first,
 * before the block's own use, so a station never takes it for a work.
 */
public class SmithsSquareItem extends Item {
    public SmithsSquareItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
        if (context.getPlayer() instanceof ServerPlayer sp) com.jams.relicforge.workshop.Survey.show(sp, context.getClickedPos());
        return InteractionResult.CONSUME;
    }
}
