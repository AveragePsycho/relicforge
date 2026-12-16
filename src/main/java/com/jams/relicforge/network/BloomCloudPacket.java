package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: a spore cloud of the Bloom's moves (bloom.moves.BloomClouds) to draw, or one gone. Clients draw every
 * cloud as blocky translucent puffs in its city's colours and thicken the fog while the camera is inside one.
 *
 * @param kind  BloomClouds kind (spore, puddle, plume, haze)
 * @param ticks how long it hangs from now
 */
public record BloomCloudPacket(boolean add, int id, byte kind, double x, double y, double z, float radius, float height, int ticks,
                               boolean ashen) {
    public static BloomCloudPacket gone(int id) {
        return new BloomCloudPacket(false, id, (byte) 0, 0, 0, 0, 0, 0, 0, false);
    }

    public static void encode(BloomCloudPacket m, FriendlyByteBuf buf) {
        buf.writeBoolean(m.add);
        buf.writeVarInt(m.id);
        if (!m.add) return;
        buf.writeByte(m.kind);
        buf.writeDouble(m.x);
        buf.writeDouble(m.y);
        buf.writeDouble(m.z);
        buf.writeFloat(m.radius);
        buf.writeFloat(m.height);
        buf.writeVarInt(m.ticks);
        buf.writeBoolean(m.ashen);
    }

    public static BloomCloudPacket decode(FriendlyByteBuf buf) {
        boolean add = buf.readBoolean();
        int id = buf.readVarInt();
        if (!add) return gone(id);
        return new BloomCloudPacket(true, id, buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
                buf.readFloat(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(BloomCloudPacket m, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.bloom.BloomCloudsClient.receive(m));
    }
}
