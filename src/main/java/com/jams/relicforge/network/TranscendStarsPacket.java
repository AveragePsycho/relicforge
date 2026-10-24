package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client (Transcendent): the overworld sky's fixed stars, one per Transcendent relic, as yaw and pitch pairs. */
public record TranscendStarsPacket(List<float[]> stars) {
    public static void encode(TranscendStarsPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.stars.size());
        for (float[] s : msg.stars) {
            buf.writeFloat(s[0]);
            buf.writeFloat(s[1]);
        }
    }

    public static TranscendStarsPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(4096, buf.readVarInt());
        List<float[]> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(new float[] {buf.readFloat(), buf.readFloat()});
        return new TranscendStarsPacket(out);
    }

    public static void handle(TranscendStarsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.TranscendStars.apply(msg));
    }
}
