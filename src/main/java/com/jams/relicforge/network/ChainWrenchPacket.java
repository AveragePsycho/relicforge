package com.jams.relicforge.network;

import com.jams.relicforge.effect.ChainService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (rf97): a chained player swung at their chains (ChainService.wrench; the server
 * rate-limits it), or, with {@code length} at 0 or more, how long their own grapple's chain is now
 * (they climb and let it out on their own machine; the server passes it on so others see it).
 */
public record ChainWrenchPacket(float length) {

    public static ChainWrenchPacket wrench() {
        return new ChainWrenchPacket(-1);
    }

    public static void encode(ChainWrenchPacket msg, FriendlyByteBuf buf) {
        buf.writeFloat(msg.length);
    }

    public static ChainWrenchPacket decode(FriendlyByteBuf buf) {
        return new ChainWrenchPacket(buf.readFloat());
    }

    public static void handle(ChainWrenchPacket msg, Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player == null) return;
        if (msg.length >= 0) ChainService.grappleLength(player, msg.length);
        else ChainService.wrench(player);
    }
}
