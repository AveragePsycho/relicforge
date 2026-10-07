package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client (rf100): a flare started here; the client flies it from the same start and seed. */
public record FlarePacket(double x, double y, double z, long seed, int ticks, int rarity, List<String> elements) {

    public static void encode(FlarePacket msg, FriendlyByteBuf buf) {
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeLong(msg.seed);
        buf.writeVarInt(msg.ticks);
        buf.writeByte(msg.rarity);
        buf.writeVarInt(msg.elements.size());
        for (String e : msg.elements) buf.writeUtf(e, 32);
    }

    public static FlarePacket decode(FriendlyByteBuf buf) {
        double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
        long seed = buf.readLong();
        int ticks = Math.min(buf.readVarInt(), 20 * 120);
        int rarity = buf.readByte();
        int n = buf.readVarInt();
        List<String> elements = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String e = buf.readUtf(32);
            if (i < 8) elements.add(e);
        }
        return new FlarePacket(x, y, z, seed, ticks, rarity, elements);
    }

    public static void handle(FlarePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientLights.flare(msg));
    }
}
