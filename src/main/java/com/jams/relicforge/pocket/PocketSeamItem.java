package com.jams.relicforge.pocket;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * A Pocket upgrade (P12 A, P13 A): used, it widens the player's Sub-space Pocket to the next tier, Tempered (2,500
 * items) then Resonant (5,000). Crafted: the Tempered seam from shards and Facsimile parts, the Resonant seam around
 * a Hegemon Kernel Shard. A seam only works on the tier just below its own.
 */
public class PocketSeamItem extends Item {
    private final int tier;

    public PocketSeamItem(int tier, Properties properties) {
        super(properties);
        this.tier = tier;
    }

    public int tier() {
        return tier;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        Pocket pocket = Pocket.get(sp).orElse(null);
        if (pocket == null) return InteractionResultHolder.fail(stack);
        int have = pocket.tier();
        if (have >= tier) {
            sp.displayClientMessage(Component.translatable("message.relicforge.pocket.seam.already").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(stack);
        }
        if (have < tier - 1) {
            sp.displayClientMessage(Component.translatable("message.relicforge.pocket.seam.first").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(stack);
        }
        pocket.setTier(tier);
        if (!sp.getAbilities().instabuild) stack.shrink(1);
        level.playSound(null, sp.blockPosition(), SoundEvents.ENDER_CHEST_OPEN, SoundSource.PLAYERS, 0.8f, 0.6f + 0.2f * tier);
        level.playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1f);
        sp.displayClientMessage(Component.translatable("message.relicforge.pocket.seam.done",
                pocket.piles().capacity()).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.relicforge.pocket_seam.desc",
                com.jams.relicforge.core.pocket.PocketPiles.CAPACITY[tier]).withStyle(ChatFormatting.GRAY));
        if (tier > 1) tip.add(Component.translatable("item.relicforge.pocket_seam.needs").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return tier > 1;
    }
}
