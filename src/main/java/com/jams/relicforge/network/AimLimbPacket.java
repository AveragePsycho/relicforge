package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (gore precise aiming, Jams 2026-12-11): the creature and limb under the player's crosshair, as
 * their client draws it, sent when it changes (entity -1: nothing). The server only takes it as far as its own line
 * from the player's eyes agrees (gore.LimbAim.claimed).
 */
public record AimLimbPacket(int entityId, int limb) {

    public static void encode(AimLimbPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.entityId + 1);
        buf.writeByte(Math.max(0, Math.min(255, m.limb + 1)));
    }

    public static AimLimbPacket decode(FriendlyByteBuf buf) {
        return new AimLimbPacket(buf.readVarInt() - 1, buf.readUnsignedByte() - 1);
    }

    public static void handle(AimLimbPacket m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        if (p != null) com.jams.relicforge.gore.LimbAim.claim(p, m.entityId, m.limb);
    }
}
