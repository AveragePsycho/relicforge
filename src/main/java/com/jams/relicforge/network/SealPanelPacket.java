package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Secrets step 6: a seal site's House Script panel: its lamps (one per Fact wanted there, how many lit). {@code keys}
 * (audit rf675): whether anything still wanted there is keyed; without, the panel is its lamps only.
 */
public record SealPanelPacket(BlockPos pos, int lamps, int lit, boolean keys) {
    public static void encode(SealPanelPacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.pos);
        buf.writeVarInt(m.lamps);
        buf.writeVarInt(m.lit);
        buf.writeBoolean(m.keys);
    }

    public static SealPanelPacket decode(FriendlyByteBuf buf) {
        return new SealPanelPacket(buf.readBlockPos(), Math.min(buf.readVarInt(), 64), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(SealPanelPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.secret.SealPanelScreen.open(msg));
        ctx.get().setPacketHandled(true);
    }
}
