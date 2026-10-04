package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.Map;

/** Generated artifact names: "Keen Iron Longsword of Embers". "{Element}" is the element's own word. */
public final class ArtifactNames {
    private ArtifactNames() {}

    private static final Map<String, String> ELEMENT_WORDS = Map.of("water", "Tide", "fire", "Ember", "ice", "Rime",
            "earth", "Stone", "corrosive", "Caustic", "force", "Force", "psychic", "Mind", "lightning", "Storm",
            "blood", "Blood", "void", "Void");

    public static String elementWord(String element) {
        return ELEMENT_WORDS.getOrDefault(element, element.isEmpty() ? "" : Character.toUpperCase(element.charAt(0)) + element.substring(1));
    }

    /** Fills "{Element}" and "{element}". */
    public static String fill(String text, String element) {
        String e = element.isEmpty() ? "force" : element;
        return text.replace("{Element}", elementWord(e)).replace("{element}", e);
    }

    static String name(SeededRandom r, ArtifactBase base, ArtifactMaterial material, String element,
                       java.util.List<ArtifactGenome.Affix> affixes, ArtifactPool pool) {
        String prefix = "", suffix = "";
        for (ArtifactGenome.Affix a : affixes) {
            ArtifactAffix def = pool.affix(a.id()).orElse(null);
            if (def == null) continue;
            if (prefix.isEmpty() && !def.prefix().isEmpty()) prefix = fill(def.prefix(), a.element());
            else if (suffix.isEmpty() && !def.suffix().isEmpty()) suffix = fill(def.suffix(), a.element());
        }
        String mat = material.words().isEmpty() ? "" : fill(r.pick(material.words()), element);
        String noun = base.words().isEmpty() ? base.kind().id() : r.pick(base.words());
        StringBuilder b = new StringBuilder();
        if (!prefix.isEmpty()) b.append(prefix).append(' ');
        if (!mat.isEmpty()) b.append(mat).append(' ');
        b.append(noun);
        if (!suffix.isEmpty()) b.append(' ').append(suffix);
        return b.toString();
    }
}
