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
 * Server to client: "play this visual for this relic here". It carries the relic's visual
 * identity (seed, rarity, delivery, elements) rather than its look; the client derives the look
 * with {@link com.jams.relicforge.core.visual.VisualProfile}, the same way on every machine.
 *
 * @param kind     which visual recipe
 * @param a        primary position (origin, centre, hit point)
 * @param b        secondary position or direction, depending on the kind
 * @param radius   size of area effects
 * @param strength recipe-specific: particle count, stacks, charge fraction, phase...
 */
public record VfxPacket(Kind kind, long seed, int rarity, String delivery, List<String> elements,
                        Vec3 a, Vec3 b, float radius, float strength) {

    public enum Kind {
        CAST, LINE, BEAM, BURST, IMPACT, RING, CONE, RAIN, ERUPTION, ORBIT, SWIRL,
        ZONE_RAIN, ZONE_PUDDLE, MARKS, PRISON, SUNDER, RUPTURE, SHATTER, CHARGE, HEAL,
        INFUSE, STRIKE, DASH, BLINK, WALL, TRAP, TRAP_TRIGGER, SWEEP, SUMMON,
        CONJURE, DISSOLVE, CHAKRAM, SHOCKWAVE, RISE, TETHER,
        /** Boons and triggers (core.role.BoonCue): strength is the cue, radius the boon's magnitude or the trigger index. */
        BOON,
        /** The tempest rite (rf63): the cloud over the bearer (radius its size) and a strike from it (a to b). */
        STORM_CLOUD, STORM_STRIKE,
        /** A standing portal (rf67): a its centre, b one block along its facing, radius and strength its half width and height. */
        PORTAL, PORTAL_CLOSE,
        /** A nullification zone (rf80e): a its centre, radius its size, b.x and b.y its age and life in ticks. */
        NULL_ZONE,
        /** A duel (rf80f): the ground takes someone (a their feet, radius and strength their width and height), the arena
         *  rises (a its centre, radius its size, strength -1 the landing or the wall course) and the ground gives them back. */
        DUEL_TAKE, DUEL_ARENA, DUEL_RETURN
    }

    public static void encode(VfxPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.kind);
        buf.writeLong(msg.seed);
        buf.writeByte(msg.rarity);
        buf.writeUtf(msg.delivery, 64);
        buf.writeVarInt(msg.elements.size());
        for (String e : msg.elements) buf.writeUtf(e, 32);
        writeVec(buf, msg.a);
        writeVec(buf, msg.b);
        buf.writeFloat(msg.radius);
        buf.writeFloat(msg.strength);
    }

    public static VfxPacket decode(FriendlyByteBuf buf) {
        Kind kind = buf.readEnum(Kind.class);
        long seed = buf.readLong();
        int rarity = buf.readByte();
        String delivery = buf.readUtf(64);
        int n = Math.min(8, buf.readVarInt());
        List<String> elements = new ArrayList<>(n);
        for (int i = 0; i < n; i++) elements.add(buf.readUtf(32));
        return new VfxPacket(kind, seed, rarity, delivery, elements, readVec(buf), readVec(buf), buf.readFloat(), buf.readFloat());
    }

    public static void handle(VfxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        // Lodestone's particle classes are client-only; keep them off dedicated servers.
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.RelicVfx.play(msg));
    }

    private static void writeVec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
}
