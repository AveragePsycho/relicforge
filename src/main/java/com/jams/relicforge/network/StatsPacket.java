package com.jams.relicforge.network;

import com.jams.relicforge.core.stats.Attribute;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: the player's Assimilation XP and spent points (the level and unspent points follow). */
public record StatsPacket(long xp, int[] spent) {
    public static void encode(StatsPacket msg, FriendlyByteBuf buf) {
        buf.writeVarLong(msg.xp);
        for (int i = 0; i < Attribute.values().length; i++) buf.writeVarInt(i < msg.spent.length ? msg.spent[i] : 0);
    }

    public static StatsPacket decode(FriendlyByteBuf buf) {
        long xp = buf.readVarLong();
        int[] spent = new int[Attribute.values().length];
        for (int i = 0; i < spent.length; i++) spent[i] = buf.readVarInt();
        return new StatsPacket(xp, spent);
    }

    public static void handle(StatsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.client.ClientStats.apply(msg.xp, msg.spent);
    }
}
