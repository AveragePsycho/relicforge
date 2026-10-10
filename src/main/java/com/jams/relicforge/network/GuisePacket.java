package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf223): a player took the shape of a creature ({@code entity} its type id), or "" when it falls away. */
public record GuisePacket(int entityId, String entity) {
    public static void encode(GuisePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeUtf(msg.entity, 128);
    }

    public static GuisePacket decode(FriendlyByteBuf buf) {
        return new GuisePacket(buf.readVarInt(), buf.readUtf(128));
    }

    public static void handle(GuisePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientGuises.apply(msg));
    }
}
