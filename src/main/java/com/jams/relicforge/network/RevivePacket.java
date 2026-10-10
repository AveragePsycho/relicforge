package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf226, effect.Revival): you were brought back, so the death screen goes. */
public record RevivePacket() {
    public static void encode(RevivePacket msg, FriendlyByteBuf buf) {}

    public static RevivePacket decode(FriendlyByteBuf buf) {
        return new RevivePacket();
    }

    public static void handle(RevivePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.ClientHooks.revived());
    }
}
