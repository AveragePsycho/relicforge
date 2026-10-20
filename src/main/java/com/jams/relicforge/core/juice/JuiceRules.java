package com.jams.relicforge.core.juice;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.relic.Rarity;

/**
 * The juice pass (rf442): how hard each moment of using a relic or an artifact hits back. Pure numbers, so the feel can be
 * tuned (and tested) without the game: how heavy a blow reads, how long it hangs, how a cast kicks, which sting a drop
 * or a pickup plays, when an artifact warns that it's wearing thin. client.juice draws and plays what these say.
 */
public final class JuiceRules {
    private JuiceRules() {}

    // --- blows ------------------------------------------------------------------------------------------------------

    /** How a blow was dealt, for its weight and whether it can hang. */
    public enum Blow { RELIC, MELEE, RANGED, OVER_TIME }

    /**
     * How heavy a blow reads, 0..1: its share of the target's health, a crit and a heavy weapon add weight, a weak swing
     * (attack not recharged) takes it away. Damage over time is always 0 (it ticks quietly).
     */
    public static double weight(Blow blow, double damage, double targetMax, ArtifactKind weapon, float attackStrength, boolean crit,
                                double castIntensity) {
        if (blow == Blow.OVER_TIME || damage <= 0) return 0;
        double share = damage / Math.max(1, targetMax);
        double w = 0.12 + Math.min(0.55, share * 1.6);
        if (crit) w += 0.18;
        if (blow == Blow.MELEE) {
            w += heft(weapon);
            w *= 0.35 + 0.65 * clamp(attackStrength, 0, 1);
        } else if (blow == Blow.RELIC) {
            w += 0.18 * clamp(castIntensity - 1, 0, 1);   // an overcharged release lands harder
        } else {
            w *= 0.8;
        }
        return clamp(w, 0, 1);
    }

    /** How much a weapon's own weight adds to its blows: hammers and greatswords land, daggers flick. */
    public static double heft(ArtifactKind weapon) {
        if (weapon == null) return 0;
        return switch (weapon) {
            case HAMMER, MACE, GREATSWORD, BATTLEAXE -> 0.22;
            case SCYTHE, POLEARM, SPEAR, STAFF, PICKAXE, HATCHET -> 0.1;
            case DAGGER, RAPIER, CLAWS -> -0.06;
            default -> 0.04;
        };
    }

    /** The heaviest blows hang for a moment (the target holds still, the camera jolts): none under {@link #STOP_FROM}. */
    public static final double STOP_FROM = 0.3;

    /** Milliseconds a blow of {@code weight} hangs; ranged blows never do (the caster isn't there to feel it). */
    public static int hitStopMillis(Blow blow, double weight) {
        if (blow == Blow.RANGED || blow == Blow.OVER_TIME || weight < STOP_FROM) return 0;
        return (int) Math.round(Math.min(110, 35 + 90 * (weight - STOP_FROM) / (1 - STOP_FROM)));
    }

    /** The hit's pitch: a light blow a touch higher, a heavy one lower; kept low so it thwacks rather than ticks. */
    public static float hitPitch(double weight) {
        return (float) clamp(1.08 - 0.3 * weight, 0.78, 1.08);
    }

    /** Whether a blow is heavy enough for the crunch under the tick. */
    public static boolean heavy(double weight) {
        return weight >= 0.55;
    }

    // --- casts ------------------------------------------------------------------------------------------------------

    /**
     * The camera's kick as a cast leaves the hand, in degrees: a Common bolt nudges, a Mythic or an overcharged release
     * snaps the view up. It eases back by itself and never moves where you aim.
     */
    public static float castKick(Rarity rarity, double intensity) {
        double k = 0.6 + 0.25 * rarity.ordinal() + 1.6 * clamp(intensity - 1, 0, 1);
        return (float) Math.min(3.2, k);
    }

    /** A brief widening of the view for the biggest casts (a fraction of the field of view), 0 for most. */
    public static float castFovPunch(Rarity rarity, double intensity) {
        double p = (rarity.atLeast(Rarity.FABLED) ? 0.015 : 0) + 0.035 * clamp(intensity - 1.2, 0, 0.8) / 0.8;
        return (float) p;
    }

    /** A cooldown this long (ticks) or longer pings when it comes back; shorter ones would chatter. */
    public static final int READY_PING_FROM = 30;

    public static boolean pingsReady(int cooldownTicks) {
        return cooldownTicks >= READY_PING_FROM;
    }

    /** Why a press did nothing, so the HUD can point at the cause (the bar that's short, the slot that's cooling). */
    public enum Refusal { COOLDOWN, MANA, STAMINA, HEALTH, OTHER }

    /** Fewest milliseconds between two refusal thunks (holding a key on a cooling relic shouldn't drum). */
    public static final int REFUSE_GAP_MS = 220;

    // --- loot -------------------------------------------------------------------------------------------------------

    /** How tall a dropped item's beam stands, in blocks: none below Rare. */
    public static float beamHeight(Rarity rarity) {
        return switch (rarity) {
            case COMMON, UNCOMMON -> 0;
            case RARE -> 2.2f;
            case FABLED -> 4f;
            case MYTHIC -> 7f;
        };
    }

    /** Sparks a dropped item gives off each second (Uncommon and up). */
    public static int dropSparks(Rarity rarity) {
        return rarity.ordinal() * 2;
    }

    /** The sting a drop plays as it lands (juice sound name), or null below Rare. */
    public static String landSound(Rarity rarity) {
        return switch (rarity) {
            case COMMON, UNCOMMON -> null;
            case RARE -> "drop_rare";
            case FABLED -> "drop_fabled";
            case MYTHIC -> "drop_mythic";
        };
    }

    /** The arpeggio picking one up plays (juice sound name), or null for Common. */
    public static String pickupSound(Rarity rarity) {
        return rarity == Rarity.COMMON ? null : "pickup_" + rarity.id();
    }

    // --- artifacts --------------------------------------------------------------------------------------------------

    /** Durability left (a share of the whole) at which a piece first warns, then warns again. */
    public static final double WORN = 0.1, WORN_OUT = 0.03;

    /** How worn a piece is: 0 fine, 1 worn ({@link #WORN} or less left), 2 nearly broken ({@link #WORN_OUT}). */
    public static int wear(int damage, int max) {
        if (max <= 0) return 0;
        double left = (max - damage) / (double) max;
        return left <= WORN_OUT ? 2 : left <= WORN ? 1 : 0;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
