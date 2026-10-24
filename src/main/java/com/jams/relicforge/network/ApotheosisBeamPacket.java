package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (the Apotheosis Engine's Mythic beacon): a beam stands from the crucible's floor at {@code base} out of
 * its mouth at {@code top} and up into the sky, in {@code rgb}, for {@code ticks} more ticks unless told again. Sent to the
 * whole dimension, so everyone sees a Mythic rising from far off: that's its only announcement.
 */
public record ApotheosisBeamPacket(BlockPos base, int top, int rgb, int ticks) {
    public static void encode(ApotheosisBeamPacket msg, FriendlyByteBuf buf) {
        buf.writeBlockPos(msg.base);
        buf.writeVarInt(msg.top);
        buf.writeInt(msg.rgb);
        buf.writeVarInt(msg.ticks);
    }

    public static ApotheosisBeamPacket decode(FriendlyByteBuf buf) {
        return new ApotheosisBeamPacket(buf.readBlockPos(), buf.readVarInt(), buf.readInt(), buf.readVarInt());
    }

    public static void handle(ApotheosisBeamPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ApotheosisBeams.apply(msg));
    }
}
