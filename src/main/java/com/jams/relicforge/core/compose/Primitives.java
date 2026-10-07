package com.jams.relicforge.core.compose;

import java.util.List;
import java.util.Set;

/**
 * The vocabulary datapacks compose payloads and motifs from. Parameter names in brackets.
 *
 * Effects (payloads, and motif actions):
 *   damage        [share]                       share of the relic's damage, as part of the hit
 *   mob_effect    [effect, seconds, amplifier, target]   any status effect, vanilla or modded
 *   knockback     [strength]   pull [strength]   launch [strength]
 *   ignite        [seconds]
 *   heal          [share, target]               share of the relic's damage, as health
 *   ward          [share, seconds, target]      absorption worth share of the relic's damage
 *   cleanse       [target]                      removes harmful effects
 *   drain         [resource, share]             takes a player's mana or stamina
 *   restore       [resource, share]             gives the caster mana or stamina
 *   root          [seconds]   fear [seconds]   confuse [seconds]   disarm [seconds]
 *   vulnerable    [seconds, amplifier]          takes 25% more damage per level
 *   mark          [seconds]                     its next hit taken deals 50% more
 *   shred         [seconds, amplifier]          loses 25% of its armour per level
 *   time_slow     [seconds]                     moves and attacks at half speed
 *   puppet        [seconds]                     fights the nearest other monster for you
 *   gravity_well  [radius, seconds, strength]   drags everything nearby to where it landed
 *   swap          []                            caster and target trade places
 *   area          [radius, effects]             applies its effects to everything around the target
 *   self_damage   [share]                       the caster pays share of max health
 * Stack actions (payoffs; "stacks" means this relic's affliction stacks on the target):
 *   add_stacks    [amount]                      adds stacks (may set off further rules)
 *   consume_stacks []                           spends them all
 *   cascade       [base, extra_stacks]          while past the threshold, this relic's damage to the
 *                                               target multiplies by base per stack over; it can carry
 *                                               extra_stacks past the threshold (Water Cascade)
 *   freeze        [seconds, thaw]               flash-frozen: rooted, knockback immune, shatter hits
 *                                               double; thaw fire damage breaks it (Cryo-Prison)
 *   burst         [radius, share]               a blast of share of the relic's damage around the target
 *   amplify       [seconds, multiplier]         the target takes multiplier damage from everything (Sunder)
 *   cast_relic    [power]                       the caster's selected relic fires at the target for free
 * Necromancy and space (rf58; numbers come from the relic's necromancy rite, or the defaults in core.summon.ThrallSpec):
 *   raise_thrall  []                            if the target is dead (this hit killed it), it rises as the caster's thrall
 *   grave_mark    [seconds]                     if the target dies within seconds, it rises as the caster's thrall
 *   command_thralls []                          the caster's thralls turn on the target
 *   banish        [seconds]                     the target is folded out of the world and returns where it was after seconds
 * Binding (rf97; numbers in core.control.ChainRules):
 *   chain         [count, seconds]              chains burst from the blocks around the target and hold it until it
 *                                               struggles each one loose (at most seconds); more chains at Rare and Mythic
 *   quicksand     [radius, seconds, target]     (target "point") the ground where it lands turns to sinking sand; the Deep
 *                                               motif makes it deeper and entombs creatures still under when it sets
 *   nullify       [radius, seconds, target]     (target "point") a ring of standing stones rises where it lands; inside
 *                                               it no relic works for anyone, the caster included (core.control.NullRules)
 *   duel          [seconds]                     caster and target are taken into an arena of the relic's own (rolled from
 *                                               its seed and element, core.control.DuelRules) to fight to the death;
 *                                               both come back when seconds run out. Player casters only; bosses refuse
 * Motif actions only:
 *   power         [multiplier]                  this cast hits harder
 *   hit_power     [multiplier]                  this hit deals more (with a "chance": a critical)
 *   crescendo     [per, max, window]            casts in quick succession build power
 *   cost_to_health [share]                      the cast costs share of max health instead
 *   refund        [share]                       share of the cast's cost comes back
 *   cycle_element []                            each cast leads with the next of its elements
 *   afterimage    [delay, power]                an afterimage recasts it from where you stood
 *   rewind        [delay]                       snaps the caster back to where they cast
 *   sacrifice_thrall [power]                    the caster's oldest thrall crumbles and this cast hits power times harder
 *                                               (nothing happens without a thrall)
 *
 * Targets: "target" (what the power hits, the default), "self", "allies" (you and players allied
 * with you within 8 blocks). Durations are in seconds and are shortened for channel and toggle
 * pulses. Unknown types are kept but do nothing, so a pack written for a newer version still loads.
 */
public final class Primitives {
    private Primitives() {}

    public static final List<String> EFFECTS = List.of("damage", "mob_effect", "knockback", "pull", "launch", "ignite",
            "heal", "ward", "cleanse", "drain", "restore", "root", "fear", "confuse", "disarm", "vulnerable", "mark", "shred",
            "time_slow", "puppet", "stun", "gravity_well", "swap", "area", "self_damage",
            "add_stacks", "consume_stacks", "cascade", "freeze", "burst", "amplify", "cast_relic",
            "raise_thrall", "grave_mark", "command_thralls", "banish", "chain", "quicksand", "nullify", "duel", "flare", "sense");

    /** Actions about this relic's stacks on the target: they need a target that carries them. */
    public static final Set<String> STACK_ACTIONS = Set.of("add_stacks", "consume_stacks", "cascade", "freeze", "burst", "amplify");

    public static final List<String> MOTIF_ACTIONS = List.of("power", "hit_power", "crescendo", "cost_to_health", "refund",
            "cycle_element", "afterimage", "rewind", "sacrifice_thrall");

    /**
     * Every trigger a rule can name. Relic motifs run on cast, hit, crit, kill, stacks_applied and
     * stacks_reached; the rest (the same triggers reactive relics use) run for rules from outside a
     * relic (artifacts, sets) as those systems arrive.
     */
    public static final Set<String> WHEN = Set.of("cast", "hit", "crit", "kill", "stacks_applied", "stacks_reached",
            "struck", "block", "dodge", "low_health", "landing", "sprint_start", "interval", "boon_used");

    /** Triggers the relic runtime fires today. */
    public static final Set<String> LIVE_WHEN = Set.of("cast", "hit", "crit", "kill", "stacks_applied", "stacks_reached");

    /** Radius for "allies". */
    public static final double ALLY_RADIUS = 8;

    /** Durations on channel and toggle pulses are this share of an instant cast's (at least a second). */
    public static final double SUSTAINED_DURATION = 0.4;

    public static boolean known(String type) {
        return EFFECTS.contains(type) || MOTIF_ACTIONS.contains(type);
    }

    /** Seconds for an effect, shortened on sustained pulses. */
    public static double seconds(EffectSpec e, double fallback, boolean sustained) {
        double s = e.num("seconds", fallback);
        return sustained ? Math.max(1, s * SUSTAINED_DURATION) : s;
    }

    /** The hit share a list of effects adds (top-level "damage" only; area damage is separate). */
    public static double hitShare(List<EffectSpec> effects) {
        double share = 0;
        for (EffectSpec e : effects) if (e.type().equals("damage") && e.target().equals("target")) share += e.num("share", 0);
        return share;
    }
}
