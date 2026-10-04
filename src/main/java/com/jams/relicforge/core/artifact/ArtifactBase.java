package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a piece is before its material: a longsword, a warhammer, a signet ring. Sets its kind (the
 * registered item), its numbers at iron-equivalent ({@link #numbers}: armor, damage, speed,
 * reach, durability, mining...), the implicit stats every piece of it carries, and the nouns its
 * name is built from. File: {@code relicforge/artifact/base/<id>.json}.
 *
 * <p>Numbers: "armor", "damage" (melee: the tooltip's attack damage; bow: arrow damage
 * multiplier), "speed" (attacks per second), "reach" (extra blocks), "knockback", "durability"
 * (iron-equivalent; trinkets have none). Armour also takes "toughness" and "knockback" (resistance),
 * added to the material's, and a burden ("move_speed", "stamina_regen": negative, per piece; see
 * {@link ArmorClass}), and names its class with a "class:&lt;id&gt;" tag.
 */
public record ArtifactBase(String id, ArtifactKind kind, int weight, Rarity minRarity, Map<String, Double> numbers,
                           List<StatLine> implicits, List<String> words, Set<String> tags) {
    public ArtifactBase {
        numbers = Map.copyOf(numbers);
        implicits = List.copyOf(implicits);
        words = List.copyOf(words);
        tags = Set.copyOf(tags);
    }

    public double number(String key) {
        return numbers.getOrDefault(key, 0.0);
    }
}
