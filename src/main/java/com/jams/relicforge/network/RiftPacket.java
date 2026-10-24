package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (the Transcendence Trial): the rift {@code id} hangs at (x, y, z) facing {@code yaw}, for {@code ticks}
 * more ticks unless told again; it began tearing {@code age} ticks ago. Sent to the whole dimension.
 */
public record RiftPacket(long id, double x, double y, double z, float yaw, int age, int ticks) {
    public static void encode(RiftPacket msg, FriendlyByteBuf buf) {
        buf.writeLong(msg.id);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeFloat(msg.yaw);
        buf.writeVarInt(msg.age);
        buf.writeVarInt(msg.ticks);
    }

    public static RiftPacket decode(FriendlyByteBuf buf) {
        return new RiftPacket(buf.readLong(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(RiftPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.TranscendRifts.apply(msg));
    }
}
