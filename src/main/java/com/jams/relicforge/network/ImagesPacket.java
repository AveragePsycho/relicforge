package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf225, effect.Illusions): how many mirror images circle a player now (0: none left). */
public record ImagesPacket(int entityId, int count) {
    public static void encode(ImagesPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeVarInt(msg.count);
    }

    public static ImagesPacket decode(FriendlyByteBuf buf) {
        return new ImagesPacket(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(ImagesPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientImages.apply(msg));
    }
}
