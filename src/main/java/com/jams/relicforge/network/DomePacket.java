package com.jams.relicforge.network;

import com.jams.relicforge.dome.Dome;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf333): whether the dome's wall is up and how far out, so the sky paints it in the same place. */
public record DomePacket(boolean wall, int radius) {
    public static void encode(DomePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.wall);
        buf.writeVarInt(msg.radius);
    }

    public static DomePacket decode(FriendlyByteBuf buf) {
        return new DomePacket(buf.readBoolean(), buf.readVarInt());
    }

    public static void handle(DomePacket msg, Supplier<NetworkEvent.Context> ctx) {
        Dome.setClient(msg.wall, msg.radius);
    }
}
