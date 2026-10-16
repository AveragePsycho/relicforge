package com.jams.relicforge.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Server to client, while the Pocket screen is open: every pile, the room, and the switches. */
public record PocketContentsPacket(List<PickerOpenPacket.Entry> piles, int tier, long capacity, long total, int autoStow,
                                   List<String> remembered) {
    public static void encode(PocketContentsPacket msg, FriendlyByteBuf buf) {
        PickerOpenPacket.writeEntries(buf, msg.piles);
        buf.writeVarInt(msg.tier);
        buf.writeVarLong(msg.capacity);
        buf.writeVarLong(msg.total);
        buf.writeVarInt(msg.autoStow);
        buf.writeVarInt(msg.remembered.size());
        for (String s : msg.remembered) buf.writeUtf(s, 64);
    }

    public static PocketContentsPacket decode(FriendlyByteBuf buf) {
        List<PickerOpenPacket.Entry> piles = PickerOpenPacket.readEntries(buf);
        int tier = buf.readVarInt();
        long capacity = buf.readVarLong(), total = buf.readVarLong();
        int stow = buf.readVarInt();
        int n = Math.min(buf.readVarInt(), 64);
        List<String> rem = new ArrayList<>();
        for (int i = 0; i < n; i++) rem.add(buf.readUtf(64));
        return new PocketContentsPacket(piles, tier, capacity, total, stow, rem);
    }

    public static void handle(PocketContentsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.pocket.ClientPocket.apply(msg));
    }

}
