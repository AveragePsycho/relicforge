package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf473): the player's Backrooms Overtime shift (0-4, -1 when not inside), for the place's tells. */
public record OvertimePacket(int shift) {
    public static void encode(OvertimePacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.shift);
    }

    public static OvertimePacket decode(FriendlyByteBuf buf) {
        return new OvertimePacket(buf.readByte());
    }

    public static void handle(OvertimePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.backrooms.OvertimeClient.set(msg.shift));
    }
}
