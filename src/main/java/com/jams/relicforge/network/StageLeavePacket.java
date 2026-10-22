package com.jams.relicforge.network;

import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.workshop.WorkshopService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (rf486): the player closed a stage's minigame (Escape, walking off, the work out of hand) before it
 * sent a result. Leaving counts: a Phoenix Cinder is spent so the stage can be played again, or the stage is botched.
 * The server doesn't rely on this packet alone: a work still marked open is settled the same way at its next station.
 */
public record StageLeavePacket(BlockPos pos, Stage stage, boolean offhand) {
    public static void encode(StageLeavePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.stage);
        buf.writeBoolean(p.offhand);
    }

    public static StageLeavePacket decode(FriendlyByteBuf buf) {
        return new StageLeavePacket(buf.readBlockPos(), buf.readEnum(Stage.class), buf.readBoolean());
    }

    public static void handle(StageLeavePacket msg, Supplier<NetworkEvent.Context> ctx) {
        if (ctx.get().getSender() != null) WorkshopService.leave(ctx.get().getSender(), msg);
    }
}
