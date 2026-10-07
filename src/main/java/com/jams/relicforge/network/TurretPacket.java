package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf94): what a turret's head is watching now (an entity id, or -1 for nothing). */
public record TurretPacket(long pos, int entity) {
    public static void encode(TurretPacket msg, FriendlyByteBuf buf) {
        buf.writeLong(msg.pos);
        buf.writeVarInt(msg.entity + 1);
    }

    public static TurretPacket decode(FriendlyByteBuf buf) {
        return new TurretPacket(buf.readLong(), buf.readVarInt() - 1);
    }

    public static void handle(TurretPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientTurrets.watch(msg.pos(), msg.entity()));
    }
}
