package com.jams.relicforge.core.emblem;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.WorksRules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What a Concord (the Runeworks module that binds emblems) needs before its Attunement can start: a blank framed on its
 * plinth, at least two relics framed on its pillars, every pillar at least as tall as its relic's rank (Common 1 ...
 * Mythic 5), every relic serving one purpose, and the Mana for all of them in its keystone (Emblems, Q10-Q14).
 *
 * <p>The emblem's purpose is the one most of the framed relics serve (ties go to the purpose listed first); the
 * pillars whose relics don't serve it are what stops the bind, and they flicker red over the works.
 */
public final class Concord {
    private Concord() {}

    /** How a pillar stands for the bind. */
    public enum Seat {
        /** Nothing framed on it: it sits this bind out. */
        EMPTY,
        /** Its relic is ready to bind. */
        READY,
        /** Shorter than its relic's rank. */
        SHORT,
        /** Its relic doesn't serve the emblem's purpose. */
        OFF_PURPOSE,
        /** Something framed that can't be bound: an emblem, or not a relic at all. */
        NOT_RELIC,
        /** The same relic as an earlier pillar's. */
        DUPLICATE;

        public boolean bad() {
            return this != EMPTY && this != READY;
        }
    }

    /** One pillar as the works found it: how tall, and the relic framed on top (null for none; {@code other} for something else). */
    public record Pillar(int height, RelicGenome relic, boolean other) {
        public static Pillar empty(int height) {
            return new Pillar(height, null, false);
        }
    }

    /**
     * The verdict.
     *
     * @param purpose the emblem's purpose, or null when no framed relic serves one
     * @param seats   each pillar's standing, in the pillars' order
     * @param problem why it can't start, a key under {@code works.relicforge.status.concord_}, or null when it can
     * @param mana    what the bind spends
     */
    public record Check(String purpose, List<Seat> seats, String problem, double mana) {
        public Check {
            seats = List.copyOf(seats);
        }

        public boolean ready() {
            return problem == null;
        }

        /** The pillars whose relics bind, in order: they become the emblem's members, its fan's order. */
        public List<Integer> members() {
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < seats.size(); i++) if (seats.get(i) == Seat.READY) out.add(i);
            return out;
        }
    }

    /** A relic's rank steps: Common 1 ... Mythic 5. A pillar must be at least this tall to hold it. */
    public static int steps(Rarity r) {
        return r.ordinal() + 1;
    }

    public static boolean tallEnough(int height, Rarity r) {
        return height >= steps(r);
    }

    /** The Mana binding these relics spends: {@link WorksRules#CONCORD_MANA_PER_STEP} per rank step of each. */
    public static double mana(List<RelicGenome> relics) {
        double sum = 0;
        for (RelicGenome g : relics) sum += WorksRules.CONCORD_MANA_PER_STEP * steps(g.rarity());
        return sum;
    }

    /** The purpose most of {@code relics} serve, the first listed on a tie, or null when none serves any. */
    public static String purpose(List<RelicGenome> relics, PurposeTable table, AxisPool pool) {
        Map<Integer, String> byOrder = new TreeMap<>();
        Map<String, Integer> count = new java.util.HashMap<>();
        for (Purpose p : table.all()) byOrder.put(p.order(), p.id());
        for (RelicGenome g : relics) for (String p : table.purposesOf(g, pool)) count.merge(p, 1, Integer::sum);
        String best = null;
        int most = 0;
        for (String id : byOrder.values()) {
            int n = count.getOrDefault(id, 0);
            if (n > most) {
                most = n;
                best = id;
            }
        }
        return best;
    }

    /** Whether the bind can start, and how each pillar stands. */
    public static Check check(List<Pillar> pillars, boolean blank, double charge, PurposeTable table, AxisPool pool) {
        List<RelicGenome> framed = new ArrayList<>();
        for (Pillar p : pillars) if (p.relic() != null) framed.add(p.relic());
        String purpose = purpose(framed, table, pool);
        List<Seat> seats = new ArrayList<>();
        List<RelicGenome> bound = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Pillar p : pillars) {
            Seat s;
            if (p.relic() == null) s = p.other() ? Seat.NOT_RELIC : Seat.EMPTY;
            else if (!seen.add(p.relic().seed())) s = Seat.DUPLICATE;
            else if (!tallEnough(p.height(), p.relic().rarity())) s = Seat.SHORT;
            else if (purpose == null || !table.serves(p.relic(), purpose, pool)) s = Seat.OFF_PURPOSE;
            else s = Seat.READY;
            seats.add(s);
            if (s == Seat.READY) bound.add(p.relic());
        }
        double mana = mana(bound);
        String problem = null;
        if (!blank) problem = "blank";
        else if (framed.size() < EmblemRules.MIN_MEMBERS) problem = "few";
        else if (purpose == null) problem = "purpose";
        else if (seats.stream().anyMatch(Seat::bad)) problem = "pillar";
        else if (bound.size() > Seats.MEMBERS) problem = "many";
        else if (charge + 1e-6 < mana) problem = "mana";
        return new Check(purpose, seats, problem, mana);
    }
}
