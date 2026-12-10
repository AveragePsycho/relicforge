package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (Assemblies step 3): the Assembly Bench as it stands for the piece in the smith's hand. Sent when the
 * bench opens and after every change, so the screen only ever draws what the server holds.
 *
 * @param seed     the next seating gesture's seed (core.assembly.SeatGame)
 * @param window   how forgiving seating is here (a longer bench, a partner at the vise)
 * @param flags    {@link #GAUGE}, {@link #LAMP}, {@link #BUTT}, {@link #VISE}
 * @param record   the forging record: each step's lang key and how well it went
 * @param slots    the piece's slots, in tree order
 * @param stats    the stat bars, now
 * @param cands    every part on offer (pack and racks) for any slot, with the bars it would give
 */
public record AssemblyViewPacket(BlockPos pos, boolean offhand, long seed, double window, int flags, double strain, double budget,
                                 List<Line> record, List<Slot> slots, List<Stat> stats, List<Cand> cands) {
    public static final int GAUGE = 1, LAMP = 2, BUTT = 4, VISE = 8;

    /** A line of the forging record. */
    public record Line(String key, double share) {}

    /** A slot: its id, depth in the tree, its name's lang key, what's seated (empty for none), its gesture and seat. */
    public record Slot(String id, int depth, String label, ItemStack filled, String gesture, String seat, boolean locked) {}

    /** A stat bar: its key, value and the bar's full length. */
    public record Stat(String key, double value, double max) {}

    /** A part on offer: the slot it goes in, where it is ("inv:12", "rack:i"), the item, whether it fits, the bars with it. */
    public record Cand(String slot, String ref, ItemStack item, boolean fits, List<Double> ghost) {}

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    public static void encode(AssemblyViewPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.offhand);
        buf.writeLong(p.seed);
        buf.writeDouble(p.window);
        buf.writeVarInt(p.flags);
        buf.writeDouble(p.strain);
        buf.writeDouble(p.budget);
        buf.writeCollection(p.record, (b, l) -> {
            b.writeUtf(l.key, 96);
            b.writeDouble(l.share);
        });
        buf.writeCollection(p.slots, (b, s) -> {
            b.writeUtf(s.id, 64);
            b.writeVarInt(s.depth);
            b.writeUtf(s.label, 128);
            b.writeItem(s.filled);
            b.writeUtf(s.gesture, 16);
            b.writeUtf(s.seat, 16);
            b.writeBoolean(s.locked);
        });
        buf.writeCollection(p.stats, (b, s) -> {
            b.writeUtf(s.key, 64);
            b.writeDouble(s.value);
            b.writeDouble(s.max);
        });
        buf.writeCollection(p.cands, (b, c) -> {
            b.writeUtf(c.slot, 64);
            b.writeUtf(c.ref, 32);
            b.writeItem(c.item);
            b.writeBoolean(c.fits);
            b.writeCollection(c.ghost, FriendlyByteBuf::writeDouble);
        });
    }

    public static AssemblyViewPacket decode(FriendlyByteBuf buf) {
        return new AssemblyViewPacket(buf.readBlockPos(), buf.readBoolean(), buf.readLong(), buf.readDouble(), buf.readVarInt(),
                buf.readDouble(), buf.readDouble(),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 16), b -> new Line(b.readUtf(96), b.readDouble())),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 64), b -> new Slot(b.readUtf(64), b.readVarInt(), b.readUtf(128),
                        b.readItem(), b.readUtf(16), b.readUtf(16), b.readBoolean())),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 32), b -> new Stat(b.readUtf(64), b.readDouble(), b.readDouble())),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 256), b -> new Cand(b.readUtf(64), b.readUtf(32), b.readItem(),
                        b.readBoolean(), b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 32), FriendlyByteBuf::readDouble))));
    }

    public static void handle(AssemblyViewPacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.client.workshop.AssemblyBenchScreen.show(msg);
    }
}
