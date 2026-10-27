package com.jams.relicforge.network;

import com.jams.relicforge.evolve.Choices;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: the answer to a {@link ChoicePromptPacket}, the option picked or -1 for none. */
public record ChoiceAnswerPacket(int token, int picked) {
    public static void encode(ChoiceAnswerPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.token);
        buf.writeVarInt(msg.picked + 1);
    }

    public static ChoiceAnswerPacket decode(FriendlyByteBuf buf) {
        return new ChoiceAnswerPacket(buf.readVarInt(), buf.readVarInt() - 1);
    }

    public static void handle(ChoiceAnswerPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null) Choices.answer(player, msg.token, msg.picked);
    }
}
