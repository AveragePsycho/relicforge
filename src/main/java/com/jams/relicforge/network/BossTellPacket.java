package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (polish package 11): a Department Head's tell, or its move landing, drawn on the client as shapes
 * on the floor and in the air ({@code client.backrooms.BossTells}) instead of a stream of particle packets, so a warning
 * still shows with Particles on Minimal. One packet per tell; the client animates it from its age.
 *
 * <p>{@code source} is the boss (or -1), {@code target} an entity a shape follows or hangs over (-1 for none),
 * {@code slot} which of the source's shapes this is: a packet for a source and slot already showing replaces that one
 * (a mark that stops following, a ball that moved), and {@code ticks} 0 takes it away. {@code a} and {@code b} are
 * points whose meaning each kind gives, {@code size} a radius, reach or half-width, {@code arg} a kind's extra number.
 */
public record BossTellPacket(int kind, int source, int target, int slot, Vec3 a, Vec3 b, int colour, int ticks, float size, float arg) {

    /** A ring on the floor at {@code a} (or under {@code target}, following it) of radius {@code size}: what's inside gets hit. */
    public static final int RING = 0;
    /** A fan on the floor from {@code a} toward {@code b}, {@code size} long, {@code arg} degrees either side (from the source while {@code target} is followed). */
    public static final int CONE = 1;
    /** A strip on the floor from {@code a} to {@code b}, {@code size} either side of its middle, filling along its length. */
    public static final int LANE = 2;
    /** A square of floor from {@code a} to {@code b} (corners, inclusive blocks), striped as a hazard. */
    public static final int BOX = 3;
    /** A wall's ghost rising from {@code a} to {@code b} (a line of blocks) to {@code size} high: a wall is coming up here. */
    public static final int WALL = 4;
    /** A doorway lit at {@code a}, facing {@code b} (a step into the room): it comes out here. */
    public static final int DOOR = 5;
    /** A tag hung over {@code target}'s head ({@code arg}: 0 a ticket, 1 a price tag, 2 an ink stamp, 3 a hush, 4 a chalk mark). */
    public static final int MARK = 6;
    /** A chalked shape on the floor at {@code a}, {@code size} across ({@code arg}: 0 circle, 1 square, 2 triangle; +4 drawn upright over the source; +8 the right answer). */
    public static final int SHAPE = 7;
    /** A cord from the source to {@code target} ({@code arg}: 0 a puppet string, 1 a lane rope, 2 glyphs read off them). */
    public static final int TETHER = 8;
    /** A boom-barrier arm swept once round the source at height {@code a.y}, from {@code arg} radians, {@code size} long, over {@code ticks}. */
    public static final int ARM = 9;
    /** A ball at {@code a}, {@code size} across: sent again as it moves (same slot), gone when not renewed. */
    public static final int BALL = 10;
    /** An index card flicked from {@code a} at velocity {@code b} (blocks a tick), flying {@code ticks} or until it hits a block. */
    public static final int CARD = 11;
    /** A blow lands at {@code a}: a ring out to {@code size}, a flash, and the screen shakes for those near ({@code arg} how hard, 0 to 1). */
    public static final int IMPACT = 12;
    /** Light drawn in round the source, out to {@code size}: it's gathering itself for something. */
    public static final int AURA = 13;
    /** A light hanging at {@code a} that's about to come down: a line of light from it to the floor at {@code b}. */
    public static final int DROP = 14;
    /**
     * A line through the water from the source (or {@code a}) to {@code target}'s middle (or {@code b}), {@code size}
     * thick, filling toward them as the move comes: the Leviathan's lunge is coming down it.
     */
    public static final int BEAM = 15;
    /**
     * A ring round {@code target} (or at {@code a}) at its middle's height, closing from radius {@code size} to {@code arg}
     * over {@code ticks}: the Leviathan's coil tightening, its Sump's impeller pulling in.
     */
    public static final int CLOSE = 16;

    public static void encode(BossTellPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.kind);
        buf.writeVarInt(msg.source + 1);
        buf.writeVarInt(msg.target + 1);
        buf.writeVarInt(msg.slot);
        write(buf, msg.a);
        write(buf, msg.b);
        buf.writeInt(msg.colour);
        buf.writeVarInt(msg.ticks);
        buf.writeFloat(msg.size);
        buf.writeFloat(msg.arg);
    }

    public static BossTellPacket decode(FriendlyByteBuf buf) {
        int kind = buf.readByte(), source = buf.readVarInt() - 1, target = buf.readVarInt() - 1, slot = buf.readVarInt();
        Vec3 a = read(buf), b = read(buf);
        int colour = buf.readInt(), ticks = Math.max(0, Math.min(buf.readVarInt(), 600));
        float size = buf.readFloat(), arg = buf.readFloat();
        size = Float.isFinite(size) ? Math.max(0, Math.min(size, 64)) : 0;
        arg = Float.isFinite(arg) ? Math.max(-720, Math.min(arg, 720)) : 0;
        return new BossTellPacket(kind, source, target, slot, a, b, colour, ticks, size, arg);
    }

    private static void write(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 read(FriendlyByteBuf buf) {
        double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return Vec3.ZERO;
        return new Vec3(x, y, z);
    }

    public static void handle(BossTellPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.backrooms.BossTells.play(msg));
    }
}
