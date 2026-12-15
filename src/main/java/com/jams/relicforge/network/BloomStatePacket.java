package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (Bloom infection, 2026-12-15): what the Bloom has done to one entity, for tells drawn on it. For a
 * player, {@code state} is the level's ordinal (0 clear, 1 Exposed, 2 Taking, 3 Rooting), sent to them and to everyone
 * tracking them (others see Rooting's brackets). For a creature, {@link #TURNED} once it has turned. Never a number.
 */
public record BloomStatePacket(int entityId, byte state) {
    public static final byte TURNING = 8, TURNED = 9;

    public static void encode(BloomStatePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.state);
    }

    public static BloomStatePacket decode(FriendlyByteBuf buf) {
        return new BloomStatePacket(buf.readVarInt(), buf.readByte());
    }

    public static void handle(BloomStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.bloom.ClientBloom.accept(msg.entityId, msg.state));
    }
}
