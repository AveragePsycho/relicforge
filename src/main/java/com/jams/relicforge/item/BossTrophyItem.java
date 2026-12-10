package com.jams.relicforge.item;

import com.jams.relicforge.core.gore.BodyPlan;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * A boss's part trophy (gore, design "Bosses", Jams Q13 A): what a broken horn, jaw, arm or leg leaves behind, from the
 * boss's own part trophy table (gore.BossParts). Stamped with whose it was and which part, and named for both:
 * "the Custodian's Arm". Kept as a trophy; outbreak endgame loot can ask for one.
 */
public class BossTrophyItem extends Item {
    public static final String TAG = "relicforge_trophy";

    public BossTrophyItem(Properties props) {
        super(props);
    }

    /** Marks a dropped trophy with the boss's name (as it showed) and the part it came from. */
    public static void stamp(ItemStack stack, Component boss, BodyPlan.Role part) {
        CompoundTag t = new CompoundTag();
        t.putString("boss", Component.Serializer.toJson(boss));
        t.putString("part", part.name().toLowerCase(Locale.ROOT));
        stack.getOrCreateTag().put(TAG, t);
    }

    @Override
    public Component getName(ItemStack stack) {
        CompoundTag t = stack.getTag() == null ? null : stack.getTag().getCompound(TAG);
        if (t == null || !t.contains("part")) return super.getName(stack);
        Component boss;
        try {
            boss = Component.Serializer.fromJson(t.getString("boss"));
        } catch (RuntimeException e) {
            boss = null;
        }
        Component part = Component.translatable("gore.relicforge.part." + t.getString("part"));
        if (boss == null) return Component.translatable("item.relicforge.boss_trophy.part", part);
        return Component.translatable("item.relicforge.boss_trophy.of", boss, part);
    }
}
