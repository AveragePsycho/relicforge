package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.Set;

/**
 * Twin relics (rf127, idea T5). A Fabled forge sometimes yields a bonded pair: the relic it made and a second one
 * from the same seed, of the same rank and leaning to the same lead element. Each is an ordinary relic alone.
 * <ul>
 *   <li><b>Resonance.</b> With both in one core, casting either also casts the other, an echo at
 *       {@link #ECHO_POWER} a moment later (if it's ready; it then goes on its own cooldown).</li>
 *   <li><b>Link.</b> With each in a different player's core, those two are linked: within {@link #LINK_RANGE}
 *       blocks a thread of light joins them and every blow either takes is shared, {@link #SHARE} to the other (never
 *       enough to kill them). The Unleash key on a twin swaps your places; sneak and Unleash looks through their
 *       eyes for a while. Both rest for {@link #BOND_REST} ticks after.</li>
 * </ul>
 * The bond lives on the two item stacks (rank.TwinBond), not in the genome, so either is still just a relic.
 */
public final class Twins {
    private Twins() {}

    /** How often a Fabled forge yields a pair. */
    public static final double CHANCE = 0.15;
    public static final double ECHO_POWER = 0.6;
    public static final int ECHO_DELAY = 4;
    public static final double SHARE = 0.5;
    public static final double LINK_RANGE = 64;
    /** How far apart (same world) a swap or a look can reach. */
    public static final double REACH = 256, EYES_REACH = 96;
    public static final int BOND_REST = 600, EYES_TICKS = 160;

    private static final long SALT = 0x7A1A_5EEDL;
    private static final int TRIES = 8;

    /** Whether forging this relic yields its twin too (a Fabled relic, about {@link #CHANCE} of the time). */
    public static boolean bonded(RelicGenome g) {
        return g.rarity() == Rarity.FABLED && new SeededRandom(Seeds.combine(g.seed(), SALT)).nextDouble() < CHANCE;
    }

    /** The relic's twin: the same rank, potency and lead element, rolled from the same seed. */
    public static RelicGenome twinOf(RelicGenome a, RelicGenerator generator) {
        Set<String> lean = a.elements().isEmpty() ? Set.of() : Set.of(a.elements().get(0));
        RelicGenome first = null;
        // rf279: a twin of a relic with a provenance shares it (the first, if it has several); an ordinary relic's never has one.
        java.util.Set<String> origins = com.jams.relicforge.core.axis.Provenance.originsOf(a, generator.pool());
        String origin = origins.isEmpty() ? "" : origins.iterator().next();
        // rf281: a boss relic's own origin over the floor stock it may carry too (which generate adds back).
        for (String o : origins) if (!com.jams.relicforge.core.axis.Provenance.isFloor(o)) origin = o;
        // A few rolls from the same seed, the first that shares the lead element (else the first of them).
        for (int k = 1; k <= TRIES; k++) {
            RelicGenome t = generator.generate(a.rarity(), Seeds.combine(a.seed(), SALT + k), lean, origin);
            if (first == null) first = t;
            if (lean.isEmpty() || t.elements().containsAll(lean)) return t.withPotency(a.potency());
        }
        return first.withPotency(a.potency());
    }

    /** A blow of {@code amount} split with a partner on {@code partnerHealth}: {kept, shared}. Never kills the partner. */
    public static double[] split(double amount, double partnerHealth) {
        double shared = Math.max(0, Math.min(amount * SHARE, partnerHealth - 1));
        return new double[]{amount - shared, shared};
    }
}
