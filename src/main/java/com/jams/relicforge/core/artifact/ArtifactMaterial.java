package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a piece is made of: iron, diamond, a relic shard, a Facsimile's plate. It scales the base's
 * numbers ({@link #numbers}: "power" for damage, armour and the material's own stat leanings,
 * "durability" for armour and "tool_durability" for weapons and tools against iron,
 * "toughness", "knockback" for armour, "mining_speed", "tier" for what it can mine), leans the
 * piece's stats ({@link #leanings}), may carry an element, names the set its pieces belong to,
 * and is what an anvil repairs it with. File: {@code relicforge/artifact/material/<id>.json}.
 *
 * @param categories which kinds of artifact can be made of it
 * @param sources    where it turns up: "bearer", "facsimile", "mutant" (drops; the forge takes anything)
 * @param elements   elements a piece of it may carry; "*" for any; empty for none
 * @param set        the set its pieces belong to ("" for none); an elemental material's set is per element
 * @param repair     the item id an anvil repairs it with
 * @param tint       its colour (0xRRGGBB); elemental materials take their element's colour instead
 * @param property   its signature effect (rf490), carried by a piece made of it alone; {@link ArtifactProperty#NONE} for none.
 *                   A "melt" number (0..1) sets where it melts at the furnace in an alloy ({@link Alloying#meltPoint})
 */
public record ArtifactMaterial(String id, int weight, Rarity minRarity, Map<String, Double> numbers, List<StatLine> leanings,
                               Set<ArtifactCategory> categories, Set<String> sources, List<String> elements, String set,
                               String repair, int tint, List<String> words, ArtifactProperty property) {
    public ArtifactMaterial(String id, int weight, Rarity minRarity, Map<String, Double> numbers, List<StatLine> leanings,
                            Set<ArtifactCategory> categories, Set<String> sources, List<String> elements, String set,
                            String repair, int tint, List<String> words) {
        this(id, weight, minRarity, numbers, leanings, categories, sources, elements, set, repair, tint, words, ArtifactProperty.NONE);
    }

    /** The same material with this property. */
    public ArtifactMaterial withProperty(ArtifactProperty p) {
        return new ArtifactMaterial(id, weight, minRarity, numbers, leanings, categories, sources, elements, set, repair, tint, words, p);
    }

    public ArtifactMaterial {
        property = property == null ? ArtifactProperty.NONE : property;
        numbers = Map.copyOf(numbers);
        leanings = List.copyOf(leanings);
        categories = Set.copyOf(categories);
        sources = Set.copyOf(sources);
        elements = List.copyOf(elements);
        words = List.copyOf(words);
    }

    public double number(String key, double fallback) {
        return numbers.getOrDefault(key, fallback);
    }

    public int tier() {
        return (int) Math.round(number("tier", 2));
    }

    public boolean elemental() {
        return !elements.isEmpty();
    }

    /**
     * Abyss step 3: what a Rebreather is grown from. It is the one utility piece gills make, and gills are all that make
     * one (a metal can't breathe for you).
     */
    public static final Set<String> GILLS = Set.of("facsimile_gill");

    public boolean fits(ArtifactKind kind) {
        if (!categories.contains(kind.category)) return false;
        if (kind.utility()) return (kind == ArtifactKind.REBREATHER) == GILLS.contains(id);
        return true;
    }
}
