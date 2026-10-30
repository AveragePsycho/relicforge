package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.core.leaf.margin.MarginBook;
import com.jams.relicforge.core.leaf.margin.MarginWeb;
import com.jams.relicforge.core.leaf.margin.Margins;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;

/**
 * The Margin, server side (New Leaf depth pass, Jams all A): a player's web of Strokes, Glosses, Hands, Rubrics and
 * Seals, opened by their first page. What the inked places give goes onto their stats through
 * {@link com.jams.relicforge.stats.StatService}; writing and erasing happen at a Ledger board.
 */
public final class MarginService {
    private MarginService() {}

    public static MarginWeb web() {
        return MarginWeb.standard();
    }

    public static MarginBook book(PlayerStats st) {
        return st.leaf().margin();
    }

    public static int pages(PlayerStats st) {
        return st.leaf().leaves();
    }

    /** The places inked now, in the order written. */
    public static List<String> lit(PlayerStats st) {
        return Margins.capped(web(), book(st), Margins.lit(book(st), st.level(), pages(st)), pages(st));
    }

    /** What the inked places give all the time (Strokes, steady Glosses, Hands). */
    public static Map<String, Double> steady(PlayerStats st) {
        if (pages(st) <= 0) return Map.of();
        Map<String, Double> out = new java.util.LinkedHashMap<>(Margins.steadyStats(web(), book(st), lit(st)));
        // Unbound's Plain Strokes and Full Margin: the Margin gives more.
        double plain = com.jams.relicforge.leaf.ascend.AscendUnbound.plainsong(st);
        if (plain != 1) out.replaceAll((k, v) -> v * plain);
        // The Ascendancy's taken nodes ride along with the Margin's (step 5).
        com.jams.relicforge.leaf.ascend.AscendService.steady(st).forEach((k, v) -> out.merge(k, v, Double::sum));
        return out;
    }

    /** Opens an Incipit. */
    public static Margins.Result open(ServerPlayer p, int sector) {
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            Margins.Result r = Margins.open(book(st), sector, pages(st));
            if (r == Margins.Result.OK) st.markDirty();
            return r;
        }).orElse(Margins.Result.CLOSED);
    }

    /** Writes a place at the end of the plan, in ink (the test command). */
    public static Margins.Result write(ServerPlayer p, String key) {
        return write(p, key, true);
    }

    /** Writes a place at the end of the plan: in ink at a board, in pencil anywhere else. */
    public static Margins.Result write(ServerPlayer p, String key, boolean atBoard) {
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            Margins.Result r = Margins.write(web(), book(st), key, pages(st), atBoard);
            if (r == Margins.Result.OK) st.markDirty();
            return r;
        }).orElse(Margins.Result.CLOSED);
    }

    /**
     * Erases a place. Free at level 1 (just after a page turn) and once a day at a board; otherwise it takes an
     * Erasure Slip ({@code slip}: one was found and will be spent by the caller). NO_SLOT when it would need one.
     */
    public static Margins.Result erase(ServerPlayer p, String key, boolean atBoard, boolean slip) {
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            MarginBook b = book(st);
            long day = p.server.overworld().getDayTime() / 24000L;
            // Pencil (and ink a level hasn't lit yet) rubs out for nothing.
            boolean pencil = Margins.rubsOut(b, key, st.level(), pages(st));
            boolean free = pencil || Margins.freeErase(b, st.level(), day, atBoard);
            if (!free && !slip) return Margins.Result.NO_SLOT;
            Margins.Result r = Margins.erase(web(), b, key);
            if (r == Margins.Result.OK) {
                if (free && !pencil && st.level() > 1) Margins.spendFreeErase(b, day);
                st.markDirty();
            }
            return r;
        }).orElse(Margins.Result.CLOSED);
    }

    /** At a board: every pencilled place is inked in. */
    public static void inkIn(ServerPlayer p) {
        SpatialCore.get(p).ifPresent(core -> {
            PlayerStats st = core.stats();
            if (book(st).pencil().isEmpty()) return;
            Margins.inkIn(book(st), pages(st));
            st.markDirty();
        });
    }

    /** Whether the day's free Erasure is still there (at a board) or it's free for being level 1. */
    public static boolean freeErase(ServerPlayer p, PlayerStats st, boolean atBoard) {
        return Margins.freeErase(book(st), st.level(), p.server.overworld().getDayTime() / 24000L, atBoard);
    }

    /** Chooses at a written Hand: the first choice anywhere, a change only at a board. */
    public static Margins.Result choose(ServerPlayer p, String hand, int choice) {
        return choose(p, hand, choice, true);
    }

    public static Margins.Result choose(ServerPlayer p, String hand, int choice, boolean atBoard) {
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            if (!atBoard && book(st).hand(hand) >= 0) return Margins.Result.NO_SLOT;
            Margins.Result r = Margins.choose(web(), book(st), hand, choice);
            if (r == Margins.Result.OK) st.markDirty();
            return r;
        }).orElse(Margins.Result.CLOSED);
    }
}
