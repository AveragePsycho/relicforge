package com.jams.relicforge.network;

import com.jams.relicforge.client.ClientPresses;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf258): where one relic slot's presses stand (cast.Presses), for the core HUD: a timed press held
 * since {@code holdStart} (-1: none), the kit step done and of how many, and when its window opened ({@code step} 0:
 * none), and an aim mark at {@code mark} until {@code markUntil} (0: none). Times are game times. Sent whole on any
 * change to that slot.
 */
public record PressStatePacket(int slot, long holdStart, int step, int steps, long stepAt, Vec3 mark, long markUntil) {

    public static void encode(PressStatePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.slot);
        buf.writeLong(msg.holdStart);
        buf.writeVarInt(msg.step);
        buf.writeVarInt(msg.steps);
        buf.writeLong(msg.stepAt);
        buf.writeDouble(msg.mark.x);
        buf.writeDouble(msg.mark.y);
        buf.writeDouble(msg.mark.z);
        buf.writeLong(msg.markUntil);
    }

    public static PressStatePacket decode(FriendlyByteBuf buf) {
        return new PressStatePacket(buf.readVarInt(), buf.readLong(), buf.readVarInt(), buf.readVarInt(), buf.readLong(),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readLong());
    }

    public static void handle(PressStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ClientPresses.accept(msg);
    }
}
