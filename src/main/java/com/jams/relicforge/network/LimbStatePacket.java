package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (gore, 2026-12-10): one creature's packed limb state (core.gore.LimbState) and what it bleeds.
 * Sent to everyone tracking it when a limb's stage changes ({@code fresh}: the change just happened, so it sprays),
 * and to a player who starts seeing a creature already hurt (not fresh: nothing sprays).
 */
public record LimbStatePacket(int entityId, long state, int fluid, boolean fresh) {

    public static void encode(LimbStatePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeLong(msg.state);
        buf.writeByte(msg.fluid);
        buf.writeBoolean(msg.fresh);
    }

    public static LimbStatePacket decode(FriendlyByteBuf buf) {
        return new LimbStatePacket(buf.readVarInt(), buf.readLong(), buf.readByte(), buf.readBoolean());
    }

    public static void handle(LimbStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.gore.ClientGore.accept(msg.entityId, msg.state, msg.fluid, msg.fresh));
    }
}
