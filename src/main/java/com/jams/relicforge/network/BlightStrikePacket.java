package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: a blighted creature's mutation attack, to draw. {@code kind} is one of the constants below;
 * {@code source} and {@code target} are entity ids (-1 for none), {@code x/y/z} a point (where a beam ends), {@code colour}
 * the Hive's, {@code ticks} how long it lasts.
 */
public record BlightStrikePacket(int kind, int source, int target, double x, double y, double z, int colour, int ticks, float size) {
    public BlightStrikePacket(int kind, int source, int target, double x, double y, double z, int colour, int ticks) {
        this(kind, source, target, x, y, z, colour, ticks, 0);
    }

    /** REACH: the limb shoots out to the target and back. */
    public static final int SPEAR = 0;
    /** CORE: the core swells and gathers light (the tell). */
    public static final int CHARGE = 1;
    /** CORE: the beam, from the core to x/y/z. */
    public static final int BEAM = 2;
    /** TETHER: threads fly out, latch and reel. */
    public static final int TETHER = 3;
    /** TETHER: the threads snap early. */
    public static final int SNAP = 4;
    /** A Hive Lord's ground pulse: the tell (the ground at x/y/z lights up to its reach). */
    public static final int PULSE = 5;
    /** A Hive Lord's ground pulse: it lands. */
    public static final int BLAST = 6;
    /** A worn body tears loose from its host (x/y/z where). */
    public static final int TEAR = 7;
    /** A Sovereign's or Warden's tell: the ground at x/y/z marked in hex light out to {@code size}, for {@code ticks}. */
    public static final int MARK = 8;
    /** Spines of chitin burst up at x/y/z, {@code size} across (a stomp or a strike lands). */
    public static final int SPIKE = 9;
    /** A ring running out across the ground from x/y/z at {@code size} blocks a tick (the Colossus's Earthshaker). */
    public static final int WAVE = 10;
    /** A sweep's tell: a fan of its reach ({@code size}) toward x/y/z. */
    public static final int SWEEP = 11;
    /**
     * A Hegemon's Blueprint: a wireframe box lit for {@code ticks}, then filled in. x/y/z its low corner; {@code target}
     * packs its width, height and depth (blocks, a byte each).
     */
    public static final int BLUEPRINT = 12;
    /**
     * A Hegemon's Helix or Orrery: a ring round x/y/z of radius {@code size} for {@code ticks}, with a travelling gap.
     * {@code target} packs the gap's starting angle (degrees, 9 bits), its way round (bit 9: anticlockwise) and the
     * mode (bits 10-11: 0 a double helix tightening on the beat; 1 to 3 an Orrery ring, inner to outer).
     */
    public static final int HELIX = 13;

    public static void encode(BlightStrikePacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.kind);
        buf.writeVarInt(msg.source + 1);
        buf.writeVarInt(msg.target + 1);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeInt(msg.colour);
        buf.writeVarInt(msg.ticks);
        buf.writeFloat(msg.size);
    }

    public static BlightStrikePacket decode(FriendlyByteBuf buf) {
        return new BlightStrikePacket(buf.readByte(), buf.readVarInt() - 1, buf.readVarInt() - 1,
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt(), Math.min(buf.readVarInt(), 400),
                Math.max(0, Math.min(buf.readFloat(), 64)));
    }

    public static void handle(BlightStrikePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.BlightStrikes.play(msg));
    }
}
