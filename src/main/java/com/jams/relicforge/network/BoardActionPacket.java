package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Secrets step 3: something done at an Incident Board's cork screen (secret.IncidentBoards checks and applies it). */
public record BoardActionPacket(BlockPos pos, int op, int a, int b, float x, float y, String text) {
    public static final int PIN = 0, MOVE = 1, UNPIN = 2, THREAD = 3, CUT = 4, NOTE = 5, GUESS = 6, RESTORE = 7, COPY = 8, CLOSE = 9,
            /** Jams 2026-11-03: a pin resized (a: the pin, b: its size). */
            RESIZE = 10,
            /** Jams 2026-11-03: the drawer's a-th card back into the taker's Casebook; the a-th thrown away. */
            TAKE = 11, DISCARD = 12;

    public static BoardActionPacket of(BlockPos pos, int op, int a, int b, float x, float y) {
        return new BoardActionPacket(pos, op, a, b, x, y, "");
    }

    public static void encode(BoardActionPacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.pos);
        buf.writeVarInt(m.op);
        buf.writeVarInt(m.a);
        buf.writeVarInt(m.b);
        buf.writeFloat(m.x);
        buf.writeFloat(m.y);
        buf.writeUtf(m.text, 256);
    }

    public static BoardActionPacket decode(FriendlyByteBuf buf) {
        return new BoardActionPacket(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readUtf(256));
    }

    public static void handle(BoardActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp != null) com.jams.relicforge.secret.IncidentBoards.handle(sp, msg);
        ctx.get().setPacketHandled(true);
    }
}
