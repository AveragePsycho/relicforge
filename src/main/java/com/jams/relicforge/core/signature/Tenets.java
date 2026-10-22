package com.jams.relicforge.core.signature;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.role.Roles;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * The parts of the signatures that build no stacks (rf119, {@link Tenet}), their balance numbers, and
 * how they are composed, named and explained. Every number that decides how strong one is lives here.
 *
 * <p><b>Choosing the kind.</b> A relic with no rite rolls a stacked signature (an affliction or a
 * blessing) with weight {@link #STACKED_WEIGHT}, or one of the other kinds with {@link #KIND_WEIGHT}
 * each, so stacks stay the most common single kind. Elements lean to a kind ({@link #ELEMENT_KIND}, x2)
 * and a pure boon relic, which never hits anything itself, leans away from brands. A relic that already
 * builds stacks of its own (the stacking payload or the payoff motif) never rolls a stacked signature:
 * one stack system per relic.
 *
 * <p><b>Balance.</b> As with stacked signatures, a budget by rarity ({@link SignatureParts#BUDGET}),
 * less {@link SignatureParts#TWIST_COST} for a Mythic twist, is shared out between the kind's parts:
 * each part's reference value is what it's worth for a budget of 1, and every value meets a hard cap.
 * Depth grows the same way: Uncommon adds the second clause (a brand's payoff, a vow's price, a bond's
 * echo), Fabled a second effect at {@link SignatureParts#PAIR_SHARE} each, Mythic a twist.
 */
public final class Tenets {
    private Tenets() {}

    // --- choosing the kind ----------------------------------------------------------------------

    /** The stacked kinds (affliction or blessing, by side) against each of the others. */
    public static final int STACKED_WEIGHT = 70, KIND_WEIGHT = 15;
    /** Stands for a stacked signature in {@link #pickKind}. */
    public static final String STACKED = "stacked";

    /** The kind each element leans to (twice as likely). */
    public static final Map<String, String> ELEMENT_KIND = Map.ofEntries(
            Map.entry("ice", Tenet.BRAND), Map.entry("corrosive", Tenet.IMPRINT), Map.entry("void", Tenet.BRAND),
            Map.entry("fire", Tenet.VOW), Map.entry("force", Tenet.VOW), Map.entry("blood", Tenet.VOW),
            Map.entry("water", Tenet.BOND), Map.entry("lightning", Tenet.BOND),
            Map.entry("psychic", Tenet.AURA), Map.entry("spatial", Tenet.AURA),
            Map.entry("earth", Tenet.LEGACY), Map.entry("necrotic", Tenet.LEGACY), Map.entry("verdant", Tenet.IMPRINT));

    /** Entries that already build stacks on what the relic hits: such a relic never rolls a stacked signature. */
    public static final Set<String> STACK_SYSTEMS = Set.of("stacking_affliction", "stack_threshold_payoff");

    /** The delivery that is already a field around its bearer: its relics never roll an Aura signature. */
    public static final String AURA_DELIVERY = "aura";

    /**
     * @param delivery    the relic's delivery id ("" for none)
     * @param stackSystem the relic already builds stacks of its own
     * @return {@link #STACKED} or one of {@link Tenet#KINDS}
     */
    public static String pickKind(SeededRandom rng, String element, List<String> roles, String delivery, boolean stackSystem) {
        boolean hasDelivery = !delivery.isEmpty();
        List<String> options = new ArrayList<>();
        options.add(STACKED);
        options.addAll(Tenet.KINDS);
        boolean pureBoon = !hasDelivery;
        ToIntFunction<String> weight = k -> {
            if (k.equals(STACKED)) return stackSystem ? 0 : STACKED_WEIGHT * 2;
            int w = KIND_WEIGHT * 2;
            if (k.equals(ELEMENT_KIND.get(element))) w *= 2;
            if (pureBoon && k.equals(Tenet.BRAND)) w /= 2;            // laid only by melee blows
            if (pureBoon && k.equals(Tenet.LEGACY)) w = w * 3 / 2;
            if (roles.contains(Roles.REACTIVE) && k.equals(Tenet.BRAND)) w = w * 13 / 10;
            if (k.equals(Tenet.AURA) && delivery.equals(AURA_DELIVERY)) return 0; // rf121: a field around a field
            return w;
        };
        return rng.pickWeighted(options, weight);
    }

    /** The side a kind reads as (its colour): a brand harms, the others are the bearer's. */
    public static Signature.Side side(String kind) {
        return kind.equals(Tenet.BRAND) ? Signature.Side.AFFLICTION : Signature.Side.BLESSING;
    }

    // --- brand --------------------------------------------------------------------------------------

    /** What a brand does while it lasts (value at budget 1 / cap). */
    public static final List<String> BRAND_EFFECTS = List.of("exposed", "hobbled", "sapped", "blighted");
    public static final Map<String, Double> BRAND_REFERENCE = Map.of("exposed", 0.18, "hobbled", 0.25, "sapped", 0.2, "blighted", 0.45);
    public static final Map<String, Double> BRAND_CAP = Map.of("exposed", 0.4, "hobbled", 0.5, "sapped", 0.45, "blighted", 0.85);
    /** What a branded creature's death (or a second hit, for reckoning) pays (Uncommon up). */
    public static final List<String> BRAND_PAYOFFS = List.of("pyre", "passing", "harvest", "reckoning");
    public static final Map<String, Double> BRAND_PAYOFF_REFERENCE = Map.of("pyre", 3.0, "passing", 5.0, "harvest", 0.25, "reckoning", 5.0);
    public static final Map<String, Double> BRAND_PAYOFF_CAP = Map.of("pyre", 2.0, "passing", 4.0, "harvest", 0.2, "reckoning", 3.0);
    /** Share of the budget a payoff takes. */
    public static final double PAYOFF_SHARE = 0.4;
    /** Reckoning: seconds a creature must have worn the brand before a hit sets it off. */
    public static final double RECKON_SECONDS = 3;
    /** Pyre's reach, and how far passing and wildfire look for the next creature. */
    public static final double PYRE_RADIUS = 3.5, PASS_RADIUS = 6;
    public static final String WILDFIRE = "wildfire";

    /** Parts each element favours for a brand (three times as likely). */
    private static final Map<String, Set<String>> BRAND_FAVOURS = Map.ofEntries(
            Map.entry("ice", Set.of("hobbled", "reckoning")), Map.entry("fire", Set.of("pyre", "blighted")),
            Map.entry("water", Set.of("hobbled", "harvest")), Map.entry("earth", Set.of("hobbled", "reckoning")),
            Map.entry("corrosive", Set.of("blighted", "passing")), Map.entry("force", Set.of("exposed", "reckoning")),
            Map.entry("psychic", Set.of("sapped", "passing")), Map.entry("lightning", Set.of("exposed", "passing")),
            Map.entry("blood", Set.of("blighted", "harvest")), Map.entry("void", Set.of("sapped", "reckoning")),
            Map.entry("spatial", Set.of("hobbled", "passing")), Map.entry("necrotic", Set.of("blighted", "harvest")),
            Map.entry("verdant", Set.of("hobbled", "harvest")));

    // --- vow ------------------------------------------------------------------------------------------

    /** What the bearer keeps. */
    public static final List<String> OATHS = List.of("unscathed", "fasting", "solitary", "unarmoured", "relentless", "nocturnal",
            "sunlit", "empty_handed");
    /** How hard each is to keep: its reward is worth this much more. */
    public static final Map<String, Double> OATH_WEIGHT = Map.of("unscathed", 1.15, "fasting", 1.2, "solitary", 1.0, "unarmoured", 1.3,
            "relentless", 1.0, "nocturnal", 0.95, "sunlit", 0.95, "empty_handed", 1.1);
    /** Oaths only a player can keep (a creature's never holds). */
    public static final Set<String> PLAYER_ONLY_OATHS = Set.of("fasting", "empty_handed");
    /** Oaths with a window in seconds ({@code window}): unscathed, fasting, relentless. */
    public static final Map<String, int[]> OATH_WINDOW = Map.of("unscathed", new int[]{5, 8}, "fasting", new int[]{120, 240},
            "relentless", new int[]{4, 6});
    /** Solitary: no ally or pet within this many blocks. Nocturnal: light at most this. */
    public static final double SOLITARY_RADIUS = 16;
    public static final int NOCTURNAL_LIGHT = 7;

    /** What a kept vow gives (value at budget 1 / cap). */
    public static final List<String> REWARDS = List.of("might", "aegis", "swiftness", "thrift", "vigour", "celerity");
    public static final Map<String, Double> REWARD_REFERENCE = Map.of("might", 0.22, "aegis", 0.18, "swiftness", 0.18, "thrift", 0.25,
            "vigour", 0.012, "celerity", 0.2);
    public static final Map<String, Double> REWARD_CAP = Map.of("might", 0.5, "aegis", 0.4, "swiftness", 0.4, "thrift", 0.5,
            "vigour", 0.03, "celerity", 0.4);

    /** A price paid while equipped, kept or not (Uncommon up, by chance), and what it is. */
    public static final List<String> TOLLS = List.of("scarred", "frail", "brittle", "leaden", "ravenous");
    public static final Map<String, Double> TOLL_VALUE = Map.of("scarred", 0.4, "frail", 0.2, "brittle", 0.15, "leaden", 0.12, "ravenous", 1.0);
    /** A toll that would cancel its reward never pairs with it. */
    private static final Map<String, String> TOLL_CLASH = Map.of("scarred", "vigour", "brittle", "aegis", "leaden", "swiftness");
    /** Chance an Uncommon-or-better vow carries a toll, and how much more its rewards are worth for it. */
    public static final double TOLL_CHANCE = 0.6, TOLL_BONUS = 0.6;
    /** Seconds a vow must be kept before it holds (so a flicker doesn't turn it on and off). */
    public static final int SETTLE_SECONDS = 2;
    /** Ardent (Mythic): kept unbroken this long, the rewards grow by {@link #ARDENT_BONUS}. */
    public static final int ARDENT_SECONDS = 20;
    public static final double ARDENT_BONUS = 0.5;
    public static final String ARDENT = "ardent";

    private static final Map<String, Set<String>> VOW_FAVOURS = Map.ofEntries(
            Map.entry("ice", Set.of("unscathed", "aegis")), Map.entry("fire", Set.of("fasting", "might", "sunlit")),
            Map.entry("water", Set.of("vigour", "thrift")), Map.entry("earth", Set.of("unarmoured", "aegis")),
            Map.entry("corrosive", Set.of("solitary", "might")), Map.entry("force", Set.of("relentless", "might", "empty_handed")),
            Map.entry("psychic", Set.of("solitary", "celerity", "thrift")), Map.entry("lightning", Set.of("relentless", "swiftness", "celerity")),
            Map.entry("blood", Set.of("fasting", "vigour", "relentless")), Map.entry("void", Set.of("nocturnal", "solitary")),
            Map.entry("spatial", Set.of("empty_handed", "celerity")), Map.entry("necrotic", Set.of("nocturnal", "vigour")),
            Map.entry("verdant", Set.of("sunlit", "vigour")));

    // --- bond -------------------------------------------------------------------------------------------

    /** What a bond counts, and the most of each it counts. */
    public static final List<String> COUNTS = List.of("kindred", "contrast", "solitude", "crew");
    public static final Map<String, Integer> COUNT_MOST = Map.of("kindred", 5, "contrast", 5, "solitude", 9, "crew", 3);
    /** Crews: how often a bond counts Crew-mates near the bearer instead (rolled apart, so the other three keep their odds). */
    public static final double CREW_COUNT_CHANCE = 0.15;
    /** What it grants at its most (value at budget 1 / cap), and the roles each suits. */
    public static final List<String> GIFTS = List.of("force", "haste", "thrift", "reflex", "surge", "lightness");
    public static final Map<String, Double> GIFT_REFERENCE = Map.of("force", 0.35, "haste", 0.3, "thrift", 0.35, "reflex", 0.35,
            "surge", 0.35, "lightness", 0.4);
    public static final Map<String, Double> GIFT_CAP = Map.of("force", 0.7, "haste", 0.5, "thrift", 0.6, "reflex", 0.6,
            "surge", 0.7, "lightness", 0.7);
    private static final Map<String, Set<String>> GIFT_ROLES = Map.of("force", Set.of(Roles.ACTIVE, Roles.REACTIVE),
            "haste", Set.of(Roles.ACTIVE), "thrift", Set.of(Roles.ACTIVE), "reflex", Set.of(Roles.REACTIVE),
            "surge", Set.of(Roles.PASSIVE), "lightness", Set.of(Roles.PASSIVE));
    /** The profile stat each gift changes, and whether it lowers it. */
    public static final Map<String, String> GIFT_STAT = Map.of("force", "damage", "haste", "cooldown", "thrift", "cost",
            "reflex", "trigger_cooldown", "surge", "boon_magnitude", "lightness", "reserve");
    public static final Set<String> LOWERING = Set.of("haste", "thrift", "reflex", "lightness", "ease", "celerity");
    /** The second clause (Uncommon up): relay and chorus need a relic you cast; shelter suits any. */
    public static final List<String> ECHOES = List.of("relay", "chorus", "shelter");
    public static final Map<String, Double> ECHO_REFERENCE = Map.of("relay", 2.5, "chorus", 2.0, "shelter", 0.3);
    public static final Map<String, Double> ECHO_CAP = Map.of("relay", 2.5, "chorus", 2.0, "shelter", 0.2);
    public static final double ECHO_SHARE = 0.4;
    public static final String BOUND = "bound";

    private static final Map<String, Set<String>> BOND_FAVOURS = Map.ofEntries(
            Map.entry("water", Set.of("kindred", "chorus")), Map.entry("psychic", Set.of("contrast", "relay")),
            Map.entry("lightning", Set.of("kindred", "haste", "relay")), Map.entry("spatial", Set.of("solitude", "relay")),
            Map.entry("void", Set.of("solitude", "shelter")), Map.entry("earth", Set.of("kindred", "shelter")),
            Map.entry("fire", Set.of("force", "contrast")), Map.entry("ice", Set.of("kindred", "shelter")),
            Map.entry("force", Set.of("force", "solitude")), Map.entry("blood", Set.of("kindred", "force")),
            Map.entry("corrosive", Set.of("contrast", "thrift")), Map.entry("necrotic", Set.of("solitude", "chorus")),
            Map.entry("verdant", Set.of("kindred", "surge")));

    // --- legacy -----------------------------------------------------------------------------------------

    /** What it tallies, and how many of each make one step of growth. */
    public static final List<String> DEEDS = List.of("slayer", "caster", "endurer", "wanderer", "striker");
    public static final Map<String, Integer> DEED_STEP = Map.of("slayer", 10, "caster", 25, "endurer", 150, "wanderer", 800, "striker", 40);
    /** What it grows per step (per / cap at budget 1). */
    public static final List<String> GROWTHS = List.of("edge", "ease", "haste", "vigour", "hide", "surge");
    public static final Map<String, Double> GROWTH_PER = Map.of("edge", 0.01, "ease", 0.01, "haste", 0.01, "vigour", 0.005,
            "hide", 0.005, "surge", 0.01);
    public static final Map<String, Double> GROWTH_REFERENCE = Map.of("edge", 0.2, "ease", 0.25, "haste", 0.2, "vigour", 0.1,
            "hide", 0.1, "surge", 0.25);
    public static final Map<String, Double> GROWTH_CAP = Map.of("edge", 0.4, "ease", 0.45, "haste", 0.35, "vigour", 0.2,
            "hide", 0.18, "surge", 0.45);
    private static final Map<String, Set<String>> GROWTH_ROLES = Map.of("edge", Set.of(Roles.ACTIVE, Roles.REACTIVE),
            "ease", Set.of(Roles.ACTIVE), "haste", Set.of(Roles.ACTIVE), "surge", Set.of(Roles.PASSIVE),
            "vigour", Set.of(Roles.ACTIVE, Roles.REACTIVE, Roles.PASSIVE), "hide", Set.of(Roles.ACTIVE, Roles.REACTIVE, Roles.PASSIVE));
    /** Growths that are profile stats of the relic itself (the others are the bearer's). */
    public static final Map<String, String> GROWTH_STAT = Map.of("edge", "damage", "ease", "cost", "haste", "cooldown",
            "surge", "boon_magnitude");
    /** Boundless (Mythic): grows half again as far. */
    public static final String BOUNDLESS = "boundless";
    public static final double BOUNDLESS_BONUS = 0.5;

    private static final Map<String, Set<String>> LEGACY_FAVOURS = Map.ofEntries(
            Map.entry("earth", Set.of("endurer", "hide", "vigour")), Map.entry("necrotic", Set.of("slayer", "edge")),
            Map.entry("verdant", Set.of("wanderer", "vigour")), Map.entry("fire", Set.of("caster", "edge")),
            Map.entry("ice", Set.of("endurer", "hide")), Map.entry("water", Set.of("wanderer", "ease")),
            Map.entry("blood", Set.of("slayer", "vigour")), Map.entry("force", Set.of("striker", "edge")),
            Map.entry("lightning", Set.of("caster", "haste")), Map.entry("psychic", Set.of("caster", "ease")),
            Map.entry("spatial", Set.of("wanderer", "haste")), Map.entry("void", Set.of("slayer", "hide")),
            Map.entry("corrosive", Set.of("striker", "edge")));

    // --- imprint (rf120) ------------------------------------------------------------------------------

    /** What leaves one, and how much it's worth per imprint (rare sources more). */
    public static final List<String> SOURCES = List.of("kill", "trail", "impact", "struck");
    public static final Map<String, Double> SOURCE_RATE = Map.of("kill", 1.3, "trail", 0.8, "impact", 1.0, "struck", 1.0);
    /** Ticks between two imprints from the same relic (kills have none). */
    public static final Map<String, Integer> SOURCE_GAP = Map.of("kill", 0, "trail", 30, "impact", 40, "struck", 60);
    /** Trail: blocks moved since the last one. */
    public static final double TRAIL_SPACING = 2.5;
    /** What it is (value at budget 1 / cap). Snares and mines are spent by the first enemy to touch them. */
    public static final List<String> MARKS = List.of("cinders", "snare", "mine", "wellspring", "sanctum", "mire");
    public static final Map<String, Double> MARK_REFERENCE = Map.of("cinders", 0.35, "snare", 2.5, "mine", 1.6, "wellspring", 0.03,
            "sanctum", 0.25, "mire", 0.4);
    public static final Map<String, Double> MARK_CAP = Map.of("cinders", 0.8, "snare", 5.0, "mine", 3.0, "wellspring", 0.06,
            "sanctum", 0.45, "mire", 0.7);
    public static final Set<String> SPENT_MARKS = Set.of("snare", "mine");
    /** Marks a pure boon relic leans to (twice as likely): the ones that help rather than harm. */
    private static final Set<String> KIND_MARKS = Set.of("wellspring", "sanctum");
    /** The second clause (Uncommon up), worth this share of the budget. */
    public static final List<String> RIDERS = List.of("lure", "burst", "swell");
    public static final Map<String, Double> RIDER_REFERENCE = Map.of("lure", 1.0, "burst", 1.5, "swell", 1.0);
    public static final Map<String, Double> RIDER_CAP = Map.of("lure", 1.0, "burst", 1.2, "swell", 1.0);
    public static final double RIDER_SHARE = 0.3;
    /** Lure: how far it draws enemies from. Swell: how much it grows over its life. Spent marks' reach. */
    public static final double LURE_RADIUS = 5, SWELL = 1.6, TRIP_RADIUS = 1.2;
    /** Resonant (Mythic): standing within reach of one of your own, you deal this much more. */
    public static final String RESONANT = "resonant";
    public static final double RESONANT_BONUS = 0.15;

    private static final Map<String, Set<String>> IMPRINT_FAVOURS = Map.ofEntries(
            Map.entry("fire", Set.of("cinders", "trail", "burst")), Map.entry("ice", Set.of("snare", "mire")),
            Map.entry("water", Set.of("wellspring", "mire", "lure")), Map.entry("earth", Set.of("snare", "sanctum")),
            Map.entry("corrosive", Set.of("cinders", "mire", "kill")), Map.entry("force", Set.of("mine", "burst", "impact")),
            Map.entry("psychic", Set.of("lure", "snare")), Map.entry("lightning", Set.of("mine", "trail")),
            Map.entry("blood", Set.of("wellspring", "kill")), Map.entry("void", Set.of("lure", "mine")),
            Map.entry("spatial", Set.of("lure", "snare", "impact")), Map.entry("necrotic", Set.of("kill", "cinders", "mire")),
            Map.entry("verdant", Set.of("wellspring", "snare", "swell")));

    // --- aura (rf121) ---------------------------------------------------------------------------------

    /**
     * What it does within reach (value at budget 1 / cap): falter, hush, stillness and repulse work on
     * enemies, warden for allies. None is something a payload does, so an Aura never just repeats a relic
     * with the aura delivery: falter makes attacks miss outright, hush cuts healing, stillness turns
     * aside projectiles, repulse throws back what steps in, warden takes part of an ally's hurt onto you.
     */
    public static final List<String> AURA_EFFECTS = List.of("falter", "hush", "stillness", "repulse", "warden");
    public static final Map<String, Double> AURA_REFERENCE = Map.of("falter", 0.12, "hush", 0.3, "stillness", 0.25, "repulse", 0.8,
            "warden", 0.3);
    public static final Map<String, Double> AURA_CAP = Map.of("falter", 0.3, "hush", 0.6, "stillness", 0.55, "repulse", 1.4,
            "warden", 0.5);
    /** No shape or twist lifts an effect past this. */
    public static final Map<String, Double> AURA_CEILING = Map.of("falter", 0.4, "hush", 0.75, "stillness", 0.7, "repulse", 2.0,
            "warden", 0.6);
    /** Reach at Common, and how much each rarity above adds (a relic with the aura delivery reaches further). */
    public static final double AURA_REACH = 3, AURA_REACH_STEP = 0.5;
    /** Warden: the share of what it spares an ally that the bearer takes instead. Repulse: ticks before it throws the same creature again. */
    public static final double WARDEN_TAKEN = 0.5;
    public static final int REPULSE_GAP = 60;
    /** The shape (Uncommon up): when met, its effects are {@link #SHAPE_BOOST} times as strong; it costs {@link #SHAPE_SHARE} of the budget. */
    public static final List<String> SHAPES = List.of("still", "wounded", "crowded");
    public static final double SHAPE_BOOST = 1.6, SHAPE_SHARE = 0.2;
    /** Still: seconds standing still. Wounded: below this share of health. Crowded: enemies within it for the whole boost. */
    public static final int STILL_SECONDS = 2, CROWD = 3;
    public static final double WOUNDED_HEALTH = 0.5;
    /** Outpour (Mythic): a kill doubles its reach for a few seconds. */
    public static final String OUTPOUR = "outpour";
    public static final int OUTPOUR_SECONDS = 5;

    private static final Map<String, Set<String>> AURA_FAVOURS = Map.ofEntries(
            Map.entry("psychic", Set.of("falter", "still")), Map.entry("spatial", Set.of("stillness", "repulse")),
            Map.entry("force", Set.of("repulse", "crowded")), Map.entry("void", Set.of("hush", "falter")),
            Map.entry("necrotic", Set.of("hush", "wounded")), Map.entry("earth", Set.of("warden", "still")),
            Map.entry("ice", Set.of("stillness", "still")), Map.entry("fire", Set.of("repulse", "wounded")),
            Map.entry("water", Set.of("warden", "hush")), Map.entry("lightning", Set.of("repulse", "crowded")),
            Map.entry("blood", Set.of("hush", "wounded")), Map.entry("corrosive", Set.of("hush", "crowded")),
            Map.entry("verdant", Set.of("warden", "stillness")));

    /** An aura's effect within reach now, with {@code boost} from its shape, never past its ceiling. */
    public static double auraValue(Tenet t, String effect, double boost) {
        double v = 0;
        if (t.str("effect").equals(effect)) v += t.num("value");
        if (t.str("effect2").equals(effect)) v += t.num("value2");
        return Math.min(AURA_CEILING.getOrDefault(effect, 0.0), v * boost);
    }

    /** How much an aura's shape lifts it: {@code still} seconds stood still, {@code health} share left, {@code crowd} enemies within reach. */
    public static double shapeBoost(Tenet t, double still, double health, int crowd) {
        return switch (t.str("shape")) {
            case "still" -> still >= STILL_SECONDS ? SHAPE_BOOST : 1;
            case "wounded" -> health < WOUNDED_HEALTH ? SHAPE_BOOST : 1;
            case "crowded" -> 1 + (SHAPE_BOOST - 1) * Math.min(crowd, CROWD) / CROWD;
            default -> 1;
        };
    }

    // --- composing ----------------------------------------------------------------------------------------

    /** Composes a {@code kind} tenet for a relic. */
    public static Tenet compose(String kind, SeededRandom rng, Rarity rarity, List<String> roles, String element, boolean hasDelivery) {
        int tier = rarity.ordinal();
        double budget = SignatureParts.BUDGET[tier];
        boolean mythic = rarity == Rarity.MYTHIC;
        if (mythic) budget *= 1 - SignatureParts.TWIST_COST;
        boolean deep = rarity.atLeast(Rarity.UNCOMMON);
        boolean pair = rarity.atLeast(Rarity.FABLED);
        Map<String, Object> p = new LinkedHashMap<>();
        switch (kind) {
            case Tenet.BRAND -> {
                ToIntFunction<String> w = favour(BRAND_FAVOURS, element);
                p.put("lay", hasDelivery ? "hit" : "blow");
                p.put("seconds", (double) rng.fork("seconds").nextInt(8 + tier, 12 + tier * 2));
                String payoff = deep ? rng.fork("payoff").pickWeighted(BRAND_PAYOFFS, w) : "";
                double effectBudget = budget * (payoff.isEmpty() ? 1 : 1 - PAYOFF_SHARE) * (pair ? SignatureParts.PAIR_SHARE : 1);
                List<String> effects = picks(rng.fork("effects"), BRAND_EFFECTS, pair ? 2 : 1, w);
                put(p, "effect", "value", effects.get(0), BRAND_REFERENCE, BRAND_CAP, effectBudget);
                if (pair) put(p, "effect2", "value2", effects.get(1), BRAND_REFERENCE, BRAND_CAP, effectBudget);
                if (!payoff.isEmpty()) {
                    double v = cap(BRAND_PAYOFF_REFERENCE.get(payoff) * budget * PAYOFF_SHARE, BRAND_PAYOFF_CAP.get(payoff));
                    if (payoff.equals("passing")) v = Math.max(1, Math.floor(v));
                    p.put("payoff", payoff);
                    p.put("power", v);
                }
                if (mythic) p.put("twist", WILDFIRE);
            }
            case Tenet.VOW -> {
                ToIntFunction<String> w = favour(VOW_FAVOURS, element);
                String oath = rng.fork("oath").pickWeighted(OATHS, w);
                p.put("oath", oath);
                int[] window = OATH_WINDOW.get(oath);
                if (window != null) p.put("window", (double) rng.fork("window").nextInt(window[0], window[1]));
                List<String> rewards = picks(rng.fork("rewards"), REWARDS, pair ? 2 : 1, w);
                String toll = "";
                if (deep && rng.fork("toll").chance(TOLL_CHANCE)) {
                    List<String> tolls = new ArrayList<>(TOLLS);
                    tolls.removeIf(t -> rewards.contains(TOLL_CLASH.get(t)));
                    toll = rng.fork("toll-pick").pick(tolls);
                }
                double rewardBudget = budget * OATH_WEIGHT.get(oath) * (toll.isEmpty() ? 1 : 1 + TOLL_BONUS) * (pair ? SignatureParts.PAIR_SHARE : 1);
                put(p, "reward", "value", rewards.get(0), REWARD_REFERENCE, REWARD_CAP, rewardBudget);
                if (pair) put(p, "reward2", "value2", rewards.get(1), REWARD_REFERENCE, REWARD_CAP, rewardBudget);
                if (!toll.isEmpty()) {
                    p.put("toll", toll);
                    p.put("tollValue", TOLL_VALUE.get(toll));
                }
                if (mythic) p.put("twist", ARDENT);
            }
            case Tenet.BOND -> {
                ToIntFunction<String> w = favour(BOND_FAVOURS, element);
                String count = rng.fork("count").pickWeighted(COUNTS.subList(0, 3), w);
                if (rng.fork("crew").chance(CREW_COUNT_CHANCE)) count = "crew";
                p.put("count", count);
                p.put("most", (double) COUNT_MOST.get(count));
                List<String> gifts = new ArrayList<>(GIFTS);
                gifts.removeIf(g -> GIFT_ROLES.get(g).stream().noneMatch(roles::contains));
                boolean casts = roles.contains(Roles.ACTIVE);
                String echo = "";
                if (deep) {
                    List<String> echoes = new ArrayList<>(ECHOES);
                    if (!casts) echoes.removeIf(e -> !e.equals("shelter"));
                    echo = rng.fork("echo").pickWeighted(echoes, w);
                }
                double giftBudget = budget * (echo.isEmpty() ? 1 : 1 - ECHO_SHARE);
                put(p, "gift", "value", rng.fork("gift").pickWeighted(gifts, w), GIFT_REFERENCE, GIFT_CAP, giftBudget);
                if (!echo.isEmpty()) {
                    p.put("echo", echo);
                    p.put("echoValue", cap(ECHO_REFERENCE.get(echo) * budget * ECHO_SHARE, ECHO_CAP.get(echo)));
                }
                if (mythic) p.put("twist", BOUND);
            }
            case Tenet.LEGACY -> {
                ToIntFunction<String> w = favour(LEGACY_FAVOURS, element);
                List<String> deeds = new ArrayList<>(DEEDS);
                if (!roles.contains(Roles.ACTIVE)) deeds.remove("caster");
                String deed = rng.fork("deed").pickWeighted(deeds, w);
                p.put("deed", deed);
                p.put("step", (double) DEED_STEP.get(deed));
                List<String> growths = new ArrayList<>(GROWTHS);
                growths.removeIf(g -> GROWTH_ROLES.get(g).stream().noneMatch(roles::contains));
                List<String> chosen = picks(rng.fork("growths"), growths, pair ? 2 : 1, w);
                double growthBudget = budget * (mythic ? 1 + BOUNDLESS_BONUS : 1) * (pair ? SignatureParts.PAIR_SHARE : 1);
                for (int i = 0; i < chosen.size(); i++) {
                    String g = chosen.get(i);
                    String sfx = i == 0 ? "" : "2";
                    p.put("growth" + sfx, g);
                    p.put("per" + sfx, GROWTH_PER.get(g));
                    p.put("cap" + sfx, round(Math.min(GROWTH_CAP.get(g) * (mythic ? 1 + BOUNDLESS_BONUS : 1), GROWTH_REFERENCE.get(g) * growthBudget)));
                }
                if (mythic) p.put("twist", BOUNDLESS);
            }
            case Tenet.IMPRINT -> {
                ToIntFunction<String> w = favour(IMPRINT_FAVOURS, element);
                List<String> sources = new ArrayList<>(SOURCES);
                if (!hasDelivery) sources.remove("impact");
                String source = rng.fork("source").pickWeighted(sources, w);
                p.put("source", source);
                p.put("seconds", (double) rng.fork("seconds").nextInt(6 + tier, 9 + tier));
                p.put("most", (double) (3 + tier / 2));
                p.put("radius", 1.5 + 0.25 * tier);
                double sourced = budget * SOURCE_RATE.get(source);
                String rider = deep ? rng.fork("rider").pickWeighted(RIDERS, w) : "";
                ToIntFunction<String> mw = m -> w.applyAsInt(m) * (!hasDelivery && KIND_MARKS.contains(m) ? 2 : 1);
                List<String> marks = picks(rng.fork("marks"), MARKS, pair ? 2 : 1, mw);
                // Two spent marks would only ever go off together: the second becomes a lasting one.
                if (marks.size() == 2 && SPENT_MARKS.containsAll(marks)) marks.set(1, "mire");
                double markBudget = sourced * (rider.isEmpty() ? 1 : 1 - RIDER_SHARE) * (pair ? SignatureParts.PAIR_SHARE : 1);
                put(p, "mark", "value", marks.get(0), MARK_REFERENCE, MARK_CAP, markBudget);
                if (pair) put(p, "mark2", "value2", marks.get(1), MARK_REFERENCE, MARK_CAP, markBudget);
                if (!rider.isEmpty()) {
                    p.put("rider", rider);
                    p.put("riderValue", cap(RIDER_REFERENCE.get(rider) * sourced * RIDER_SHARE, RIDER_CAP.get(rider)));
                }
                if (mythic) p.put("twist", RESONANT);
            }
            case Tenet.AURA -> {
                ToIntFunction<String> w = favour(AURA_FAVOURS, element);
                p.put("reach", AURA_REACH + AURA_REACH_STEP * tier);
                String shape = deep ? rng.fork("shape").pickWeighted(SHAPES, w) : "";
                // Warden needs allies or pets near, so it turns up half as often.
                ToIntFunction<String> ew = e -> w.applyAsInt(e) * (e.equals("warden") ? 1 : 2);
                List<String> effects = picks(rng.fork("effects"), AURA_EFFECTS, pair ? 2 : 1, ew);
                double effectBudget = budget * (shape.isEmpty() ? 1 : 1 - SHAPE_SHARE) * (pair ? SignatureParts.PAIR_SHARE : 1);
                put(p, "effect", "value", effects.get(0), AURA_REFERENCE, AURA_CAP, effectBudget);
                if (pair) put(p, "effect2", "value2", effects.get(1), AURA_REFERENCE, AURA_CAP, effectBudget);
                if (!shape.isEmpty()) p.put("shape", shape);
                if (mythic) p.put("twist", OUTPOUR);
            }
            default -> throw new IllegalArgumentException("unknown tenet kind " + kind);
        }
        return new Tenet(kind, p);
    }

    private static List<String> picks(SeededRandom rng, List<String> from, int n, ToIntFunction<String> w) {
        List<String> left = new ArrayList<>(from), out = new ArrayList<>();
        for (int i = 0; i < n && !left.isEmpty(); i++) {
            String k = rng.pickWeighted(left, w);
            out.add(k);
            left.remove(k);
        }
        return out;
    }

    private static void put(Map<String, Object> p, String key, String valueKey, String part, Map<String, Double> ref,
                            Map<String, Double> cap, double budget) {
        p.put(key, part);
        p.put(valueKey, cap(ref.get(part) * budget, cap.get(part)));
    }

    private static double cap(double v, double cap) {
        return round(Math.min(cap, v));
    }

    private static ToIntFunction<String> favour(Map<String, Set<String>> favours, String element) {
        Set<String> f = favours.getOrDefault(element, Set.of());
        return part -> f.contains(part) ? SignatureParts.FAVOUR_MULTIPLIER : 1;
    }

    private static double round(double v) {
        return Math.floor(v * 100000) / 100000.0;
    }

    // --- legacy growth ----------------------------------------------------------------------------------

    /** Whole steps a tally has grown (never past the growth's cap). */
    public static int steps(Tenet t, double tally, String sfx) {
        double step = Math.max(1, t.num("step"));
        int most = maxSteps(t, sfx);
        return (int) Math.min(most, Math.floor(Math.max(0, tally) / step));
    }

    /** Steps to the cap. */
    public static int maxSteps(Tenet t, String sfx) {
        double per = t.num("per" + sfx);
        return per <= 0 ? 0 : (int) Math.ceil(t.num("cap" + sfx) / per - 1e-9);
    }

    /** What a legacy growth gives with {@code tally} deeds. */
    public static double grown(Tenet t, double tally, String sfx) {
        return Math.min(t.num("cap" + sfx), steps(t, tally, sfx) * t.num("per" + sfx));
    }

    // --- naming -----------------------------------------------------------------------------------------

    private static final Map<String, List<String>> WORD = Map.ofEntries(
            // brand, by its first effect
            Map.entry("exposed", List.of("Mark", "Sigil", "Target")),
            Map.entry("hobbled", List.of("Fetter", "Hobble", "Snare")),
            Map.entry("sapped", List.of("Wilt", "Sap", "Drain")),
            Map.entry("blighted", List.of("Blight", "Canker", "Taint")),
            // vow, by its oath
            Map.entry("unscathed", List.of("Vigil", "Grace", "Unbroken")),
            Map.entry("fasting", List.of("Fast", "Abstinence", "Hunger")),
            Map.entry("solitary", List.of("Solitude", "Exile", "Hermitage")),
            Map.entry("unarmoured", List.of("Bareness", "Unburdening", "Open Guard")),
            Map.entry("relentless", List.of("Onslaught", "Pursuit", "Fury")),
            Map.entry("nocturnal", List.of("Nightwatch", "Gloaming", "Shadow")),
            Map.entry("sunlit", List.of("Dawn", "Zenith", "Daylight")),
            Map.entry("empty_handed", List.of("Open Palm", "Empty Hand", "Bare Hand")),
            // bond, by what it counts
            Map.entry("kindred", List.of("Kinship", "Kindred", "Clan")),
            Map.entry("contrast", List.of("Concord", "Mosaic", "Medley")),
            Map.entry("solitude", List.of("Solace", "Lone Star", "Quiet")),
            Map.entry("crew", List.of("Fellowship", "Company", "Kinship")),
            // legacy, by its deed
            Map.entry("slayer", List.of("Tally", "Trophy", "Reckoning")),
            Map.entry("caster", List.of("Litany", "Canticle", "Practice")),
            Map.entry("endurer", List.of("Scars", "Endurance", "Patience")),
            Map.entry("wanderer", List.of("Pilgrimage", "Road", "Wayfaring")),
            Map.entry("striker", List.of("Whetstone", "Drill", "Edge")),
            // imprint, by its first mark
            Map.entry("cinders", List.of("Ashfall", "Scorch", "Embers")),
            Map.entry("snare", List.of("Snare", "Thicket", "Trap")),
            Map.entry("mine", List.of("Caltrops", "Shards", "Seeds")),
            Map.entry("wellspring", List.of("Spring", "Font", "Pool")),
            Map.entry("sanctum", List.of("Circle", "Sanctum", "Hearth")),
            Map.entry("mire", List.of("Mire", "Bog", "Sump")),
            // aura, by its first effect (never Aura, Halo or Mantle: those name the delivery)
            Map.entry("falter", List.of("Dread", "Pall", "Menace")),
            Map.entry("hush", List.of("Hush", "Silence", "Requiem")),
            Map.entry("stillness", List.of("Stillness", "Calm", "Eye")),
            Map.entry("repulse", List.of("Rebuke", "Bulwark", "Rampart")),
            Map.entry("warden", List.of("Watch", "Aegis", "Banner")));

    public static String name(Tenet t, String element, SeededRandom rng) {
        String lead = switch (t.kind()) {
            case Tenet.BRAND -> t.str("effect");
            case Tenet.VOW -> t.str("oath");
            case Tenet.BOND -> t.str("count");
            case Tenet.IMPRINT -> t.str("mark");
            case Tenet.AURA -> t.str("effect");
            default -> t.str("deed");
        };
        String owner = SignatureNames.owner(element, rng);
        String full = owner + " " + rng.pick(WORD.getOrDefault(lead, List.of("Tenet")));
        return Character.toUpperCase(full.charAt(0)) + full.substring(1);
    }

    // --- explaining -------------------------------------------------------------------------------------

    /** Plain-language lines, as {@link SignatureText} gives them. */
    public static List<SignatureText.Line> explain(Tenet t, String name, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        switch (t.kind()) {
            case Tenet.BRAND -> {
                out.add(line("brand.lay." + t.str("lay"), name, whole(t.num("seconds"))));
                out.add(line("brand.effect." + t.str("effect"), SignatureText.percent(t.num("value"))));
                if (!t.str("effect2").isEmpty()) out.add(line("brand.effect." + t.str("effect2"), SignatureText.percent(t.num("value2"))));
                String payoff = t.str("payoff");
                if (!payoff.isEmpty()) {
                    double v = t.num("power");
                    String arg = switch (payoff) {
                        case "pyre", "reckoning" -> whole(v * refDamage);
                        case "passing" -> whole(v);
                        default -> SignatureText.percent(v);
                    };
                    out.add(line("brand.payoff." + payoff, arg, whole(RECKON_SECONDS)));
                }
            }
            case Tenet.VOW -> {
                out.add(line("vow.oath." + t.str("oath"), whole(t.num("window"))));
                out.add(line("vow.reward." + t.str("reward"), SignatureText.percent(t.num("value"))));
                if (!t.str("reward2").isEmpty()) out.add(line("vow.reward." + t.str("reward2"), SignatureText.percent(t.num("value2"))));
                if (!t.str("toll").isEmpty()) out.add(line("vow.toll." + t.str("toll"), SignatureText.percent(t.num("tollValue"))));
                out.add(line("vow.settle", whole(SETTLE_SECONDS)));
            }
            case Tenet.BOND -> {
                int most = (int) t.num("most");
                out.add(line("bond.count." + t.str("count"), most));
                out.add(line("bond.gift." + t.str("gift"), SignatureText.percent(t.num("value") / most), SignatureText.percent(t.num("value"))));
                String echo = t.str("echo");
                if (!echo.isEmpty()) {
                    double v = t.num("echoValue");
                    out.add(line("bond.echo." + echo, echo.equals("shelter") ? SignatureText.percent(v) : String.format(Locale.ROOT, "%.1f", v)));
                }
            }
            case Tenet.LEGACY -> {
                out.add(line("legacy.deed." + t.str("deed"), whole(t.num("step"))));
                out.add(line("legacy.growth." + t.str("growth"), SignatureText.percent(t.num("per")), SignatureText.percent(t.num("cap"))));
                if (!t.str("growth2").isEmpty()) {
                    out.add(line("legacy.growth." + t.str("growth2"), SignatureText.percent(t.num("per2")), SignatureText.percent(t.num("cap2"))));
                }
            }
            case Tenet.IMPRINT -> {
                out.add(line("imprint.source." + t.str("source"), name, whole(t.num("seconds")), whole(t.num("most"))));
                for (String sfx : List.of("", "2")) {
                    String m = t.str("mark" + sfx);
                    if (m.isEmpty()) continue;
                    double v = t.num("value" + sfx);
                    String arg = switch (m) {
                        case "cinders", "mine" -> SignatureText.amount(v * refDamage);
                        case "snare" -> String.format(Locale.ROOT, "%.1f", v);
                        default -> SignatureText.percent(v);
                    };
                    out.add(line("imprint.mark." + m, arg));
                }
                String rider = t.str("rider");
                if (!rider.isEmpty()) {
                    double v = t.num("riderValue");
                    out.add(line("imprint.rider." + rider, rider.equals("burst") ? whole(v * refDamage) : SignatureText.percent(v)));
                }
            }
            case Tenet.AURA -> {
                out.add(line("aura.reach", SignatureText.amount(t.num("reach"))));
                for (String sfx : List.of("", "2")) {
                    String e = t.str("effect" + sfx);
                    if (!e.isEmpty()) out.add(line("aura.effect." + e, SignatureText.percent(t.num("value" + sfx))));
                }
                String shape = t.str("shape");
                if (!shape.isEmpty()) {
                    out.add(line("aura.shape." + shape, SignatureText.percent(SHAPE_BOOST - 1), shape.equals("still") ? whole(STILL_SECONDS) : whole(CROWD)));
                }
            }
            default -> {}
        }
        if (!t.twist().isEmpty()) {
            out.add(line(t.kind() + ".twist." + t.twist(), t.is(Tenet.AURA) ? whole(OUTPOUR_SECONDS) : SignatureText.percent(RESONANT_BONUS)));
        }
        return out;
    }

    private static SignatureText.Line line(String key, Object... args) {
        return new SignatureText.Line("signature.relicforge." + key, List.of(args));
    }

    private static String whole(double v) {
        return String.format(Locale.ROOT, "%.0f", v);
    }
}
