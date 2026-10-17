package com.jams.relicforge.network;

import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.core.archivist.Stage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: the world's finale state (archivist.ArchivistState), into {@link ArchivistClient}. */
public record ArchivistPacket(Stage stage, int corruption, long since, int armsBlighted, int armsFreed, int anchorsCut, int tearX, int tearZ, int strikes) {
    public static void encode(ArchivistPacket m, FriendlyByteBuf buf) {
        buf.writeEnum(m.stage);
        buf.writeVarInt(m.corruption);
        buf.writeLong(m.since);
        buf.writeVarInt(m.armsBlighted);
        buf.writeVarInt(m.armsFreed);
        buf.writeVarInt(m.anchorsCut);
        buf.writeInt(m.tearX);
        buf.writeInt(m.tearZ);
        buf.writeVarInt(m.strikes);
    }

    public static ArchivistPacket decode(FriendlyByteBuf buf) {
        return new ArchivistPacket(buf.readEnum(Stage.class), buf.readVarInt(), buf.readLong(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readInt(), buf.readInt(), buf.readVarInt());
    }

    public static void handle(ArchivistPacket m, Supplier<NetworkEvent.Context> ctx) {
        ArchivistClient.set(m.stage, m.corruption, m.since, m.armsBlighted, m.armsFreed, m.anchorsCut);
        ArchivistClient.tear(m.tearX, m.tearZ, m.strikes);
    }
}
