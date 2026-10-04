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
 * Forge flux: carried in the inventory, one is spent each time a workshop stage opens, and widens
 * that stage's timing window by a third. The way a Crude workshop reaches a Masterwork.
 */
public class FluxItem extends Item {
    public FluxItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.relicforge.forge_flux").withStyle(ChatFormatting.GRAY));
    }
}
