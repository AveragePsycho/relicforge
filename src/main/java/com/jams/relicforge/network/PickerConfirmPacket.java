package com.jams.relicforge.network;

import com.jams.relicforge.pocket.PocketSpend;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

/** Client to server: the picker's "Use these" (or Cancel, with no picks), and the "Remember" tick. */
public record PickerConfirmPacket(String context, List<ItemStack> keys, List<Long> counts, boolean remember) {
    public static void encode(PickerConfirmPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.context, 64);
        int n = Math.min(msg.keys.size(), 256);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            buf.writeItem(msg.keys.get(i).copyWithCount(1));
            buf.writeVarLong(msg.counts.get(i));
        }
        buf.writeBoolean(msg.remember);
    }

    public static PickerConfirmPacket decode(FriendlyByteBuf buf) {
        String context = buf.readUtf(64);
        int n = Math.min(buf.readVarInt(), 256);
        List<ItemStack> keys = new ArrayList<>();
        List<Long> counts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            keys.add(buf.readItem());
            counts.add(buf.readVarLong());
        }
        return new PickerConfirmPacket(context, keys, counts, buf.readBoolean());
    }

    public static void handle(PickerConfirmPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null) PocketSpend.confirm(player, msg.context, msg.keys, msg.counts, msg.remember);
    }
}
