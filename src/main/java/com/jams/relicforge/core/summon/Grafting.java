package com.jams.relicforge.core.summon;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Builds a thrall's body from an ossuary and a {@link ThrallRecipe}: the base remains' body, with
 * parts grafted on from other remains' bodies. Grafts follow the same rules bodies are rolled by:
 *
 * <ul>
 *   <li>a limb graft needs a body that has that limb (no arm onto a fish) and a donor that has one;</li>
 *   <li>the grafted part must fit the tags of the rest of the body (a sea head never goes on a land body);</li>
 *   <li>a growth graft takes the donor's next growth onto a free socket of the body that the growth
 *       attaches to;</li>
 *   <li>no more grafts than the rite allows; the rest are refused, not silently dropped.</li>
 * </ul>
 * Thralls never keep quirks: those are a hunting Facsimile's freezes and stares, not a servant's.
 */
public final class Grafting {
    private Grafting() {}

    public static final String HEAD = "head", ARM_L = "arm_l", ARM_R = "arm_r", LEG_L = "leg_l", LEG_R = "leg_r", SKIN = "skin",
            GROWTH = "growth";
    public static final List<String> SLOTS = List.of(HEAD, ARM_L, ARM_R, LEG_L, LEG_R, SKIN, GROWTH);

    /** The body, and the grafts that didn't take with why ("arm_l: no arm there"). */
    public record Result(BodyGenome body, List<String> refused) {}

    /**
     * @param bodies the body of each remains in the ossuary, in order ({@link ThrallBodies#of})
     * @param limit  most grafts allowed
     */
    public static Result build(BodyPool pool, List<BodyGenome> bodies, ThrallRecipe recipe, int limit) {
        if (bodies.isEmpty()) throw new IllegalArgumentException("an empty ossuary has no body");
        int baseIndex = recipe.baseIn(bodies.size());
        BodyGenome g = withoutQuirks(bodies.get(baseIndex));
        List<String> refused = new ArrayList<>();
        int used = 0;
        java.util.Map<Integer, Integer> growthTaken = new java.util.HashMap<>();
        for (ThrallRecipe.Graft graft : recipe.grafts()) {
            if (graft.donor() < 0 || graft.donor() >= bodies.size()) {
                refused.add(graft.slot() + ": no such remains");
                continue;
            }
            if (graft.donor() == baseIndex && !graft.slot().equals(GROWTH)) {
                refused.add(graft.slot() + ": already its own");
                continue;
            }
            if (used >= limit) {
                refused.add(graft.slot() + ": no grafts left");
                continue;
            }
            BodyGenome donor = bodies.get(graft.donor());
            String why;
            BodyGenome next;
            if (graft.slot().equals(GROWTH)) {
                int k = growthTaken.getOrDefault(graft.donor(), 0);
                next = graftGrowth(pool, g, donor, k);
                why = next == null ? "no growth that fits" : null;
                if (next != null) growthTaken.put(graft.donor(), k + 1);
            } else {
                why = problem(pool, g, donor, graft.slot());
                next = why == null ? replace(g, graft.slot(), part(donor, graft.slot())) : null;
            }
            if (why != null) {
                refused.add(graft.slot() + ": " + why);
                continue;
            }
            g = next;
            used++;
        }
        return new Result(g, refused);
    }

    /** Why {@code slot} can't be taken from {@code donor} onto {@code body}, or null if it can. */
    public static String problem(BodyPool pool, BodyGenome body, BodyGenome donor, String slot) {
        if (!SLOTS.contains(slot) || slot.equals(GROWTH)) return "not a slot";
        String mine = part(body, slot), theirs = part(donor, slot);
        if (theirs == null || theirs.isEmpty()) return "the donor has none";
        if (mine == null) return "nowhere to put it";
        if (theirs.equals(mine)) return "the same part";
        BodyPart p = pool.get(slotOf(slot), theirs).orElse(null);
        if (p == null) return "unknown part";
        Set<String> tags = tags(pool, replace(body, slot, null));
        if (!p.fits(tags)) return "doesn't fit this body";
        return null;
    }

    private static BodyGenome graftGrowth(BodyPool pool, BodyGenome body, BodyGenome donor, int k) {
        if (k >= donor.growths().size()) return null;
        BodyPart growth = pool.get(BodyPart.Slot.GROWTH, donor.growths().get(k).part()).orElse(null);
        BodyPart torso = pool.get(BodyPart.Slot.TORSO, body.torso()).orElse(null);
        BodyPart head = pool.get(BodyPart.Slot.HEAD, body.head()).orElse(null);
        if (growth == null || torso == null || head == null || !growth.fits(tags(pool, body))) return null;
        Set<String> taken = new HashSet<>();
        for (BodyGenome.Growth gr : body.growths()) taken.add(gr.segment() + "/" + gr.socket());
        // Torso sockets on every segment, then the head's, each in name order (stable from run to run).
        List<String[]> spots = new ArrayList<>();
        for (int s = 0; s < Math.max(1, body.segments()); s++) {
            for (String name : new TreeSet<>(torso.sockets().keySet())) {
                if (BodyAssembly.isGrowthSocket(name)) spots.add(new String[]{Integer.toString(s), name});
            }
        }
        for (String name : new TreeSet<>(head.sockets().keySet())) if (BodyAssembly.isGrowthSocket(name)) spots.add(new String[]{"-1", name});
        for (String[] spot : spots) {
            if (taken.contains(spot[0] + "/" + spot[1]) || !growth.attach().contains(spot[1])) continue;
            List<BodyGenome.Growth> gs = new ArrayList<>(body.growths());
            gs.add(new BodyGenome.Growth(growth.id(), Integer.parseInt(spot[0]), spot[1]));
            return new BodyGenome(body.seed(), body.plan(), body.torso(), body.segments(), body.head(), body.armL(), body.armR(),
                    body.legL(), body.legR(), List.copyOf(gs), body.skin(), body.gait(), body.quirks(), body.scale(), body.tint());
        }
        return null;
    }

    /** Every tag the body's parts provide. */
    static Set<String> tags(BodyPool pool, BodyGenome g) {
        Set<String> tags = new HashSet<>();
        for (BodyPart p : BodyStats.parts(pool, g)) tags.addAll(p.provides());
        return tags;
    }

    static String part(BodyGenome g, String slot) {
        return switch (slot) {
            case HEAD -> g.head();
            case ARM_L -> g.armL();
            case ARM_R -> g.armR();
            case LEG_L -> g.legL();
            case LEG_R -> g.legR();
            case SKIN -> g.skin();
            default -> null;
        };
    }

    private static BodyPart.Slot slotOf(String slot) {
        return switch (slot) {
            case HEAD -> BodyPart.Slot.HEAD;
            case ARM_L, ARM_R -> BodyPart.Slot.ARM;
            case LEG_L, LEG_R -> BodyPart.Slot.LEG;
            default -> BodyPart.Slot.SKIN;
        };
    }

    /** The body with {@code slot} set to {@code id} (null leaves a head or skin empty, for checking fit). */
    static BodyGenome replace(BodyGenome g, String slot, String id) {
        String head = g.head(), armL = g.armL(), armR = g.armR(), legL = g.legL(), legR = g.legR(), skin = g.skin();
        switch (slot) {
            case HEAD -> head = id == null ? "" : id;
            case ARM_L -> armL = id;
            case ARM_R -> armR = id;
            case LEG_L -> legL = id;
            case LEG_R -> legR = id;
            case SKIN -> skin = id == null ? "" : id;
            default -> {}
        }
        return new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), head, armL, armR, legL, legR, g.growths(), skin, g.gait(),
                g.quirks(), g.scale(), g.tint());
    }

    static BodyGenome withoutQuirks(BodyGenome g) {
        return new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(), g.growths(),
                g.skin(), g.gait(), List.of(), g.scale(), g.tint());
    }
}
