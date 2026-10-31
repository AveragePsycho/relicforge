package com.jams.relicforge.core.leaf;

import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;

/**
 * New Leaf: the numbers each {@link Path} plays by (pure; the game side reads them). A Path trades power for style, net
 * zero or a little under, so a renewed veteran is different from their friends, not ahead of them.
 */
public final class PathRules {
    private PathRules() {}

    /** Few Relics: each relic casts as if its bearer were this many levels higher. */
    public static final int FEW_RELICS_LEVELS = 15;
    /** Iron Hands: a relic reaching past this (blocks) is "at range" and costs double. */
    public static final double IRON_REACH = 4.5;
    public static final double IRON_RANGED_COST = 2.0;
    /** Afterimage: every relic costs this much more; its echo fires after this many ticks. */
    public static final double AFTERIMAGE_COST = 1.4;
    public static final int AFTERIMAGE_DELAY = 40;
    /** Afterimage: the echo's power, of the cast's. */
    public static final double AFTERIMAGE_POWER = 0.75;
    /** Iron Hands: an art blow's share of its relic is multiplied by this (never past a full hit). */
    public static final double IRON_ART_SHARE = 2.0;
    /** Feral: bare-handed damage per level (capped), and bare hands dig like a pickaxe of this tier (2: iron) at this speed. */
    public static final double FERAL_FIST_PER_LEVEL = 0.15, FERAL_FIST_MAX = 9, FERAL_DIG_SPEED = 6;
    public static final int FERAL_DIG_TIER = 2;
    /** Warden of Beasts: allies within this range grow; their blows lay one stack of your relics' afflictions. */
    public static final double WARDEN_RANGE = 48;
    /** Hunted: first stalking this long after the page is turned; again after a win, a loss; how long it stays (ticks). */
    public static final int HUNT_FIRST = 20 * 60 * 20, HUNT_AFTER_WIN = 20 * 60 * 35, HUNT_AFTER_LOSS = 20 * 60 * 12,
            HUNT_STAY = 20 * 60 * 3, HUNT_EAGER = 20 * 60 * 5;
    /** Hunted: its health (of yours) and cast power, and what each lesson learned adds; it keeps this many lessons. */
    public static final double HUNT_HEALTH = 1.5, HUNT_HEALTH_PER_LESSON = 0.25, HUNT_POWER = 0.5, HUNT_POWER_PER_LESSON = 0.1;
    public static final int HUNT_LESSONS = 5;
    /** Tidebound: relics cost this much in water; on land you move this much slower; in water you swim this much faster. */
    public static final double TIDE_WET_COST = 0.75, TIDE_LAND_SPEED = -0.15, TIDE_SWIM_SPEED = 1.0;
    /** Bloodcaster: Mana is health at this rate (Mana per point of health), and heals land twice. */
    public static final double BLOOD_MANA_PER_HEALTH = 3.0, BLOOD_HEAL = 2.0;

    /** Bloodcaster: the Mana pool's max at {@code maxHealth} (all but the last point of health, in Mana). */
    public static double bloodPool(double maxHealth) {
        return Math.max(0, (maxHealth - 1) * BLOOD_MANA_PER_HEALTH);
    }

    /**
     * Bloodcaster: the flat Mana modifier that puts the max on {@code target}, given the max read with the modifier at 0
     * ({@code at0}) and at 1 ({@code at1}). The max is linear in a flat modifier (shares of Mana scale it), so the slope
     * between the two reads solves it exactly. With nothing left to scale (a share of -100%), the modifier stays 0.
     */
    public static double bloodOffset(double target, double at0, double at1) {
        double slope = at1 - at0;
        return slope > 1e-6 ? (target - at0) / slope : 0;
    }
    /** Alchemist: pools regenerate at this rate; a dose gives back this share of each pool and strengthens the next casts. */
    public static final double ALCHEMIST_REGEN = 0.5, ALCHEMIST_DOSE_REFILL = 0.35;
    public static final int ALCHEMIST_EMPOWER_TICKS = 200;
    public static final double ALCHEMIST_EMPOWER = 0.2;
    /** Warden of Beasts: your own damage, and what your allies gain per level of yours (health and damage). */
    public static final double WARDEN_DIRECT = 0.5, WARDEN_ALLY_PER_LEVEL = 0.025;
    /** Duelist: against the last thing you struck; crowded (this many foes this close), softer and more fragile. */
    public static final double DUEL_MARKED = 1.25, DUEL_CROWD_DEALT = 0.85, DUEL_CROWD_TAKEN = 1.15;
    public static final int DUEL_CROWD = 3;
    public static final double DUEL_CROWD_RANGE = 8;
    /** Bare Soul: the ward's size (health) from Resolve and Vitality points, and how fast it regrows out of combat. */
    public static final double WARD_BASE = 4, WARD_PER_POINT = 0.5, WARD_MAX = 40, WARD_REGROW_PER_SECOND = 1;
    /** Smith-Born: a played forging stage closes this share of its gap to perfect; a Blueprint survives forging this often. */
    public static final double SMITH_LIFT = 0.25, SMITH_BLUEPRINT_KEPT = 0.5;
    /** Smith-Born: the shards a relic drop becomes (ten fuse into a relic). */
    public static final int SMITH_SHARDS_PER_RELIC = 4;

    /** Hearthbound: home's reach (blocks); everything dealt near it, and away from it. */
    public static final double HEARTH_RANGE = 96, HEARTH_NEAR = 1.4, HEARTH_FAR = 0.8;
    /** Phantom Arms: conjured weapons grow this much attack damage per so many kills with them this run, up to the cap. */
    public static final int PHANTOM_KILLS = 10;
    public static final double PHANTOM_GROWTH = 0.5, PHANTOM_MAX = 8;
    /** Glasswork: health kept (of the whole), panes, and how a pane regrows (one per so many ticks, once unhit so long). */
    public static final double GLASS_HEALTH = 1 / 3.0, GLASS_DEALT = 1.5;
    public static final int GLASS_PANES = 3, GLASS_REGROW = 200, GLASS_CALM = 80;
    /** Skyborn: everything dealt in the air, and on the ground. */
    public static final double SKY_AIR = 1.3, SKY_GROUND = 0.8;
    /** Revenant: how often death can be refused (ticks), the health risen with, and healing received. */
    public static final int REVENANT_EVERY = 20 * 60 * 5;
    public static final double REVENANT_RISE = 0.3, REVENANT_HEAL = 0.5;
    /** Staff: how long striking one of the staff's creatures blows your cover (ticks); what blighted creatures deal you. */
    public static final int STAFF_GRUDGE = 200;
    public static final double STAFF_BLIGHT_TAKEN = 1.25;
    /** Oathbound: what each kept vow's stack adds to what you deal, and how many stack. */
    public static final double OATH_STACK = 0.04;
    public static final int OATH_STACKS = 10;
    /** Contractor: a contract's pay, and relic hits with no contract taken. */
    public static final double CONTRACT_PAY = 2.0, CONTRACT_IDLE = 0.75;
    /** Bonded: how near counts as together, and what you deal together and apart. */
    public static final double BOND_RANGE = 24, BOND_NEAR = 1.25, BOND_FAR = 0.75;
    /** Scrivener: worn arrays' power, Mana a dry piece draws per point of charge, and the slots kept dark. */
    public static final double SCRIV_POWER = 1.5, SCRIV_MANA_PER_CHARGE = 0.1;
    public static final int SCRIV_DARK = 2;

    /** Phantom Arms: what conjured weapons add after {@code kills} kills with them ({@code per}: kills a step). */
    public static double phantomGrowth(int kills, int per, double max) {
        return Math.min(max, PHANTOM_GROWTH * (Math.max(0, kills) / Math.max(1, per)));
    }

    /** Feral: what bare hands add to damage at {@code level}. */
    public static double feralFist(int level) {
        return Math.min(FERAL_FIST_MAX, FERAL_FIST_PER_LEVEL * Math.max(0, level));
    }

    /** Hunted: the stalker's share of its quarry's health, and its cast power, after {@code lessons} lessons. */
    public static double huntHealth(int lessons) {
        return HUNT_HEALTH + HUNT_HEALTH_PER_LESSON * Math.max(0, Math.min(HUNT_LESSONS, lessons));
    }

    public static double huntPower(int lessons) {
        return Math.min(1.0, HUNT_POWER + HUNT_POWER_PER_LESSON * Math.max(0, Math.min(HUNT_LESSONS, lessons)));
    }

    /** Iron Hands: an art blow's relic share. */
    public static double ironArt(double share) {
        return share <= 0 ? share : Math.min(1.0, Math.max(share, share * IRON_ART_SHARE));
    }

    /** The caster levels a Path adds to its walker's relics. */
    public static int levelBonus(Path path) {
        return path == Path.FEW_RELICS ? FEW_RELICS_LEVELS : 0;
    }

    /** A relic's cast profile as the Path walked bends it ({@code wet}: its bearer is in water). Null stays null. */
    public static CastProfile cast(CastProfile p, Path path, boolean wet) {
        if (p == null || path == null) return p;
        return switch (path) {
            case IRON_HANDS -> {
                double m = p.range() > IRON_REACH ? IRON_RANGED_COST : 1;
                yield with(p, ResourceKind.STAMINA, m);
            }
            case AFTERIMAGE -> with(p, p.resource(), AFTERIMAGE_COST);
            case TIDEBOUND -> wet ? with(p, p.resource(), TIDE_WET_COST) : p;
            default -> p;
        };
    }

    /** {@code p} costing {@code by} times as much (null stays null). */
    public static CastProfile costing(CastProfile p, double by) {
        return p == null || by == 1 ? p : with(p, p.resource(), by);
    }

    private static CastProfile with(CastProfile p, ResourceKind resource, double costBy) {
        if (resource == p.resource() && costBy == 1) return p;
        return new CastProfile(p.mode(), resource, p.cost() * costBy, p.costPerSecond() * costBy, p.cooldownTicks(), p.damage(), p.range(),
                p.radius(), p.extraTargets(), p.enemiesOnly(), p.lifestealFraction(), p.angle(), p.hop());
    }

    /** Bare Soul: the ward a walker with these Resolve and Vitality points carries (health). */
    public static double ward(int resolve, int vitality) {
        return Math.min(WARD_MAX, WARD_BASE + WARD_PER_POINT * Math.max(0, resolve + vitality));
    }

    /** Duelist: what the walker's damage is multiplied by ({@code marked}: on the last thing they struck; {@code foes} close by). */
    public static double duelDealt(boolean marked, int foes) {
        return (marked ? DUEL_MARKED : 1) * (foes >= DUEL_CROWD ? DUEL_CROWD_DEALT : 1);
    }

    /** Duelist: what the damage the walker takes is multiplied by. */
    public static double duelTaken(int foes) {
        return foes >= DUEL_CROWD ? DUEL_CROWD_TAKEN : 1;
    }

    /** A forging stage's score lifted {@code lift} of the way to perfect. */
    public static double lift(double score, double lift) {
        return Math.min(1, score + (1 - score) * Math.max(0, lift));
    }

    /** Warden of Beasts: the multiplier on an ally's health and damage for a walker at {@code level}. */
    public static double allyScale(int level) {
        return 1 + WARDEN_ALLY_PER_LEVEL * Math.max(0, level - 1);
    }
}
