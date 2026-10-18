package com.jams.relicforge.archivist.setpieces;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: the Ascend key ({@link #TOGGLE}), or an Ascended player's swing ({@link #BLOW}) or right click ({@link #USE}). */
public record AscendPacket(int action) {
    public static final int TOGGLE = 0, BLOW = 1, USE = 2;

    public static void encode(AscendPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.action);
    }

    public static AscendPacket decode(FriendlyByteBuf buf) {
        return new AscendPacket(buf.readVarInt());
    }

    public static void handle(AscendPacket m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        if (p == null) return;
        if (m.action == TOGGLE) Ascension.toggle(p);
        else if (m.action == BLOW) Ascension.blow(p);
        else if (m.action == USE) Ascension.use(p);
    }
}
