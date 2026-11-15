package com.jams.relicforge.block.decor;

import com.jams.relicforge.core.decor.DecorPalette;
import com.jams.relicforge.registry.DecorBlocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;
import java.util.UUID;

/** Where Swatches come from (plan 05): a level's Department Head, and now and then that level's Lost Property. */
public final class Swatches {
    private Swatches() {}

    /** A Swatch of {@code level}'s place, or empty if that level has none. */
    public static ItemStack of(String level) {
        var swatch = DecorBlocks.SWATCHES.get(level);
        return swatch == null ? ItemStack.EMPTY : new ItemStack(swatch.get());
    }

    /** One Swatch of {@code level} to everyone in {@code strikers} still on the server, into their inventory. No chat. */
    public static void handOut(ServerLevel level, String levelId, Collection<UUID> strikers) {
        if (DecorPalette.swatchFor(levelId) == null) return;
        for (UUID u : strikers) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(u);
            if (p != null) give(p, of(levelId));
        }
    }

    /** Opening a Lost Property on {@code levelId}: a small chance of that place's Swatch. */
    public static void lostProperty(ServerLevel level, String levelId, Player player) {
        if (DecorPalette.swatchFor(levelId) == null || level.getRandom().nextDouble() >= DecorPalette.LOST_PROPERTY_CHANCE) return;
        give(player, of(levelId));
    }

    private static void give(Player p, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }
}
