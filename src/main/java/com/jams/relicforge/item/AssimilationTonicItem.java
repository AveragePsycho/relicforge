package com.jams.relicforge.item;

import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/** Drink to take back every attribute point and spend them again (the respec of the depth pass). */
public class AssimilationTonicItem extends Item {
    public AssimilationTonicItem(Properties properties) {
        super(properties);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 32;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // Nothing to take back: don't waste the tonic.
        boolean anySpent = level.isClientSide()
                ? com.jams.relicforge.client.ClientStats.unspent() < com.jams.relicforge.core.stats.Assimilation.pointsAt(
                        com.jams.relicforge.client.ClientStats.level())
                : SpatialCore.get(player).map(c -> c.stats().totalSpent() > 0).orElse(false);
        if (!anySpent) {
            if (!level.isClientSide()) player.displayClientMessage(Component.translatable("message.relicforge.tonic_nothing"), true);
            return InteractionResultHolder.fail(player.getItemInHand(hand));
        }
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            SpatialCore.get(player).ifPresent(core -> {
                int back = core.stats().refund();
                StatService.sync(player, core);
                player.displayClientMessage(Component.translatable("message.relicforge.tonic", back).withStyle(ChatFormatting.LIGHT_PURPLE), true);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 0.6f);
            });
            com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/tonic");
        }
        if (entity instanceof Player p && p.getAbilities().instabuild) return stack;
        stack.shrink(1);
        if (stack.isEmpty()) return new ItemStack(Items.GLASS_BOTTLE);
        if (entity instanceof Player p && !p.getInventory().add(new ItemStack(Items.GLASS_BOTTLE))) p.drop(new ItemStack(Items.GLASS_BOTTLE), false);
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.relicforge.assimilation_tonic.desc").withStyle(ChatFormatting.GRAY));
    }
}
