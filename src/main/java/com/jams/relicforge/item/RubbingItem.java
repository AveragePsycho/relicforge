package com.jams.relicforge.item;

import com.jams.relicforge.rune.Rubbings;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Rubbing (Runeworks step 5, rf354): paper and charcoal. Used on a carved face it takes that face; sneaking at a
 * module's keystone, every carved face on the module. A full rubbing laid on a bare face with an awl in the off hand
 * carves the lot there for Mana. See {@link Rubbings}.
 */
public class RubbingItem extends Item {
    public RubbingItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(ctx.getPlayer() instanceof ServerPlayer p)) return InteractionResult.PASS;
        return Rubbings.use(p, ctx.getHand(), ctx.getClickedPos(), ctx.getClickedFace()) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return Rubbings.full(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        int[] n = Rubbings.counts(stack);
        if (n == null) {
            tip.add(Component.translatable("item.relicforge.rubbing.blank").withStyle(ChatFormatting.GRAY));
            return;
        }
        tip.add(Component.translatable(n[0] == 1 ? "item.relicforge.rubbing.module" : "item.relicforge.rubbing.face", n[1], n[2])
                .withStyle(ChatFormatting.GOLD));
        tip.add(Component.translatable("item.relicforge.rubbing.lay", n[2] * (int) com.jams.relicforge.core.rune.works.Rubbing.MANA_PER_STROKE)
                .withStyle(ChatFormatting.GRAY));
    }
}
