package com.jams.relicforge.barrier;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (Barrier Arts): every box of force standing in the player's dimension now. An empty list clears them.
 * Flags: 1 crushing, 2 nested (a second box inside), 4 a payload's small box.
 */
public record BarrierPacket(List<Entry> boxes) {
    public record Entry(int id, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int flags) {}

    public static void encode(BarrierPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.boxes.size());
        for (Entry e : msg.boxes) {
            buf.writeVarInt(e.id());
            buf.writeFloat(e.x0());
            buf.writeFloat(e.y0());
            buf.writeFloat(e.z0());
            buf.writeFloat(e.x1());
            buf.writeFloat(e.y1());
            buf.writeFloat(e.z1());
            buf.writeInt(e.rgb());
            buf.writeByte(e.flags());
        }
    }

    public static BarrierPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 512);
        List<Entry> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(new Entry(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readInt(), buf.readByte()));
        }
        return new BarrierPacket(out);
    }

    public static void handle(BarrierPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.barrier.ClientBarriers.set(msg.boxes));
    }
}
