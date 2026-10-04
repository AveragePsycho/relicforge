package com.jams.relicforge.network;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.data.AxisDataLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The server's relic datapack files, so the client builds the identical axis pool. Sent in
 * chunks (a big pack would overflow one packet); the client installs the pool on the last one.
 */
public record AxisSyncPacket(List<PoolLoader.RawFile> files, boolean first, boolean last) {
    public static final int MAX_FILE_CHARS = 200_000;
    /** Rough bytes per packet, well under the 1 MiB client-bound payload limit. */
    private static final int CHUNK_CHARS = 300_000;

    private static final List<PoolLoader.RawFile> PENDING = new ArrayList<>();

    /** Splits the files into packets. */
    public static List<AxisSyncPacket> chunks(List<PoolLoader.RawFile> files) {
        List<AxisSyncPacket> out = new ArrayList<>();
        List<PoolLoader.RawFile> chunk = new ArrayList<>();
        int size = 0;
        for (PoolLoader.RawFile f : files) {
            int len = f.text().length() + f.path().length() + 64;
            if (!chunk.isEmpty() && size + len > CHUNK_CHARS) {
                out.add(new AxisSyncPacket(chunk, out.isEmpty(), false));
                chunk = new ArrayList<>();
                size = 0;
            }
            chunk.add(f);
            size += len;
        }
        out.add(new AxisSyncPacket(chunk, out.isEmpty(), true));
        return out;
    }

    public static void encode(AxisSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.first);
        buf.writeBoolean(msg.last);
        buf.writeVarInt(msg.files.size());
        for (PoolLoader.RawFile f : msg.files) {
            buf.writeUtf(f.namespace(), 256);
            buf.writeUtf(f.path(), 1024);
            buf.writeUtf(f.text(), MAX_FILE_CHARS);
        }
    }

    public static AxisSyncPacket decode(FriendlyByteBuf buf) {
        boolean first = buf.readBoolean(), last = buf.readBoolean();
        int n = buf.readVarInt();
        List<PoolLoader.RawFile> files = new ArrayList<>(n);
        for (int i = 0; i < n; i++) files.add(new PoolLoader.RawFile(buf.readUtf(256), buf.readUtf(1024), buf.readUtf(MAX_FILE_CHARS)));
        return new AxisSyncPacket(files, first, last);
    }

    public static void handle(AxisSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        // In singleplayer the integrated server already installed this pool in the shared statics.
        boolean local = ctx.get().getNetworkManager().isMemoryConnection();
        ctx.get().enqueueWork(() -> {
            if (local) {
                // The pool is shared, but the client's boons were worked out from the old one.
                if (msg.last) com.jams.relicforge.client.ClientCoreState.refreshLoadout();
                return;
            }
            if (msg.first) PENDING.clear();
            PENDING.addAll(msg.files);
            if (msg.last) {
                AxisDataLoader.applyFiles(List.copyOf(PENDING), "the server");
                PENDING.clear();
                com.jams.relicforge.client.ClientCoreState.refreshLoadout();
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
