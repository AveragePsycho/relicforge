package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf100): a player vanished or was revealed. */
public record VanishPacket(int entityId, boolean hidden) {
    public static void encode(VanishPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.hidden);
    }

    public static VanishPacket decode(FriendlyByteBuf buf) {
        return new VanishPacket(buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(VanishPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientVanish.apply(msg));
    }
}
