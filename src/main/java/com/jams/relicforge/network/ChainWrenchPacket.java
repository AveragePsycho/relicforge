package com.jams.relicforge.network;

import com.jams.relicforge.effect.ChainService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server (rf80): a chained player swung at their chains (ChainService.wrench; the server rate-limits it). */
public record ChainWrenchPacket() {

    public static void encode(ChainWrenchPacket msg, FriendlyByteBuf buf) {}

    public static ChainWrenchPacket decode(FriendlyByteBuf buf) {
        return new ChainWrenchPacket();
    }

    public static void handle(ChainWrenchPacket msg, Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player != null) ChainService.wrench(player);
    }
}
