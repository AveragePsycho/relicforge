package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf102): something a machine array moved, flying from {@code from} to {@code to}: an
 * item ferried, reaped, sown or crafted ({@code stack}), or for a signal a chip of the carved block
 * ({@code block}, a block state id) flicked to the array that hears it.
 */
public record MachineFxPacket(byte kind, Vec3 from, Vec3 to, ItemStack stack, int block) {
    public static final byte ITEM = 0, SIGNAL = 1;

    public static void encode(MachineFxPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.kind);
        buf.writeDouble(msg.from.x).writeDouble(msg.from.y).writeDouble(msg.from.z);
        buf.writeDouble(msg.to.x).writeDouble(msg.to.y).writeDouble(msg.to.z);
        buf.writeItem(msg.stack);
        buf.writeVarInt(msg.block);
    }

    public static MachineFxPacket decode(FriendlyByteBuf buf) {
        byte kind = buf.readByte();
        Vec3 from = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 to = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        return new MachineFxPacket(kind, from, to, buf.readItem(), buf.readVarInt());
    }

    public static void handle(MachineFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientFlights.receive(msg));
    }
}
