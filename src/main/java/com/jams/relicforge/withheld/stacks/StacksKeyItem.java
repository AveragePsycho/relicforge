package com.jams.relicforge.withheld.stacks;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A key found in a Vault's wing (Vault dungeons step 4): it opens that wing's gate of the same number, this growth
 * only. Its tag holds the suite, the key's id and the growth it was cut for; a key from an older layout opens nothing.
 */
public class StacksKeyItem extends Item {
    public StacksKeyItem(Properties p) {
        super(p);
    }

    public static ItemStack of(String suite, String key, int growth) {
        ItemStack s = new ItemStack(com.jams.relicforge.registry.ModItems.STACKS_KEY.get());
        CompoundTag t = s.getOrCreateTag();
        t.putString("Suite", suite);
        t.putString("Key", key);
        t.putInt("Growth", growth);
        return s;
    }

    /** Whether {@code s} opens {@code key} in {@code suite}'s wing as it stands. */
    public static boolean opens(ItemStack s, String suite, String key, int growth) {
        CompoundTag t = s.getTag();
        return s.getItem() instanceof StacksKeyItem && t != null && suite.equals(t.getString("Suite")) && key.equals(t.getString("Key"))
                && t.getInt("Growth") == growth;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        CompoundTag t = stack.getTag();
        if (t == null || !t.contains("Key")) return;
        String n = t.getString("Key").replace("key_", "");
        int i;
        try {
            i = Integer.parseInt(n) + 1;
        } catch (NumberFormatException e) {
            return;
        }
        tip.add(Component.translatable("item.relicforge.stacks_key.number", i).withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
