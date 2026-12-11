package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (gore, Jams 2026-12-11): a creature cut in two (core.gore.Bisect). The cut's plan axis, where along
 * it (body pixels), which side stays, and the way the lost half is thrown (horizontal, world). Sent just before the
 * limb state that marks the lost limbs gone, so they come away as one half, not one by one.
 */
public record BisectPacket(int entityId, int axis, float at, boolean keepPositive, float dx, float dz) {

    public static void encode(BisectPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.entityId);
        buf.writeByte(m.axis);
        buf.writeFloat(m.at);
        buf.writeBoolean(m.keepPositive);
        buf.writeFloat(m.dx);
        buf.writeFloat(m.dz);
    }

    public static BisectPacket decode(FriendlyByteBuf buf) {
        return new BisectPacket(buf.readVarInt(), buf.readUnsignedByte(), buf.readFloat(), buf.readBoolean(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(BisectPacket m, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.gore.ClientGore.bisect(m));
    }
}
