package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client (secrets carriers, rf654): the sky's glyph lines, each with its hour and where on the dome it shows. */
/** Audit 2026-11-04 Q3 A: also carries the building clock's offset ({@link com.jams.relicforge.core.secret.HouseClock}). */
public record SkyGlyphsPacket(List<Line> lines, long houseOffset) {
    public record Line(int[] glyphs, int hour, float yaw, float elevation) {}

    public static void encode(SkyGlyphsPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.lines.size());
        for (Line l : m.lines) {
            buf.writeVarIntArray(l.glyphs());
            buf.writeVarInt(l.hour());
            buf.writeFloat(l.yaw());
            buf.writeFloat(l.elevation());
        }
        buf.writeLong(m.houseOffset);
    }

    public static SkyGlyphsPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 32);
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new Line(buf.readVarIntArray(16), buf.readVarInt(), buf.readFloat(), buf.readFloat()));
        return new SkyGlyphsPacket(out, buf.readLong());
    }

    public static void handle(SkyGlyphsPacket m, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.core.secret.HouseClock.clientOffset = m.houseOffset();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.secret.SkyGlyphRender.set(m.lines()));
        ctx.get().setPacketHandled(true);
    }
}
