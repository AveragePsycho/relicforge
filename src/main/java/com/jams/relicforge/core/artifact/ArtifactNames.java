package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.Map;

/** Generated artifact names: "Keen Iron Longsword of Embers". "{Element}" is the element's own word. */
public final class ArtifactNames {
    private ArtifactNames() {}

    private static final Map<String, String> ELEMENT_WORDS = Map.ofEntries(Map.entry("water", "Tide"), Map.entry("fire", "Ember"),
            Map.entry("ice", "Rime"), Map.entry("earth", "Stone"), Map.entry("corrosive", "Caustic"), Map.entry("force", "Force"),
            Map.entry("psychic", "Mind"), Map.entry("lightning", "Storm"), Map.entry("blood", "Blood"), Map.entry("void", "Void"),
            Map.entry("spatial", "Fold"), Map.entry("necrotic", "Grave"),
            Map.entry("verdant", "Thorn"));

    public static String elementWord(String element) {
        return ELEMENT_WORDS.getOrDefault(element, ElementBook.name(element)); // a datapack element by its own name (rf206)
    }

    /** Fills "{Element}" and "{element}". */
    public static String fill(String text, String element) {
        String e = element.isEmpty() ? "force" : element;
        return text.replace("{Element}", elementWord(e)).replace("{element}", e);
    }

    public static String name(SeededRandom r, ArtifactBase base, ArtifactMaterial material, String element,
                       java.util.List<ArtifactGenome.Affix> affixes, ArtifactPool pool) {
        return name(r, base, material, element, affixes, pool, null);
    }

    /** rf490: a named alloy's word stands where its base metal's would ("Keen Rose Gold Longsword"). */
    public static String name(SeededRandom r, ArtifactBase base, ArtifactMaterial material, String element,
                       java.util.List<ArtifactGenome.Affix> affixes, ArtifactPool pool, ArtifactAlloy alloy) {
        String prefix = "", suffix = "";
        for (ArtifactGenome.Affix a : affixes) {
            ArtifactAffix def = pool.affix(a.id()).orElse(null);
            if (def == null) continue;
            if (prefix.isEmpty() && !def.prefix().isEmpty()) prefix = fill(def.prefix(), a.element());
            else if (suffix.isEmpty() && !def.suffix().isEmpty()) suffix = fill(def.suffix(), a.element());
        }
        java.util.List<String> words = alloy != null && !alloy.words().isEmpty() ? alloy.words() : material.words();
        String mat = words.isEmpty() ? "" : fill(r.pick(words), element);
        String noun = base.words().isEmpty() ? base.kind().id() : r.pick(base.words());
        StringBuilder b = new StringBuilder();
        if (!prefix.isEmpty()) b.append(prefix).append(' ');
        if (!mat.isEmpty()) b.append(mat).append(' ');
        b.append(noun);
        if (!suffix.isEmpty()) b.append(' ').append(suffix);
        return b.toString();
    }
}
