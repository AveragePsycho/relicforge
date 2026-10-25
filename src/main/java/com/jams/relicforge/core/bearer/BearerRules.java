package com.jams.relicforge.core.bearer;

import com.jams.relicforge.core.drop.DropTable;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Optional;

/**
 * The numbers behind relic-bearing mobs: how likely a spawn is to carry relics, how many and how
 * strong, and how a bearer picks which power to use. Pure Java, so it is unit tested; the
 * Minecraft side (bearer package) only measures the situation and acts on the answers.
 */
public final class BearerRules {
    private BearerRules() {}

    // --- tuning ---------------------------------------------------------------------------------

    /** Mobs hit softer than players with the same relic, and wait longer between casts. */
    public static final double[] POWER_BY_DIFFICULTY = {0.0, 0.45, 0.6, 0.8}; // peaceful, easy, normal, hard
    /** rf472: 1.8 before relic cooldowns rose (core.cast.CooldownRules); 1.15 keeps a bearer's pace about where it was. */
    public static final double COOLDOWN_SCALE = 1.15;
    /** Mobs pay this share of a relic's cost; their pools are smaller and regenerate slowly. */
    public static final double COST_SCALE = 0.6;
    public static final double MAX_MANA = 100, MANA_REGEN = 4;
    public static final double MAX_STAMINA = 100, STAMINA_REGEN = 8;
    /** Most relics a bearer can carry; elites carry two or three. */
    public static final int MAX_RELICS = 3;
    /** A wind-up hit for this share of the bearer's max health interrupts the cast. */
    public static final double INTERRUPT_SHARE = 0.15;
    /** An interrupted cast still costs half its cooldown. */
    public static final double INTERRUPTED_COOLDOWN = 0.5;
    /** A channelled beam lasts at most this long for a mob before it lets go. */
    public static final int CHANNEL_TICKS = 60;
    /**
     * rf260: how a bearer presses a relic with more inputs (core.cast.PressRules). A kit's steps come this many ticks
     * apart; an aimed relic marks where its target stands and the strike falls there after {@link #AIM_FALL_TICKS},
     * telegraphed all the while, so a player can step out of it. A relic with a sneak move uses it
     * {@link #SNEAK_CHANCE} of the time, one with a hold holds {@link #HOLD_CHANCE} of the rest (the wind-up is the hold).
     */
    public static final int KIT_GAP_TICKS = 12, AIM_FALL_TICKS = 30;
    public static final double SNEAK_CHANCE = 0.35, HOLD_CHANCE = 0.65;

    /** The input a bearer casts with, by a roll in [0, 1): a sneak move, a hold, or a tap. */
    public static String input(double roll, boolean holds, boolean sneaks) {
        if (sneaks && roll < SNEAK_CHANCE) return com.jams.relicforge.core.cast.PressRules.SNEAK;
        double rest = sneaks ? (roll - SNEAK_CHANCE) / (1 - SNEAK_CHANCE) : roll;
        return holds && rest < HOLD_CHANCE ? com.jams.relicforge.core.cast.PressRules.HOLD : com.jams.relicforge.core.cast.PressRules.TAP;
    }
    /** A toggle switches off after this long without anything to fight. */
    public static final int TOGGLE_IDLE_TICKS = 100;
    /** Below this share of health a bearer prefers healing and protective powers. */
    public static final double HURT_SHARE = 0.5;

    /**
     * Spawn odds, as read from the bearers datapack.
     *
     * @param baseChance        chance for an ordinary hostile at normal difficulty near spawn
     * @param maxChance         ceiling after every bonus
     * @param localWeight       how much local difficulty (0..1, the clamped regional value) adds
     * @param distanceStep      blocks from world spawn per step of {@code distanceBonus}
     * @param distanceBonus     multiplier added per step
     * @param maxDistanceBonus  most that distance can add
     * @param depthBonus        multiplier added per 16 blocks below sea level
     * @param eliteChance       chance a bearer is an elite (two or three relics, a level or two up)
     */
    public record Settings(double baseChance, double maxChance, double localWeight, double distanceStep,
                           double distanceBonus, double maxDistanceBonus, double depthBonus, double eliteChance,
                           double dropChance, double extraDropChance) {
        public static final Settings DEFAULT = new Settings(0.04, 0.4, 1.0, 1000, 0.25, 2.0, 0.08, 0.1, 0.85, 0.35);

        /** As these, with another elite chance (rf473: the Backrooms' later shifts field more elites). */
        public Settings withEliteChance(double chance) {
            return new Settings(baseChance, maxChance, localWeight, distanceStep, distanceBonus, maxDistanceBonus, depthBonus, chance,
                    dropChance, extraDropChance);
        }
    }

    /**
     * Where and how a mob is spawning.
     *
     * @param difficulty        0 peaceful .. 3 hard
     * @param localDifficulty   the clamped regional difficulty, 0..1
     * @param distance          horizontal blocks from world spawn
     * @param depth             blocks below sea level (0 above it)
     * @param multiplier        from the entity and dimension rules (0 never carries)
     */
    public record Situation(int difficulty, double localDifficulty, double distance, double depth, double multiplier) {}

    public static double spawnChance(Settings s, Situation at) {
        if (at.difficulty() <= 0 || at.multiplier() <= 0) return 0;
        double difficulty = switch (at.difficulty()) {
            case 1 -> 0.5;
            case 2 -> 1.0;
            default -> 1.6;
        };
        double local = 1 + s.localWeight() * Math.max(0, Math.min(1, at.localDifficulty()));
        double distance = 1 + Math.min(s.maxDistanceBonus(), s.distanceBonus() * Math.max(0, at.distance()) / Math.max(1, s.distanceStep()));
        double depth = 1 + s.depthBonus() * Math.max(0, at.depth()) / 16.0;
        return Math.min(s.maxChance(), s.baseChance() * difficulty * local * distance * depth * at.multiplier());
    }

    /** What a new bearer carries: how many relics, at what rarity and level. */
    public record Loadout(boolean elite, List<Rarity> rarities, int level) {}

    /**
     * Rarity follows the same strength curve as drops (tougher creatures lean Uncommon and Rare),
     * pushed further out the further from spawn. Elites carry two or three relics, one rank up
     * where they can be (never past Rare: Fabled and Mythic are only ever forged).
     */
    public static Loadout loadout(SeededRandom rng, Settings s, double maxHealth, double distance) {
        return loadout(rng, s, maxHealth, distance, 0);
    }

    /** As above, for a mob scaled to the players near it (rf382, {@link MobScaling}): Commons may come Uncommon, levels a little up. */
    public static Loadout loadout(SeededRandom rng, Settings s, double maxHealth, double distance, int scaled) {
        boolean elite = rng.chance(s.eliteChance());
        int count = elite ? 2 + (rng.chance(0.35) ? 1 : 0) : 1;
        // Distance counts as extra toughness for rarity: 20 HP at 3000 blocks rolls like ~40 HP.
        double effective = maxHealth * (1 + Math.min(2.0, Math.max(0, distance) / 3000.0));
        Rarity[] picked = new Rarity[count];
        for (int i = 0; i < count; i++) {
            Rarity r = DropTable.rollRarity(rng, effective);
            if (elite && r != Rarity.RARE) r = r.promoted();
            r = MobScaling.relic(rng, r, scaled); // after the elite's step, so scaling alone never makes a Rare
            picked[i] = r;
        }
        int level = 1 + (int) Math.min(4, Math.max(0, distance) / 2500) + (elite ? 1 + rng.nextInt(2) : 0) + MobScaling.relicLevels(scaled);
        return new Loadout(elite, List.of(picked), Math.min(level, 8));
    }

    /**
     * rf261: the level a creature casts at, for numbers that grow with their caster's level (core.compose.Scaling's
     * per_level): harder worlds, the far lands and elites field stronger casters. 7 at normal difficulty by spawn, 10 on
     * hard, up to 15 more with distance (a level per 400 blocks out to 6000), 5 more for an elite; never past
     * {@link #MAX_CASTER_LEVEL}, well short of what a player can reach.
     */
    public static int casterLevel(int difficulty, double distance, boolean elite) {
        return casterLevel(difficulty, distance, elite, 0);
    }

    /** As above, with the levels a mob scaled to nearby players adds (rf382, {@link MobScaling#casterLevels}); same cap. */
    public static int casterLevel(int difficulty, double distance, boolean elite, int scaled) {
        int d = Math.max(0, Math.min(3, difficulty));
        int far = (int) (Math.min(6000, Math.max(0, distance)) / 400);
        return Math.min(MAX_CASTER_LEVEL, 1 + 3 * d + far + (elite ? 5 : 0) + MobScaling.casterLevels(scaled));
    }

    public static final int MAX_CASTER_LEVEL = 30;

    public static double power(int difficulty) {
        return POWER_BY_DIFFICULTY[Math.max(0, Math.min(3, difficulty))];
    }

    /** The wind-up before a mob's cast: long enough to see coming, longer for stronger relics. */
    public static int windupTicks(Rarity rarity, boolean sustained) {
        int base = 14 + 4 * rarity.ordinal();
        return sustained ? base - 4 : base;
    }

    // --- roles (phase 3 of the role axis) ---------------------------------------------------------

    /**
     * The boons a mob can make use of (agreed in the design pass): no double jumps, senses, lanterns or
     * smelting for creatures. A passive relic with any other boon is re-rolled for a mob.
     */
    public static final java.util.Set<String> MOB_BOONS = java.util.Set.of(
            "glide", "slow_fall", "swiftness", "fireproof", "thorns", "bulwark", "evasion", "bloodthirst");

    /** rf261: a boon written as data that a creature can wear (core.role.DataBoons#mobUsable); none without a pool to look in. */
    public static boolean mobDataBoon(String boon, com.jams.relicforge.core.axis.AxisPool pool) {
        if (pool == null) return false;
        return pool.get(com.jams.relicforge.core.axis.AxisType.BOON, boon)
                .filter(e -> !e.effects().isEmpty() || !e.rules().isEmpty())
                .map(com.jams.relicforge.core.role.DataBoons::mobUsable).orElse(false);
    }

    /**
     * rf259: effect primitives that only work for a player caster (the runtime does nothing for a bearer): the sky, items,
     * shapes, taming, the senses and illusions, and raising the fallen. (Aiming then confirming works for mobs since rf260:
     * a bearer marks where its target stands and strikes there, BearerService.mark.)
     */
    public static final java.util.Set<String> PLAYER_ONLY_EFFECTS = java.util.Set.of(
            "weather", "time", "steal", "transmute", "enchant", "repair", "give", "shape", "tame", "reveal", "scry", "decoy",
            "images", "revive", "borrow",
            // the Grove's: plants are a player's
            "plant_seed", "tend_grove");

    /**
     * rf259: whether a relic is for players only, so a mob never carries it (it is re-rolled): a payload, motif or modifier
     * with a {@link #PLAYER_ONLY_EFFECTS player-only effect}, or anything that spends, gains or reads a resource beside Mana and
     * Stamina (a bearer keeps none, so a spend would be free).
     */
    public static boolean forPlayers(com.jams.relicforge.core.relic.RelicGenome g, com.jams.relicforge.core.axis.AxisPool pool) {
        return forPlayers(g, pool, false);
    }

    /**
     * As above; rf279: a relic with a provenance (core.axis.Provenance) is for players too, unless {@code allowOrigin} (a
     * Department Head carrying its own entries), since an ordinary bearer must never show one.
     */
    public static boolean forPlayers(com.jams.relicforge.core.relic.RelicGenome g, com.jams.relicforge.core.axis.AxisPool pool,
                                     boolean allowOrigin) {
        if (pool == null) return false;
        if (!allowOrigin && com.jams.relicforge.core.axis.Provenance.carriesAny(g, pool)) return true;
        if (!com.jams.relicforge.core.resource.ResourceRules.uses(g, pool).isEmpty()) return true;
        for (String id : g.payloads()) {
            var e = pool.get(com.jams.relicforge.core.axis.AxisType.PAYLOAD, id).orElse(null);
            if (e == null) continue;
            // rf260: pressed moves (holds, sneak moves, kit steps, aim) stay: bearers press them (BearerService.pressInstant).
            if (playerOnly(e.effects())) return true;
            for (com.jams.relicforge.core.compose.MotifRule r : e.rules()) if (playerOnly(r.actions())) return true;
        }
        for (var axis : java.util.List.of(com.jams.relicforge.core.axis.AxisType.MOTIF, com.jams.relicforge.core.axis.AxisType.MODIFIER)) {
            for (String id : axis == com.jams.relicforge.core.axis.AxisType.MOTIF ? g.activeMotifs() : g.activeModifiers()) {
                var e = pool.get(axis, id).orElse(null);
                if (e == null) continue;
                if (playerOnly(e.effects())) return true;
                for (com.jams.relicforge.core.compose.MotifRule r : e.rules()) if (playerOnly(r.actions())) return true;
            }
        }
        return false;
    }

    /** Whether any of these effects (or the effects inside them) works only for a player caster. */
    public static boolean playerOnly(java.util.List<com.jams.relicforge.core.compose.EffectSpec> effects) {
        for (com.jams.relicforge.core.compose.EffectSpec e : effects) {
            if (PLAYER_ONLY_EFFECTS.contains(e.type()) || playerOnly(e.children())) return true;
        }
        return false;
    }

    /** Payloads a bearer casts on itself and its allies rather than at its foe (cast whenever ready, not aimed). */
    public static final java.util.Set<String> SUPPORT = java.util.Set.of("heal", "barrier", "ward", "haste", "invisibility", "phase",
            "cleanse", "rally", "bolster", "invigorate");
    /** What a payload provides that makes it a blessing (rf259: the healers, buffs and guards written since), and a harm. */
    private static final java.util.Set<String> BLESSING = java.util.Set.of("heal", "support", "buff", "defense");
    private static final java.util.Set<String> HARM = java.util.Set.of("damage", "control", "debuff", "drain");

    /**
     * Whether a relic's payloads all bless rather than harm: in {@link #SUPPORT}, or (rf259) providing a {@link #BLESSING}
     * tag and no harm, so renewal, deathless, bodyguard, emberskin and the like are cast on the bearer and its allies.
     */
    public static boolean supportive(java.util.List<String> payloads, com.jams.relicforge.core.axis.AxisPool pool) {
        if (payloads.isEmpty()) return false;
        for (String id : payloads) {
            if (SUPPORT.contains(id)) continue;
            var e = pool == null ? null : pool.get(com.jams.relicforge.core.axis.AxisType.PAYLOAD, id).orElse(null);
            if (e == null || java.util.Collections.disjoint(e.provides(), BLESSING) || !java.util.Collections.disjoint(e.provides(), HARM)) return false;
        }
        return true;
    }

    /** Boons a creature of the water never carries (walking on the water is no gift to something that lives under it). */
    public static final java.util.Set<String> NOT_FOR_SWIMMERS = java.util.Set.of("water_walk");

    /** Whether a relic would be wasted on (and is never rolled for) a creature that lives in the water. */
    public static boolean wrongForSwimmer(com.jams.relicforge.core.relic.RelicGenome g) {
        return NOT_FOR_SWIMMERS.contains(g.boon());
    }

    /** Whether a mob could use this relic's roles at all (whether it can cast it is decided by the runtime). */
    public static boolean rolesSuitMob(com.jams.relicforge.core.relic.RelicGenome g) {
        return rolesSuitMob(g, null);
    }

    /**
     * As above, reading a trigger written as data (rf241) by the happening it answers in {@code pool}, so a pack
     * trigger "on": "sprint_start" is kept off mobs as the built-in one is.
     */
    public static boolean rolesSuitMob(com.jams.relicforge.core.relic.RelicGenome g, com.jams.relicforge.core.axis.AxisPool pool) {
        if (g.isPassive() && !g.boon().isEmpty() && !MOB_BOONS.contains(g.boon()) && !mobDataBoon(g.boon(), pool)) return false;
        // Mobs don't sprint, raise shields or dodge: those triggers would never fire for them.
        if (g.isReactive()) {
            String event = com.jams.relicforge.core.role.Triggers.of(g.trigger(), pool).event();
            if (com.jams.relicforge.core.role.Triggers.PLAYER_ONLY.contains(event)) return false;
        }
        return true;
    }

    /**
     * The boons a Facsimile's body leans towards (added to its relic affinity): fast bodies run and dodge,
     * big or heavy ones stand their ground and cut whoever hits them, hard hitters feed on their blows.
     *
     * @param speedRatio body speed / the base speed
     * @param height     blocks
     * @param knockback  knockback resistance, 0..1
     * @param attackRatio attack / the base attack
     */
    public static java.util.Set<String> facsimileBoonLean(double speedRatio, double height, double knockback, double attackRatio) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        if (speedRatio >= 1.15) {
            out.add("swiftness");
            out.add("evasion");
        }
        if (height >= 2.6 || knockback >= 0.4) {
            out.add("bulwark");
            out.add("thorns");
        }
        if (attackRatio >= 1.3) out.add("bloodthirst");
        if (height < 1.2) out.add("slow_fall"); // small things drop from ceilings
        return out;
    }

    // --- choosing a power -----------------------------------------------------------------------

    /** How a power reaches: decides when it's worth using. */
    public enum Reach {
        /** Needs the target in arm's reach or close around the caster (touch, arcs, auras, dashes). */
        CLOSE,
        /** Thrown, shot or aimed at a point (bolts, beams, eruptions, cones at their range). */
        RANGED,
        /** Closes distance (blink, dash): best when the target is a way off. */
        GAP_CLOSER,
        /** Placed between caster and target (walls, traps, sentinels). */
        PLACED,
        /** Acts only on the caster (self transforms, heals, wards). */
        SELF
    }

    /**
     * One relic a bearer could use now.
     *
     * @param slot        which carried relic
     * @param reach       how it reaches
     * @param range       how far it reaches (radius for auras)
     * @param ready       off cooldown and affordable
     * @param toggle      a toggle (aura, orbit, domain): switched on rather than fired
     * @param toggledOn   already switched on
     * @param supportive  heals or protects the caster
     */
    public record Option(int slot, Reach reach, double range, boolean ready, boolean toggle, boolean toggledOn, boolean supportive) {}

    /**
     * The fight as the bearer sees it.
     *
     * @param distance       to its target
     * @param healthShare    its own health / max health
     * @param canSee         line of sight to the target
     */
    public record Fight(double distance, double healthShare, boolean canSee) {}

    /**
     * Picks the relic to use, or none. Each usable option is scored for the situation; ties and
     * near ties are broken by the roll so a bearer with two good options doesn't always lead with
     * the same one.
     */
    public static Optional<Option> choose(List<Option> options, Fight f, double roll) {
        Option best = null;
        double bestScore = 0;
        int n = 0;
        for (Option o : options) {
            double score = score(o, f);
            if (score <= 0) continue;
            // A small jitter per option, derived from the roll, decides close calls.
            double jitter = 0.25 * frac(roll * 7.31 + 0.618 * n++);
            score += jitter;
            if (score > bestScore) {
                bestScore = score;
                best = o;
            }
        }
        return Optional.ofNullable(best);
    }

    static double score(Option o, Fight f) {
        if (!o.ready() || o.toggledOn()) return 0;
        boolean hurt = f.healthShare() < HURT_SHARE;
        if (o.supportive()) return hurt ? 2.0 : (o.toggle() ? 0.4 : 0.15);
        double d = f.distance();
        if (o.toggle()) return d <= o.range() + 4 ? 1.3 : 0;
        return switch (o.reach()) {
            case CLOSE -> d <= Math.max(2.5, o.range()) + 0.5 ? 1.0 : 0;
            case RANGED -> f.canSee() && d <= o.range() && d >= 2.0 ? (d > 6 ? 1.2 : 0.8) : 0;
            case GAP_CLOSER -> f.canSee() && d > 6 && d <= o.range() + 2 ? 1.1 : 0;
            case PLACED -> f.canSee() && d <= o.range() ? 0.7 : 0;
            case SELF -> d < 12 ? 0.5 : 0;
        };
    }

    private static double frac(double x) {
        return x - Math.floor(x);
    }
}
