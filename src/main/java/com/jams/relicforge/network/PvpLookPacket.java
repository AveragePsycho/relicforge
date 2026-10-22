package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** Server to client (Backrooms PvP): who on the player's level is in their arrival grace, and who is Noticed. */
public record PvpLookPacket(List<UUID> graced, List<UUID> noticed) {
    public PvpLookPacket {
        graced = List.copyOf(graced);
        noticed = List.copyOf(noticed);
    }

    public static void encode(PvpLookPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.graced.size());
        for (UUID u : msg.graced) buf.writeUUID(u);
        buf.writeVarInt(msg.noticed.size());
        for (UUID u : msg.noticed) buf.writeUUID(u);
    }

    public static PvpLookPacket decode(FriendlyByteBuf buf) {
        List<UUID> g = new ArrayList<>(), n = new ArrayList<>();
        int a = Math.min(buf.readVarInt(), 4096);
        for (int i = 0; i < a; i++) g.add(buf.readUUID());
        int b = Math.min(buf.readVarInt(), 4096);
        for (int i = 0; i < b; i++) n.add(buf.readUUID());
        return new PvpLookPacket(g, n);
    }

    public static void handle(PvpLookPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.pvp.PvpLooks.set(msg.graced, msg.noticed));
    }
}
