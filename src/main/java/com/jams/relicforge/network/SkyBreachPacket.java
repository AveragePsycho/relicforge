package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (secrets step 7): how far the Hive culture's cell has failed (0..1, the sky screens seep and crack),
 * when the tear's night starts (game time, -1 none) and the angle it spreads from. Everyone gets the same numbers.
 */
public record SkyBreachPacket(float failing, long tearAt, float origin) {
    public static void encode(SkyBreachPacket msg, FriendlyByteBuf buf) {
        buf.writeFloat(msg.failing);
        buf.writeLong(msg.tearAt);
        buf.writeFloat(msg.origin);
    }

    public static SkyBreachPacket decode(FriendlyByteBuf buf) {
        return new SkyBreachPacket(buf.readFloat(), buf.readLong(), buf.readFloat());
    }

    public static void handle(SkyBreachPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.sky.SkyBreach.apply(msg));
    }
}
