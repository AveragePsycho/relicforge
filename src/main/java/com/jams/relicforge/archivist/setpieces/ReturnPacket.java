package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.core.archivist.setpieces.ReturnClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: who is Ascended, the set piece on, how far it's come and where, into {@link ReturnClient}. */
public record ReturnPacket(int[] ascended, int piece, float progress, int[] points) {
    public static void encode(ReturnPacket m, FriendlyByteBuf buf) {
        buf.writeVarIntArray(m.ascended);
        buf.writeVarInt(m.piece + 1);
        buf.writeFloat(m.progress);
        buf.writeVarIntArray(m.points);
    }

    public static ReturnPacket decode(FriendlyByteBuf buf) {
        return new ReturnPacket(buf.readVarIntArray(), buf.readVarInt() - 1, buf.readFloat(), buf.readVarIntArray());
    }

    public static void handle(ReturnPacket m, Supplier<NetworkEvent.Context> ctx) {
        ReturnClient.set(m.ascended, m.piece, m.progress, m.points);
    }
}
