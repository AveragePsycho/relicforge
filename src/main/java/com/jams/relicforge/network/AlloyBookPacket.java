package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client (rf490): the named alloys this player has made, whose Smith's Guide pages are written in. */
public record AlloyBookPacket(List<String> alloys) {
    public static void encode(AlloyBookPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.alloys.size());
        for (String s : msg.alloys) buf.writeUtf(s, 64);
    }

    public static AlloyBookPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(512, buf.readVarInt());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(buf.readUtf(64));
        return new AlloyBookPacket(out);
    }

    public static void handle(AlloyBookPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.guide.FoundAlloys.set(msg.alloys));
    }
}
