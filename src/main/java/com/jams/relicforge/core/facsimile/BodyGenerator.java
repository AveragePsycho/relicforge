package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Rolls a Facsimile's body from a seed: plan, torso, head, limbs (sometimes mismatched left and
 * right), a few growths on free sockets, skin, gait and one or two quirks. Each pick must fit the
 * tags of everything picked before it.
 */
public final class BodyGenerator {
    private BodyGenerator() {}

    /** Chance the right arm (or leg) is a different part from the left. */
    public static final double MISMATCH_CHANCE = 0.25;
    public static final double SECOND_QUIRK_CHANCE = 0.35;
    private static final int[] GROWTH_WEIGHTS = {30, 40, 20, 10}; // none, one, two, three

    public static BodyGenome generate(BodyPool pool, long seed) {
        return generate(pool, seed, false);
    }

    /**
     * A brood sac's spawn: a small body (about half size, so frail), from the same parts but never
     * one that births more (parts that exclude "minion"), with at most one growth and no quirks.
     */
    public static BodyGenome minion(BodyPool pool, long seed) {
        return generate(pool, seed, true);
    }

    /**
     * A body made for somewhere: rolled as usual, but grown {@code required} first (each on a free
     * socket it fits; a part that can't fit is left out), then up to its usual count of others.
     * The sunken ones are grown gills (and often a fin); the winged ones, wings.
     */
    public static BodyGenome generate(BodyPool pool, long seed, List<String> required) {
        return generate(pool, seed, false, required);
    }

    /** What a variant grows: {@code "aquatic"} gills and, more often than not, a fin; {@code "aerial"} wings. */
    public static List<String> variantGrowths(String variant, long seed) {
        return switch (variant) {
            case "aquatic" -> new SeededRandom(seed ^ 0x5EA).chance(0.6) ? List.of("gills", "fin") : List.of("gills");
            case "aerial" -> List.of("wings");
            default -> List.of();
        };
    }

    private static BodyGenome generate(BodyPool pool, long seed, boolean minion) {
        return generate(pool, seed, minion, List.of());
    }

    private static BodyGenome generate(BodyPool pool, long seed, boolean minion, List<String> required) {
        SeededRandom rng = new SeededRandom(seed);
        Set<String> tags = new HashSet<>();
        if (minion) tags.add("minion");
        BodyPart plan = pick(pool, BodyPart.Slot.PLAN, tags, rng, null);
        BodyPart torso = pick(pool, BodyPart.Slot.TORSO, tags, rng, null);
        int[] range = plan.plan().segments();
        int segments = range[0] + (range[1] > range[0] ? rng.nextInt(range[1] - range[0] + 1) : 0);
        BodyPart head = pick(pool, BodyPart.Slot.HEAD, tags, rng, null);

        boolean arms = usesLimb(plan, "arm"), legs = usesLimb(plan, "leg");
        String armL = null, armR = null, legL = null, legR = null;
        if (arms) {
            BodyPart l = pick(pool, BodyPart.Slot.ARM, tags, rng, null);
            armL = l.id();
            armR = rng.chance(MISMATCH_CHANCE) ? pickOther(pool, BodyPart.Slot.ARM, tags, rng, l) : armL;
        }
        if (legs) {
            BodyPart l = pick(pool, BodyPart.Slot.LEG, tags, rng, null);
            legL = l.id();
            legR = rng.chance(MISMATCH_CHANCE) ? pickOther(pool, BodyPart.Slot.LEG, tags, rng, l) : legL;
        }

        List<BodyGenome.Growth> growths = new ArrayList<>();
        int wanted = rollCount(rng);
        if (minion) wanted = Math.min(wanted, 1);
        List<String[]> free = freeSockets(pool, torso, head, segments);
        for (String id : required) {
            // (Its own stream, so a body without requirements rolls exactly as it always did.)
            BodyPart g = pool.get(BodyPart.Slot.GROWTH, id).orElse(null);
            if (g == null || !g.fits(tags)) continue;
            List<String[]> spots = free.stream().filter(s -> g.attach().contains(s[1])).toList();
            if (spots.isEmpty()) continue;
            String[] spot = new SeededRandom(seed ^ Seeds.ofString(id)).pick(spots);
            free.remove(spot);
            growths.add(new BodyGenome.Growth(g.id(), Integer.parseInt(spot[0]), spot[1]));
            tags.addAll(g.provides());
            wanted = Math.max(0, wanted - 1);
        }
        for (int i = 0; i < wanted && !free.isEmpty(); i++) {
            List<BodyPart> options = new ArrayList<>();
            for (BodyPart g : pool.parts(BodyPart.Slot.GROWTH)) {
                if (g.weight() > 0 && g.fits(tags) && free.stream().anyMatch(s -> g.attach().contains(s[1]))) options.add(g);
            }
            if (options.isEmpty()) break;
            BodyPart g = rng.pickWeighted(options, BodyPart::weight);
            List<String[]> spots = free.stream().filter(s -> g.attach().contains(s[1])).toList();
            String[] spot = rng.pick(spots);
            free.remove(spot);
            growths.add(new BodyGenome.Growth(g.id(), Integer.parseInt(spot[0]), spot[1]));
            tags.addAll(g.provides());
        }

        BodyPart skin = pick(pool, BodyPart.Slot.SKIN, tags, rng, null);
        BodyPart gait = pick(pool, BodyPart.Slot.GAIT, tags, rng, null);
        List<String> quirks = new ArrayList<>();
        BodyPart q1 = pick(pool, BodyPart.Slot.QUIRK, tags, rng, null);
        if (!minion) quirks.add(q1.mode());
        if (!minion && rng.chance(SECOND_QUIRK_CHANCE)) {
            String q2 = pickOther(pool, BodyPart.Slot.QUIRK, tags, rng, q1);
            BodyPart second = pool.get(BodyPart.Slot.QUIRK, q2).orElse(q1);
            if (!quirks.contains(second.mode())) quirks.add(second.mode());
        }
        List<Integer> tints = skin.skin().tints();
        int tint = tints.get(rng.nextInt(tints.size()));
        double scale = minion ? rng.nextDouble(0.45, 0.55) : rng.nextDouble(0.92, 1.12);
        return new BodyGenome(seed, plan.id(), torso.id(), segments, head.id(), armL, armR, legL, legR, List.copyOf(growths),
                skin.id(), gait.mode(), List.copyOf(quirks), scale, tint);
    }

    static boolean usesLimb(BodyPart plan, String kind) {
        return plan.plan().limbs().values().stream().anyMatch(l -> l.kind().equals(kind))
                || plan.plan().extraLimbs().values().stream().anyMatch(l -> l.kind().equals(kind));
    }

    private static int rollCount(SeededRandom rng) {
        List<Integer> counts = List.of(0, 1, 2, 3);
        return rng.pickWeighted(counts, c -> GROWTH_WEIGHTS[c]);
    }

    /** Growth sockets on every torso and on the head, as (segment, name); the head is segment -1. */
    private static List<String[]> freeSockets(BodyPool pool, BodyPart torso, BodyPart head, int segments) {
        List<String[]> out = new ArrayList<>();
        for (int s = 0; s < segments; s++) {
            for (String name : torso.sockets().keySet()) if (BodyAssembly.isGrowthSocket(name)) out.add(new String[]{Integer.toString(s), name});
        }
        for (String name : head.sockets().keySet()) if (BodyAssembly.isGrowthSocket(name)) out.add(new String[]{"-1", name});
        return out;
    }

    private static BodyPart pick(BodyPool pool, BodyPart.Slot slot, Set<String> tags, SeededRandom rng, BodyPart not) {
        List<BodyPart> options = new ArrayList<>();
        for (BodyPart p : pool.parts(slot)) if (p.weight() > 0 && p.fits(tags) && p != not) options.add(p);
        if (options.isEmpty()) {
            // Nothing fits what's been picked: take anything in the slot rather than fail.
            for (BodyPart p : pool.parts(slot)) if (p.weight() > 0 && p != not) options.add(p);
        }
        if (options.isEmpty() && not != null) options.add(not);
        if (options.isEmpty()) throw new IllegalStateException("no Facsimile parts for " + slot.id());
        BodyPart p = rng.pickWeighted(options, BodyPart::weight);
        tags.addAll(p.provides());
        tags.add(slot.id() + ":" + p.id());
        return p;
    }

    private static String pickOther(BodyPool pool, BodyPart.Slot slot, Set<String> tags, SeededRandom rng, BodyPart not) {
        return pick(pool, slot, tags, rng, not).id();
    }
}
