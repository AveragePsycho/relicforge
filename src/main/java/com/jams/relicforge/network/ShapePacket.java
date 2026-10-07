package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf120): what a player's {@code metamorph} relic has grown on them. {@code worn} and {@code carried}
 * are comma lists of shape ids (core.shape.Worn); {@code apex} is the full body's genome as JSON while they are it,
 * else empty; {@code biomass} only means something to the player themselves. An empty {@code carried} means the relic
 * is off.
 */
public record ShapePacket(int entityId, String worn, String carried, int tint, String apex, float biomass, boolean canApex) {
    public static ShapePacket off(int entityId, float biomass) {
        return new ShapePacket(entityId, "", "", 0xFFFFFF, "", biomass, false);
    }

    public boolean on() {
        return !carried.isEmpty();
    }

    public static void encode(ShapePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeUtf(msg.worn);
        buf.writeUtf(msg.carried);
        buf.writeInt(msg.tint);
        buf.writeUtf(msg.apex, 32767);
        buf.writeFloat(msg.biomass);
        buf.writeBoolean(msg.canApex);
    }

    public static ShapePacket decode(FriendlyByteBuf buf) {
        return new ShapePacket(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readInt(), buf.readUtf(32767), buf.readFloat(),
                buf.readBoolean());
    }

    public static void handle(ShapePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.shape.ClientShapes.apply(msg));
    }
}
