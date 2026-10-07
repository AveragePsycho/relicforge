package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The jump key went down while riding (rf127): a creature you possess jumps, a Behemoth leaps. Vanilla tells the
 * server about it too, but only into a field nothing outside the entity can read, so the client says it here.
 */
public record RideJumpPacket() {
    public static void encode(RideJumpPacket msg, FriendlyByteBuf buf) {}

    public static RideJumpPacket decode(FriendlyByteBuf buf) {
        return new RideJumpPacket();
    }

    public static void handle(RideJumpPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || !player.isPassenger()) return;
        if (!com.jams.relicforge.rank.Possession.jump(player)) com.jams.relicforge.rank.Behemoth.jump(player);
    }
}
