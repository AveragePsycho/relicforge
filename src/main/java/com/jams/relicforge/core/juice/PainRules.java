package com.jams.relicforge.core.juice;

/**
 * Pain (2026-10-29): what being hurt by relic damage feels like, in place of vanilla's hurt shove, camera tilt and red flash.
 * Juice is what the attacker feels; Pain is what the one hurt feels. Everything is sized by the share of maximum health a
 * hit took, so a beam's tick or a burn barely registers and a heavy blow lands. Pure numbers; server pain.Pain decides when,
 * client.juice.PainClient draws and plays it.
 */
public final class PainRules {
    private PainRules() {}

    /** How the hurt came. */
    public enum Kind {
        /** A blow: a payload, a burst, a beam's pulse. */
        HIT,
        /** Damage over time (dealt inside juice.Juice.quietly): stacks bleeding, a burn. */
        TICK,
        /** Health the player chose to pay for a cast (blood costs, Hemomancy). */
        SPEND;

        public static Kind of(int ordinal) {
            Kind[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : HIT;
        }
    }

    // --- the shove (server) -------------------------------------------------------------------------------------------

    /** Single relic blows taking at least this share of maximum health still shove; all others don't move you at all. */
    public static final double SHOVE_FROM = 0.15;

    /**
     * The knockback strength a relic blow keeps (vanilla's hurt shove is 0.4): 0 for ticks, spends and anything under
     * {@link #SHOVE_FROM}, then 0.25 rising to 0.6 for a blow that took half your health or more.
     */
    public static float shove(Kind kind, double share) {
        if (kind != Kind.HIT || share < SHOVE_FROM) return 0;
        return (float) (0.25 + 0.35 * clamp((share - SHOVE_FROM) / (0.5 - SHOVE_FROM), 0, 1));
    }

    // --- the camera kick (client) -------------------------------------------------------------------------------------

    /** Blows under this share of health don't move the camera at all. */
    public static final double KICK_FROM = 0.03;

    /** How hard a blow kicks the view (ScreenFx.shake intensity): 0 for ticks, spends and light blows, at most 0.7. */
    public static float kick(Kind kind, double share) {
        if (kind != Kind.HIT || share < KICK_FROM) return 0;
        return (float) Math.min(0.7, 0.12 + share * 1.6);
    }

    /** How long the kick lasts, in ticks. */
    public static int kickTicks(double share) {
        return 3 + (int) Math.round(Math.min(7, share * 20));
    }

    /** The most kick that may land in any one second, so stacked beams and bursts can't rattle the view. */
    public static final float KICK_BUDGET = 0.8f;

    /**
     * Kick budget left: refills fully over one second (20 ticks). Kept as the amount spent and when, so client and tests
     * share one rule.
     */
    public static final class Budget {
        private float spent;
        private long at;

        /** Grants up to {@code want} of the budget at game time {@code now}; returns what was granted. */
        public float take(float want, long now) {
            float back = Math.max(0, now - at) * (KICK_BUDGET / 20f);
            spent = Math.max(0, spent - back);
            at = now;
            float granted = Math.max(0, Math.min(want, KICK_BUDGET - spent));
            spent += granted;
            return granted;
        }
    }

    // --- the edge glow (client) ---------------------------------------------------------------------------------------

    /** How strongly the screen's edge glows from one blow (0..0.75): a faint line for a pulse, a band for a big hit. */
    public static float glow(Kind kind, double share) {
        if (kind == Kind.SPEND || share <= 0) return 0;
        double g = 0.12 + share * 3.0;
        if (kind == Kind.TICK) g *= 0.5;
        return (float) Math.min(0.75, g);
    }

    /** Ticks a blow's glow takes to fade. */
    public static final int GLOW_TICKS = 14;

    /** What one damage tick adds to the steady all-round glow of sustained damage (capped at {@link #SUSTAIN_MAX}). */
    public static float sustain(double share) {
        return (float) Math.min(SUSTAIN_MAX, 0.08 + share * 2.0);
    }

    public static final float SUSTAIN_MAX = 0.45f;
    /** The steady glow holds this long after the last tick, then fades over as long again. */
    public static final int SUSTAIN_HOLD = 20;

    /**
     * Which screen edge a hit from {@code fromYaw} (world yaw, degrees, of the line from you to the hit's source) lights,
     * for a view facing {@code viewYaw}: 0 ahead (top), 1 right, 2 behind (bottom), 3 left. NaN (no source) gives -1:
     * every edge.
     */
    public static int edge(float fromYaw, float viewYaw) {
        if (Float.isNaN(fromYaw)) return -1;
        float rel = wrap(fromYaw - viewYaw);
        if (rel >= -45 && rel < 45) return 0;
        if (rel >= 45 && rel < 135) return 1;
        if (rel >= -135 && rel < -45) return 3;
        return 2;
    }

    /** Minecraft yaw (degrees, 0 = +z, 90 = -x) of the direction (dx, dz). */
    public static float yaw(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    // --- onlookers and sounds -----------------------------------------------------------------------------------------

    /** A creature struck by relic damage flashes red, and makes its hurt sound, at most once in this many ticks. */
    public static final int FLASH_EVERY = 10;

    /** Whether a flash or hurt sound may play at {@code now}, the last having played at {@code last} (-1 for never). */
    public static boolean mayRepeat(long last, long now) {
        return last < 0 || now - last >= FLASH_EVERY || now < last;
    }

    // --- spending health ----------------------------------------------------------------------------------------------

    /** The heartbeat's volume for a spend of {@code share} of your health (0.45 to 1). */
    public static float heartbeat(double share) {
        return (float) (0.45 + 0.55 * clamp(share / 0.25, 0, 1));
    }

    /** Ticks the health plaque pulses after a spend. */
    public static final int PLAQUE_TICKS = 16;

    // --- colour -------------------------------------------------------------------------------------------------------

    /** The glow's colour for a relic damage type (its id path, as in data/relicforge/damage_type), a dark red for others. */
    public static int colour(String damageType) {
        return switch (damageType == null ? "" : damageType) {
            case "scalding", "steam" -> 0xFF6A2B;
            case "cold" -> 0xBDEBFF;
            case "piercing" -> 0xA07A4A;
            case "corrosive", "chemical_burn" -> 0x9BE33A;
            case "kinetic", "gale" -> 0xE8E8E8;
            case "psychic" -> 0xC77DFF;
            case "shock" -> 0xFFE44D;
            case "void", "umbral" -> 0x5B4A8A;
            case "spatial" -> 0x7FE0D0;
            case "necrotic" -> 0x9CAF88;
            case "verdant" -> 0x5DBB3F;
            case "slashing", "rending" -> 0xD0D4DA;
            case "radiant" -> 0xFFF3B0;
            case "sonic" -> 0xA8C8FF;
            default -> 0xB3122E;
        };
    }

    /**
     * The colour a creature's model is multiplied by while it flashes from relic damage (in place of vanilla's red), as
     * {r, g, b} in 0..1. The element's colour is brightened to full and its hue pushed, then mixed in at
     * {@link #TINT_MIX}; colours with next to no hue (force's white, steel) flash a dull grey instead of not at all.
     */
    public static float[] tint(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        if (max <= 0 || (max - min) / max < 0.15f) return new float[]{GREY_FLASH, GREY_FLASH, GREY_FLASH};
        float[] c = {r / max, g / max, b / max};
        float lum = 0.3f * c[0] + 0.59f * c[1] + 0.11f * c[2];
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            float pushed = (float) clamp(lum + (c[i] - lum) * 2.2, 0, 1);
            out[i] = 1 - TINT_MIX * (1 - pushed);
        }
        return out;
    }

    /** How far a flash pulls the model's colour toward its element (vanilla's red overlay is about 0.3 of pure red). */
    public static final float TINT_MIX = 0.6f;
    /** What a hueless element's flash multiplies by. */
    public static final float GREY_FLASH = 0.62f;

    private static float wrap(float deg) {
        float d = deg % 360f;
        if (d >= 180) d -= 360;
        if (d < -180) d += 360;
        return d;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
