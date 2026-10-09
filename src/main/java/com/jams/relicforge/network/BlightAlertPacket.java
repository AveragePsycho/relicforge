package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: a Hive was alerted. Each creature flares after its delay (in ticks) and holds still for a beat. */
public record BlightAlertPacket(int[] ids, int[] delays) {
    public static void encode(BlightAlertPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.ids.length);
        for (int i = 0; i < msg.ids.length; i++) {
            buf.writeVarInt(msg.ids[i]);
            buf.writeVarInt(msg.delays[i]);
        }
    }

    public static BlightAlertPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 4096);
        int[] ids = new int[n], delays = new int[n];
        for (int i = 0; i < n; i++) {
            ids[i] = buf.readVarInt();
            delays[i] = buf.readVarInt();
        }
        return new BlightAlertPacket(ids, delays);
    }

    public static void handle(BlightAlertPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.ClientBlight.alert(msg));
    }
}
