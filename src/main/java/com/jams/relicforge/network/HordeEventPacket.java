package com.jams.relicforge.network;

import com.jams.relicforge.core.horde.AgentEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (horde rework W5): what happened to crowd bodies this viewer can see this tick (a lunge, a grab, a
 * hit and where it landed, a limb lost, a death), for the crowd renderer to play ({@link AgentEvents}). Ids ascend and
 * go as gaps (0 for a second event of the same body); at most {@link #MAX} events a packet.
 */
public record HordeEventPacket(int tick, int[] ids, byte[] types, int[] args) {
    public static final int MAX = 64;

    /** Bytes on the wire, about (for the stats). */
    public int size() {
        int n = 4 + ids.length * 2;
        for (int a : args) n += a < 128 ? 1 : a < 16384 ? 2 : a < 1 << 21 ? 3 : 4;
        return n;
    }

    public static void encode(HordeEventPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.tick);
        buf.writeVarInt(p.ids.length);
        int prev = 0;
        for (int k = 0; k < p.ids.length; k++) {
            buf.writeVarInt(p.ids[k] - prev);
            prev = p.ids[k];
            buf.writeByte(p.types[k]);
            buf.writeVarInt(p.args[k]);
        }
    }

    public static HordeEventPacket decode(FriendlyByteBuf buf) {
        int tick = buf.readVarInt();
        int n = Math.min(buf.readVarInt(), 256);
        int[] ids = new int[n], args = new int[n];
        byte[] types = new byte[n];
        int prev = 0;
        for (int k = 0; k < n; k++) {
            prev += buf.readVarInt();
            ids[k] = prev;
            types[k] = buf.readByte();
            args[k] = buf.readVarInt();
        }
        return new HordeEventPacket(tick, ids, types, args);
    }

    public static void handle(HordeEventPacket msg, Supplier<NetworkEvent.Context> ctx) {
        // The client's queue (core, no client classes): the crowd renderer drains it each frame.
        for (int k = 0; k < msg.ids.length; k++) AgentEvents.CLIENT.add(msg.ids[k], msg.types[k], msg.args[k], msg.tick);
    }
}
