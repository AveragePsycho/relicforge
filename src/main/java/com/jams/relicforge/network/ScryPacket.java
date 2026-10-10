package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf225, effect.Illusions): the player's sight goes into {@code entityId} for {@code ticks}. */
public record ScryPacket(int entityId, int ticks) {
    public static void encode(ScryPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeVarInt(msg.ticks);
    }

    public static ScryPacket decode(FriendlyByteBuf buf) {
        return new ScryPacket(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(ScryPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientScry.start(msg));
    }
}
