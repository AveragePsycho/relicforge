package com.jams.relicforge.glass;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client (Looking-Glass): the entities in the glass in this dimension, and those half in it. */
public record GlassPacket(List<Integer> inside, List<Integer> half) {
    public static void encode(GlassPacket msg, FriendlyByteBuf buf) {
        write(buf, msg.inside);
        write(buf, msg.half);
    }

    public static GlassPacket decode(FriendlyByteBuf buf) {
        return new GlassPacket(read(buf), read(buf));
    }

    private static void write(FriendlyByteBuf buf, List<Integer> ids) {
        buf.writeVarInt(ids.size());
        for (int id : ids) buf.writeVarInt(id);
    }

    private static List<Integer> read(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 4096);
        List<Integer> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(buf.readVarInt());
        return out;
    }

    public static void handle(GlassPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.glass.ClientGlass.set(msg.inside, msg.half));
    }
}
