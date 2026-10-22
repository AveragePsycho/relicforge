package com.jams.relicforge.network;

import com.jams.relicforge.artifact.PropertyMode;
import com.jams.relicforge.menu.CoreMenu;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (rf494): the Mute key pressed over slot {@code slot} of the open menu. An artifact with a property, or
 * a reactive or passive relic, steps on, muted, off (PropertyMode). A relic seated in the Core screen steps its seat.
 */
public record QuietPacket(int slot) {
    public static void encode(QuietPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.slot);
    }

    public static QuietPacket decode(FriendlyByteBuf buf) {
        return new QuietPacket(buf.readVarInt());
    }

    public static void handle(QuietPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) return;
        AbstractContainerMenu menu = player.containerMenu;
        if (msg.slot < 0 || msg.slot >= menu.slots.size()) return;
        Slot s = menu.getSlot(msg.slot);
        ItemStack stack = s.getItem();
        if (!PropertyMode.toggles(stack) || !s.allowModification(player)) return;
        if (menu instanceof CoreMenu && msg.slot < SpatialCore.SLOTS) {
            SpatialCore core = SpatialCore.get(player).orElse(null);
            if (core == null || core.getSlot(msg.slot) != stack) return;
            core.cycleQuiet(com.jams.relicforge.core.emblem.Seats.seat(msg.slot, 0));
        } else {
            PropertyMode.set(stack, PropertyMode.of(stack).next());
            s.setChanged();
        }
        menu.broadcastChanges();
    }
}
