package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What makes the top two ranks more than "Rare with more slots" (rf124, Jams's answers 1A to 5A):
 * <ul>
 *   <li><b>Fabled set pieces.</b> Entries whose lowest rarity is Fabled (inversion, stasis field, conduit,
 *       usurp...) are big, controllable powers with ordinary cooldowns. A Fabled relic rolls one with
 *       {@link #FABLED_LEAN} when nothing else gave it one ({@link #fabledEntry}).</li>
 *   <li><b>Mythic calamities.</b> Every Mythic carries a calamity beside its own cast ({@link Calamities}),
 *       unleashed with its own key; when it ends every relic its caster holds burns out.</li>
 *   <li><b>Bargains.</b> A Fabled or Mythic relic may carry a price for more power ({@link Bargains}).</li>
 *   <li><b>Awakening.</b> At level {@link #AWAKEN_LEVEL} a Fabled or Mythic relic awakens: its signature is
 *       {@link #AWAKEN_SIGNATURE} times as strong and its calamity rests and burns out for less.</li>
 *   <li><b>Singular Mythics</b> (a game rule, off by default): one relic per calamity in a world.</li>
 * </ul>
 */
public final class RankRules {
    private RankRules() {}

    /** Chance a Fabled relic without a Fabled entry rolls one. */
    public static final double FABLED_LEAN = 0.35;
    /** Of those, how much likelier a payload or motif is than a set-piece delivery (deliveries replace what forging inherited). */
    public static final int LEAN_ENTRY_WEIGHT = 2;
    public static final double FABLED_BARGAIN_CHANCE = 0.3;
    public static final double MYTHIC_BARGAIN_CHANCE = 0.4;
    /** Chance a forged relic keeps a price one of its inputs carried (otherwise it rolls its own). */
    public static final double BARGAIN_CARRY = 0.6;
    /** Damage a bargain buys. */
    public static final double BARGAIN_POWER = 1.25;
    public static final int AWAKEN_LEVEL = Leveling.MAX_LEVEL;
    public static final double AWAKEN_SIGNATURE = 1.3;
    /** An awakened relic's calamity burns out and rests for this share. */
    public static final double AWAKEN_BURNOUT = 2.0 / 3.0;
    /** Share of the relic's resource pool a calamity costs. */
    public static final double CALAMITY_COST = 0.4;
    /** Seconds between calamities, counted from the unleash (the burnout comes on top while it lasts). */
    public static final int CALAMITY_REST = 150;

    /** Conduit (a Fabled motif): the share of power its neighbours fire at, and the ticks between them. */
    public static final double CONDUIT_POWER = 0.75;
    public static final int CONDUIT_STEP = 6;
    /** Usurp (a Fabled payload): how long a borrowed relic is yours, and how long before you can borrow again. */
    public static final int USURP_TICKS = 600;
    public static final int USURP_REST = 600;

    public static double bargainChance(Rarity rarity) {
        return switch (rarity) {
            case FABLED -> FABLED_BARGAIN_CHANCE;
            case MYTHIC -> MYTHIC_BARGAIN_CHANCE;
            default -> 0;
        };
    }

    public static boolean awakened(RelicGenome g) {
        return g.rarity().atLeast(Rarity.FABLED) && g.level() >= AWAKEN_LEVEL;
    }

    /** What multiplies the relic's damage: its bargain (an Ashen relic whose price burnt off keeps its power). */
    public static double damageScale(RelicGenome g) {
        return g.rank().hasBargain() || Evolutions.ashen(g, Evolutions.BARGAIN) ? BARGAIN_POWER : 1;
    }

    /**
     * What multiplies its signature's facets and consume rule: its awakening. (A bargain's power is in the
     * relic's damage, which the damage-based facets already follow.)
     */
    public static double signatureScale(RelicGenome g) {
        return awakened(g) ? AWAKEN_SIGNATURE : 1;
    }

    /** The signature a relic acts with: its own, scaled by {@link #signatureScale}. */
    public static com.jams.relicforge.core.signature.Signature signature(RelicGenome g) {
        return g.signature().scaled(signatureScale(g));
    }

    public static int burnoutSeconds(RelicGenome g) {
        double s = g.rank().calamity().num("burnout", 45);
        if (Evolutions.ashen(g, Evolutions.BURNOUT)) s *= Evolutions.BURNOUT_LEFT; // Nether/End step 8: a third burnt off
        return (int) Math.round(awakened(g) ? s * AWAKEN_BURNOUT : s);
    }

    public static int restSeconds(RelicGenome g) {
        return (int) Math.round(awakened(g) ? CALAMITY_REST * AWAKEN_BURNOUT : CALAMITY_REST);
    }

    /** Whether an entry belongs to the Fabled pool: its lowest rarity is exactly Fabled. */
    public static boolean fabledOnly(AxisEntry e) {
        return e.minRarity() == Rarity.FABLED;
    }

    /** Whether any of these ids on {@code axis} is a Fabled-pool entry. */
    public static boolean anyFabled(AxisPool pool, AxisType axis, List<String> ids) {
        for (String id : ids) if (pool.get(axis, id).map(RankRules::fabledOnly).orElse(false)) return true;
        return false;
    }

    /**
     * The Fabled lean (T1): for a Fabled relic, with {@link #FABLED_LEAN}, one Fabled-pool entry to build
     * it around, or null. Deliveries must suit the roles ({@code deliveries} lists the ones that do);
     * payloads and motifs are checked against the relic's tags when they're placed.
     */
    public static AxisEntry fabledEntry(AxisPool pool, Rarity rarity, List<AxisEntry> deliveries, SeededRandom rng) {
        return fabledEntry(pool, rarity, deliveries, rng, Set.of());
    }

    /** As above; an entry with an origin (rf279) is a lean option only if its origin is among {@code origins}. */
    public static AxisEntry fabledEntry(AxisPool pool, Rarity rarity, List<AxisEntry> deliveries, SeededRandom rng, Set<String> origins) {
        if (rarity != Rarity.FABLED || !rng.chance(FABLED_LEAN)) return null;
        List<AxisEntry> options = new ArrayList<>();
        for (AxisEntry e : deliveries) if (fabledOnly(e) && com.jams.relicforge.core.axis.Provenance.allowed(e, origins)) options.add(e);
        for (AxisType axis : new AxisType[]{AxisType.PAYLOAD, AxisType.MOTIF}) {
            for (AxisEntry e : pool.entries(axis)) {
                if (fabledOnly(e) && com.jams.relicforge.core.axis.Provenance.allowed(e, origins)) options.add(e);
            }
        }
        return rng.fork("pick").pickWeighted(options, e -> e.axis() == AxisType.DELIVERY ? 1 : LEAN_ENTRY_WEIGHT);
    }

    /** Whether a lean pick can join a relic carrying {@code tags} (a delivery always can: it comes first). */
    public static boolean fitsLean(AxisEntry e, Rarity rarity, Set<String> tags) {
        return e.axis() == AxisType.DELIVERY || e.fits(rarity, tags);
    }

    /**
     * A forged relic's rank traits: the inputs' calamities, favouring one several share (a Mythic result
     * with no Mythic input rolls its own), and a price carried over from an input with
     * {@link #BARGAIN_CARRY}, else its own roll.
     */
    public static RankTraits inherit(List<RelicGenome> inputs, long seed, Rarity rarity, List<String> elements) {
        RankTraits fresh = RankTraits.roll(seed, rarity, elements);
        SeededRandom rng = new SeededRandom(seed).fork("rank_inherit");
        Rite calamity = fresh.calamity();
        if (rarity == Rarity.MYTHIC) {
            Map<String, List<Rite>> byKind = new LinkedHashMap<>();
            for (RelicGenome g : inputs) {
                Rite c = g.rank().calamity();
                if (!c.none() && Calamities.get(c.kind()).isPresent()) byKind.computeIfAbsent(c.kind(), k -> new ArrayList<>()).add(c);
            }
            if (!byKind.isEmpty()) {
                List<String> kinds = new ArrayList<>(byKind.keySet());
                String kind = rng.fork("calamity").pickWeighted(kinds, k -> byKind.get(k).size() * byKind.get(k).size());
                // The kind carries over; its numbers and name are the new relic's own.
                calamity = Calamities.compose(Calamities.get(kind).orElseThrow(), new SeededRandom(seed).fork("calamity"), elements);
            }
        }
        String bargain = fresh.bargain();
        if (rarity.atLeast(Rarity.FABLED)) {
            List<String> carried = new ArrayList<>();
            for (RelicGenome g : inputs) if (g.rank().hasBargain()) carried.add(g.rank().bargain());
            if (!carried.isEmpty() && rng.fork("bargain").chance(BARGAIN_CARRY)) bargain = rng.fork("carried").pick(carried);
        }
        // A touch (the Annex, step 7c) always carries over: the first input's that has one.
        String graft = "";
        for (RelicGenome g : inputs) if (g.rank().hasGraft()) {
            graft = g.rank().graft();
            break;
        }
        return new RankTraits(calamity, bargain, graft);
    }
}
