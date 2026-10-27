package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureParts;
import com.jams.relicforge.core.workshop.Grading;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns what went into a brew, and how well it was worked, into a potion (rf106). Pure and deterministic.
 *
 * <p><b>Composition.</b> Every aspect weighing at least {@link #MIN_WEIGHT} is a candidate (a fermented eye
 * first turns each facet into its opposite). Facets the leading element favours ({@link SignatureParts#favours})
 * weigh a little more. The heaviest claim the rank's effect slots ({@link #SLOTS}); the slots share the budget
 * like a signature's facets ({@link #SHARES}), and each is worth its share times how saturated it is
 * ({@code weight / FULL_WEIGHT}, at most 1) times the brew's potency.
 *
 * <p><b>Balance.</b> A facet is worth {@code FACET_REFERENCE x BUDGET[rank] x share x saturation x potency},
 * which at full share is a relic signature's value before its scaling lifts it, and is capped by
 * {@code FACET_CAP}: a potion of Ward is never stronger than the strongest Ward relic, and holds it for a
 * while rather than earning it.
 *
 * <p><b>Toxicity.</b> The reagents' own toxicity plus a little for each effect's strength, times the base, then
 * clarity (the alembic) takes up to 40% off or a murky brew adds up to 40%; a Flawed brew is 30% worse.
 */
public final class Brewing {
    private Brewing() {}

    /** Quality, base and potency together never lift a brew past this. */
    public static final double MAX_POTENCY = 1.25;
    /** Least weight an aspect needs to become an effect. */
    public static final double MIN_WEIGHT = 0.75;
    /** Weight at which an effect is at full strength. */
    public static final double FULL_WEIGHT = 3.0;
    /** Effect slots by rank. */
    public static final int[] SLOTS = {1, 2, 2, 3, 4};
    /** Each slot's share of the budget, by how many there are. */
    public static final double[] SHARES = {1.0, 0.65, 0.5, 0.42, 0.36};
    /** How much more a facet the leading element favours weighs, and is worth. */
    public static final double FAVOUR_WEIGHT = 1.15, FAVOUR_VALUE = 1.1;
    /** A draught's facets and oddities last this long, by rank (seconds, times the base). */
    public static final int[] DRAUGHT_SECONDS = {60, 90, 120, 150, 180};
    /** An elixir lasts this long, by rank (seconds, times the base). */
    public static final int[] ELIXIR_SECONDS = {180, 240, 300, 390, 480};
    /** Points an elixir at full share and strength gives, by rank. */
    public static final int[] ELIXIR_POINTS = {2, 3, 4, 5, 6};
    /** Share of a reserve's maximum restored at once at full share and strength, by rank. */
    public static final double[] RESTORE = {0.15, 0.225, 0.3, 0.375, 0.45};
    /** A reserve's tail: half as much again, over this long. */
    public static final int TAIL_TICKS = 160;
    public static final double TAIL_SHARE = 0.5;
    /** The damage (variant health) a brew's rot, sting, radiance and bleed are shares of, by rank: four fifths of a relic's. */
    public static final double[] REF_DAMAGE = {12, 20, 32, 56, 88};
    /** A splash: radius, strength and share of the duration. */
    public static final double SPLASH_RADIUS = 3.0, SPLASH_STRENGTH = 0.75, SPLASH_TIME = 1 / 3.0;
    /** An oil: blows per coat by rank, stacks to full, and how long a stack lasts. */
    public static final int[] OIL_BLOWS = {8, 12, 16, 20, 24};
    public static final int OIL_STACKS = 5, OIL_STACK_TICKS = 160;
    /** Doses a flask gives an array as its focus, by rank (rf114). */
    public static final int[] DOSES = {3, 4, 5, 6, 8};
    /** Toxicity a brew can carry. */
    public static final double MIN_TOXICITY = 2, MAX_TOXICITY = 60;
    /** A scorched reagent's drawback: souring at this value for this long. */
    public static final double SCORCH_SOUR = 0.15;
    public static final int SCORCH_TICKS = 1200;

    /** The effects a brew of this rank, made this well, would have (the Athanor's preview uses Fine). */
    public static List<BrewEffect> effects(Rarity rarity, Base base, List<String> elements, Map<String, Double> weights,
                                           double potencyScale, boolean scorched) {
        Map<String, Double> w = invert(weights);
        String lead = elements.isEmpty() ? "" : elements.get(0);
        List<String> candidates = new ArrayList<>();
        Map<String, Double> eff = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : w.entrySet()) {
            Aspects.Kind k = Aspects.kind(e.getKey());
            if (k == null || k == Aspects.Kind.SPECIAL || e.getValue() < MIN_WEIGHT) continue;
            double ew = e.getValue() * (favoured(lead, e.getKey()) ? FAVOUR_WEIGHT : 1);
            eff.put(e.getKey(), ew);
            candidates.add(e.getKey());
        }
        candidates.sort(Comparator.comparingDouble((String a) -> -eff.get(a)).thenComparing(a -> a));
        int tier = rarity.ordinal();
        boolean corrupt = corrupt(w);
        // Taint is corruption's cost, never something a brew is made for.
        candidates.remove(Aspects.TAINT);
        int n = Math.min(SLOTS[tier] + (corrupt ? BlightBrews.CORRUPT_SLOTS : 0), candidates.size());
        double share = n == 0 ? 0 : SHARES[Math.min(SHARES.length, n) - 1];
        double potency = Math.min(corrupt ? BlightBrews.CORRUPT_CAP : MAX_POTENCY,
                potencyScale * base.potency * (1 + Math.min(0.2, 0.04 * weights.getOrDefault(Aspects.POTENCY, 0.0)))
                        * (corrupt ? BlightBrews.corruptPotency(w.get(Aspects.CORRUPT)) : 1));
        List<BrewEffect> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String a = candidates.get(i);
            double sat = Math.min(1, w.get(a) / FULL_WEIGHT);
            double strength = share * sat * potency;
            int draughtTicks = (int) Math.round(DRAUGHT_SECONDS[tier] * 20 * base.duration);
            out.add(switch (Aspects.kind(a)) {
                case BLESSING, AFFLICTION -> {
                    double v = SignatureParts.FACET_REFERENCE.get(a) * SignatureParts.BUDGET[tier] * strength
                            * (favoured(lead, a) ? FAVOUR_VALUE : 1);
                    yield new BrewEffect(a, round(Math.min(SignatureParts.FACET_CAP.get(a), v)), draughtTicks);
                }
                case RESERVE -> new BrewEffect(a, round(RESTORE[tier] * strength), TAIL_TICKS);
                case ELIXIR -> new BrewEffect(a, Math.max(1, Math.round(ELIXIR_POINTS[tier] * strength)),
                        (int) Math.round(ELIXIR_SECONDS[tier] * 20 * base.duration));
                case CLEANSE -> new BrewEffect(a, Math.max(1, Math.round((1 + tier) * share * sat)), 0);
                case ODDITY -> new BrewEffect(a, 0, (int) Math.round(draughtTicks * (0.5 + 0.5 * sat)));
                case SPECIAL -> throw new IllegalStateException(a);
            });
        }
        if (corrupt) {
            // The cost: the drinker is tainted for as long as the brew's longest effect lasts.
            int ticks = (int) Math.round(DRAUGHT_SECONDS[tier] * 20 * base.duration);
            for (BrewEffect e : out) ticks = Math.max(ticks, e.ticks());
            out.add(new BrewEffect(Aspects.TAINT, 0, ticks));
        }
        if (scorched && out.stream().noneMatch(e -> e.aspect().equals("sour"))) {
            out.add(new BrewEffect("sour", SCORCH_SOUR, SCORCH_TICKS));
        }
        return out;
    }

    /** Whether these weights (after a fermented eye) make a corrupt brew: enough Hive Ichor in it. */
    static boolean corrupt(Map<String, Double> weights) {
        return weights.getOrDefault(Aspects.CORRUPT, 0.0) >= MIN_WEIGHT;
    }

    /** Whether a finished brew is corrupt (it taints). */
    public static boolean corrupt(Brew brew) {
        return brew.effect(Aspects.TAINT) != null;
    }

    /** Weights after a fermented eye: every facet with an opposite becomes it. */
    static Map<String, Double> invert(Map<String, Double> weights) {
        if (weights.getOrDefault(Aspects.INVERT, 0.0) < MIN_WEIGHT) return weights;
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : weights.entrySet()) {
            String to = Aspects.OPPOSITE.getOrDefault(e.getKey(), e.getKey());
            out.merge(to, e.getValue(), Double::sum);
        }
        out.remove(Aspects.INVERT);
        return out;
    }

    private static boolean favoured(String element, String aspect) {
        return Aspects.facet(aspect) && SignatureParts.favours(element, aspect);
    }

    /** Toxicity a draught of these effects adds. */
    public static double toxicity(Rarity rarity, Base base, double rawToxicity, List<BrewEffect> effects, double clarity, Quality q) {
        double strength = 0;
        int n = 0;
        boolean corrupt = false;
        for (BrewEffect e : effects) {
            if (e.aspect().equals(Aspects.TAINT)) {
                corrupt = true;
                continue;
            }
            if (!e.aspect().equals("sour") || e.value() != SCORCH_SOUR) n++;
        }
        if (n > 0) strength = n * SHARES[Math.min(n, SHARES.length) - 1];
        double t = (rawToxicity + 3 * strength * (1 + 0.25 * rarity.ordinal())) * base.toxicity
                * (1.4 - 0.8 * Math.max(0, Math.min(1, clarity))) * (q == Quality.FLAWED ? 1.3 : 1) * (corrupt ? BlightBrews.CORRUPT_TOXIC : 1);
        return Math.round(Math.max(MIN_TOXICITY, Math.min(MAX_TOXICITY, t)) * 10) / 10.0;
    }

    /** "Draught of Warding and Mending": the form and up to two effects. */
    public static String name(Form form, List<BrewEffect> effects) {
        List<String> words = new ArrayList<>();
        boolean corrupt = effects.stream().anyMatch(e -> e.aspect().equals(Aspects.TAINT));
        for (BrewEffect e : effects) {
            if (e.aspect().equals(Aspects.TAINT)) continue;
            if (e.aspect().equals("sour") && e.value() == SCORCH_SOUR && effects.size() > 1) continue; // a scorch isn't the point
            words.add(noun(e.aspect()));
            if (words.size() == 2) break;
        }
        String title = (corrupt ? "Corrupt " : "") + form.title;
        if (words.isEmpty()) return title + " of Nothing";
        return title + " of " + String.join(" and ", words);
    }

    private static final Map<String, String> NOUNS = Map.ofEntries(
            Map.entry("ward", "Warding"), Map.entry("fervor", "Fervor"), Map.entry("quicken", "Quickening"), Map.entry("mend", "Mending"),
            Map.entry("spite", "Spite"), Map.entry("thirst", "Thirst"), Map.entry("keen", "Keenness"), Map.entry("shell", "the Shell"),
            Map.entry("poise", "Poise"), Map.entry("radiance", "Radiance"),
            Map.entry("slow", "Sluggishness"), Map.entry("weaken", "Weakness"), Map.entry("expose", "Exposure"), Map.entry("rot", "Rot"),
            Map.entry("shred", "Shredding"), Map.entry("leech", "Leeching"), Map.entry("sour", "Souring"), Map.entry("bleed", "Bleeding"),
            Map.entry("falter", "Faltering"), Map.entry("sting", "Stinging"), Map.entry("anchor", "the Anchor"), Map.entry("doom", "Doom"),
            Map.entry("mana", "Mana"), Map.entry("stamina", "Vigour"), Map.entry("health", "Healing"),
            Map.entry("might", "Might"), Map.entry("finesse", "Finesse"), Map.entry("vitality", "Vitality"),
            Map.entry("intellect", "Intellect"), Map.entry("spirit", "Spirit"), Map.entry("resolve", "Resolve"),
            Map.entry("mana_regen", "the Wellspring"), Map.entry("stamina_regen", "Second Wind"), Map.entry("status_resist", "Steadfastness"),
            Map.entry("cleanse", "Cleansing"), Map.entry("water_breathing", "Gills"), Map.entry("night_vision", "Owl's Sight"),
            Map.entry("fire_resist", "Embers"), Map.entry("shrink", "Shrinking"), Map.entry("grow", "Growth"), Map.entry("between", "the Between"),
            Map.entry(Aspects.BLIGHTWARD, "Blightward"), Map.entry(Aspects.TAINT, "Hive Taint"));

    /** Between: the chance a blow slips you out from under it, by the brew's rank (0 Common), and the rest after a slip (ticks). */
    public static double betweenChance(int rank) {
        return Math.min(0.45, 0.2 + 0.05 * Math.max(0, rank));
    }

    public static final int BETWEEN_REST = 60;

    public static String noun(String aspect) {
        return NOUNS.getOrDefault(aspect, Aspects.title(aspect));
    }

    // --- grading -----------------------------------------------------------------------------------

    public record Outcome(Quality quality, Rarity rarity, double score) {}

    public static double score(BrewState s) {
        double sum = 0, weight = 0;
        for (AlchemyStage st : AlchemyStage.values()) {
            if (!s.done(st)) continue;
            sum += st.weight * s.score(st);
            weight += st.weight;
        }
        return weight == 0 ? 0 : sum / weight;
    }

    /** Quality from the stage scores (the forge's thresholds); a Perfect brew is promoted if the lab makes it. */
    public static Outcome grade(BrewState s) {
        if (s.skipped) return new Outcome(Quality.PLAIN, s.tier.cap(s.rarity), Grading.PLAIN);
        double score = score(s);
        Quality q = Grading.quality(score);
        Rarity r = s.rarity;
        if (s.done(AlchemyStage.RESONANCE) && r.atLeast(Rarity.FABLED) && s.score(AlchemyStage.RESONANCE) < Grading.PARTIAL_FORMATION) {
            r = Rarity.values()[r.ordinal() - 1];
        }
        // rf487: a brew with a stage retried by a Phoenix Cinder never rises into Fabled or Mythic (as at the forge).
        boolean held = !s.retried.isEmpty() && r.promoted().atLeast(Rarity.FABLED);
        if (q == Quality.PERFECT && r != Rarity.MYTHIC && s.tier.makes(r.promoted()) && !held) r = r.promoted();
        return new Outcome(q, s.tier.cap(r), score);
    }

    /** The flasks a finished brew fills: one fewer for a poor grind (under half yield), at least one. */
    public static int flasks(BrewState s) {
        int n = s.flasks;
        if (!s.skipped && s.done(AlchemyStage.GRIND) && s.score(AlchemyStage.GRIND) < 0.5) n--;
        return Math.max(1, n);
    }

    /** The finished potion. */
    public static Brew finish(BrewState s) {
        Outcome o = grade(s);
        double clarity = s.skipped ? 0.5 : s.score(AlchemyStage.DISTIL);
        double seal = s.skipped ? 0.5 : s.score(AlchemyStage.SEAL);
        List<BrewEffect> effects = effects(o.rarity(), s.base, s.elements, s.weights, o.quality().scale(), s.scorched && !s.skipped);
        double tox = toxicity(o.rarity(), s.base, s.rawToxicity, effects, clarity, o.quality());
        return new Brew(s.seed, name(s.form, effects), o.rarity(), o.quality(), s.form, s.base, s.elements, effects, tox,
                keepDays(seal), s.sealWhen, s.sealHow);
    }

    /** Days a brew keeps full strength: 3, plus up to 12 more for a perfect seal. */
    public static int keepDays(double seal) {
        return 3 + (int) Math.round(12 * Math.max(0, Math.min(1, seal)));
    }

    /** What the Athanor shows before brewing: the plan as a Fine brew. */
    public static Brew preview(BrewPlan plan, long seed) {
        List<BrewEffect> effects = effects(plan.rarity(), plan.base(), plan.elements(), plan.weights(), Quality.FINE.scale(), false);
        double tox = toxicity(plan.rarity(), plan.base(), plan.rawToxicity(), effects, 0.6, Quality.FINE);
        return new Brew(seed, name(Form.DRAUGHT, effects), plan.rarity(), Quality.FINE, Form.DRAUGHT, plan.base(), plan.elements(),
                effects, tox, keepDays(0.6), "", "");
    }

    // --- in play -------------------------------------------------------------------------------------

    /**
     * The facets of one side of a brew as a signature, for the stack display and the code that works relic
     * stacks: a draught or splash is full at once (one stack); an oil builds {@link #OIL_STACKS} on blows.
     * Null if the brew has no facet of that side.
     *
     * @param strength scales every value (a splash's {@link #SPLASH_STRENGTH}, freshness)
     * @param ticks    how long the stacks last
     */
    public static Signature signature(Brew brew, Signature.Side side, double strength, int ticks) {
        List<Signature.Facet> facets = new ArrayList<>();
        Aspects.Kind want = side == Signature.Side.BLESSING ? Aspects.Kind.BLESSING : Aspects.Kind.AFFLICTION;
        for (BrewEffect e : brew.effects()) {
            if (e.kind() == want) facets.add(new Signature.Facet(e.aspect(), round(e.value() * strength)));
        }
        if (facets.isEmpty()) return null;
        boolean oil = brew.form() == Form.OIL;
        return new Signature(0, brew.name(), side, brew.element(), oil ? "blow" : "", facets, "", 0, SignatureParts.STEADY,
                SignatureParts.FADE, oil ? OIL_STACKS : 1, ticks, "");
    }

    /** How long a brew's facets last for a form: a draught's whole time, a splash a third, an oil per stack. */
    public static int facetTicks(Brew brew, BrewEffect e, Form form) {
        return switch (form) {
            case DRAUGHT -> e.ticks();
            case SPLASH -> Math.max(60, (int) Math.round(e.ticks() * SPLASH_TIME));
            case OIL -> OIL_STACK_TICKS;
        };
    }

    private static double round(double v) {
        return Math.floor(v * 100000) / 100000.0;
    }
}
