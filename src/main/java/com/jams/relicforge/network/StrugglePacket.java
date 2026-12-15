package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: the held player's struggle prompt (struggle.Struggles): show it at a fill, hide it, or burst free. */
public record StrugglePacket(byte op, float share) {
    public static final byte SHOW = 0, HIDE = 1, FREE = 2;

    public static void encode(StrugglePacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.op);
        buf.writeByte(Math.round(Math.max(0, Math.min(1, msg.share)) * 255));
    }

    public static StrugglePacket decode(FriendlyByteBuf buf) {
        return new StrugglePacket(buf.readByte(), (buf.readByte() & 0xFF) / 255f);
    }

    public static void handle(StrugglePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.struggle.StruggleHud.receive(msg.op, msg.share));
    }
}
