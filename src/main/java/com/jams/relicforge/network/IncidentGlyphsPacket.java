package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Server to client (secrets step 9): the Incidents divider's redactions in this world's House Script, by page name. */
public record IncidentGlyphsPacket(Map<String, int[]> glyphs) {
    public static void encode(IncidentGlyphsPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.glyphs.size());
        for (Map.Entry<String, int[]> e : m.glyphs.entrySet()) {
            buf.writeUtf(e.getKey(), 64);
            buf.writeVarIntArray(e.getValue());
        }
    }

    public static IncidentGlyphsPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 64);
        Map<String, int[]> out = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) out.put(buf.readUtf(64), buf.readVarIntArray(16));
        return new IncidentGlyphsPacket(out);
    }

    public static void handle(IncidentGlyphsPacket m, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.advancement.IncidentGlyphs.set(m.glyphs()));
        ctx.get().setPacketHandled(true);
    }
}
