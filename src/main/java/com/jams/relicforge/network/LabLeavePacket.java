package com.jams.relicforge.network;

import com.jams.relicforge.alchemy.LabService;
import com.jams.relicforge.core.alchemy.AlchemyStage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (rf487): the player closed an alchemy lab stage's game before it sent a result. Leaving counts, as
 * at the forge ({@link StageLeavePacket}): a Phoenix Cinder is spent so the stage can be played again, or it's botched.
 */
public record LabLeavePacket(BlockPos pos, AlchemyStage stage, boolean offhand) {
    public static void encode(LabLeavePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.stage);
        buf.writeBoolean(p.offhand);
    }

    public static LabLeavePacket decode(FriendlyByteBuf buf) {
        return new LabLeavePacket(buf.readBlockPos(), buf.readEnum(AlchemyStage.class), buf.readBoolean());
    }

    public static void handle(LabLeavePacket msg, Supplier<NetworkEvent.Context> ctx) {
        if (ctx.get().getSender() != null) LabService.leave(ctx.get().getSender(), msg);
    }
}
