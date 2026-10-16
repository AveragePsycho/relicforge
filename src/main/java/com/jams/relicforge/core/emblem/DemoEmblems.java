package com.jams.relicforge.core.emblem;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Made-up emblems to try (Emblems step 5): {@code /relicforge emblem demo} and the test tab. Rolls relics from a seed
 * until it has enough that serve the purpose, different ones (no two with the same delivery or boon), most of them
 * cast so the fan has something to pick between, and one that isn't when there's room so muting is there to try.
 */
public final class DemoEmblems {
    private DemoEmblems() {}

    /** How many rolls to try before giving up on a purpose (a pack whose purposes nothing serves). */
    static final int TRIES = 4000;

    /** Up to {@code count} relics of {@code rarity} serving {@code purpose}, the same for the same seed; may be fewer. */
    public static List<RelicGenome> pick(RelicGenerator gen, PurposeTable table, AxisPool pool, String purpose, int count, Rarity rarity, long seed) {
        int want = Math.max(EmblemRules.MIN_MEMBERS, Math.min(Seats.MEMBERS, count));
        int quiet = want >= 3 ? 1 : 0; // one reactive or passive member, the rest cast
        List<RelicGenome> cast = new ArrayList<>(), other = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < TRIES && (cast.size() < want - quiet || other.size() < quiet); i++) {
            RelicGenome g = gen.generate(rarity, Seeds.combine(seed, i), Set.of());
            if (!table.serves(g, purpose, pool)) continue;
            String kind = g.isActive() && !g.isReactive() && !g.isPassive() ? "cast:" + g.delivery() : "quiet:" + g.boon() + "/" + g.trigger();
            boolean active = kind.startsWith("cast:");
            if (active ? cast.size() >= want - quiet : other.size() >= quiet) continue;
            if (!seen.add(kind)) continue;
            (active ? cast : other).add(g);
        }
        List<RelicGenome> out = new ArrayList<>(cast);
        out.addAll(other);
        // No quiet one serves it: another cast one instead.
        for (int i = TRIES; i < TRIES * 2 && out.size() < want; i++) {
            RelicGenome g = gen.generate(rarity, Seeds.combine(seed, i), Set.of());
            if (table.serves(g, purpose, pool) && seen.add("any:" + g.delivery() + "/" + g.boon() + "/" + g.trigger())) out.add(g);
        }
        return out;
    }
}
