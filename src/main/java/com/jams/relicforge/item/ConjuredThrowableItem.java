package com.jams.relicforge.item;

import com.jams.relicforge.cast.ConjuredForms;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * Javelins, harpoons, flasks and grenades: hold right-click to wind up, release to throw.
 * A quick flick throws at half strength; a full wind-up (three quarters of a second) at full.
 * Each throw spends one from the stack.
 */
public class ConjuredThrowableItem extends ConjuredItem {
    public ConjuredThrowableItem(Properties properties, String form) {
        super(properties, form);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (level.isClientSide()) return;
        float charge = Math.min(1f, (getUseDuration(stack) - timeLeft) / (float) ConjuredSpec.THROW_CHARGE_TICKS);
        ServerPlayer p = user(entity, stack);
        if (p == null) return;
        if (ConjuredForms.throwOne(p, stack, charge) && !com.jams.relicforge.leaf.ascend.AscendPhantom.returns(p)) stack.shrink(1);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }
}
