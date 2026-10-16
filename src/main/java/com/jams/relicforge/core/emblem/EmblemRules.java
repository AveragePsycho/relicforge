package com.jams.relicforge.core.emblem;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.compose.Scope;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.List;

/**
 * What an emblem may hold and what it gives (Emblems, Jams 2026-10-16). Pure.
 * <ul>
 *   <li>Two to {@link Seats#MEMBERS} relics that all serve the emblem's purpose (Q2, Q3).</li>
 *   <li>Time-locked: the relics stay exactly as they were bound, never levelling or leaving.</li>
 *   <li>Resonance (Q9): each member past the first lends every member {@code perMember} towards the purpose's stats,
 *       {@code perMember} set for good by how well the binding went ({@link #perMember}).</li>
 *   <li>Reactive members (Q5) answer a trigger once for the whole emblem: when one fires, its reactive siblings wait out
 *       the same cooldown.</li>
 * </ul>
 */
public final class EmblemRules {
    private EmblemRules() {}

    public static final int MIN_MEMBERS = 2;

    /** A binding's grade, worst to best, and the resonance per member each sets. */
    public enum Grade {
        D(0.01), C(0.02), B(0.03), A(0.035), S(0.04);

        public final double perMember;

        Grade(double perMember) {
            this.perMember = perMember;
        }

        public static Grade byName(String s) {
            for (Grade g : values()) if (g.name().equalsIgnoreCase(s)) return g;
            return B;
        }
    }

    public static double perMember(Grade grade) {
        return grade.perMember;
    }

    /**
     * How lit an emblem's resonance ring is (step 5: the medallion's studs, the fan's hub ring), 0 for two members up to
     * 1 for a full six.
     */
    public static double ringLight(int members) {
        return Math.max(0, Math.min(1, (members - MIN_MEMBERS) / (double) (Seats.MEMBERS - MIN_MEMBERS)));
    }

    /** The ring's colour: from a dull glint of the purpose's colour to the colour itself when full (0xRRGGBB). */
    public static int ringColour(int purposeRgb, int members) {
        double t = ringLight(members);
        return com.jams.relicforge.core.ui.ForgeFrame.mix(0x2A2620, purposeRgb & 0xFFFFFF, 0.25 + 0.75 * t) & 0xFFFFFF;
    }

    /** The whole resonance an emblem of {@code members} relics at {@code perMember} lends each of them. */
    public static double resonance(double perMember, int members) {
        return Math.max(0, perMember) * Math.max(0, Math.min(Seats.MEMBERS, members) - 1);
    }

    /** Why these relics can't be bound into a {@code purpose} emblem, or null when they can. */
    public static String refusal(List<RelicGenome> members, String purpose, PurposeTable table, AxisPool pool) {
        if (table.get(purpose).isEmpty()) return "no_purpose";
        if (members.size() < MIN_MEMBERS) return "too_few";
        if (members.size() > Seats.MEMBERS) return "too_many";
        for (RelicGenome g : members) if (!table.serves(g, purpose, pool)) return "off_purpose";
        return null;
    }

    /** The resonance changes for one emblem: scoped to its own members by seed. */
    public static RuleBook book(String purpose, double perMember, List<Long> memberSeeds, PurposeTable table) {
        double r = resonance(perMember, memberSeeds.size());
        if (r <= 0 || memberSeeds.isEmpty()) return RuleBook.EMPTY;
        java.util.Set<String> any = new java.util.LinkedHashSet<>();
        for (long seed : memberSeeds) any.add("relic:" + seed);
        List<ProfileModifier> mods = new ArrayList<>(table.resonance(purpose, r, new Scope(any, java.util.Set.of(), java.util.Set.of())));
        return mods.isEmpty() ? RuleBook.EMPTY : new RuleBook(List.of(), mods);
    }

    /**
     * The seats that share {@code seat}'s reactive cooldown: the other reactive members of its emblem.
     * {@code reactiveSeats} has a bit set for every reactive relic in the core.
     */
    public static List<Integer> reactiveSiblings(int seat, boolean emblem, long reactiveSeats) {
        if (!emblem) return List.of();
        List<Integer> out = new ArrayList<>();
        int slot = Seats.slot(seat);
        for (int m = 0; m < Seats.MEMBERS; m++) {
            int s = Seats.seat(slot, m);
            if (s != seat && (reactiveSeats & Seats.bit(s)) != 0) out.add(s);
        }
        return out;
    }
}
