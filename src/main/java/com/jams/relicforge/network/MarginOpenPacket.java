package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (New Leaf, the Margin): the reader's Margin ({@code PlayerStats.saveMargin}), their level and
 * pages, each page's Path ink, whether they stand at a board, their Erasures, this run's Ascendancy and Path, and the Inkstones carried; open the screen, or refresh it. {@code at}
 * and {@code source} are the Ledger's, sent back with each action.
 */
public record MarginOpenPacket(CompoundTag book, int level, int pages, int[] inks, boolean atBoard, boolean freeErase, int slips,
                               BlockPos at, String source, boolean open, CompoundTag ascend, String path, java.util.List<String> stones) {
    public static void encode(MarginOpenPacket m, FriendlyByteBuf buf) {
        buf.writeNbt(m.book);
        buf.writeVarInt(m.level);
        buf.writeVarInt(m.pages);
        buf.writeVarIntArray(m.inks);
        buf.writeBoolean(m.atBoard);
        buf.writeBoolean(m.freeErase);
        buf.writeVarInt(m.slips);
        buf.writeBlockPos(m.at);
        buf.writeUtf(m.source, 128);
        buf.writeBoolean(m.open);
        buf.writeNbt(m.ascend);
        buf.writeUtf(m.path, 64);
        buf.writeCollection(m.stones, (b, x) -> b.writeUtf(x, 512));
    }

    public static MarginOpenPacket decode(FriendlyByteBuf buf) {
        CompoundTag t = buf.readNbt();
        return new MarginOpenPacket(t == null ? new CompoundTag() : t, buf.readVarInt(), buf.readVarInt(), buf.readVarIntArray(16), buf.readBoolean(),
                buf.readBoolean(), buf.readVarInt(), buf.readBlockPos(), buf.readUtf(128), buf.readBoolean(), orEmpty(buf.readNbt()), buf.readUtf(64),
                buf.readList(b -> b.readUtf(512)));
    }

    private static CompoundTag orEmpty(CompoundTag t) {
        return t == null ? new CompoundTag() : t;
    }

    public static void handle(MarginOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.leaf.ClientMargin.open(msg));
    }
}
