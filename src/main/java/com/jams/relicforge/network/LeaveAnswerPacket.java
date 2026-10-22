package com.jams.relicforge.network;

import com.jams.relicforge.backrooms.LeaveConfirm;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: the answer to a {@link LeavePromptPacket}. */
public record LeaveAnswerPacket(int token, boolean leave) {
    public static void encode(LeaveAnswerPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.token);
        buf.writeBoolean(msg.leave);
    }

    public static LeaveAnswerPacket decode(FriendlyByteBuf buf) {
        return new LeaveAnswerPacket(buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(LeaveAnswerPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null) LeaveConfirm.answer(player, msg.token, msg.leave);
    }
}
