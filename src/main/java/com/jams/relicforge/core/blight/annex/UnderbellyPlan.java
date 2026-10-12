package com.jams.relicforge.core.blight.annex;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.HegemonSpawn;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.List;

/**
 * The Underbelly (part 5, project file blight/blight-annex-design.md section 2.4; step 6): the endless descent under
 * every Siphon Head. It goes down in stretches of {@link #STRETCH} floors, each a Hold of four Works floors and a fifth
 * hall: a Sovereign's Throne, or every 10th floor ({@link HegemonSpawn#underbellyCrucible}) a Throne standing empty over
 * a Crucible. Floor N (1 the first) is the region's strain + N. Each stretch takes the aspect of a place the Blight has
 * eaten. Pure.
 */
public final class UnderbellyPlan {
    private UnderbellyPlan() {}

    /** Floors a stretch: four, then its hall. */
    public static final int STRETCH = 5;
    /** What a Crucible's Hegemon adds over its floor's strain. */
    public static final int HEGEMON_BONUS = 30;

    /** Floor number (1 the first) of floor {@code index} (0-based; the hall is 4) of stretch {@code stretch} (1 the first). */
    public static int floor(int stretch, int index) {
        return (stretch - 1) * STRETCH + index + 1;
    }

    /** The stretch floor {@code n} lies in. */
    public static int stretch(int n) {
        return (Math.max(1, n) - 1) / STRETCH + 1;
    }

    /** Floor {@code n}'s strain. */
    public static int strain(int base, int n) {
        return base + n;
    }

    /** Whether stretch {@code stretch}'s hall holds a Crucible (its last floor a 10th) rather than a Sovereign. */
    public static boolean crucible(int stretch) {
        return HegemonSpawn.underbellyCrucible(floor(stretch, STRETCH - 1));
    }

    /** The aspect stretch {@code stretch} takes: one of the places the Blight has eaten ({@code eaten}), by the seed. */
    public static Aspect aspect(long seed, int stretch, List<Aspect> eaten) {
        List<Aspect> from = eaten.stream().filter(a -> a != Aspect.ANNEX).distinct().toList();
        if (from.isEmpty()) from = List.of(Aspect.HOLLOW, Aspect.ABYSSAL, Aspect.OVERGROWN, Aspect.CINDER, Aspect.DROWNED);
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, 0x0B511L + stretch));
        return from.get(rng.nextInt(from.size()));
    }
}
