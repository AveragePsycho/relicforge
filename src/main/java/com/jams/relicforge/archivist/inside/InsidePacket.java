package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsideClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: where ring one stands (districts won back, great eyes open, batteries lit and how many the spoke
 * needs, their charges), whether this player is Marked and for how long, and a white fade to play (boarding, the way
 * home), and the fever where they stand, into {@link InsideClient}. The batteries and spoke are those of the ring the player
 * stands on ({@code ring}); the masks are always ring one's (the sky paints them); {@code liftIn} counts down to ring
 * one's next spoke lift, and {@code time} is the rings' clock (the Page-turn runs by it). {@code seed} is the world's
 * seed, which the rings' layouts are rolled from.
 */
public record InsidePacket(int clean, int eyes, int lit, int needs, boolean spoke, float[] charge, int marked, int fade, int[] grafts,
                           int fever, int feverLeft, boolean shielded, int ring, int liftIn, long time, int eyesOpen, long seed) {
    public static void encode(InsidePacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.clean);
        buf.writeVarInt(m.eyes);
        buf.writeVarInt(m.lit);
        buf.writeVarInt(m.needs);
        buf.writeBoolean(m.spoke);
        buf.writeVarInt(m.charge.length);
        for (float c : m.charge) buf.writeFloat(c);
        buf.writeVarInt(m.marked);
        buf.writeVarInt(m.fade);
        buf.writeVarIntArray(m.grafts);
        buf.writeByte(m.fever);
        buf.writeVarInt(m.feverLeft);
        buf.writeBoolean(m.shielded);
        buf.writeByte(m.ring);
        buf.writeVarInt(m.liftIn + 1);
        buf.writeVarLong(m.time);
        buf.writeByte(m.eyesOpen);
        buf.writeLong(m.seed);
    }

    public static InsidePacket decode(FriendlyByteBuf buf) {
        int clean = buf.readVarInt(), eyes = buf.readVarInt(), lit = buf.readVarInt(), needs = buf.readVarInt();
        boolean spoke = buf.readBoolean();
        int n = Math.min(64, buf.readVarInt());
        float[] charge = new float[n];
        for (int i = 0; i < n; i++) charge[i] = buf.readFloat();
        int marked = buf.readVarInt(), fade = buf.readVarInt();
        int[] grafts = buf.readVarIntArray(256);
        int fever = buf.readByte(), feverLeft = buf.readVarInt();
        boolean shielded = buf.readBoolean();
        return new InsidePacket(clean, eyes, lit, needs, spoke, charge, marked, fade, grafts, fever, feverLeft, shielded, buf.readByte(),
                buf.readVarInt() - 1, buf.readVarLong(), buf.readByte(), buf.readLong());
    }

    public static void handle(InsidePacket m, Supplier<NetworkEvent.Context> ctx) {
        InsideClient.set(m.clean, m.eyes, m.lit, m.needs, m.spoke, m.charge);
        InsideClient.marked(m.marked);
        InsideClient.white(m.fade);
        InsideClient.grafts(m.grafts);
        InsideClient.fever(m.fever, m.feverLeft, m.shielded);
        InsideClient.ring(m.ring, m.liftIn, m.time, m.eyesOpen);
        // the world's seed: the rings' layouts are rolled from it (G1A), and the client draws from the same ones
        com.jams.relicforge.core.archivist.inside.layout.RingLayouts.seed(m.seed);
    }
}
