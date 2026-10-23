package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (mid-game spine): the threads in this player's sky (A1'; {@code echo} = a bystander's, or one
 * they're past) and the strain crowns over the Hives round them (E5). The whole set each time; it replaces the last.
 */
public record SpinePacket(List<Line> lines, List<Crown> crowns) {
    public record Line(int id, double fx, double fy, double fz, double tx, double ty, double tz, int colour, boolean echo, long start) {}

    public record Crown(int x, int y, int z, int band, int colour) {}

    public static void encode(SpinePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.lines.size());
        for (Line l : msg.lines) {
            buf.writeVarInt(l.id);
            buf.writeDouble(l.fx);
            buf.writeDouble(l.fy);
            buf.writeDouble(l.fz);
            buf.writeDouble(l.tx);
            buf.writeDouble(l.ty);
            buf.writeDouble(l.tz);
            buf.writeInt(l.colour);
            buf.writeBoolean(l.echo);
            buf.writeLong(l.start);
        }
        buf.writeVarInt(msg.crowns.size());
        for (Crown c : msg.crowns) {
            buf.writeVarInt(c.x);
            buf.writeVarInt(c.y);
            buf.writeVarInt(c.z);
            buf.writeByte(c.band);
            buf.writeInt(c.colour);
        }
    }

    public static SpinePacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<Line> lines = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            lines.add(new Line(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readInt(), buf.readBoolean(), buf.readLong()));
        }
        int m = buf.readVarInt();
        List<Crown> crowns = new ArrayList<>(m);
        for (int i = 0; i < m; i++) crowns.add(new Crown(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readByte(), buf.readInt()));
        return new SpinePacket(lines, crowns);
    }

    public static void handle(SpinePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.SpineSky.set(msg));
    }
}
