package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.core.archivist.beyond.BeyondClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: the dark between's cut anchors and broken knots, and this player's share of the Font, into {@link BeyondClient}. */
public record BeyondPacket(int cut, int[] broken, double share, double cap) {
    public static void encode(BeyondPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.cut);
        buf.writeVarIntArray(m.broken);
        buf.writeDouble(m.share);
        buf.writeDouble(m.cap);
    }

    public static BeyondPacket decode(FriendlyByteBuf buf) {
        return new BeyondPacket(buf.readVarInt(), buf.readVarIntArray(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(BeyondPacket m, Supplier<NetworkEvent.Context> ctx) {
        BeyondClient.set(m.cut, m.broken, m.share, m.cap);
    }
}
