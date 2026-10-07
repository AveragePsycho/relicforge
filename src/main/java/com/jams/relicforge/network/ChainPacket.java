package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf80): the chains holding a creature (effect.ChainService), sent when they change
 * and every half second while they hold, so newcomers catch up and a lost binding times out.
 *
 * @param mode  {@link #UPDATE}, or how the chains go: {@link #END_SNAP} (broken, they fall) or
 *              {@link #END_RETRACT} (the binding ran out, they pull back into their blocks)
 * @param style ChainService.Style ordinal
 * @param age   ticks since the chains were made (late viewers skip the shooting out)
 */
public record ChainPacket(int entityId, int mode, int style, long seed, int tint, int age, float reel, float minLength,
                          List<Link> links) {

    public static final int UPDATE = 0, END_SNAP = 1, END_RETRACT = 2;

    /** One chain: where it bit in, its length now and its health (0 is broken). */
    public record Link(Vec3 anchor, double length, float health) {}

    public static void encode(ChainPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.mode);
        buf.writeByte(msg.style);
        buf.writeLong(msg.seed);
        buf.writeInt(msg.tint);
        buf.writeVarInt(msg.age);
        buf.writeFloat(msg.reel);
        buf.writeFloat(msg.minLength);
        buf.writeVarInt(msg.links.size());
        for (Link l : msg.links) {
            buf.writeDouble(l.anchor.x);
            buf.writeDouble(l.anchor.y);
            buf.writeDouble(l.anchor.z);
            buf.writeFloat((float) l.length);
            buf.writeFloat(l.health);
        }
    }

    public static ChainPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt(), mode = buf.readByte(), style = buf.readByte();
        long seed = buf.readLong();
        int tint = buf.readInt(), age = buf.readVarInt();
        float reel = buf.readFloat(), min = buf.readFloat();
        int n = Math.min(16, buf.readVarInt());
        List<Link> links = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Vec3 a = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            links.add(new Link(a, buf.readFloat(), buf.readFloat()));
        }
        return new ChainPacket(id, mode, style, seed, tint, age, reel, min, links);
    }

    public static void handle(ChainPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.Chains.receive(msg));
    }
}
