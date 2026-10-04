package com.jams.relicforge.item;

import com.jams.relicforge.cast.Conjuring;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/**
 * Traps (glyph, mine, totem, snare) and structures (pillar, barricade, bridge, dome), set by hand:
 * right-click a block to place one. Each placement spends one from the stack.
 */
public class ConjuredDeviceItem extends ConjuredItem {
    public ConjuredDeviceItem(Properties properties, String form) {
        super(properties, form);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        ItemStack stack = context.getItemInHand();
        if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
        ServerPlayer p = user(context.getPlayer(), stack);
        ConjuredSpec spec = spec(stack);
        if (p == null || spec == null) return InteractionResult.FAIL;
        boolean placed = spec.kind() == ConjuredSpec.Kind.TRAP
                ? Conjuring.placeTrap(p, stack, spec, context.getClickedPos(), context.getClickedFace(), context.getClickLocation())
                : Conjuring.raise(p, stack, spec, context.getClickedPos(), context.getClickedFace());
        if (!placed) return InteractionResult.FAIL;
        stack.shrink(1);
        return InteractionResult.CONSUME;
    }
}
