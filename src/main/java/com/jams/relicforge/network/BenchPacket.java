package com.jams.relicforge.network;

import com.jams.relicforge.core.perf.BenchReport;
import com.jams.relicforge.core.perf.PerfProbe;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (horde benchmark, W0): {@link #START} recording a station, {@link #STOP} it (the client answers
 * with a {@link Result}), {@link #FINISH} the run (the client answers with its overall {@link Result}, station -1).
 */
public record BenchPacket(int op, int station) {
    public static final int START = 0, STOP = 1, FINISH = 2;

    public static void encode(BenchPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.op);
        buf.writeVarInt(p.station + 1);
    }

    public static BenchPacket decode(FriendlyByteBuf buf) {
        return new BenchPacket(buf.readVarInt(), buf.readVarInt() - 1);
    }

    public static void handle(BenchPacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.perf.BenchClient.receive(msg));
    }

    /** Client to server: the client's side of one station (or station -1: the whole run). */
    public record Result(int station, BenchReport.Side side) {
        private static final int MAX_ENTRIES = 256;

        public static void encode(Result r, FriendlyByteBuf buf) {
            buf.writeVarInt(r.station + 1);
            buf.writeVarInt(r.side.sections.size());
            for (var e : r.side.sections.entrySet()) {
                PerfProbe.Stats s = e.getValue();
                buf.writeUtf(e.getKey(), 128);
                buf.writeBoolean(s.counter());
                buf.writeVarInt(s.count());
                buf.writeDouble(s.mean());
                buf.writeDouble(s.p50());
                buf.writeDouble(s.p95());
                buf.writeDouble(s.p99());
                buf.writeDouble(s.p999());
                buf.writeDouble(s.max());
                buf.writeVarIntArray(s.over());
            }
            buf.writeVarInt(r.side.facts.size());
            for (var e : r.side.facts.entrySet()) {
                buf.writeUtf(e.getKey(), 128);
                buf.writeDouble(e.getValue());
            }
        }

        public static Result decode(FriendlyByteBuf buf) {
            int station = buf.readVarInt() - 1;
            BenchReport.Side side = new BenchReport.Side();
            int n = Math.min(buf.readVarInt(), MAX_ENTRIES);
            for (int i = 0; i < n; i++) {
                String name = buf.readUtf(128);
                boolean counter = buf.readBoolean();
                int count = buf.readVarInt();
                double mean = buf.readDouble(), p50 = buf.readDouble(), p95 = buf.readDouble(), p99 = buf.readDouble(),
                        p999 = buf.readDouble(), max = buf.readDouble();
                int[] over = buf.readVarIntArray(16);
                side.sections.put(name, new PerfProbe.Stats(count, mean, p50, p95, p99, p999, max, counter, over));
            }
            int f = Math.min(buf.readVarInt(), MAX_ENTRIES);
            for (int i = 0; i < f; i++) side.facts.put(buf.readUtf(128), buf.readDouble());
            return new Result(station, side);
        }

        public static void handle(Result msg, Supplier<NetworkEvent.Context> ctx) {
            var sender = ctx.get().getSender();
            if (sender != null) com.jams.relicforge.command.HordeBenchCommand.clientResult(sender, msg.station, msg.side);
        }
    }
}
