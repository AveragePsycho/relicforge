package com.jams.relicforge.core.visual;

/**
 * How big a beam looks for how hard it hits (rf476, the beam pass). Channelled beams are drawn as one held beam that
 * follows the caster's aim between pulses (client.vfx.HeldBeams) instead of a fresh flicker every pulse; hitscan rays
 * and other one-off beams use the same scale so a heavy shot reads heavier than a light one.
 *
 * <p>"Power" is damage per second for a channel and damage per hit for a one-off, before armour. A Rare relic's base
 * (40) is the reference: a Common beam is a thin stream, a levelled Mythic one a pillar of light.
 */
public final class BeamLook {
    private BeamLook() {}

    /** The power the scale is drawn around (a Rare relic's base damage). */
    public static final double REFERENCE = 40;
    /** Held beams' packed power is capped here (it only has to tell big from bigger). */
    public static final int MAX_POWER = 9999;

    /** Style bits sent with a held beam. */
    public static final int SEARING = 1, DETACHED = 2;
    /** P7b: the Parkade's Sodium Lamp (orange, from a lamp over the head) and the Hotel's Peephole (a thin lens-white thread). */
    public static final int SODIUM = 4, PEEPHOLE = 8;
    /** Held beams one cast can draw at once (its first target and the extra ones). */
    public static final int MAX_INDEX = 7;

    /** Ticks a held beam stays up after its last pulse before it starts to go out (pulses come every 5). */
    public static final int HOLD_TICKS = 7;
    /** Ticks it takes to go out once it stops being renewed, and to flare up when it starts. */
    public static final int FADE_TICKS = 5, IGNITE_TICKS = 4;

    /** How much wider a beam-shaped ray (Kind.BEAM) is drawn than a plain hitscan line of the same power. */
    public static final float BEAM_RAY = 1.6f;
    /** The least a beam reaches out from its line to hit, in blocks: the old fixed pad, so no beam got narrower. */
    public static final double HIT_PAD = 0.3;

    /** {@code power} as a multiple of {@link #REFERENCE}. */
    public static double scale(double power) {
        return Math.max(0, power) / REFERENCE;
    }

    /** A held beam's body width in blocks: grows with the root of its power, from a thin stream to a pillar. */
    public static float width(double power) {
        return (float) clamp(0.22 + 0.5 * Math.sqrt(scale(power)), 0.3, 2.0);
    }

    /** A one-off ray's width: thinner than a held beam of the same power, it only flashes. */
    public static float rayWidth(double power) {
        return (float) clamp(0.1 + 0.2 * Math.sqrt(scale(power)), 0.12, 0.9);
    }

    /**
     * How far from its line a held beam hits (rf518): half its coloured body (HeldBeams draws it 1.4 times
     * {@link #width} across), so what the beam visibly touches is what it hits.
     */
    public static double heldReach(double power) {
        return Math.max(HIT_PAD, width(power) * 0.7);
    }

    /**
     * How far from its line a one-off ray hits (rf518): half its coloured band (WorldFx.Beam draws it 1.9 times the
     * ray's width across), {@code beam} for a beam-shaped ray drawn {@link #BEAM_RAY} times wider.
     */
    public static double rayReach(double power, boolean beam) {
        return Math.max(HIT_PAD, rayWidth(power) * (beam ? BEAM_RAY : 1) * 0.95);
    }

    /**
     * How hard the caster's view rumbles while they channel (0 to 0.35, fed to client ScreenFx.shake every few ticks).
     * Only particularly strong beams shake at all: nothing below 1.5 times the reference.
     */
    public static float channelShake(double power) {
        return (float) clamp((scale(power) - 1.5) * 0.08, 0, 0.35);
    }

    /** The kick of a one-off heavy ray at the muzzle (0 for anything under twice the reference). */
    public static float rayKick(double power) {
        return (float) clamp((scale(power) - 2) * 0.05, 0, 0.3);
    }

    /** Square frames running down a held beam (the blocky "pressure rings"): none for weak beams, up to six. */
    public static int frames(double power) {
        double s = scale(power);
        if (s < 1) return 0;
        return (int) Math.min(6, Math.floor(1 + (s - 1) * 1.5));
    }

    /** A channel's power from its cast numbers: {@code damage} per second, the pulse's intensity and length. */
    public static double channelPower(double damage, double intensity, int pulseTicks) {
        if (pulseTicks <= 0) return damage * intensity;
        return damage * intensity * 20.0 / pulseTicks;
    }

    /** A held beam's power, index and style packed into a packet's radius (exact in a float). */
    public static float pack(double power, int index, int style) {
        int p = (int) Math.min(MAX_POWER, Math.max(0, Math.round(power)));
        int i = Math.max(0, Math.min(MAX_INDEX, index));
        return p * 128 + i * 16 + (style & 15);
    }

    public static int power(float packed) {
        return (int) packed / 128;
    }

    public static int index(float packed) {
        return ((int) packed / 16) & 7;
    }

    public static int style(float packed) {
        return (int) packed & 15;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
