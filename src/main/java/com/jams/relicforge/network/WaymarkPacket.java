package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf101): where your own waymark stake stands in this dimension, or that there isn't one. Since rf386
 * it also says where home is in this dimension (your bed, else the world's spawn in the overworld), for the minimap.
 */
public record WaymarkPacket(boolean set, int x, int y, int z, boolean home, int hx, int hy, int hz) {
    public static final WaymarkPacket NONE = new WaymarkPacket(false, 0, 0, 0, false, 0, 0, 0);

    public WaymarkPacket(boolean set, int x, int y, int z) {
        this(set, x, y, z, false, 0, 0, 0);
    }

    public WaymarkPacket withHome(net.minecraft.core.BlockPos at) {
        return at == null ? new WaymarkPacket(set, x, y, z, false, 0, 0, 0) : new WaymarkPacket(set, x, y, z, true, at.getX(), at.getY(), at.getZ());
    }

    public static void encode(WaymarkPacket m, FriendlyByteBuf buf) {
        buf.writeBoolean(m.set);
        buf.writeVarInt(m.x);
        buf.writeVarInt(m.y);
        buf.writeVarInt(m.z);
        buf.writeBoolean(m.home);
        buf.writeVarInt(m.hx);
        buf.writeVarInt(m.hy);
        buf.writeVarInt(m.hz);
    }

    public static WaymarkPacket decode(FriendlyByteBuf buf) {
        return new WaymarkPacket(buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(WaymarkPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientSurvey.waymark(msg));
    }
}
