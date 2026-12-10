package com.jams.relicforge.item;

import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Assemblies Q8 A: cast shot, sixteen to an ingot from a shot mold. Its metal lends its property lines to the shot
 * (copper conducts Surge further, gold bites undead harder, netherite pierces armour). Stacks by metal.
 */
public class CastShotItem extends Item {
    public static final String TAG = "Metal";
    public static final int PER_INGOT = 16;

    public CastShotItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(String metal, int count) {
        ItemStack s = new ItemStack(ModItems.CAST_SHOT.get(), count);
        s.getOrCreateTag().putString(TAG, metal);
        return s;
    }

    public static String metal(ItemStack s) {
        return s.getTag() == null ? "iron" : s.getTag().getString(TAG);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.relicforge.cast_shot.of", FittingItem.material(metal(stack)));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String m = metal(stack);
        if (m.contains("copper") || m.contains("gold") || m.contains("netherite"))
            tooltip.add(Component.translatable("tooltip.relicforge.cast_shot." + (m.contains("copper") ? "copper" : m.contains("gold") ? "gold" : "netherite"))
                    .withStyle(ChatFormatting.DARK_GRAY));
    }
}
