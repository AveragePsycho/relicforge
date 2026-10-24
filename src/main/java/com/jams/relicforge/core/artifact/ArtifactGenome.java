package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Objects;

/**
 * Everything that makes one artifact what it is, by id: the numbers come from the pool
 * ({@link ArtifactProfile}), so a datapack that retunes an affix retunes every piece that carries it.
 * Rolls are where in each stat line's range this piece landed (0..1), kept in line order; a line
 * with no roll (the pack added one) sits mid-range.
 *
 * @param element the piece's element (from an elemental material), or ""
 * @param sigils  the sigil stones set in it (rf270, {@link Sigils}), oldest first
 * @param alloy   what else went into it besides {@code material}, its base metal (rf490); {@link Alloy#NONE} for a piece
 *                of one material
 */
public record ArtifactGenome(long seed, Rarity rarity, Quality quality, ArtifactKind kind, String base, String material,
                             String element, List<Double> baseRolls, List<Double> materialRolls, List<Affix> affixes, String name,
                             List<SigilGenome> sigils, Alloy alloy) {
    public ArtifactGenome {
        Objects.requireNonNull(rarity);
        Objects.requireNonNull(quality);
        Objects.requireNonNull(kind);
        element = Objects.requireNonNullElse(element, "");
        baseRolls = List.copyOf(baseRolls);
        materialRolls = List.copyOf(materialRolls);
        affixes = List.copyOf(affixes);
        name = Objects.requireNonNullElse(name, "");
        sigils = sigils == null ? List.of() : List.copyOf(sigils);
        alloy = alloy == null ? Alloy.NONE : alloy;
    }

    /** A piece of one material. */
    public ArtifactGenome(long seed, Rarity rarity, Quality quality, ArtifactKind kind, String base, String material,
                          String element, List<Double> baseRolls, List<Double> materialRolls, List<Affix> affixes, String name,
                          List<SigilGenome> sigils) {
        this(seed, rarity, quality, kind, base, material, element, baseRolls, materialRolls, affixes, name, sigils, Alloy.NONE);
    }

    /** A piece of one material with no sigil stones set in it. */
    public ArtifactGenome(long seed, Rarity rarity, Quality quality, ArtifactKind kind, String base, String material,
                          String element, List<Double> baseRolls, List<Double> materialRolls, List<Affix> affixes, String name) {
        this(seed, rarity, quality, kind, base, material, element, baseRolls, materialRolls, affixes, name, List.of(), Alloy.NONE);
    }

    /**
     * An alloy (rf490): the materials melted in besides the base metal, and the named alloy the mix made ("" for a plain
     * mix, which only blends leanings).
     */
    public record Alloy(String named, List<Part> parts) {
        public static final Alloy NONE = new Alloy("", List.of());

        public Alloy {
            named = Objects.requireNonNullElse(named, "");
            parts = parts == null ? List.of() : List.copyOf(parts);
        }

        public boolean isEmpty() {
            return parts.isEmpty();
        }

        /** The base metal's share of the clutch: what the other parts leave. */
        public double baseShare() {
            double s = 1;
            for (Part p : parts) s -= p.share();
            return Math.max(0, s);
        }
    }

    /**
     * A material melted into an alloy besides its base metal.
     *
     * @param share   its share of the clutch, 0..1
     * @param element the element "{element}" means on its lines (an elemental material's), or ""
     * @param rolls   where each of its leaning lines landed
     * @param melt    how well it melted at the furnace, 0..1; under {@link Alloying#INCLUSION} it went in as inclusions
     */
    public record Part(String material, double share, String element, List<Double> rolls, double melt) {
        public Part {
            element = Objects.requireNonNullElse(element, "");
            rolls = List.copyOf(rolls);
        }

        public boolean inclusion() {
            return melt < Alloying.INCLUSION;
        }
    }

    /**
     * One rolled affix.
     *
     * @param element the element "{element}" means for it: the piece's, or one it rolled itself
     */
    public record Affix(String id, String element, List<Double> rolls) {
        public Affix {
            element = Objects.requireNonNullElse(element, "");
            rolls = List.copyOf(rolls);
        }
    }

    public ArtifactCategory category() {
        return kind.category;
    }

    public ArtifactGenome withQuality(Quality q) {
        return new ArtifactGenome(seed, rarity, q, kind, base, material, element, baseRolls, materialRolls, affixes, name, sigils, alloy);
    }

    /** The same piece with these sigil stones set in it (rf270). */
    public ArtifactGenome withSigils(List<SigilGenome> set) {
        return new ArtifactGenome(seed, rarity, quality, kind, base, material, element, baseRolls, materialRolls, affixes, name, set, alloy);
    }

    /** The same piece with these affixes (rf490: every rebuild keeps the alloy and the sigils). */
    public ArtifactGenome withAffixes(List<Affix> set) {
        return new ArtifactGenome(seed, rarity, quality, kind, base, material, element, baseRolls, materialRolls, set, name, sigils, alloy);
    }

    /** The same piece with this element. */
    public ArtifactGenome withElement(String e) {
        return new ArtifactGenome(seed, rarity, quality, kind, base, material, e, baseRolls, materialRolls, affixes, name, sigils, alloy);
    }

    /** The same piece under this name. */
    public ArtifactGenome withName(String n) {
        return new ArtifactGenome(seed, rarity, quality, kind, base, material, element, baseRolls, materialRolls, affixes, n, sigils, alloy);
    }

    /** The same piece at another rank (the Apotheosis Engine, fabled-mythic/apotheosis-engine). */
    public ArtifactGenome withRarity(Rarity r) {
        return new ArtifactGenome(seed, r, quality, kind, base, material, element, baseRolls, materialRolls, affixes, name, sigils, alloy);
    }

    /** The same piece as this alloy. */
    public ArtifactGenome withAlloy(Alloy a) {
        return new ArtifactGenome(seed, rarity, quality, kind, base, material, element, baseRolls, materialRolls, affixes, name, sigils, a);
    }

    static double roll(List<Double> rolls, int i) {
        return i < rolls.size() ? rolls.get(i) : 0.5;
    }
}
