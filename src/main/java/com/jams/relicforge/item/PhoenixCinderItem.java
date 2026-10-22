package com.jams.relicforge.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Phoenix Cinder (rf486): carried in the inventory, one is spent when the smith walks away from a workshop stage's
 * minigame, and that stage can be played again instead of counting as botched. Once per stage of a work; a work with a
 * retried stage never rises into Fabled or Mythic ({@code Grading.intoFabled}). Found now and then in dungeon and
 * treasure chests. The tooltip only hints; the player finds out what it does at the forge.
 */
public class PhoenixCinderItem extends Item {
    public PhoenixCinderItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.relicforge.phoenix_cinder").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
