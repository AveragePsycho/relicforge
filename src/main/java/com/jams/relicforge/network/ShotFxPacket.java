package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (Assemblies step 4): a shot, or a dead click, from a held Lockwork piece. {@code ends} are where its
 * rounds stopped (one a pellet); {@code colour} is its tracer's (an element's, or the shot's metal); {@code kick} throws
 * the shooter's own view up by that many degrees. {@code kind}: {@link #SHOT}, {@link #CLICK}, {@link #JAM}, {@link #RACK},
 * {@link #CRACK}, {@link #RELOAD}, {@link #LOADED}, {@link #SELECT}.
 */
public record ShotFxPacket(int shooter, int kind, int flags, Vec3 from, List<Vec3> ends, int colour, float kick) {
    public static final int SHOT = 0, CLICK = 1, JAM = 2, RACK = 3, CRACK = 4, RELOAD = 5, LOADED = 6, SELECT = 7, SPRAY = 8;
    /** flags: a muffled muzzle; a heavy frame; a burst on landing (cluster shot); a held beam; a one-handed build; and
     *  (Bellows) the fuel sprayed, as SprayRules.Fuel ordinal + 1 in bits 5-7. */
    public static final int MUFFLED = 1, HEAVY = 2, CLUSTER = 4, BEAM = 8, COMPACT = 16;
    /** flags: a flash hider on the muzzle (bit 8, above the fuel bits). */
    public static final int HIDER = 256;
    /** The shot's own report: the shooter plays it on their own client, as a sound in their head (not placed). */
    public static final int SOUND = 512;

    public static void encode(ShotFxPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.shooter);
        buf.writeByte(p.kind);
        buf.writeVarInt(p.flags);
        vec(buf, p.from);
        buf.writeVarInt(p.ends.size());
        for (Vec3 e : p.ends) vec(buf, e);
        buf.writeInt(p.colour);
        buf.writeFloat(p.kick);
    }

    public static ShotFxPacket decode(FriendlyByteBuf buf) {
        int shooter = buf.readVarInt(), kind = buf.readByte(), flags = buf.readVarInt();
        Vec3 from = vec(buf);
        int n = Math.min(64, buf.readVarInt());
        List<Vec3> ends = new ArrayList<>(n);
        for (int i = 0; i < n; i++) ends.add(vec(buf));
        return new ShotFxPacket(shooter, kind, flags, from, ends, buf.readInt(), buf.readFloat());
    }

    private static void vec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeFloat((float) v.x);
        buf.writeFloat((float) v.y);
        buf.writeFloat((float) v.z);
    }

    private static Vec3 vec(FriendlyByteBuf buf) {
        return new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(ShotFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.gun.GunClient.shot(msg));
    }
}
