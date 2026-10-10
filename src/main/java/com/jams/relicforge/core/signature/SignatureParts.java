package com.jams.relicforge.core.signature;

import com.jams.relicforge.core.element.ElementBook;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The parts signatures are composed from, with their balance numbers. Every number that decides how
 * strong a signature is lives here.
 *
 * <p><b>Balance.</b> Each part has a reference value: what it's worth at full stacks for a budget of 1.
 * A signature's budget comes from its rarity ({@link #BUDGET}), times its trigger's rate factor
 * (rare triggers are worth more per stack), and is shared between its facets, its consume rule and a
 * Mythic twist. Scalings that hold back early stacks are paid for with a stronger full value
 * ({@link #scalingWeight}). Every value then meets a hard cap, so no roll can run away.
 *
 * <p>Facets (what each stack does; values at full stacks):
 * <pre>
 *  afflictions (on the target)          blessings (on the bearer)
 *  slow    move speed down (share)       ward     damage taken down (share)
 *  weaken  its damage dealt down         fervor   damage dealt up
 *  expose  its damage taken up           quicken  move speed up
 *  rot     damage a second, share of     mend     health a second, share of max health
 *          the relic's damage            spite    share of damage taken struck back
 *  shred   armour down                   thirst   share of damage you deal healed
 *  leech   share of damage it takes      keen     chance a blow lands 75% harder
 *          heals the relic's owner       shell    absorption, share of max health, rebuilt
 *  sour    healing it receives down               every few seconds
 *  bleed   damage per block it moves,    poise    knockback resisted, and slows on you cut
 *          share of the relic's damage            by the same share
 *  falter  chance its blows miss         radiance damage a second to enemies near you,
 *  sting   damage as each stack lands,            share of the relic's damage
 *          share of the relic's damage
 *  anchor  dragged down: gravity up, jumps cut, fliers pulled to the ground
 *  doom    share of the damage it takes is dealt again when the stacks end
 * </pre>
 * Consume rules (what full stacks do; consumePower):
 * <pre>
 *  shatter   burst around it: relic damage multiple, split per stack      (affliction)
 *  seize     held fast: seconds                                           (affliction)
 *  contagion on its death, this share of its stacks spreads to 3 nearby  (affliction)
 *  reap      the relic's next hit on it spends them: bonus damage multiple (affliction)
 *  siphon    spent to heal the owner: relic damage multiple               (affliction)
 *  guard     the next hit taken is cut by this share                      (blessing)
 *  unleash   the next blow dealt deals this much more                     (blessing)
 *  nova      burst around the bearer: reference damage multiple           (blessing)
 *  rescue    below 30% health, heals this share of max health (at full)  (blessing)
 *  cull      cuts away this share of the health it's missing              (affliction, rf71)
 *  implode   drags enemies around it in, then relic damage multiple        (affliction, rf71)
 *  rally     at once: heals you and allies nearby this share of max health (blessing, rf71)
 *  overdrive at once: speed, haste and strength for this many seconds      (blessing, rf71)
 * </pre>
 */
public final class SignatureParts {
    private SignatureParts() {}

    // --- triggers -----------------------------------------------------------------------------

    /**
     * hit: each hit lays a stack; wounded: two on a target under half health; opening: two on a fresh target;
     * blow (rf71): your melee blows lay it while the relic is equipped, its own hits don't.
     */
    public static final List<String> AFFLICTION_TRIGGERS = List.of("hit", "wounded", "opening", "blow");
    /**
     * struck: hit by something; strike: you land a blow; kill; cast: you cast any relic; block: a shield block;
     * sprint (rf71): every {@link #SPRINT_TICKS} of sprinting.
     */
    public static final List<String> BLESSING_TRIGGERS = List.of("struck", "strike", "kill", "cast", "block", "sprint");

    /** Rare triggers are worth more per stack; frequent ones less. */
    public static final Map<String, Double> TRIGGER_RATE = Map.of(
            "hit", 1.0, "wounded", 0.95, "opening", 0.95, "blow", 0.9,
            "struck", 1.0, "strike", 0.9, "kill", 1.35, "cast", 1.0, "block", 1.2, "sprint", 0.85);

    /** Blessing triggers a creature can't use (mobs never cast through the cast key, block or sprint). */
    public static final Set<String> PLAYER_ONLY_TRIGGERS = Set.of("cast", "block", "sprint");

    /** The sprint trigger: one stack per this many ticks of sprinting. */
    public static final int SPRINT_TICKS = 30;

    // --- facets ---------------------------------------------------------------------------------

    public static final List<String> AFFLICTION_FACETS = List.of("slow", "weaken", "expose", "rot", "shred", "leech", "sour",
            "bleed", "falter", "sting", "anchor", "doom");
    public static final List<String> BLESSING_FACETS = List.of("ward", "fervor", "quicken", "mend", "spite",
            "thirst", "keen", "shell", "poise", "radiance");

    /** Value at full stacks for a budget of 1. */
    public static final Map<String, Double> FACET_REFERENCE = Map.ofEntries(
            Map.entry("slow", 0.35), Map.entry("weaken", 0.25), Map.entry("expose", 0.2), Map.entry("rot", 0.3),
            Map.entry("shred", 0.4), Map.entry("leech", 0.12), Map.entry("sour", 0.5),
            Map.entry("ward", 0.18), Map.entry("fervor", 0.2), Map.entry("quicken", 0.2), Map.entry("mend", 0.015),
            Map.entry("spite", 0.3),
            // rf71
            Map.entry("bleed", 0.1), Map.entry("falter", 0.15), Map.entry("sting", 0.35), Map.entry("anchor", 0.45),
            Map.entry("doom", 0.3),
            Map.entry("thirst", 0.08), Map.entry("keen", 0.2), Map.entry("shell", 0.12), Map.entry("poise", 0.4),
            Map.entry("radiance", 0.2));

    /** Never more than this at full stacks, whatever the budget. */
    public static final Map<String, Double> FACET_CAP = Map.ofEntries(
            Map.entry("slow", 0.6), Map.entry("weaken", 0.5), Map.entry("expose", 0.45), Map.entry("rot", 0.7),
            Map.entry("shred", 0.8), Map.entry("leech", 0.25), Map.entry("sour", 0.9),
            Map.entry("ward", 0.4), Map.entry("fervor", 0.45), Map.entry("quicken", 0.4), Map.entry("mend", 0.04),
            Map.entry("spite", 0.7),
            Map.entry("bleed", 0.25), Map.entry("falter", 0.35), Map.entry("sting", 0.8), Map.entry("anchor", 0.85),
            Map.entry("doom", 0.6),
            Map.entry("thirst", 0.18), Map.entry("keen", 0.4), Map.entry("shell", 0.3), Map.entry("poise", 0.8),
            Map.entry("radiance", 0.45));

    /** Keen: how much harder a keen blow lands. */
    public static final double KEEN_BONUS = 0.75;
    /** Shell: rebuilt this often (ticks). */
    public static final int SHELL_TICKS = 100;
    /** Radiance: reach around the bearer. */
    public static final double RADIANCE_RADIUS = 4;

    // --- consume rules ----------------------------------------------------------------------------

    public static final List<String> AFFLICTION_CONSUMES = List.of("shatter", "seize", "contagion", "reap", "siphon",
            "cull", "implode");
    public static final List<String> BLESSING_CONSUMES = List.of("guard", "unleash", "nova", "rescue", "rally", "overdrive");

    public static final Map<String, Double> CONSUME_REFERENCE = Map.ofEntries(
            Map.entry("shatter", 2.0), Map.entry("seize", 6.0), Map.entry("contagion", 1.5), Map.entry("reap", 2.5),
            Map.entry("siphon", 1.0), Map.entry("cull", 0.4), Map.entry("implode", 1.5),
            Map.entry("guard", 1.6), Map.entry("unleash", 2.5), Map.entry("nova", 2.0), Map.entry("rescue", 0.75),
            Map.entry("rally", 0.35), Map.entry("overdrive", 12.0));

    public static final Map<String, Double> CONSUME_CAP = Map.ofEntries(
            Map.entry("shatter", 1.6), Map.entry("seize", 5.0), Map.entry("contagion", 1.0), Map.entry("reap", 2.0),
            Map.entry("siphon", 0.8), Map.entry("cull", 0.5), Map.entry("implode", 1.2),
            Map.entry("guard", 0.9), Map.entry("unleash", 2.0), Map.entry("nova", 1.6), Map.entry("rescue", 0.5),
            Map.entry("rally", 0.3), Map.entry("overdrive", 8.0));

    /** Consume rules that go off by themselves the moment a blessing fills (nova, rally, overdrive). */
    public static final Set<String> AT_ONCE = Set.of("nova", "rally", "overdrive");
    /** Implode: how far it drags enemies in from. */
    public static final double IMPLODE_RADIUS = 6;

    /** Radius of shatter and nova bursts, and how far contagion and spread reach. */
    public static final double BURST_RADIUS = 3.5, SPREAD_RADIUS = 5, ALLY_RADIUS = 8;
    /** Health share below which rescue fires. */
    public static final double RESCUE_HEALTH = 0.3;
    /** Contagion passes stacks to at most this many creatures. */
    public static final int CONTAGION_TARGETS = 3;

    // --- scaling ----------------------------------------------------------------------------------

    public static final String STEADY = "steady", BUILDING = "building", WANING = "waning", DORMANT = "dormant";
    public static final List<String> SCALINGS = List.of(STEADY, BUILDING, WANING, DORMANT);

    /** Share of full value {@code stacks} of {@code max} give. Always 0 at none and 1 when full. */
    public static double fill(String scaling, int stacks, int max) {
        if (stacks <= 0 || max <= 0) return 0;
        double x = Math.min(1.0, (double) stacks / max);
        return switch (scaling) {
            case BUILDING -> Math.pow(x, 1.7);
            case WANING -> Math.pow(x, 0.55);
            case DORMANT -> stacks * 2 < max ? 0 : x;
            default -> x;
        };
    }

    /**
     * Average share of full value over a build from one stack to full: how much a scaling actually
     * delivers. Full values are divided by this, so every scaling is worth the same over a fight.
     */
    public static double scalingWeight(String scaling, int max) {
        double sum = 0;
        for (int k = 1; k <= max; k++) sum += fill(scaling, k, max);
        double steady = 0;
        for (int k = 1; k <= max; k++) steady += (double) k / max;
        return sum / steady;
    }

    // --- decay and twists ---------------------------------------------------------------------------

    public static final String FADE = "fade", DRIP = "drip";
    /** Drip: one stack falls away this often once the timer runs out. */
    public static final int DRIP_TICKS = 30;

    public static final String SPREAD = "spread", LINGER = "linger", SURGE = "surge";
    public static final List<String> TWISTS = List.of(SPREAD, LINGER, SURGE);
    /** What a twist costs out of the budget. */
    public static final double TWIST_COST = 0.15;

    // --- rarity ---------------------------------------------------------------------------------------

    /** Budget by rarity ordinal. */
    public static final double[] BUDGET = {1.0, 1.15, 1.3, 1.5, 1.75};
    /** Fewest and most stacks by rarity ordinal. */
    public static final int[] MIN_STACKS = {3, 3, 4, 4, 5};
    public static final int[] MAX_STACKS = {5, 6, 7, 8, 10};
    /** Share of the budget a consume rule takes when there is one. */
    public static final double CONSUME_SHARE = 0.4;
    /**
     * With two facets, each takes this share of the facet budget. A pair gets a little more in all than
     * one facet (1.3 shares), since two half-strength effects each feel weak; the balance check counts a
     * pair as one facet budget.
     */
    public static final double PAIR_SHARE = 0.65;

    // --- element flavour --------------------------------------------------------------------------------

    /** Parts each element favours (three times as likely). Unknown elements favour nothing. */
    public static final Map<String, Set<String>> FAVOURS = Map.ofEntries(
            Map.entry("ice", Set.of("slow", "seize", "shatter", "ward", "guard", "falter", "shell")),
            Map.entry("fire", Set.of("rot", "shatter", "sour", "fervor", "nova", "sting", "radiance", "overdrive")),
            Map.entry("water", Set.of("slow", "contagion", "leech", "mend", "rescue", "anchor", "rally")),
            Map.entry("earth", Set.of("shred", "seize", "ward", "guard", "spite", "anchor", "poise", "implode")),
            Map.entry("corrosive", Set.of("shred", "rot", "sour", "contagion", "bleed", "doom")),
            Map.entry("force", Set.of("expose", "shatter", "spite", "nova", "unleash", "implode", "poise", "keen")),
            Map.entry("psychic", Set.of("weaken", "seize", "expose", "quicken", "falter", "doom", "keen")),
            Map.entry("lightning", Set.of("expose", "contagion", "quicken", "unleash", "nova", "sting", "keen", "overdrive")),
            Map.entry("blood", Set.of("leech", "siphon", "sour", "mend", "rescue", "fervor", "bleed", "thirst", "cull")),
            Map.entry("void", Set.of("weaken", "reap", "ward", "guard", "doom", "implode", "shell")),
            Map.entry("spatial", Set.of("expose", "seize", "contagion", "quicken", "guard", "anchor", "implode")),
            Map.entry("necrotic", Set.of("rot", "sour", "contagion", "reap", "spite", "doom", "cull", "thirst")),
            Map.entry("verdant", Set.of("seize", "anchor", "mend", "leech", "slow", "ward", "rally", "poise")));

    public static final int FAVOUR_MULTIPLIER = 3;

    public static boolean favours(String element, String part) {
        Set<String> s = FAVOURS.get(ElementBook.base(element));
        return s != null && s.contains(part);
    }
}
