package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (outbreak brief B): one horde snapshot as core.horde.HordeWire bytes, plus the ids that left this
 * player's view since the last one (promoted to real entities, killed, folded back, out of range), so the client
 * drops their stand-ins at once instead of letting them linger over the entity that replaced them. {@code tint}: the
 * testbench's swap view (crowd figures drawn blue).
 */
public record HordePacket(byte[] snapshot, int[] gone, boolean tint) {
    public static void encode(HordePacket p, FriendlyByteBuf buf) {
        buf.writeByteArray(p.snapshot);
        buf.writeVarIntArray(p.gone);
        buf.writeBoolean(p.tint);
    }

    public static HordePacket decode(FriendlyByteBuf buf) {
        return new HordePacket(buf.readByteArray(1 << 16), buf.readVarIntArray(4096), buf.readBoolean());
    }

    public static void handle(HordePacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.horde.HordeClient.receive(msg));
    }
}
