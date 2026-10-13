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
 * A plain material with a two-line tooltip (polish package 18, the rf292 pattern): where it came from
 * ({@code <item key>.desc}) and what it's for ({@code use}, by default {@code <item key>.use}). Facsimile and Mutant
 * parts, the megalodon jaw, Hive ichor and Facsimile remains; {@link BossMaterialItem} is the Department Heads' kind.
 */
public class MaterialItem extends Item {
    @Nullable
    private final String use;

    public MaterialItem(Properties properties) {
        this(properties, null);
    }

    /** {@code use}: the "what it's for" line's key, or null for {@code <item key>.use}. */
    public MaterialItem(Properties properties, @Nullable String use) {
        super(properties);
        this.use = use;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(use != null ? use : getDescriptionId() + ".use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
