package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: one press of the struggle key while held (struggle.Struggles#press). */
public record StrugglePressPacket() {
    public static void encode(StrugglePressPacket msg, FriendlyByteBuf buf) {}

    public static StrugglePressPacket decode(FriendlyByteBuf buf) {
        return new StrugglePressPacket();
    }

    public static void handle(StrugglePressPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        if (p != null) com.jams.relicforge.struggle.Struggles.press(p);
    }
}
