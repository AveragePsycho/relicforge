package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (E3, mid-game plan): the Blight strain round the place a player stands, and whether a Convergence
 * is near enough for the sky screens to show the Lattice (with its colour). A place beat: computed from where, never
 * from who.
 */
public record SkyStrainPacket(int strain, boolean lattice, int colour) {
    public static void encode(SkyStrainPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.strain);
        buf.writeBoolean(msg.lattice);
        buf.writeInt(msg.colour);
    }

    public static SkyStrainPacket decode(FriendlyByteBuf buf) {
        return new SkyStrainPacket(buf.readVarInt(), buf.readBoolean(), buf.readInt());
    }

    public static void handle(SkyStrainPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.sky.SkyStrain.apply(msg));
    }
}
