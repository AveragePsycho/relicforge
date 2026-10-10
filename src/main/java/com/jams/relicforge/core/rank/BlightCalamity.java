package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Blight (rf126, idea M7): the relic's element spreads over the ground like a living thing. From where you
 * aim, a front creeps out a few blocks a tick, turning the surface into the element's stuff (ice over water
 * and grass, moss and roots, scorched magma, bleached and eaten-away ground, ...); you steer it by looking,
 * since the front grows fastest the way you face. Anything standing on it is gnawed by the relic's payloads.
 * When it ends the ground goes back, unless the relic keeps its terrain. Parameters: seconds, spread (cells a
 * tick), reach (blocks from where it starts), bite (share of a hit, each second), range, burnout.
 */
public final class BlightCalamity implements CalamityKind {
    public static final String ID = "blight";

    private static final Map<String, Integer> LEAN = Map.of("corrosive", 4, "verdant", 4, "ice", 3, "necrotic", 3, "blood", 2, "fire", 1);

    /** What each element turns the ground into (a block id) and what it does there. */
    public enum Kind {
        /** Covers the surface with its block. */
        COVER,
        /** Eats the surface away (takes the block; it grows back). */
        EAT,
        /** Covers it, and freezes water it meets. */
        FREEZE
    }

    public record Spread(String block, Kind kind) {}

    /** The blight of a relic's lead element. Every element has one; anything else spreads as plain stone. */
    public static Spread spread(String element) {
        return switch (ElementBook.base(element)) {
            case "corrosive" -> new Spread("minecraft:air", Kind.EAT);
            case "ice" -> new Spread("minecraft:packed_ice", Kind.FREEZE);
            case "verdant" -> new Spread("minecraft:moss_block", Kind.COVER);
            case "fire" -> new Spread("minecraft:magma_block", Kind.COVER);
            case "earth" -> new Spread("minecraft:cobbled_deepslate", Kind.COVER);
            case "necrotic" -> new Spread("minecraft:soul_soil", Kind.COVER);
            case "blood" -> new Spread("minecraft:crimson_nylium", Kind.COVER);
            case "void" -> new Spread("minecraft:blackstone", Kind.COVER);
            case "water" -> new Spread("minecraft:mud", Kind.COVER);
            case "lightning" -> new Spread("minecraft:oxidized_cut_copper", Kind.COVER);
            case "psychic" -> new Spread("minecraft:amethyst_block", Kind.COVER);
            case "spatial" -> new Spread("minecraft:end_stone", Kind.COVER);
            case "force" -> new Spread("minecraft:cracked_stone_bricks", Kind.COVER);
            default -> new Spread("minecraft:stone", Kind.COVER);
        };
    }

    /**
     * How strongly the front grows from a cell toward a neighbour {@code (dx, dz)} when the caster faces
     * {@code (lookX, lookZ)} (normalised or zero): 1 for any way at all, up to 4 straight ahead, so it creeps
     * everywhere but races the way you look.
     */
    public static double steer(int dx, int dz, double lookX, double lookZ) {
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len == 0) return 1;
        double dot = (dx * lookX + dz * lookZ) / len;
        return 1 + 3 * Math.max(0, dot);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int weight(List<String> elements) {
        return 2 + Calamities.lean(elements, LEAN);
    }

    @Override
    public Rite compose(SeededRandom rng, List<String> elements) {
        int seconds = 18 + 2 * rng.fork("seconds").nextInt(0, 2);                          // 18 to 22
        int spread = 6 + rng.fork("spread").nextInt(0, 3);                                  // 6 to 9 cells a tick
        int reach = 24 + 4 * rng.fork("reach").nextInt(0, 2);                               // 24 to 32
        double bite = CalamityKind.round(0.3 + 0.1 * rng.fork("bite").nextInt(0, 2));       // 0.3 to 0.5 a second
        int burnout = 50 + 5 * rng.fork("burnout").nextInt(0, 2);
        return Rite.of(ID, UNLEASH, "seconds", seconds, "spread", spread, "reach", reach, "bite", bite, "range", 32, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".spread", c.integer("range", 32), c.integer("seconds", 18), c.integer("reach", 24)),
                CalamityKind.line(ID + ".steer"),
                CalamityKind.line(ID + ".bite", String.format(Locale.ROOT, "%.0f", c.num("bite", 0.3) * refDamage)),
                CalamityKind.line("burnout", c.integer("burnout", 50)));
    }

    private static final List<String> NAMES = List.of("the Creeping Rot", "the Spreading Stain", "the Living Ground", "the Bloom",
            "the Tide That Walks");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
