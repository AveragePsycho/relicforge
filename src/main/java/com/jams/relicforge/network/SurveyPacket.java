package com.jams.relicforge.network;

import com.jams.relicforge.core.nav.SandTable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf101): someone surveyed. The map's land (heights and colours per column), its pins, the
 * route of the thread to their waymark (if any), and what the dust settles on.
 */
public record SurveyPacket(int caster, double ox, double oy, double oz, double cx, double cy, double cz, double radius,
                           int[] heights, int[] colours, List<SandTable.Pin> pins, int[] mark, List<int[]> route,
                           boolean arrives, List<Integer> dusted, int colour, long seed) {
    private static final int MAX_ROUTE = 4096, MAX_PINS = 64, MAX_DUST = 64;

    public static void encode(SurveyPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.caster);
        buf.writeDouble(m.ox);
        buf.writeDouble(m.oy);
        buf.writeDouble(m.oz);
        buf.writeDouble(m.cx);
        buf.writeDouble(m.cy);
        buf.writeDouble(m.cz);
        buf.writeFloat((float) m.radius);
        for (int h : m.heights) buf.writeVarInt(h - m.heights[0]);
        for (int c : m.colours) buf.writeInt(c);
        buf.writeVarInt(m.heights[0]);
        buf.writeVarInt(m.pins.size());
        for (SandTable.Pin p : m.pins) {
            buf.writeByte(p.kind().ordinal());
            buf.writeVarInt(p.id());
            buf.writeDouble(p.x());
            buf.writeDouble(p.z());
        }
        buf.writeBoolean(m.mark != null);
        if (m.mark != null) for (int k = 0; k < 3; k++) buf.writeVarInt(m.mark[k]);
        buf.writeVarInt(m.route.size());
        for (int[] p : m.route) {
            buf.writeVarInt(p[0]);
            buf.writeVarInt(p[1]);
            buf.writeVarInt(p[2]);
        }
        buf.writeBoolean(m.arrives);
        buf.writeVarInt(m.dusted.size());
        for (int id : m.dusted) buf.writeVarInt(id);
        buf.writeInt(m.colour);
        buf.writeLong(m.seed);
    }

    public static SurveyPacket decode(FriendlyByteBuf buf) {
        int caster = buf.readVarInt();
        double ox = buf.readDouble(), oy = buf.readDouble(), oz = buf.readDouble();
        double cx = buf.readDouble(), cy = buf.readDouble(), cz = buf.readDouble();
        double radius = buf.readFloat();
        int n = SandTable.CELLS * SandTable.CELLS;
        int[] heights = new int[n], colours = new int[n];
        for (int k = 0; k < n; k++) heights[k] = buf.readVarInt();
        for (int k = 0; k < n; k++) colours[k] = buf.readInt();
        int base = buf.readVarInt();
        for (int k = 0; k < n; k++) heights[k] += base;
        int pc = buf.readVarInt();
        List<SandTable.Pin> pins = new ArrayList<>();
        SandTable.PinKind[] kinds = SandTable.PinKind.values();
        for (int k = 0; k < pc; k++) {
            int kind = buf.readByte();
            int id = buf.readVarInt();
            double x = buf.readDouble(), z = buf.readDouble();
            if (k < MAX_PINS && kind >= 0 && kind < kinds.length) pins.add(new SandTable.Pin(kinds[kind], id, x, z));
        }
        int[] mark = buf.readBoolean() ? new int[]{buf.readVarInt(), buf.readVarInt(), buf.readVarInt()} : null;
        int rc = buf.readVarInt();
        List<int[]> route = new ArrayList<>();
        for (int k = 0; k < rc; k++) {
            int[] p = {buf.readVarInt(), buf.readVarInt(), buf.readVarInt()};
            if (k < MAX_ROUTE) route.add(p);
        }
        boolean arrives = buf.readBoolean();
        int dc = buf.readVarInt();
        List<Integer> dusted = new ArrayList<>();
        for (int k = 0; k < dc; k++) {
            int id = buf.readVarInt();
            if (k < MAX_DUST) dusted.add(id);
        }
        int colour = buf.readInt();
        long seed = buf.readLong();
        return new SurveyPacket(caster, ox, oy, oz, cx, cy, cz, radius, heights, colours, pins, mark, route, arrives, dusted, colour, seed);
    }

    public static void handle(SurveyPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientSurvey.survey(msg));
    }
}
