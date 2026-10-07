package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf101): where your own waymark stake stands in this dimension, or that there isn't one. */
public record WaymarkPacket(boolean set, int x, int y, int z) {
    public static final WaymarkPacket NONE = new WaymarkPacket(false, 0, 0, 0);

    public static void encode(WaymarkPacket m, FriendlyByteBuf buf) {
        buf.writeBoolean(m.set);
        buf.writeVarInt(m.x);
        buf.writeVarInt(m.y);
        buf.writeVarInt(m.z);
    }

    public static WaymarkPacket decode(FriendlyByteBuf buf) {
        return new WaymarkPacket(buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(WaymarkPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientSurvey.waymark(msg));
    }
}
