package com.jams.relicforge.network;

import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Right-click in the radial menu: move a relic or a whole emblem (by slot) from the core back to the inventory. */
public record UnequipPacket(int slot) {
    public static void encode(UnequipPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.slot);
    }

    public static UnequipPacket decode(FriendlyByteBuf buf) {
        return new UnequipPacket(buf.readByte());
    }

    public static void handle(UnequipPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || msg.slot < 0 || msg.slot >= SpatialCore.SLOTS) return;
        SpatialCore.get(player).ifPresent(core -> {
            ItemStack stack = core.getSlot(msg.slot);
            if (stack.isEmpty()) return;
            core.setSlot(msg.slot, ItemStack.EMPTY);
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        });
    }
}
