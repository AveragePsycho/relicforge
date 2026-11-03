package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Secrets step 6: a seal site's House Script panel: its lamps (one per Fact wanted there, how many lit). {@code keys}
 * (audit rf675): whether anything still wanted there is keyed; without, the panel is its lamps only. {@code only}: the
 * glyphs it has keys for (a lift's call plate), empty for all.
 */
public record SealPanelPacket(BlockPos pos, int lamps, int lit, boolean keys, int[] only, int[] stamps) {
    /** A panel with every glyph's key. */
    public SealPanelPacket(BlockPos pos, int lamps, int lit, boolean keys) {
        this(pos, lamps, lit, keys, new int[0], new int[0]);
    }

    /** As the canonical one, with no seal stamps pressed into the plate. */
    public SealPanelPacket(BlockPos pos, int lamps, int lit, boolean keys, int[] only) {
        this(pos, lamps, lit, keys, only, new int[0]);
    }

    public static void encode(SealPanelPacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.pos);
        buf.writeVarInt(m.lamps);
        buf.writeVarInt(m.lit);
        buf.writeBoolean(m.keys);
        buf.writeVarIntArray(m.only);   // a call plate's few keys (empty: all of them)
        buf.writeVarIntArray(m.stamps); // final review Q1 A: the stamps of the seals answered here
    }

    public static SealPanelPacket decode(FriendlyByteBuf buf) {
        return new SealPanelPacket(buf.readBlockPos(), Math.min(buf.readVarInt(), 64), buf.readVarInt(), buf.readBoolean(), buf.readVarIntArray(64), buf.readVarIntArray(16));
    }

    public static void handle(SealPanelPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.secret.SealPanelScreen.open(msg));
        ctx.get().setPacketHandled(true);
    }
}
