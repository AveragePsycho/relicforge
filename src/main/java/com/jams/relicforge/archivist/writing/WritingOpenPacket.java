package com.jams.relicforge.archivist.writing;

import com.jams.relicforge.core.archivist.writing.WritingDraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: open the Archivist's writing (Ink or Vellum) on the seed the server dealt, with how much the player
 * has to write with; or, to an open writing, that the draft was refused (it stays open) or written (it closes).
 */
public record WritingOpenPacket(WritingDraft.Kind kind, long seed, int count, State state) {
    public enum State { OPEN, REFUSED, WRITTEN }

    public static void encode(WritingOpenPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.kind);
        buf.writeLong(msg.seed);
        buf.writeVarInt(msg.count);
        buf.writeEnum(msg.state);
    }

    public static WritingOpenPacket decode(FriendlyByteBuf buf) {
        return new WritingOpenPacket(buf.readEnum(WritingDraft.Kind.class), buf.readLong(), buf.readVarInt(), buf.readEnum(State.class));
    }

    public static void handle(WritingOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.archivist.writing.WritingScreen.receive(msg));
    }
}
