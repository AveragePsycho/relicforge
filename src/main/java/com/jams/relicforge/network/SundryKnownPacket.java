package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Supplier;

/** Sundries (S7 A): the kinds this player has seen used, so their tooltips read plainly. */
public record SundryKnownPacket(Set<String> kinds) {
    public static void encode(SundryKnownPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.kinds.size());
        for (String k : msg.kinds) buf.writeUtf(k, 128);
    }

    public static SundryKnownPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(4096, buf.readVarInt());
        Set<String> kinds = new LinkedHashSet<>();
        for (int i = 0; i < n; i++) kinds.add(buf.readUtf(128));
        return new SundryKnownPacket(kinds);
    }

    public static void handle(SundryKnownPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.sundry.ClientSundries.known(msg.kinds));
    }
}
