package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.StatLine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The weave (rf191): an artifact's inscribed affixes sit round a binding ring, each beside the next and the last
 * beside the first, and neighbours pull on each other. Every affix has an {@link Aspect}; like beside like, and two
 * partners (might with rite, ward with flow), <b>sing</b> and lift both rolls; two rivals (might with ward, flow with
 * rite) <b>clash</b> and drag both down. The same pair always does the same thing, so a smith learns to pick affixes
 * with the ring in mind.
 *
 * <p>A slot's weave is the sum of its links, {@link #LINK} each, at most two neighbours: -0.16..+0.16. It moves the
 * slot's rolls after inscription ({@link #apply}).
 */
public final class Weave {
    private Weave() {}

    public static final double LINK = 0.08;

    public enum Aspect {
        /** Offence: attributes and stats that hit harder. */
        MIGHT,
        /** Defence: health, resistance, armour. */
        WARD,
        /** Recovery and resources: mana, stamina, regeneration, cooldowns, speed. */
        FLOW,
        /** Relic and gear affixes: something that happens. */
        RITE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Aspect byId(String id) {
            for (Aspect a : values()) if (a.id().equals(id)) return a;
            return null;
        }
    }

    /** An affix's aspect: relic and gear affixes are rites; stat affixes go by their first stat. */
    public static Aspect of(ArtifactAffix a) {
        if (a.kind() != ArtifactAffix.Kind.STAT) return Aspect.RITE;
        if (a.stats().isEmpty()) return Aspect.FLOW;
        return ofStat(a.stats().get(0).stat());
    }

    /** A stat's aspect ("{element}_power" counts as a power). */
    public static Aspect ofStat(String stat) {
        return switch (stat) {
            case "might", "finesse", "crit_chance", "crit_damage", "armor_pen", "melee_damage", "attack_speed", "element_power",
                 "physical_power" -> Aspect.MIGHT;
            case "vitality", "resolve", "resistance", "status_resist", "armor", "toughness" -> Aspect.WARD;
            default -> stat.endsWith("_power") && !stat.startsWith("healing") ? Aspect.MIGHT
                    : stat.endsWith("_resistance") ? Aspect.WARD : Aspect.FLOW;
        };
    }

    /** +1 if two aspects sing, -1 if they clash, 0 if they let each other be. */
    public static int link(Aspect a, Aspect b) {
        if (a == null || b == null) return 0;
        if (a == b) return 1;
        if (pair(a, b, Aspect.MIGHT, Aspect.RITE) || pair(a, b, Aspect.WARD, Aspect.FLOW)) return 1;
        if (pair(a, b, Aspect.MIGHT, Aspect.WARD) || pair(a, b, Aspect.FLOW, Aspect.RITE)) return -1;
        return 0;
    }

    private static boolean pair(Aspect a, Aspect b, Aspect x, Aspect y) {
        return a == x && b == y || a == y && b == x;
    }

    /** The slots beside slot {@code i} on a ring of {@code n}: none for one, the other for two, both sides for more. */
    public static List<Integer> neighbours(int i, int n) {
        List<Integer> out = new ArrayList<>();
        if (n < 2) return out;
        int l = Math.floorMod(i - 1, n), r = Math.floorMod(i + 1, n);
        out.add(r);
        if (l != r) out.add(l);
        return out;
    }

    /** Each slot's weave for the aspects round the ring (null for a slot not yet filled: no links). */
    public static List<Double> weave(List<Aspect> ring) {
        return weave(ring, LINK);
    }

    /** As {@link #weave(List)}, each link pulling {@code each} (an amethyst cluster at the Inlay Bench: {@link #AMETHYST}). */
    public static List<Double> weave(List<Aspect> ring, double each) {
        List<Double> out = new ArrayList<>();
        for (int i = 0; i < ring.size(); i++) {
            int sum = 0;
            if (ring.get(i) != null) for (int j : neighbours(i, ring.size())) sum += link(ring.get(i), ring.get(j));
            out.add(sum * each);
        }
        return out;
    }

    /** A link's pull with an amethyst cluster by the Inlay Bench (expandable stations, E8): louder both ways. */
    public static final double AMETHYST = 0.10;

    /**
     * Expandable stations (E8): the ring's seating after the smith's swaps at the Inlay Bench. {@code spec} is
     * {@code a-b,c-d}: seats swapped, each pair neighbours round the ring; at most {@code max} are taken, the rest (and
     * any pair not side by side) ignored. Returns, for each seat, the slot sitting in it.
     */
    public static int[] seat(int n, String spec, int max) {
        int[] seats = new int[Math.max(0, n)];
        for (int i = 0; i < seats.length; i++) seats[i] = i;
        if (spec == null || spec.isEmpty() || n < 3 || max <= 0) return seats;
        int taken = 0;
        for (String pair : spec.split(",")) {
            if (taken >= max) break;
            String[] ab = pair.split("-");
            if (ab.length != 2) continue;
            try {
                int a = Integer.parseInt(ab[0].trim()), b = Integer.parseInt(ab[1].trim());
                if (a < 0 || b < 0 || a >= n || b >= n || (Math.floorMod(a + 1, n) != b && Math.floorMod(b + 1, n) != a)) continue;
                int t = seats[a];
                seats[a] = seats[b];
                seats[b] = t;
                taken++;
            } catch (NumberFormatException ignored) {
            }
        }
        return seats;
    }

    /** Each slot's weave with the ring seated as {@code seats} ({@link #seat}): slot order in, slot order out. */
    public static List<Double> seated(List<Aspect> ring, int[] seats, double each) {
        int n = ring.size();
        if (seats == null || seats.length != n) return weave(ring, each);
        List<Aspect> bySeat = new ArrayList<>();
        for (int k = 0; k < n; k++) bySeat.add(ring.get(seats[k]));
        List<Double> w = weave(bySeat, each);
        Double[] out = new Double[n];
        for (int k = 0; k < n; k++) out[seats[k]] = w.get(k);
        return new ArrayList<>(List.of(out));
    }

    /** A roll moved by its slot's weave: up a share of the way to the top, or down a share of itself. */
    public static double apply(double roll, double weave) {
        double out = weave >= 0 ? roll + (1 - roll) * weave : roll * (1 + weave);
        return Math.round(Math.max(0, Math.min(1, out)) * 1000) / 1000.0;
    }
}
