package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: the local player's melee swing met crowd body {@code agentId} (it has no entity to hit). */
public record HordeStrikePacket(int agentId) {
    public static void encode(HordeStrikePacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.agentId);
    }

    public static HordeStrikePacket decode(FriendlyByteBuf buf) {
        return new HordeStrikePacket(buf.readVarInt());
    }

    public static void handle(HordeStrikePacket msg, Supplier<NetworkEvent.Context> ctx) {
        var p = ctx.get().getSender();
        if (p != null) com.jams.relicforge.horde.HordeService.strike(p, msg.agentId);
    }
}
