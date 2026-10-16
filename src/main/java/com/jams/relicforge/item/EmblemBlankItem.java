package com.jams.relicforge.item;

import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;

/**
 * An emblem's blank (Emblems step 3): a medallion cast in a Mould from four ingots' worth of molten metal, with a relic,
 * a blank or an emblem framed on the Mould as its pattern. Framed on a Concord's plinth, it's what the relics on the
 * pillars are bound into. The metal is only its look.
 */
public class EmblemBlankItem extends Item {
    public EmblemBlankItem(Properties properties) {
        super(properties);
    }

    /** A blank cast from {@code metal} (an ingot's item id). */
    public static ItemStack of(String metal) {
        ItemStack s = new ItemStack(ModItems.EMBLEM_BLANK.get());
        s.getOrCreateTag().putString("Metal", metal);
        return s;
    }

    /** Whether a framed item works as a Mould's pattern for a blank: a relic, a blank or an emblem. */
    public static boolean pattern(ItemStack framed) {
        return framed.getItem() instanceof EmblemBlankItem || framed.getItem() instanceof EmblemItem || RelicNbt.fromStack(framed).isPresent();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.relicforge.emblem_blank.metal", metalName(EmblemNbt.metal(stack))).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.relicforge.emblem_blank.how").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    static Component metalName(String metal) {
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(metal));
        return item == null ? Component.literal(metal) : item.getDescription();
    }
}
