package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf750, forging rework): open the Pattern Bench at {@code pos}: the patterns it can press (artifact
 * kinds, then what it has learned), and how many clay balls the smith carries.
 */
public record BenchOpenPacket(BlockPos pos, List<String> patterns, int clay) {
    public static void encode(BenchOpenPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeCollection(p.patterns, (b, s) -> b.writeUtf(s, 64));
        buf.writeVarInt(p.clay);
    }

    public static BenchOpenPacket decode(FriendlyByteBuf buf) {
        return new BenchOpenPacket(buf.readBlockPos(), buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 128), b -> b.readUtf(64)),
                buf.readVarInt());
    }

    public static void handle(BenchOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.client.workshop.PatternBenchScreen.open(msg);
    }
}
