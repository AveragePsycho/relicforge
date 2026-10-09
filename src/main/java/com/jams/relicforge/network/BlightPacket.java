package com.jams.relicforge.network;

import com.jams.relicforge.blight.Blight;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: a creature's blight (stage 0 = none), for the look. */
public record BlightPacket(int entityId, int stage, int strain, long seed, long hive, int colour) {
    public static BlightPacket of(int entityId, Blight.State s) {
        return s == null ? new BlightPacket(entityId, 0, 0, 0, 0, 0)
                : new BlightPacket(entityId, s.stage(), s.strain(), s.seed(), s.hive(), s.colour());
    }

    public static void encode(BlightPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.stage);
        buf.writeVarInt(msg.strain);
        buf.writeLong(msg.seed);
        buf.writeLong(msg.hive);
        buf.writeInt(msg.colour);
    }

    public static BlightPacket decode(FriendlyByteBuf buf) {
        return new BlightPacket(buf.readVarInt(), buf.readByte(), buf.readVarInt(), buf.readLong(), buf.readLong(), buf.readInt());
    }

    public static void handle(BlightPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.ClientBlight.apply(msg));
    }
}
