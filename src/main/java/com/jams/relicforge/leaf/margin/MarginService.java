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
        return Margins.lit(book(st), st.level(), pages(st));
    }

    /** What the inked places give all the time (Strokes, steady Glosses, Hands). */
    public static Map<String, Double> steady(PlayerStats st) {
        if (pages(st) <= 0) return Map.of();
        return Margins.steadyStats(web(), book(st), lit(st));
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

    /** Writes a place at the end of the plan. */
    public static Margins.Result write(ServerPlayer p, String key) {
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            Margins.Result r = Margins.write(web(), book(st), key, pages(st));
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
            boolean free = Margins.freeErase(b, st.level(), day, atBoard);
            if (!free && !slip) return Margins.Result.NO_SLOT;
            Margins.Result r = Margins.erase(web(), b, key);
            if (r == Margins.Result.OK) {
                if (free && st.level() > 1) Margins.spendFreeErase(b, day);
                st.markDirty();
            }
            return r;
        }).orElse(Margins.Result.CLOSED);
    }

    /** Chooses at a written Hand (free at a board). */
    public static Margins.Result choose(ServerPlayer p, String hand, int choice) {
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            Margins.Result r = Margins.choose(web(), book(st), hand, choice);
            if (r == Margins.Result.OK) st.markDirty();
            return r;
        }).orElse(Margins.Result.CLOSED);
    }
}
