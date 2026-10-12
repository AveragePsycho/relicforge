package com.jams.relicforge.item;

import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Department Head's name badge (rf279, Backrooms bosses): a keepsake with its title, its level and the day it
 * fell. Nothing more yet; the design's trinket-slot use and the Ledger's row of badges come later.
 */
public class BossKeepsakeItem extends Item {
    public BossKeepsakeItem(Properties properties) {
        super(properties);
    }

    public static ItemStack badge(Component title, String level, MinecraftServer server) {
        ItemStack stack = new ItemStack(ModItems.NAME_BADGE.get());
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString("BossTitle", Component.Serializer.toJson(title));
        tag.putString("BossLevel", level);
        tag.putLong("BossDay", server.overworld().getDayTime() / 24000L + 1);
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains("BossTitle")) {
            lines.add(Component.translatable("item.relicforge.name_badge.blank").withStyle(ChatFormatting.GRAY));
            return;
        }
        Component title = Component.Serializer.fromJson(tag.getString("BossTitle"));
        if (title != null) lines.add(title.copy().withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("item.relicforge.name_badge.level." + tag.getString("BossLevel")).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.relicforge.name_badge.day", tag.getLong("BossDay")).withStyle(ChatFormatting.DARK_GRAY));
    }
}
