package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Secrets step 6: a line keyed in on a seal site's panel (secret.Seals checks it). */
public record SealEntryPacket(BlockPos pos, int[] glyphs) {
    public static void encode(SealEntryPacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.pos);
        buf.writeVarIntArray(m.glyphs);
    }

    public static SealEntryPacket decode(FriendlyByteBuf buf) {
        return new SealEntryPacket(buf.readBlockPos(), buf.readVarIntArray(12));
    }

    public static void handle(SealEntryPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp != null) com.jams.relicforge.secret.Seals.entered(sp, msg.pos, msg.glyphs);
        ctx.get().setPacketHandled(true);
    }
}
