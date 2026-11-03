package com.jams.relicforge.network;

import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.FloorPlan;
import com.jams.relicforge.secret.Casebook;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Secrets step 3: an Incident Board as its viewer sees it: the cork (pins, threads, drawer, Key), the tells worked out
 * on the server (which threads are taut, which pins brass), the Floor Plan (the rooms and the corridors between rooms shown, which are inked, which are
 * pencilled in near a pinned clue, which are torn: a broken cell), whether they may unpin and cut, and their own Casebook to pin from.
 */
public record BoardPacket(BlockPos pos, int roll, boolean crew, String owner, Board board, boolean[] taut, Set<Integer> brass,
                          List<FloorPlan.Room> plan, List<int[]> links, long inkedRooms, long pencilled, long torn, List<Evidence> casebook,
                          int cols, int rows, Set<Integer> holes) {

    public static void encode(BoardPacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.pos);
        buf.writeVarInt(m.roll);
        buf.writeBoolean(m.crew);
        buf.writeUtf(m.owner, 32);
        Board b = m.board;
        buf.writeVarInt(b.pins.size());
        for (Board.Pin p : b.pins) pin(p, buf);
        buf.writeVarInt(b.threads.size());
        for (int i = 0; i < b.threads.size(); i++) {
            buf.writeVarInt(b.threads.get(i)[0]);
            buf.writeVarInt(b.threads.get(i)[1]);
            buf.writeBoolean(i < m.taut.length && m.taut[i]);
        }
        buf.writeVarInt(b.drawer.size());
        for (Board.Drawn d : b.drawer) pin(d.pin(), buf);
        buf.writeVarIntArray(b.guess);
        for (boolean ink : b.inked) buf.writeBoolean(ink);
        buf.writeVarInt(m.brass.size());
        for (int id : m.brass) buf.writeVarInt(id);
        buf.writeVarInt(m.plan.size());
        for (FloorPlan.Room r : m.plan) {
            buf.writeByte(r.stamp());
            buf.writeByte(r.layer());
            buf.writeVarInt(r.shape());
            buf.writeByte(r.facts());
            buf.writeByte(r.lit());
        }
        buf.writeVarInt(m.links.size());
        for (int[] l : m.links) {
            buf.writeVarInt(l[0]);
            buf.writeVarInt(l[1]);
        }
        buf.writeLong(m.inkedRooms);
        buf.writeLong(m.pencilled);
        buf.writeLong(m.torn);
        CasebookPacket.writeCards(m.casebook, buf);
        buf.writeVarInt(m.cols);
        buf.writeVarInt(m.rows);
        buf.writeVarInt(m.holes.size());
        for (int id : m.holes) buf.writeVarInt(id);
    }

    public static BoardPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int roll = buf.readVarInt();
        boolean crew = buf.readBoolean();
        String owner = buf.readUtf(32);
        Board b = new Board();
        int n = Math.min(buf.readVarInt(), 512);
        for (int i = 0; i < n; i++) b.pins.add(pin(buf));
        int t = Math.min(buf.readVarInt(), 1024);
        boolean[] taut = new boolean[t];
        for (int i = 0; i < t; i++) {
            b.threads.add(new int[] {buf.readVarInt(), buf.readVarInt()});
            taut[i] = buf.readBoolean();
        }
        int d = Math.min(buf.readVarInt(), 512);
        for (int i = 0; i < d; i++) b.drawer.add(new Board.Drawn(pin(buf), 0));
        int[] g = buf.readVarIntArray(b.guess.length);
        System.arraycopy(g, 0, b.guess, 0, Math.min(g.length, b.guess.length));
        for (int i = 0; i < b.inked.length; i++) b.inked[i] = buf.readBoolean();
        int bn = Math.min(buf.readVarInt(), 512);
        Set<Integer> brass = new HashSet<>();
        for (int i = 0; i < bn; i++) brass.add(buf.readVarInt());
        int rn = Math.min(buf.readVarInt(), 64);
        List<FloorPlan.Room> plan = new ArrayList<>();
        for (int i = 0; i < rn; i++) plan.add(new FloorPlan.Room(buf.readByte(), buf.readByte(), buf.readVarInt(), buf.readByte(), buf.readByte()));
        int ln = Math.min(buf.readVarInt(), 512);
        List<int[]> links = new ArrayList<>();
        for (int i = 0; i < ln; i++) links.add(new int[] {buf.readVarInt(), buf.readVarInt()});
        long inked = buf.readLong(), pencilled = buf.readLong(), torn = buf.readLong();
        List<Evidence> casebook = CasebookPacket.readCards(buf);
        int cols = Math.max(1, Math.min(buf.readVarInt(), 4)), rows = Math.max(1, Math.min(buf.readVarInt(), 3));
        int hn = Math.min(buf.readVarInt(), 512);
        Set<Integer> holes = new HashSet<>();
        for (int i = 0; i < hn; i++) holes.add(buf.readVarInt());
        return new BoardPacket(pos, roll, crew, owner, b, taut, brass, plan, links, inked, pencilled, torn, casebook, cols, rows, holes);
    }

    private static void pin(Board.Pin p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.id);
        buf.writeBoolean(p.card != null);
        if (p.card != null) Casebook.encode(p.card, buf);
        buf.writeUtf(p.note, Board.NOTE_LENGTH * 4);
        buf.writeUtf(p.by, 32);
        buf.writeFloat(p.x);
        buf.writeFloat(p.y);
        buf.writeByte(p.size);
    }

    private static Board.Pin pin(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        Evidence card = buf.readBoolean() ? Casebook.decode(buf) : null;
        String note = buf.readUtf(Board.NOTE_LENGTH * 4), by = buf.readUtf(32);
        Board.Pin p = new Board.Pin(id, card, note, by, buf.readFloat(), buf.readFloat());
        p.size = Math.max(0, Math.min(Board.SIZES - 1, buf.readByte()));
        return p;
    }

    public static void handle(BoardPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.secret.IncidentBoardScreen.receive(msg));
        ctx.get().setPacketHandled(true);
    }
}
