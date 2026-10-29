package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (season soft wipe): the world's season and how many times this player has been wiped in it, so the
 * Smith's Guide keeps its read pages per season and per wipe and a wiped player's pages come back as new.
 */
public record SeasonPacket(int season, int wipes) {
    public static void encode(SeasonPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.season);
        buf.writeVarInt(msg.wipes);
    }

    public static SeasonPacket decode(FriendlyByteBuf buf) {
        return new SeasonPacket(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(SeasonPacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.client.guide.GuideReads.season(msg.season, msg.wipes);
    }
}
