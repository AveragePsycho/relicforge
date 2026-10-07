package com.jams.relicforge.network;

import com.jams.relicforge.alchemy.LabService;
import com.jams.relicforge.core.alchemy.AlchemyStage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (rf113): how an alchemy stage went.
 *
 * @param skip  the player skipped the minigames (accessibility): a Plain brew, finished now
 * @param score the stage's score, 0..1 (yield, potency, clarity, seal)
 * @param aux   the mortar: 1 if something scorched; the sealing bench: the form's index
 */
public record LabResultPacket(BlockPos pos, AlchemyStage stage, boolean offhand, boolean skip, double score, int aux) {
    public static void encode(LabResultPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.stage);
        buf.writeBoolean(p.offhand);
        buf.writeBoolean(p.skip);
        buf.writeDouble(p.score);
        buf.writeVarInt(p.aux);
    }

    public static LabResultPacket decode(FriendlyByteBuf buf) {
        return new LabResultPacket(buf.readBlockPos(), buf.readEnum(AlchemyStage.class), buf.readBoolean(), buf.readBoolean(),
                buf.readDouble(), buf.readVarInt());
    }

    public static void handle(LabResultPacket msg, Supplier<NetworkEvent.Context> ctx) {
        if (ctx.get().getSender() != null) LabService.result(ctx.get().getSender(), msg);
    }
}
