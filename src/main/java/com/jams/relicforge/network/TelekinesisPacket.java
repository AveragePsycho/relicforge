package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf97c): something is gripped by telekinesis (effect.Telekinesis), resent every
 * half second while held; or it was thrown, or dropped. {@code block} when it is a torn-out block.
 */
public record TelekinesisPacket(int entityId, int casterId, int mode, boolean block) {

    public static final int GRIP = 0, THROW = 1, DROP = 2;

    public static void encode(TelekinesisPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeVarInt(msg.casterId);
        buf.writeByte(msg.mode);
        buf.writeBoolean(msg.block);
    }

    public static TelekinesisPacket decode(FriendlyByteBuf buf) {
        return new TelekinesisPacket(buf.readVarInt(), buf.readVarInt(), buf.readByte(), buf.readBoolean());
    }

    public static void handle(TelekinesisPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.Grip.receive(msg));
    }
}
