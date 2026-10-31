package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Secrets step 5: the floor a service lift's dial was turned to (secret.OffPlan checks it and sends the lift down). */
public record LiftRidePacket(BlockPos pos, int depth) {
    public static void encode(LiftRidePacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.pos);
        buf.writeVarInt(m.depth);
    }

    public static LiftRidePacket decode(FriendlyByteBuf buf) {
        return new LiftRidePacket(buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(LiftRidePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp != null) com.jams.relicforge.secret.OffPlan.chose(sp, msg.pos, msg.depth);
        ctx.get().setPacketHandled(true);
    }
}
