package com.jams.relicforge.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf398, Research): by its "Kind": a Finding's slip sliding in ("toast"), the player's own worn titles
 * ("self", for their loadout on the client), or players' shown titles ("names", by UUID; "" for none).
 */
public record ResearchPacket(CompoundTag tag) {
    public static void encode(ResearchPacket m, FriendlyByteBuf buf) {
        buf.writeNbt(m.tag);
    }

    public static ResearchPacket decode(FriendlyByteBuf buf) {
        CompoundTag t = buf.readNbt();
        return new ResearchPacket(t == null ? new CompoundTag() : t);
    }

    public static void handle(ResearchPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.research.ClientResearch.handle(msg.tag));
    }
}
