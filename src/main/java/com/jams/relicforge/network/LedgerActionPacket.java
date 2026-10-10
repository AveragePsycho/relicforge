package com.jams.relicforge.network;

import com.jams.relicforge.core.blight.ledger.LedgerView;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server (rf228): take, track or give up a Ledger contract, from the book opened at {@code at}. */
public record LedgerActionPacket(int kind, String key, int mods, BlockPos at, String source) {
    public static void encode(LedgerActionPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.kind);
        buf.writeUtf(m.key, 256);
        buf.writeVarInt(m.mods);
        buf.writeBlockPos(m.at);
        buf.writeUtf(m.source, 128);
    }

    public static LedgerActionPacket decode(FriendlyByteBuf buf) {
        return new LedgerActionPacket(buf.readVarInt(), buf.readUtf(256), buf.readVarInt(), buf.readBlockPos(), buf.readUtf(128));
    }

    public static void handle(LedgerActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        LedgerView.Action.Kind[] kinds = LedgerView.Action.Kind.values();
        if (p == null || msg.kind < 0 || msg.kind >= kinds.length) return;
        String source = msg.source.startsWith("ledger.relicforge.source.") ? msg.source : "";
        com.jams.relicforge.blight.Ledger.act(p, kinds[msg.kind], msg.key, msg.mods, msg.at, source);
    }
}
