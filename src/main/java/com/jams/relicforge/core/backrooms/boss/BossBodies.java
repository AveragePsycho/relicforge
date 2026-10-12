package com.jams.relicforge.core.backrooms.boss;

import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A Department Head's body (rf279): a Mutant's, wearing its level's parts ({@link BossSheet}). Head and legs go on
 * first, then fixtures on free sockets. A body that can't take every part it rolled (no legs to put the swivel
 * base on, no socket left) is rolled again, so a boss always wears its crown.
 */
public final class BossBodies {
    private BossBodies() {}

    public record Rolled(BodyGenome body, List<String> parts) {}

    /** Bodies tried before settling for the one wearing most (rf282: enough to find a crawler for a car to ride). */
    static final int TRIES = 48;

    public static Rolled roll(BodyPool pool, BossSheet sheet, List<String> parts, long seed) {
        List<String> order = new ArrayList<>();
        for (String p : parts) if (!BossSheet.slot(p).equals("fixture")) order.add(p);
        for (String p : parts) if (BossSheet.slot(p).equals("fixture")) order.add(p);
        Rolled best = null;
        for (int t = 0; t < TRIES; t++) {
            BodyGenome g = Mutant.body(pool, Seeds.combine(seed, Seeds.ofString("boss_body" + t)));
            List<String> worn = new ArrayList<>();
            for (String p : order) {
                BodyGenome next = wear(pool, g, p, Seeds.combine(seed, Seeds.ofString(p)));
                if (next == null) continue;
                g = next;
                worn.add(p);
            }
            Rolled r = new Rolled(g, List.copyOf(worn));
            if (worn.size() == order.size()) return r;
            if (best == null || worn.size() > best.parts().size()) best = r;
        }
        return best;
    }

    /**
     * The body with a part on it, or null if it can't take it (no legs to swap, no socket free, no such part, or rf282
     * a fixture that asks for a kind of body this isn't: the Attendant's car rides only on a crawler).
     */
    @Nullable
    public static BodyGenome wear(BodyPool pool, BodyGenome g, String part, long seed) {
        String id = BossSheet.id(part);
        switch (BossSheet.slot(part)) {
            case "fixture" -> {
                BodyPart fx = pool.get(BodyPart.Slot.FIXTURE, id).orElse(null);
                if (fx == null || !fx.requiresAny().isEmpty() && fx.requiresAny().stream().noneMatch(tags(pool, g)::contains)) return null;
                BodyGenome out = BodyGenerator.withFixture(pool, g, id, new SeededRandom(seed));
                return out == null || out.equals(g) ? null : out;
            }
            case "head" -> {
                return pool.get(BodyPart.Slot.HEAD, id).isEmpty() ? null : g.withHead(id);
            }
            case "legs" -> {
                // Legs on casters glide (the Custodian's swivel); any others walk in the body's own gait (rf282).
                BodyPart legs = pool.get(BodyPart.Slot.LEG, id).orElse(null);
                return g.legL() == null || legs == null ? null : g.withLegs(id, legs.provides().contains("casters") ? "glide" : g.gait());
            }
            case "arm" -> {
                return g.armR() == null || pool.get(BodyPart.Slot.ARM, id).isEmpty() ? null : g.withArms(g.armL(), id);
            }
            case "skin" -> {
                // rf284: a level's own skin over the whole body (the Floorwalker's mannequin pallor).
                return pool.get(BodyPart.Slot.SKIN, id).isEmpty() ? null : new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(),
                        g.head(), g.armL(), g.armR(), g.legL(), g.legR(), g.growths(), id, g.gait(), g.quirks(), g.scale(), g.tint(), g.fixtures());
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * rf284: one of the Floorwalker's puppets ({@link Puppets}): a shop mannequin on its strings. An upright body on human
     * legs, gaunt arms and the mannequins' blank head, in mannequin skin, walking in jerks (the stutter gait), dressed as
     * {@link Puppets#dress} rolls it (bare, a garment off the rails, a price tag). Person-sized, like the mannequins it was
     * (two blocks or a little more: smaller than a Facsimile's usual build).
     */
    public static BodyGenome puppet(BodyPool pool, long seed) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("puppet")));
        BodyGenome g = new BodyGenome(seed, "upright", "slender", 1, "mannequin_head", "gaunt", "gaunt", "human", "human", List.of(),
                "mannequin", "stutter", List.of(), r.nextDouble(0.62, 0.68), 0);
        for (String fx : Puppets.dress(seed)) g = BodyGenerator.withFixture(pool, g, fx, r);
        return g;
    }

    /** What a body's parts provide (its plan's family among them). */
    static java.util.Set<String> tags(BodyPool pool, BodyGenome g) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (BodyPart p : com.jams.relicforge.core.facsimile.BodyStats.parts(pool, g)) out.addAll(p.provides());
        return out;
    }
}
