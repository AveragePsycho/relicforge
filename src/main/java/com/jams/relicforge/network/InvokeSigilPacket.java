package com.jams.relicforge.network;

import com.jams.relicforge.sigil.SigilService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** The Invoke Sigil key was pressed (rf270): the held piece's sigils, or (sneaking) the worn pieces' and trinkets'. */
public record InvokeSigilPacket(boolean worn) {
    public static void encode(InvokeSigilPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.worn);
    }

    public static InvokeSigilPacket decode(FriendlyByteBuf buf) {
        return new InvokeSigilPacket(buf.readBoolean());
    }

    public static void handle(InvokeSigilPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null && !player.isSpectator()) SigilService.invoke(player, msg.worn);
    }
}
