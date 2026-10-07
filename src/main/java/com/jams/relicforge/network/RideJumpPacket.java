package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The jump key went down while riding (rf127): a creature you possess jumps, a Behemoth leaps. Vanilla tells the
 * server about it too, but only into a field nothing outside the entity can read, so the client says it here.
 * rf135: it says when the key comes back up too ({@code down} false), so a Behemoth knows jump is held.
 */
public record RideJumpPacket(boolean down) {
    public static void encode(RideJumpPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.down);
    }

    public static RideJumpPacket decode(FriendlyByteBuf buf) {
        return new RideJumpPacket(buf.readBoolean());
    }

    public static void handle(RideJumpPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || !player.isPassenger()) return;
        if (!msg.down) {
            com.jams.relicforge.rank.Behemoth.jump(player, false);
            return;
        }
        if (!com.jams.relicforge.rank.Possession.jump(player)) com.jams.relicforge.rank.Behemoth.jump(player, true);
    }
}
