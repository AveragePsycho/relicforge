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

/** The conjured bow: draw and release to loose a relic bolt. No arrows; a full draw takes a second. */
public class ConjuredBowItem extends ConjuredItem {
    public ConjuredBowItem(Properties properties, String form) {
        super(properties, form);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        float draw = Math.min(1f, (getUseDuration(stack) - timeLeft) / (float) ConjuredSpec.BOW_DRAW_TICKS);
        if (draw < 0.15f || level.isClientSide()) return;
        ServerPlayer p = user(entity, stack);
        if (p != null) ConjuredForms.fireBow(p, stack, draw);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    /** How far drawn the bow is, 0 to 1, for the model's pull frames. */
    public static float pull(ItemStack stack, LivingEntity entity) {
        if (entity == null || entity.getUseItem() != stack) return 0;
        return Math.min(1f, (stack.getUseDuration() - entity.getUseItemRemainingTicks()) / (float) ConjuredSpec.BOW_DRAW_TICKS);
    }
}
