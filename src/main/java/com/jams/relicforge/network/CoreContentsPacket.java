package com.jams.relicforge.network;

import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client: what is in each core slot, then each trinket slot, then the Kit's. Sent only when it changes. */
public record CoreContentsPacket(List<ItemStack> stacks) {
    public static void encode(CoreContentsPacket msg, FriendlyByteBuf buf) {
        for (int i = 0; i < SpatialCore.SLOTS + SpatialCore.TRINKETS + SpatialCore.KIT; i++) buf.writeItem(msg.stacks.get(i));
    }

    public static CoreContentsPacket decode(FriendlyByteBuf buf) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < SpatialCore.SLOTS + SpatialCore.TRINKETS + SpatialCore.KIT; i++) stacks.add(buf.readItem());
        return new CoreContentsPacket(stacks);
    }

    public static void handle(CoreContentsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        // ClientCoreState only uses common classes, so referencing it here is dedicated-server safe.
        ClientCoreState.applyContents(msg.stacks);
    }
}
