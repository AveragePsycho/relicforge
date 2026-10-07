package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.Coherence;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Forge Heart (rf126, idea M11): a Mythic motif for the relic that eats relics. Fed others at the Spatial
 * Core's altar, it takes one entry from each for good, up to {@link #CAP} in all: the first of the meal's
 * payloads, then motifs, then elements, that it doesn't have yet and that still fits everything it is. So it is
 * the one relic that grows past its roll. What it has eaten is counted on the stack, beside its levels.
 */
public final class ForgeHeart {
    private ForgeHeart() {}

    public static final String ID = "forge_heart";
    /** Most entries a Forge Heart takes, ever. */
    public static final int CAP = 4;
    /** Most elements it may carry once it has eaten (a relic rolls at most three). */
    public static final int MAX_ELEMENTS = 4;

    /** What one meal gave: the axis and entry taken, and the relic it made. */
    public record Meal(AxisType axis, String entry, RelicGenome after) {}

    public static boolean is(RelicGenome g) {
        return g.motifs().contains(ID);
    }

    /** What {@code heart} takes from {@code food}, having eaten {@code eaten} before; empty if it's full or nothing fits. */
    public static Optional<Meal> feed(RelicGenome heart, RelicGenome food, int eaten, AxisPool pool) {
        if (!is(heart) || eaten >= CAP || !heart.hasDelivery()) return Optional.empty();
        for (String p : food.payloads()) {
            if (heart.payloads().contains(p)) continue;
            Optional<Meal> m = attempt(pool, AxisType.PAYLOAD, p, with(heart, add(heart.payloads(), p), heart.motifs(), heart.elements()));
            if (m.isPresent()) return m;
        }
        for (String mo : food.motifs()) {
            if (mo.equals(ID) || heart.motifs().contains(mo)) continue;
            Optional<Meal> m = attempt(pool, AxisType.MOTIF, mo, with(heart, heart.payloads(), add(heart.motifs(), mo), heart.elements()));
            if (m.isPresent()) return m;
        }
        if (heart.elements().size() < MAX_ELEMENTS) {
            for (String e : food.elements()) {
                if (heart.elements().contains(e)) continue;
                Optional<Meal> m = attempt(pool, AxisType.ELEMENT, e, with(heart, heart.payloads(), heart.motifs(), add(heart.elements(), e)));
                if (m.isPresent()) return m;
            }
        }
        return Optional.empty();
    }

    private static Optional<Meal> attempt(AxisPool pool, AxisType axis, String entry, RelicGenome after) {
        try {
            return Coherence.firstIncoherence(pool, after) == null ? Optional.of(new Meal(axis, entry, after)) : Optional.empty();
        } catch (RuntimeException unknownEntry) {
            return Optional.empty(); // an entry this pool doesn't know (an old relic): leave it
        }
    }

    private static List<String> add(List<String> list, String id) {
        List<String> out = new ArrayList<>(list);
        out.add(id);
        return List.copyOf(out);
    }

    private static RelicGenome with(RelicGenome g, List<String> payloads, List<String> motifs, List<String> elements) {
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), payloads, motifs, g.modifiers(),
                elements, g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon(), g.signature(), g.rank());
    }
}
