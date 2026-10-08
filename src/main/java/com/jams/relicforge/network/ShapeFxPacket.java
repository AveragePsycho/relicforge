package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf122): a shape's move went off. {@code (x, y, z)} is where it happened and {@code (x2, y2, z2)}
 * where it reached (a lash's hook, a throw's direction); {@code size} is a radius or strength.
 */
public record ShapeFxPacket(int entityId, int kind, double x, double y, double z, double x2, double y2, double z2, float size) {
    public static final int SLAM = 0, LASH = 1, SEIZE = 2, THROW = 3, CONSUME = 4, DEVASTATOR = 5, POUNCE = 6, WHIRL = 7,
            PARRY = 8, KNIT = 9, APEX = 10, IMPACT = 11;

    public static ShapeFxPacket at(int entityId, int kind, double x, double y, double z, float size) {
        return new ShapeFxPacket(entityId, kind, x, y, z, x, y, z, size);
    }

    public static void encode(ShapeFxPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.kind);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeFloat((float) msg.x2);
        buf.writeFloat((float) msg.y2);
        buf.writeFloat((float) msg.z2);
        buf.writeFloat(msg.size);
    }

    public static ShapeFxPacket decode(FriendlyByteBuf buf) {
        return new ShapeFxPacket(buf.readVarInt(), buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(ShapeFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.shape.ShapeFx.event(msg));
    }
}
