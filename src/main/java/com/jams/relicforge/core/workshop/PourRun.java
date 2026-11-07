package com.jams.relicforge.core.workshop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * rf770 (liquids step 2; Jams 2026-11-07, L10 B: "a Drain is required to pour"): where a kiln's metal can run. It leaves
 * the kiln only through a Faucet on a Kiln Drain. Under a faucet, metal falls into a Casting Table, an Output Spout (and
 * through it into the table below) or a Pour Channel; along channels it runs level or a step down, never up; a table
 * beside or under a channel is fed, and so is a table under a spout hung below a channel. Pure: the world is read through
 * {@code at}, cells are block positions.
 */
public final class PourRun {
    private PourRun() {}

    /** How far a run of channels may reach. */
    public static final int MAX = 32;

    public enum Cell { CHANNEL, FAUCET, SPOUT, TABLE, OTHER }

    public record P(int x, int y, int z) {
        P at(int dx, int dy, int dz) {
            return new P(x + dx, y + dy, z + dz);
        }

        P below() {
            return at(0, -1, 0);
        }
    }

    /** What the run reached: the tables it feeds, nearest along the run first, and the cells metal runs through. */
    public record Result(List<P> tables, List<P> cells) {}

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    public static Result from(List<P> faucets, Function<P, Cell> at) {
        Set<P> tables = new LinkedHashSet<>(), cells = new LinkedHashSet<>();
        ArrayDeque<P> queue = new ArrayDeque<>();
        for (P f : faucets) {
            if (!cells.add(f)) continue;
            drop(f, at, tables, cells, queue);
        }
        int channels = 0;
        while (!queue.isEmpty() && channels < MAX) {
            P c = queue.poll();
            channels++;
            drop(c, at, tables, cells, queue);
            for (int[] s : SIDES) {
                P n = c.at(s[0], 0, s[2]);
                Cell k = at.apply(n);
                if (k == Cell.TABLE) tables.add(n);
                else if (k == Cell.CHANNEL && cells.add(n)) queue.add(n);
                else if (k != Cell.CHANNEL && at.apply(n.below()) == Cell.CHANNEL && cells.add(n.below())) queue.add(n.below());
            }
        }
        return new Result(new ArrayList<>(tables), new ArrayList<>(cells));
    }

    /** What's under {@code p}: a table is fed, a spout feeds the table under it, a channel joins the run. */
    private static void drop(P p, Function<P, Cell> at, Set<P> tables, Set<P> cells, ArrayDeque<P> queue) {
        P b = p.below();
        switch (at.apply(b)) {
            case TABLE -> tables.add(b);
            case SPOUT -> {
                cells.add(b);
                if (at.apply(b.below()) == Cell.TABLE) tables.add(b.below());
            }
            case CHANNEL -> {
                if (cells.add(b)) queue.add(b);
            }
            default -> {
            }
        }
    }
}
