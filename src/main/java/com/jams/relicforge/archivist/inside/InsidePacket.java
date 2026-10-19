package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsideClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: where ring one stands (districts won back, great eyes open, batteries lit and how many the spoke
 * needs, their charges), whether this player is Marked and for how long, and a white fade to play (boarding, the way
 * home), into {@link InsideClient}.
 */
public record InsidePacket(int clean, int eyes, int lit, int needs, boolean spoke, float[] charge, int marked, int fade, int[] grafts) {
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
    }

    public static InsidePacket decode(FriendlyByteBuf buf) {
        int clean = buf.readVarInt(), eyes = buf.readVarInt(), lit = buf.readVarInt(), needs = buf.readVarInt();
        boolean spoke = buf.readBoolean();
        int n = Math.min(64, buf.readVarInt());
        float[] charge = new float[n];
        for (int i = 0; i < n; i++) charge[i] = buf.readFloat();
        int marked = buf.readVarInt(), fade = buf.readVarInt();
        return new InsidePacket(clean, eyes, lit, needs, spoke, charge, marked, fade, buf.readVarIntArray(256));
    }

    public static void handle(InsidePacket m, Supplier<NetworkEvent.Context> ctx) {
        InsideClient.set(m.clean, m.eyes, m.lit, m.needs, m.spoke, m.charge);
        InsideClient.marked(m.marked);
        InsideClient.white(m.fade);
        InsideClient.grafts(m.grafts);
    }
}
