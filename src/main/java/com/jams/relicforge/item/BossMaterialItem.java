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
 * A Department Head's material (rf292, Backrooms bosses step 5): a piece of its room it was wearing (a ceiling tile, a
 * headlight lens, a room key...). A Fixtures artifact material (core {@code DefaultArtifactPool.fixtures}), and what
 * its level's Requisition is made with. The tooltip says where it came from and what it's for.
 */
public class BossMaterialItem extends Item {
    public BossMaterialItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.relicforge.boss_material.use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
