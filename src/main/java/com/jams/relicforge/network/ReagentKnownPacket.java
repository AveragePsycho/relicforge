package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Supplier;

/** The reagents this player has used in a brew (alchemy.ReagentKnowledge), for the recipe viewer. */
public record ReagentKnownPacket(Set<String> reagents) {
    public static void encode(ReagentKnownPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.reagents.size());
        for (String r : msg.reagents) buf.writeUtf(r, 128);
    }

    public static ReagentKnownPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(4096, buf.readVarInt());
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < n; i++) out.add(buf.readUtf(128));
        return new ReagentKnownPacket(out);
    }

    public static void handle(ReagentKnownPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.alchemy.ClientReagents.known(msg.reagents));
    }
}
