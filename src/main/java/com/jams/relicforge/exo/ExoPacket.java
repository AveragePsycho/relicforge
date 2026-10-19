package com.jams.relicforge.exo;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: a player's Exosuit is on (which module sits in each slot, by {@code ExoSlot} order, -1 for none; its
 * colour; planted, cloaked and offline flags; a light frame) or off, so everyone near draws it.
 */
public record ExoPacket(int entityId, boolean on, int[] modules, int colour, int flags, boolean light) {
    public static final int PLANTED = 1, CLOAKED = 2, OFFLINE = 4;

    public static ExoPacket off(int entityId) {
        return new ExoPacket(entityId, false, new int[0], 0, 0, false);
    }

    public static void encode(ExoPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.on);
        if (!msg.on) return;
        buf.writeByte(msg.modules.length);
        for (int m : msg.modules) buf.writeByte(m);
        buf.writeInt(msg.colour);
        buf.writeByte(msg.flags);
        buf.writeBoolean(msg.light);
    }

    public static ExoPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        if (!buf.readBoolean()) return off(id);
        int n = Math.min(16, buf.readByte());
        int[] modules = new int[n];
        for (int i = 0; i < n; i++) modules[i] = buf.readByte();
        return new ExoPacket(id, true, modules, buf.readInt(), buf.readByte(), buf.readBoolean());
    }

    public static void handle(ExoPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.exo.ClientExo.apply(msg));
    }
}
