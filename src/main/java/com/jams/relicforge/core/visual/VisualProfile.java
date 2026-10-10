package com.jams.relicforge.core.visual;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * How a relic looks, rolled deterministically from its seed and shaped by its elements,
 * delivery and rarity. Client and server compute the same profile from the same inputs, so
 * visual events only need to carry the relic's identity, not its look.
 *
 * @param primary   main colour (0xRRGGBB)
 * @param secondary second colour: the second element's, or a hue-shifted primary
 * @param highlight bright core colour
 * @param motion    how particles move
 * @param scale     base particle size
 * @param lifetime  base particle lifetime in ticks
 * @param spin      particle spin speed (signed)
 * @param density   particle count multiplier, driven by rarity
 * @param sparkle   0..1, how much glittering accent is mixed in
 * @param glow      0..1, peak opacity
 */
public record VisualProfile(int primary, int secondary, int highlight, Motion motion, float scale, int lifetime,
                            float spin, float density, float sparkle, float glow) {

    public enum Motion {
        /** Motes circle and corkscrew (psychic, void). */
        SWIRL,
        /** Particles bloom and shrink sharply (force). */
        PULSE,
        /** Particles float upward like heat or smoke (fire). */
        DRIFT,
        /** Sharp sparks and shards (ice, earth, lightning). */
        FRACTURE,
        /** Heavy droplets that fall (water, corrosive, blood). */
        DRIP,
        /** Everything rushes forward along the cast direction (water, fire). */
        SURGE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final Map<String, Integer> ELEMENT_COLORS = Map.ofEntries(
            Map.entry("water", 0x3FA9F5),
            Map.entry("fire", 0xFF6A2B),
            Map.entry("ice", 0xBDEBFF),
            Map.entry("earth", 0xA07A4A),
            Map.entry("corrosive", 0x9BE33A),
            Map.entry("force", 0xE8E8E8),
            Map.entry("psychic", 0xC77DFF),
            Map.entry("lightning", 0xFFE44D),
            Map.entry("blood", 0xB3122E),
            Map.entry("void", 0x5B4A8A),
            Map.entry("spatial", 0x7FE0D0),
            Map.entry("necrotic", 0x9CAF88),
            Map.entry("verdant", 0x5DBB3F));

    /**
     * Particle count multiplier per rarity tier (Common..Mythic). Every recipe multiplies its
     * particle counts by this, so rarer relics are visibly heavier. Players can scale it further
     * with the client "vfxDensity" setting and the vanilla Particles option.
     */
    public static final float[] DENSITY_BY_RARITY = {1.8f, 2.3f, 2.9f, 3.6f, 4.5f};

    /** An element's colour: its datapack block's, else the built-in element it's like (rf206). */
    public static int elementColor(String element) {
        return com.jams.relicforge.core.element.ElementBook.color(element);
    }

    public static VisualProfile of(long seed, List<String> elements, String delivery, int rarityTier) {
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, Seeds.ofString("visual")));
        String first = elements.isEmpty() ? "" : elements.get(0);

        float[] hsv = ColorMath.toHsv(elementColor(first));
        int primary = ColorMath.fromHsv(hsv[0] + (float) rng.nextDouble(-0.04, 0.04),
                hsv[1] * (float) rng.nextDouble(0.85, 1.1), Math.max(0.55f, hsv[2] * (float) rng.nextDouble(0.9, 1.1)));
        int secondary;
        if (elements.size() > 1) {
            secondary = elementColor(elements.get(1));
        } else {
            float shift = (float) (rng.chance(0.5) ? rng.nextDouble(0.06, 0.14) : -rng.nextDouble(0.06, 0.14));
            secondary = ColorMath.fromHsv(hsv[0] + shift, hsv[1] * 0.9f, Math.min(1f, hsv[2] * 1.1f));
        }
        int highlight = ColorMath.mix(primary, 0xFFFFFF, (float) rng.nextDouble(0.45, 0.7));

        String like = com.jams.relicforge.core.element.ElementBook.base(first);
        Motion motion = rng.pickWeighted(List.of(Motion.values()), m -> weight(m, like, delivery));
        float scale = (float) (0.16 + 0.03 * rarityTier + rng.nextDouble(-0.03, 0.04));
        int lifetime = 12 + rng.nextInt(0, 10) + rarityTier * 2;
        float spin = (float) (rng.nextDouble(0.05, 0.35) * (rng.chance(0.5) ? 1 : -1));
        float density = (float) (DENSITY_BY_RARITY[Math.max(0, Math.min(4, rarityTier))] * rng.nextDouble(0.9, 1.15));
        float sparkle = (float) Math.min(1.0, baseSparkle(like) + rng.nextDouble(0, 0.3) + 0.08 * rarityTier);
        float glow = (float) Math.min(1.0, 0.6 + 0.08 * rarityTier + rng.nextDouble(0, 0.15));
        return new VisualProfile(primary, secondary, highlight, motion, scale, lifetime, spin, density, sparkle, glow);
    }

    private static int weight(Motion m, String element, String delivery) {
        int w = 1;
        switch (element) {
            case "psychic", "void", "spatial" -> { if (m == Motion.SWIRL) w += 6; }
            case "necrotic" -> { if (m == Motion.DRIFT) w += 4; if (m == Motion.DRIP) w += 3; }
            case "verdant" -> { if (m == Motion.DRIFT) w += 5; if (m == Motion.SURGE) w += 2; }
            case "force" -> { if (m == Motion.PULSE) w += 6; }
            case "fire" -> { if (m == Motion.DRIFT) w += 4; if (m == Motion.SURGE) w += 3; }
            case "ice", "earth", "lightning" -> { if (m == Motion.FRACTURE) w += 6; }
            case "water" -> { if (m == Motion.SURGE) w += 4; if (m == Motion.DRIP) w += 3; }
            case "corrosive", "blood" -> { if (m == Motion.DRIP) w += 6; }
            default -> {}
        }
        if (delivery.equals("beam") && m == Motion.SURGE) w += 2;
        if (delivery.equals("orbiting_constructs") && m == Motion.SWIRL) w += 2;
        return w;
    }

    private static double baseSparkle(String element) {
        return switch (element) {
            case "ice", "lightning", "psychic" -> 0.5;
            case "void", "force", "spatial" -> 0.3;
            default -> 0.15;
        };
    }
}
