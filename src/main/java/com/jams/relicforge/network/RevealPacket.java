package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf225, effect.Illusions): for {@code ticks} the player sees {@code what} within {@code radius}
 * through walls (blocks: the ids and #tags listed), outlined in the relic's {@code color}.
 */
public record RevealPacket(String what, float radius, int ticks, List<String> blocks, int color) {
    public static void encode(RevealPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.what, 32);
        buf.writeFloat(msg.radius);
        buf.writeVarInt(msg.ticks);
        buf.writeCollection(msg.blocks, (b, s) -> b.writeUtf(s, 256));
        buf.writeInt(msg.color);
    }

    public static RevealPacket decode(FriendlyByteBuf buf) {
        return new RevealPacket(buf.readUtf(32), buf.readFloat(), buf.readVarInt(),
                buf.readList(b -> b.readUtf(256)), buf.readInt());
    }

    public static void handle(RevealPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientReveal.apply(msg));
    }
}
