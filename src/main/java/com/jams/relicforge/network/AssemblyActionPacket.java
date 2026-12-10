package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Client to server (Assemblies step 3): a change at the Assembly Bench. {@code "seat"}: the part at {@code ref} seated in
 * {@code slot} by the gesture logged in {@code log} (core.assembly.SeatGame samples); {@code "reseat"}: the part already
 * there seated again; {@code "take"}: the part in {@code slot} taken off; {@code "close"}: the screen was shut.
 */
public record AssemblyActionPacket(BlockPos pos, String op, String slot, String ref, List<Integer> log) {
    public static void encode(AssemblyActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeUtf(p.op, 16);
        buf.writeUtf(p.slot, 64);
        buf.writeUtf(p.ref, 32);
        buf.writeCollection(p.log, FriendlyByteBuf::writeVarInt);
    }

    public static AssemblyActionPacket decode(FriendlyByteBuf buf) {
        return new AssemblyActionPacket(buf.readBlockPos(), buf.readUtf(16), buf.readUtf(64), buf.readUtf(32),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 128), FriendlyByteBuf::readVarInt));
    }

    public static void handle(AssemblyActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player != null) com.jams.relicforge.workshop.AssemblyBench.action(player, msg);
    }
}
