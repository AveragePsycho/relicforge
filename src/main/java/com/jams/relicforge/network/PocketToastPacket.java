package com.jams.relicforge.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Server to client: a pickup went straight into the Pocket; the client shows (or adds to) a small toast. */
public record PocketToastPacket(ItemStack stack, int count) {
    public static void encode(PocketToastPacket msg, FriendlyByteBuf buf) {
        buf.writeItem(msg.stack.copyWithCount(1));
        buf.writeVarInt(msg.count);
    }

    public static PocketToastPacket decode(FriendlyByteBuf buf) {
        return new PocketToastPacket(buf.readItem(), buf.readVarInt());
    }

    public static void handle(PocketToastPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.pocket.PocketToast.stowed(msg.stack, msg.count));
    }
}
