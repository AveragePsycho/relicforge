package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Strange side OP2f: whether the Off-Plan floor the player stands on is a Quiet floor (client.secret.QuietFloor muffles it). */
public record QuietFloorPacket(boolean quiet) {
    public static void encode(QuietFloorPacket m, FriendlyByteBuf buf) {
        buf.writeBoolean(m.quiet);
    }

    public static QuietFloorPacket decode(FriendlyByteBuf buf) {
        return new QuietFloorPacket(buf.readBoolean());
    }

    public static void handle(QuietFloorPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.secret.QuietFloor.set(msg.quiet));
        ctx.get().setPacketHandled(true);
    }
}
