package com.jams.relicforge.network;

import com.jams.relicforge.core.leaf.margin.MarginView;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Client to server (New Leaf, the Margin): open an Incipit, write places in order, erase one, or choose at a Hand. */
public record MarginActionPacket(int kind, List<String> keys, int value, BlockPos at, String source) {
    private static final int MAX_KEYS = 64;

    public static void encode(MarginActionPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.kind);
        int n = Math.min(MAX_KEYS, m.keys.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) buf.writeUtf(m.keys.get(i), 64);
        buf.writeVarInt(m.value);
        buf.writeBlockPos(m.at);
        buf.writeUtf(m.source, 128);
    }

    public static MarginActionPacket decode(FriendlyByteBuf buf) {
        int kind = buf.readVarInt();
        int n = Math.min(MAX_KEYS, buf.readVarInt());
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < n; i++) keys.add(buf.readUtf(64));
        return new MarginActionPacket(kind, keys, buf.readVarInt(), buf.readBlockPos(), buf.readUtf(128));
    }

    public static void handle(MarginActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        MarginView.Action.Kind[] kinds = MarginView.Action.Kind.values();
        if (p == null || msg.kind < 0 || msg.kind >= kinds.length) return;
        com.jams.relicforge.leaf.margin.MarginNet.act(p, kinds[msg.kind], msg.keys, msg.value, msg.at, msg.source);
    }
}
