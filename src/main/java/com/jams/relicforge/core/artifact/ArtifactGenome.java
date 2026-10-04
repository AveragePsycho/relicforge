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
 */
public record ArtifactGenome(long seed, Rarity rarity, Quality quality, ArtifactKind kind, String base, String material,
                             String element, List<Double> baseRolls, List<Double> materialRolls, List<Affix> affixes, String name) {
    public ArtifactGenome {
        Objects.requireNonNull(rarity);
        Objects.requireNonNull(quality);
        Objects.requireNonNull(kind);
        element = Objects.requireNonNullElse(element, "");
        baseRolls = List.copyOf(baseRolls);
        materialRolls = List.copyOf(materialRolls);
        affixes = List.copyOf(affixes);
        name = Objects.requireNonNullElse(name, "");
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
        return new ArtifactGenome(seed, rarity, q, kind, base, material, element, baseRolls, materialRolls, affixes, name);
    }

    static double roll(List<Double> rolls, int i) {
        return i < rolls.size() ? rolls.get(i) : 0.5;
    }
}
