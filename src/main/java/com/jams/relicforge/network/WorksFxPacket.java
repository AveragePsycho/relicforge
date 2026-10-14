package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (Runeworks): a module worked this cycle. {@code kind} is its module id, {@code pos} its keystone,
 * {@code face} the keystone's face, {@code size} its shape's size, {@code item} the last thing it worked (its bits fly);
 * rf355: {@code target} the block a Bore broke or a Reaper reaped ({@link #NO_TARGET} for none) and {@code count} how
 * many things it worked this cycle.
 */
public record WorksFxPacket(String kind, long pos, byte face, int size, ItemStack item, long target, int count) {
    public static final long NO_TARGET = Long.MIN_VALUE;

    public static void encode(WorksFxPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.kind, 32);
        buf.writeLong(msg.pos);
        buf.writeByte(msg.face);
        buf.writeVarInt(msg.size);
        buf.writeItem(msg.item);
        buf.writeLong(msg.target);
        buf.writeVarInt(msg.count);
    }

    public static WorksFxPacket decode(FriendlyByteBuf buf) {
        return new WorksFxPacket(buf.readUtf(32), buf.readLong(), buf.readByte(), buf.readVarInt(), buf.readItem(), buf.readLong(),
                Math.min(64, buf.readVarInt()));
    }

    public static void handle(WorksFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientWorks.worked(msg));
    }
}
