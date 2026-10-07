package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf92): a carved array fired: its block jolts out of the wall and its grooves spit grit. */
public record ArrayFxPacket(long pos, byte face, int color) {
    public static void encode(ArrayFxPacket msg, FriendlyByteBuf buf) {
        buf.writeLong(msg.pos);
        buf.writeByte(msg.face);
        buf.writeInt(msg.color);
    }

    public static ArrayFxPacket decode(FriendlyByteBuf buf) {
        return new ArrayFxPacket(buf.readLong(), buf.readByte(), buf.readInt());
    }

    public static void handle(ArrayFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientInscriptions.fired(msg));
    }
}
