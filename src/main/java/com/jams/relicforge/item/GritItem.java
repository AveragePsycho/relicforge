package com.jams.relicforge.item;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Ore partway through a works (Runeworks): Grit from a Crushing Wheel, Washed Grit from a Wash Basin, and the
 * Slurry washing leaves. One item each, whatever the metal: the stack carries the item it smelts to ("Source"), so a
 * modded ore needs no data. A furnace, blast furnace or Kiln smelts grit to its source (the relicforge:grit_smelting and grit_blasting recipes), and
 * a Sifter sorts slurry into its source's byproducts. Tinted from the source's own colours.
 */
public class GritItem extends Item {
    public static final String SOURCE = "Source";

    public GritItem(Properties props) {
        super(props);
    }

    public static ItemStack of(Item item, String source, int count) {
        ItemStack s = new ItemStack(item, count);
        s.getOrCreateTag().putString(SOURCE, source);
        return s;
    }

    /** The item id it smelts or sorts from ("minecraft:iron_ingot"), or null. */
    @Nullable
    public static String source(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return stack.getItem() instanceof GritItem && t != null && t.contains(SOURCE) ? t.getString(SOURCE) : null;
    }

    @Nullable
    public static Item sourceItem(ItemStack stack) {
        String s = source(stack);
        ResourceLocation id = s == null ? null : ResourceLocation.tryParse(s);
        Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        return item == null || item == net.minecraft.world.item.Items.AIR ? null : item;
    }

    /** The metal's name from its smelted item: "minecraft:iron_ingot" reads "Iron". */
    public static String metal(String source) {
        String path = source.substring(source.indexOf(':') + 1);
        for (String suffix : List.of("_ingot", "_scrap", "_gem", "_dust", "_nugget")) {
            if (path.endsWith(suffix)) {
                path = path.substring(0, path.length() - suffix.length());
                break;
            }
        }
        StringBuilder out = new StringBuilder();
        for (String w : path.split("_")) {
            if (w.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(w.substring(0, 1).toUpperCase(Locale.ROOT)).append(w.substring(1));
        }
        return out.toString();
    }

    @Override
    public Component getName(ItemStack stack) {
        String s = source(stack);
        if (s == null) return super.getName(stack);
        return Component.translatable(getDescriptionId() + ".of", Component.translatableWithFallback("item.relicforge.metal."
                + s.replace(':', '.'), metal(s)));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
    }
}
