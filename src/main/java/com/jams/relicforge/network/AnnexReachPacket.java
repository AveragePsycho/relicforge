package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf276): the Collapse's Cataclysm reaches out of the fog at a point, landing at game tick {@code land}. */
public record AnnexReachPacket(double x, double y, double z, long land) {
    public static void encode(AnnexReachPacket m, FriendlyByteBuf buf) {
        buf.writeDouble(m.x);
        buf.writeDouble(m.y);
        buf.writeDouble(m.z);
        buf.writeLong(m.land);
    }

    public static AnnexReachPacket decode(FriendlyByteBuf buf) {
        return new AnnexReachPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readLong());
    }

    public static void handle(AnnexReachPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.AnnexFx.reach(msg));
    }
}
