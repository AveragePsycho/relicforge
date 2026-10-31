package com.jams.relicforge.core.secret;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The building reacts (secrets step 8, "The puzzle remembers you", S9 A). Pure rules; the world side is
 * {@code secret.Clues}.
 * <ul>
 *   <li><b>Your places become clues.</b> The building remembers where things happened to players ({@link Kind}) and pins
 *   a Torn Page up near one now and then.</li>
 *   <li><b>The dead keep what they knew.</b> (In {@code secret.Clues}: a Facsimile that kills you keeps your last clue.)</li>
 *   <li><b>Housekeeping tidies.</b> Once a board has {@link Tuning#NEEDED} of a Fact's clues pinned ({@link #nearSolved}),
 *   that Fact's other placed clues are moved, and come back louder: never lost, never quieter.</li>
 *   <li><b>A stalled server gets louder.</b> {@link #STALL} shared hours with no new clue pinned, and the next clues placed
 *   are plainer ({@link #stalled}).</li>
 * </ul>
 */
public final class Reactions {
    private Reactions() {}

    /** A remembered place, and how much it counts for. */
    public enum Kind {
        /** Where a player died (out in the world). */
        DEATH(3),
        /** A bed someone sleeps in. */
        BED(2),
        /** Where a Hive was brought down. */
        HIVE(2);

        public final int weight;

        Kind(int weight) {
            this.weight = weight;
        }
    }

    /** Most remembered places kept; places closer than this to one already kept are the same place. */
    public static final int MOST_PLACES = 32, SAME_PLACE = 8;
    /** Shared ticks with no new clue pinned before a server counts as stalled (four shared hours). */
    public static final long STALL = 4 * 72000L;
    /** How many times as often a loud bell rings; how much likelier a clue page is in a chest while stalled. */
    public static final int LOUD_RING = 3, STALLED_PAGES = 2;

    /** A remembered place: where (block x, y, z, in {@code dim}), what, when (game time). */
    public record Place(String dim, int x, int y, int z, Kind kind, long at) {
        public double distSq(int px, int py, int pz) {
            double dx = x - px, dy = y - py, dz = z - pz;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    /**
     * {@code places} with {@code p} remembered: a place already kept nearby (same dimension) is refreshed instead,
     * keeping the heavier kind; past {@link #MOST_PLACES} the oldest light ones go first.
     */
    public static List<Place> remember(List<Place> places, Place p) {
        List<Place> out = new ArrayList<>(places);
        for (int i = 0; i < out.size(); i++) {
            Place q = out.get(i);
            if (q.dim().equals(p.dim()) && q.distSq(p.x(), p.y(), p.z()) < SAME_PLACE * SAME_PLACE) {
                out.set(i, q.kind().weight >= p.kind().weight ? new Place(q.dim(), q.x(), q.y(), q.z(), q.kind(), p.at()) : p);
                return out;
            }
        }
        out.add(p);
        while (out.size() > MOST_PLACES) {
            int worst = 0;
            for (int i = 1; i < out.size(); i++) {
                Place a = out.get(i), b = out.get(worst);
                if (a.kind().weight < b.kind().weight || a.kind().weight == b.kind().weight && a.at() < b.at()) worst = i;
            }
            out.remove(worst);
        }
        return out;
    }

    /**
     * The Facts a board is close to: at least {@link Tuning#NEEDED} of their clues pinned (this season's, by clue id),
     * but not every one.
     */
    public static Set<Integer> nearSolved(SecretWeb w, Collection<Integer> pinnedClues) {
        Map<Integer, Integer> perFact = new HashMap<>();
        for (int c : new TreeSet<>(pinnedClues)) {
            if (c < 0 || c >= w.clues.size()) continue;
            perFact.merge(w.clues.get(c).fact(), 1, Integer::sum);
        }
        Set<Integer> out = new TreeSet<>();
        for (Map.Entry<Integer, Integer> e : perFact.entrySet())
            if (e.getValue() >= Tuning.NEEDED && e.getValue() < w.facts.get(e.getKey()).clues().length) out.add(e.getKey());
        return out;
    }

    /** The clues of {@code fact} not pinned yet: the ones housekeeping moves (and makes louder). */
    public static List<Integer> unpinned(SecretWeb w, int fact, Collection<Integer> pinnedClues) {
        List<Integer> out = new ArrayList<>();
        for (int c : w.facts.get(fact).clues()) if (!pinnedClues.contains(c)) out.add(c);
        return out;
    }

    /** Whether the server has gone {@link #STALL} shared ticks with no new clue pinned. */
    public static boolean stalled(long clockTicks, long lastPinTicks) {
        return clockTicks - lastPinTicks >= STALL;
    }

    /** A clue as a loud or plain carrier writes it: its Fact's whole line, nothing scratched off. */
    public static int[] plain(SecretWeb w, SecretWeb.Clue c) {
        return SealRules.answer(w, w.facts.get(c.fact()));
    }
}
