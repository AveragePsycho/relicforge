package com.jams.relicforge.network;

import com.jams.relicforge.workshop.WorkshopService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server: something happened in a minigame that everyone nearby should see and hear
 * (a pump of the bellows, a hammer blow, a ring locking, a rune finished). The server rate-limits
 * it and plays it at the station.
 */
public record ForgeFxPacket(BlockPos pos, Kind kind) {
    /** Append only (plan 01): GRIND keeps the mill's wheel turning for everyone near it. */
    public enum Kind {
        PUMP, STRIKE_PERFECT, STRIKE_GOOD, STRIKE_MISS, RING, RUNE, OVERHEAT, GRIND,
        // Plan 01 phase B (append only: the ordinal travels).
        TURN, TREAD, DIP, STITCH, DRAW, FACET, LAB_GRIND, LAB_DRIP, FILE
    }

    public static void encode(ForgeFxPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.kind);
    }

    public static ForgeFxPacket decode(FriendlyByteBuf buf) {
        return new ForgeFxPacket(buf.readBlockPos(), buf.readEnum(Kind.class));
    }

    public static void handle(ForgeFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        if (ctx.get().getSender() != null) WorkshopService.fx(ctx.get().getSender(), msg);
    }
}
