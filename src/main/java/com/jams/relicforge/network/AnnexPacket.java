package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (Annex step 3): the region's Attention, once a second while you're in the Annex, for the HUD ring. */
public record AnnexPacket(float attention) {
    public static void encode(AnnexPacket m, FriendlyByteBuf buf) {
        buf.writeFloat(m.attention);
    }

    public static AnnexPacket decode(FriendlyByteBuf buf) {
        return new AnnexPacket(buf.readFloat());
    }

    public static void handle(AnnexPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.HaulHud.attention(msg.attention()));
    }
}
