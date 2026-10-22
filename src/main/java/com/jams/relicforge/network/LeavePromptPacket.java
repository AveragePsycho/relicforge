package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: a door out of the Backrooms was used; ask Leave / Stay. {@code token} comes back with the answer. */
public record LeavePromptPacket(int token) {
    public static void encode(LeavePromptPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.token);
    }

    public static LeavePromptPacket decode(FriendlyByteBuf buf) {
        return new LeavePromptPacket(buf.readVarInt());
    }

    public static void handle(LeavePromptPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.backrooms.LeaveScreen.open(msg.token));
    }
}
