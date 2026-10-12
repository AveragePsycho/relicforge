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
 * fell. rf292 (step 5): it pins on in the Spatial Core's charm slot as a cosmetic (no stats: {@code ArtifactLoadout}
 * only counts artifacts), its stripe in its level's colour ({@link #colour}, the floor colour of {@code FloorStock}),
 * and the Ledger's Unmade page shows a row of the world's ({@code blight.Ledger.badge}).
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

    /** The level it's from ("lobby"), or "". */
    public static String level(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? "" : tag.getString("BossLevel");
    }

    /** Its level's colour (0xRRGGBB), the floor colour its relics show; a blank badge's is the Lobby's yellow. */
    public static int colour(ItemStack stack) {
        var floor = com.jams.relicforge.core.backrooms.FloorStock.of(level(stack));
        return floor != null ? floor.colour() : com.jams.relicforge.core.backrooms.FloorStock.LOBBY.colour();
    }

    /** The model's tint: layer 0 is the badge's stripe. */
    public static int tint(ItemStack stack, int layer) {
        return layer == 0 ? colour(stack) : -1;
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
        lines.add(Component.translatable("item.relicforge.name_badge.level." + tag.getString("BossLevel"))
                .withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(colour(stack))));
        lines.add(Component.translatable("item.relicforge.name_badge.day", tag.getLong("BossDay")).withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("item.relicforge.name_badge.wear").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
