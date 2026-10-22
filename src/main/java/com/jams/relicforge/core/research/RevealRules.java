package com.jams.relicforge.core.research;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Opening a Research Satchel (rf481): how long it takes to break the seal, and how what was inside is dealt out as cards.
 * Pure numbers, so the pacing can be tuned and tested without the game; client.juice.SatchelReveal plays it.
 * <ul>
 *   <li>The seal takes longer to break the better the grade: a Note is a tug, a Legend a long pull.</li>
 *   <li>Cards come plain first and best last, so the satchel builds to its best find.</li>
 *   <li>A Rare or better card waits a beat before it lands, a Fabled one longer; bigger the higher its rank.</li>
 * </ul>
 * A card's rank is a core.relic.Rarity ordinal, or -1 for anything unranked (materials, the slip).
 */
public final class RevealRules {
    private RevealRules() {}

    /** Rarity ordinals, so this stays free of the enum's game-side uses. */
    public static final int UNRANKED = -1, COMMON = 0, UNCOMMON = 1, RARE = 2, FABLED = 3, MYTHIC = 4;

    /** Ticks of holding use to break a satchel's seal. */
    public static int openTicks(Grade g) {
        return 8 + 4 * g.ordinal();
    }

    /** Every how many ticks the satchel rustles while it's pulled at. */
    public static final int RUSTLE_EVERY = 4;

    /** The rustle's pitch at {@code progress} (0..1): it climbs as the seal gives. */
    public static float rustlePitch(double progress) {
        return (float) (0.8 + 0.6 * Math.max(0, Math.min(1, progress)));
    }

    /** The order cards are dealt in: indices into {@code ranks}, unranked first, then up by rank, keeping ties in place. */
    public static List<Integer> order(List<Integer> ranks) {
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < ranks.size(); i++) idx.add(i);
        idx.sort(Comparator.comparingInt(ranks::get)); // stable
        return idx;
    }

    /** Milliseconds from the seal breaking to the first card. */
    public static final int FIRST_MS = 420;

    /** Milliseconds between one card and the next, by the next card's rank: plain cards flick out, good ones wait a beat. */
    public static int gapBefore(int rank) {
        if (rank >= MYTHIC) return 1300;
        if (rank >= FABLED) return 1000;
        if (rank >= RARE) return 520;
        return 200;
    }

    /** Milliseconds from the seal breaking to card {@code n} (in dealt order) landing. */
    public static int dealAt(List<Integer> dealtRanks, int n) {
        int t = FIRST_MS;
        for (int i = 1; i <= n; i++) t += gapBefore(dealtRanks.get(i));
        return t;
    }

    /** How long the cards stay up after the last lands, then how long they take to fade. */
    public static final int HOLD_MS = 3800, FADE_MS = 600;

    /** The whole reveal, seal to faded. */
    public static int totalMs(List<Integer> dealtRanks) {
        return dealtRanks.isEmpty() ? FIRST_MS + FADE_MS : dealAt(dealtRanks, dealtRanks.size() - 1) + HOLD_MS + FADE_MS;
    }

    /** A card's size against a plain one: a rank is a little bigger, Fabled and up stands well out. */
    public static float cardScale(int rank) {
        return switch (rank) {
            case UNRANKED, COMMON -> 1f;
            case UNCOMMON -> 1.08f;
            case RARE -> 1.2f;
            case FABLED -> 1.4f;
            default -> 1.55f;
        };
    }

    /** Whether a card of this rank lands with a flash, a ring and its drop sting, not just a flick. */
    public static boolean bigMoment(int rank) {
        return rank >= FABLED;
    }

    /** Whether, waiting for this card, the satchel ticks up a drumroll. */
    public static boolean drumroll(int rank) {
        return rank >= RARE;
    }
}
