package com.jams.relicforge.core.shape;

/**
 * The numbers behind shapes, kept out of Minecraft so they can be tested and tuned in one place.
 *
 * <p><b>Arms.</b> An arms shape is your weapon while your main hand is empty: it sets how hard and how fast you hit
 * and how far you reach, and each hit carries the relic's payloads at {@link Arms#share} of a cast (the touch
 * relics' charged strikes land 0.6). Sneak-cast is the arms' own move ({@link Arms#special}).
 *
 * <p><b>Hide</b> and <b>senses</b> are worn all the time the relic is on, whatever is in your hand.
 *
 * <p><b>Upkeep</b> is the toggle's Stamina drain, scaled by how many shapes are out, and paid out of Biomass first
 * (what consuming creatures gives you).
 */
public final class ShapeRules {
    private ShapeRules() {}

    /**
     * @param damage      attack damage added to an empty hand (a fist is 1)
     * @param attackSpeed added to the player's attack speed (4 is a fist's): lower is slower and harder
     * @param reach       blocks of extra reach for hitting creatures
     * @param share       of the relic's damage added to each hit, and of a cast its payloads land with per hit
     * @param special     what sneak-cast does with these arms
     * @param cooldown    ticks before that move can be made again
     */
    public record Arms(double damage, double attackSpeed, double reach, double share, String special, int cooldown) {}

    public static Arms arms(Shape s) {
        return switch (s) {
            // Fast swipes that stack bleeding; sneak-cast pounces and rakes.
            case CLAWS -> new Arms(3, 0, 0, 0.25, "pounce", 60);
            // A wide sweep with every blow; sneak-cast whirls, cutting all round.
            case BLADE -> new Arms(7, -2.2, 1.0, 0.5, "whirl", 80);
            // Slow, crushing, staggering; sneak-cast slams the ground (from the air, a falling slam).
            case HAMMERFIST -> new Arms(10, -3.0, 0.5, 0.75, "slam", 100);
            // Long reach; sneak-cast lashes out, hooks a creature and reels it in (or you to a wall).
            case WHIPFIST -> new Arms(6, -2.4, 5.0, 0.4, "lash", 70);
            // Grasping; sneak-cast seizes a creature, squeezes it and hurls it.
            case TENDRILS -> new Arms(4, -2.0, 1.5, 0.35, "seize", 120);
            // The Bloom: club fists stagger and slam like a hammerfist, a touch quicker; the spore barrel bursts.
            case CLUB_FISTS -> new Arms(9, -2.8, 0.5, 0.7, "slam", 100);
            case SPORE_BARREL -> new Arms(5, -2.4, 0.5, 0.4, "barrel", 90);
            default -> new Arms(0, 0, 0, 0, "", 0);
        };
    }

    /** Sneak-cast's binding while a metamorph relic is on: the arms' move (rf72 CastBindings), above the relic's secondary. */
    public static final String MOVE_ACTION = "shape_move";
    public static final int MOVE_PRIORITY = 4;

    // --- arms moves ----------------------------------------------------------------------------------

    /** Claws: each hit adds a bleeding stack, up to this many; each stack bleeds {@link #BLEED_PER_STACK} a second. */
    public static final int BLEED_MAX = 5;
    public static final double BLEED_PER_STACK = 0.5;
    public static final int BLEED_TICKS = 100;
    /** Claws' pounce: a leap along your look of up to this many blocks, then three rakes on what you land on. */
    public static final double POUNCE_RANGE = 8;
    public static final int POUNCE_RAKES = 3;
    /** Blade: a blow also cuts whatever else is in a 120 degree arc this far in front, at this share. */
    public static final double SWEEP_RANGE = 3.4, SWEEP_SHARE = 0.6, SWEEP_COS = 0.5;
    /** Blade's whirl: everything within this many blocks, all round, for this many times your blow. */
    public static final double WHIRL_RADIUS = 4, WHIRL_DAMAGE = 1.4;
    /** Hammerfist: blows stagger (slowed this long). The slam's shockwave runs this far, at this times your blow. */
    public static final int STAGGER_TICKS = 20;
    public static final double SLAM_RADIUS = 5, SLAM_DAMAGE = 1.5;
    /** A falling slam hits harder the further you fell: up to this times, from this many blocks. */
    public static final double DIVE_MAX = 2.0, DIVE_FULL_FALL = 12;
    /** Whipfist's lash: catches what you look at within this range; with nothing to catch it bites a block and pulls you. */
    public static final double LASH_RANGE = 14;
    /** Tendrils' seize: catches within this range, holds this long (squeezing), then throws this hard. */
    public static final double SEIZE_RANGE = 4.5;
    public static final int SEIZE_HOLD = 30;
    public static final double THROW_SPEED = 1.8;

    /** Slam damage for a fall of {@code blocks}: 1 standing, rising to {@link #DIVE_MAX} by {@link #DIVE_FULL_FALL}. */
    public static double diveScale(double blocks) {
        return 1 + (DIVE_MAX - 1) * Math.max(0, Math.min(1, blocks / DIVE_FULL_FALL));
    }

    // --- hide ------------------------------------------------------------------------------------------

    /** Carapace: armour, toughness, knockback resistance, a little slower; spurs hurt what strikes you in melee. */
    public static final double CARAPACE_ARMOR = 8, CARAPACE_TOUGHNESS = 3, CARAPACE_KNOCKBACK = 0.4, CARAPACE_SPEED = -0.1;
    public static final double SPURS_FLAT = 1.5, SPURS_SHARE = 0.15;
    /** Bone shield: while you sneak, blows from within this cone in front land at this share (projectiles not at all). */
    public static final double SHIELD_COS = 0.34, SHIELD_SHARE = 0.2;
    /** A blow caught this soon after you start sneaking is parried outright and staggers whoever struck. */
    public static final int PARRY_TICKS = 8;
    /** Musclemass: harder blows, knockback resistance, higher jumps, thrown things fly further; grafts swell. */
    public static final double MUSCLE_DAMAGE = 0.35, MUSCLE_KNOCKBACK = 0.2, MUSCLE_THROW = 1.5, MUSCLE_GRAFT = 1.2;

    /** Bracket shell (the Bloom): blows from behind or above land at this share; this much slower. */
    public static final double SHELL_SHARE = 0.3, SHELL_SPEED = -0.15;
    /** A blow is "from behind" past this (the dot of your facing and the way to the attacker), "from above" this much higher. */
    public static final double SHELL_BEHIND_DOT = -0.2, SHELL_ABOVE = 2;
    /** Spore barrel: this many quills in a cone this wide (degrees) and this long, each this times your blow; puffballs. */
    public static final int BARREL_QUILLS = 6, BARREL_PUFFBALLS = 5;
    public static final double BARREL_CONE = 30, BARREL_RANGE = 16, BARREL_DAMAGE = 0.6;
    /** Bloom crown: moving creatures within this many blocks show through walls. */
    public static final double CROWN_RANGE = 32;

    /** What a blow that reached you through spurs does back: a little, plus a share of it. */
    public static double spurs(double damageTaken) {
        return SPURS_FLAT + SPURS_SHARE * damageTaken;
    }

    // --- legs (rf147) --------------------------------------------------------------------------------------

    /** Hindlegs: faster, a step up blocks, and a sprinting jump becomes a leap this far forward; falls this much safer. */
    public static final double HIND_SPEED = 0.18, HIND_STEP = 0.5, LEAP_FORWARD = 0.55, LEAP_UP = 0.08, HIND_SAFE_FALL = 4;
    /** Pillars: never moved, a little slower; a fall from this high lands as a shockwave this many times your blow per block fallen. */
    public static final double PILLAR_SPEED = -0.08, PILLAR_KNOCKBACK = 1.0, PILLAR_SLAM_FROM = 3, PILLAR_SLAM_PER_BLOCK = 0.12,
            PILLAR_SLAM_MAX = 2.2;
    /** Clingers: walk into a wall to climb it, sneak to hang on (sliding slowly); every so often they shift their grip. */
    public static final double CLIMB_SPEED = 0.2, CLING_SLIDE = -0.035, CLINGER_SPEED = 0.05;
    public static final int REGRIP_EVERY = 18;
    /** Falls land at this share of their damage for clingers (they catch the wall). */
    public static final double CLINGER_FALL = 0.5;

    /** A pillar's landing shockwave for a fall of {@code blocks}, as a multiple of a slam (0 under the threshold). */
    public static double pillarSlam(double blocks) {
        if (blocks < PILLAR_SLAM_FROM) return 0;
        return Math.min(PILLAR_SLAM_MAX, 0.6 + (blocks - PILLAR_SLAM_FROM) * PILLAR_SLAM_PER_BLOCK);
    }

    // --- weight (rf147: less floaty) ------------------------------------------------------------------------

    /** With any shape out, a fall pulls this much harder each tick (blocks a tick per tick; gravity is 0.08). */
    public static final double FALL_PULL = 0.025;
    /** Landings: slower than this (blocks a tick) aren't felt; this fast is the hardest. */
    public static final double LAND_MIN_SPEED = 0.28, LAND_FULL_SPEED = 1.3;
    /** Degrees the body leans into a sprint, into a heavy blow at most, and banks into a turn at most. */
    public static final double SPRINT_LEAN = 13, STRIKE_LEAN = 9, BANK_MAX = 11;

    /** How heavy a blow from these arms feels (0..1): how hard the camera shakes and the arm recoils. */
    public static float impact(Shape arms) {
        if (arms == null) return 0.5f;
        return switch (arms) {
            case HAMMERFIST, CLUB_FISTS -> 1f;
            case MUSCLEMASS -> 0.75f;
            case BLADE -> 0.6f;
            case WHIPFIST, TENDRILS -> 0.5f;
            default -> 0.4f;
        };
    }

    // --- senses ------------------------------------------------------------------------------------------

    /** Many eyes: living things within this many blocks show through walls. */
    public static final double SIGHT_RANGE = 24;

    // --- upkeep and biomass -------------------------------------------------------------------------------

    /** The toggle's drain is scaled by this for the shapes out: 0.85 for one, 1.45 for three. */
    public static double upkeepScale(int shapesOut) {
        return 0.55 + 0.3 * Math.max(1, shapesOut);
    }

    public static final double BIOMASS_MAX = 100;

    /** Consuming: only something at or under this share of its health (or this much health) can be devoured. */
    public static final double CONSUME_SHARE = 1 / 3.0, CONSUME_FLAT = 6;
    /** Nothing tougher than this (at full health) can be devoured at all: bosses, and the like. */
    public static final double CONSUME_MAX_HEALTH = 120;
    public static final int CONSUME_COOLDOWN = 30;

    public static boolean consumable(double health, double maxHealth) {
        return maxHealth <= CONSUME_MAX_HEALTH && (health <= maxHealth * CONSUME_SHARE || health <= CONSUME_FLAT);
    }

    /** Health back from devouring something of {@code maxHealth}. */
    public static double consumeHeal(double maxHealth) {
        return Math.min(12, 2 + maxHealth * 0.3);
    }

    /** Biomass from devouring something of {@code maxHealth}. */
    public static double consumeBiomass(double maxHealth) {
        return Math.min(60, 6 + maxHealth * 1.2);
    }

    // --- the full body (Mythic) ------------------------------------------------------------------------------

    /** Letting the whole body go costs this much Biomass, and lasts this long. */
    public static final double APEX_BIOMASS = 50;
    public static final int APEX_TICKS = 360;
    /** How tall the body stands, blocks (a Mutant is 4 to 5.6): the body is scaled to it, and you to match. */
    public static final double APEX_HEIGHT = 3.2;
    /** A body's scale is kept within this, however short or tall its parts make it. */
    public static final double APEX_SCALE_MIN = 0.75, APEX_SCALE_MAX = 1.8;

    /** How much bigger you are while you are the body (your box stands as tall as it). */
    public static double apexPlayerScale() {
        return APEX_HEIGHT / 1.8;
    }
    /** While it lasts: more armour, harder blows. */
    public static final double APEX_ARMOR = 6, APEX_DAMAGE = 0.6;
    /** When it ends, every relic you carry is put on at least this cooldown (as a domain's burnout). */
    public static final int APEX_BURNOUT = 600;
    /** The Devastator, as the body comes apart: tendrils skewer everything within this radius. */
    public static final double DEVASTATOR_RADIUS = 9;
    public static final int DEVASTATOR_TENDRILS = 18;

    /** The Devastator's damage for a relic of {@code relicDamage}. */
    public static double devastatorDamage(double relicDamage) {
        return 10 + 2.5 * relicDamage;
    }

    // --- looks ------------------------------------------------------------------------------------------------

    /** Ticks a graft takes to knit (or unknit). */
    public static final int KNIT_TICKS = 12;
}
