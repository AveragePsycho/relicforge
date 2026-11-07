package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Client to server (rf750, forging rework): an action at a forge station's part. {@code "load"} at a Casting Table:
 * the kiln's charge, as "shelf entry:units" ({@code com.jams.relicforge.workshop.CastingService#load}); {@code "press"}
 * at a Pattern Bench: the pattern to press a mold of.
 */
public record ForgeActionPacket(BlockPos pos, String action, List<String> args) {
    public static void encode(ForgeActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeUtf(p.action, 16);
        buf.writeCollection(p.args, (b, s) -> b.writeUtf(s, 64));
    }

    public static ForgeActionPacket decode(FriendlyByteBuf buf) {
        return new ForgeActionPacket(buf.readBlockPos(), buf.readUtf(16),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 32), b -> b.readUtf(64)));
    }

    public static void handle(ForgeActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player == null) return;
        switch (msg.action) {
            case "load" -> com.jams.relicforge.workshop.CastingService.load(player, msg.pos, msg.args);
            case "press" -> {
                if (!msg.args.isEmpty()) com.jams.relicforge.workshop.Patterns.press(player, msg.pos, msg.args.get(0));
            }
            default -> {
            }
        }
    }
}
