package com.jams.relicforge.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * Server to client: open the Pocket's pile picker for a station (or the Hearth, or a fusion), with the piles that
 * fit. {@code need} below 1 means any amount.
 */
public record PickerOpenPacket(String context, int need, boolean rememberable, boolean remembered, List<Entry> entries) {
    /** A pile as the client sees it: its item (count one), how many, and whether it is Kept. */
    public record Entry(ItemStack stack, long count, boolean kept) {}

    /** At most this many piles go over the wire in one go. */
    public static final int MAX = 4096;

    public static void writeEntries(FriendlyByteBuf buf, List<Entry> entries) {
        int n = Math.min(entries.size(), MAX);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            Entry e = entries.get(i);
            buf.writeItem(e.stack.copyWithCount(1));
            buf.writeVarLong(e.count);
            buf.writeBoolean(e.kept);
        }
    }

    public static List<Entry> readEntries(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), MAX);
        List<Entry> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(new Entry(buf.readItem(), buf.readVarLong(), buf.readBoolean()));
        return out;
    }

    public static void encode(PickerOpenPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.context, 64);
        buf.writeVarInt(msg.need);
        buf.writeBoolean(msg.rememberable);
        buf.writeBoolean(msg.remembered);
        writeEntries(buf, msg.entries);
    }

    public static PickerOpenPacket decode(FriendlyByteBuf buf) {
        return new PickerOpenPacket(buf.readUtf(64), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), readEntries(buf));
    }

    public static void handle(PickerOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.pocket.PickerScreen.open(msg));
    }
}
