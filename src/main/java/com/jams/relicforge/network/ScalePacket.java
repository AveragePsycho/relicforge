package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf88): how big a creature is now (Shrink/Grow); the client eases to it. */
public record ScalePacket(int entityId, float scale) {
    public static void encode(ScalePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeFloat(msg.scale);
    }

    public static ScalePacket decode(FriendlyByteBuf buf) {
        return new ScalePacket(buf.readVarInt(), buf.readFloat());
    }

    public static void handle(ScalePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientScales.apply(msg));
    }
}
