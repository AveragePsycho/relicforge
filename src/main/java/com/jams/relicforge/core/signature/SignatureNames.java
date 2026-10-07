package com.jams.relicforge.core.signature;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.List;
import java.util.Map;

/**
 * Names signatures from their parts, so a name says what it does: an affliction is what its stacks
 * do plus its element ("Creeping Frost", "Gnawing Cinders"); a blessing is its element's plus what it
 * spends its stacks on ("Void's Blessing", "the Tide's Mercy").
 */
public final class SignatureNames {
    private SignatureNames() {}

    private static final Map<String, List<String>> AFFLICTION_ADJECTIVE = Map.ofEntries(
            Map.entry("slow", List.of("Creeping", "Numbing", "Clinging")),
            Map.entry("weaken", List.of("Sapping", "Withering", "Hollowing")),
            Map.entry("expose", List.of("Splintering", "Fraying", "Cracking")),
            Map.entry("rot", List.of("Gnawing", "Festering", "Seething")),
            Map.entry("shred", List.of("Rending", "Flaying", "Peeling")),
            Map.entry("leech", List.of("Thirsting", "Leeching", "Supping")),
            Map.entry("sour", List.of("Souring", "Blighting", "Choking")),
            Map.entry("bleed", List.of("Weeping", "Seeping", "Opening")),
            Map.entry("falter", List.of("Faltering", "Fumbling", "Stumbling")),
            Map.entry("sting", List.of("Stinging", "Biting", "Needling")),
            Map.entry("anchor", List.of("Sinking", "Dragging", "Leaden")),
            Map.entry("doom", List.of("Tolling", "Fated", "Dooming")));

    private static final Map<String, List<String>> AFFLICTION_NOUN = Map.ofEntries(
            Map.entry("ice", List.of("Frost", "Rime", "Chill")),
            Map.entry("fire", List.of("Cinders", "Brand", "Embers")),
            Map.entry("water", List.of("Undertow", "Brine", "Tide")),
            Map.entry("earth", List.of("Silt", "Gravel", "Stone")),
            Map.entry("corrosive", List.of("Rot", "Acid", "Rust")),
            Map.entry("force", List.of("Pressure", "Strain", "Shock")),
            Map.entry("psychic", List.of("Dread", "Whispers", "Doubt")),
            Map.entry("lightning", List.of("Static", "Arc", "Spark")),
            Map.entry("blood", List.of("Bleed", "Vein", "Ichor")),
            Map.entry("void", List.of("Hollow", "Null", "Gloom")),
            Map.entry("spatial", List.of("Creases", "Folds", "Seams")),
            Map.entry("necrotic", List.of("Grave-Rot", "Pallor", "Mould")),
            Map.entry("verdant", List.of("Thorns", "Creepers", "Bramble")));

    private static final List<String> DEFAULT_NOUN = List.of("Blight", "Curse", "Taint");

    private static final Map<String, List<String>> BLESSING_OWNER = Map.ofEntries(
            Map.entry("ice", List.of("Frost's", "Winter's", "the Glacier's")),
            Map.entry("fire", List.of("Ember's", "the Pyre's", "Flame's")),
            Map.entry("water", List.of("the Tide's", "Brine's", "the Deep's")),
            Map.entry("earth", List.of("Stone's", "the Mountain's", "Root's")),
            Map.entry("corrosive", List.of("Rust's", "the Mire's", "Venom's")),
            Map.entry("force", List.of("the Ram's", "Gale's", "the Hammer's")),
            Map.entry("psychic", List.of("the Mind's", "Dream's", "Omen's")),
            Map.entry("lightning", List.of("Storm's", "Spark's", "the Tempest's")),
            Map.entry("blood", List.of("Blood's", "the Vein's", "Kin's")),
            Map.entry("void", List.of("Void's", "the Abyss's", "Night's")),
            Map.entry("spatial", List.of("the Fold's", "Elsewhere's", "the Seam's")),
            Map.entry("necrotic", List.of("the Grave's", "the Ossuary's", "Dusk's")),
            Map.entry("verdant", List.of("the Grove's", "Spring's", "the Bramble's")));

    private static final List<String> DEFAULT_OWNER = List.of("the Relic's", "the Forge's", "Old");

    private static final Map<String, List<String>> BLESSING_WORD = Map.ofEntries(
            Map.entry("guard", List.of("Blessing", "Aegis", "Veil")),
            Map.entry("unleash", List.of("Fury", "Wrath", "Edge")),
            Map.entry("nova", List.of("Swell", "Outburst", "Corona")),
            Map.entry("rescue", List.of("Mercy", "Grace", "Reprieve")),
            // No consume rule: named for what the stacks do.
            Map.entry("ward", List.of("Mantle", "Shelter", "Bulwark")),
            Map.entry("fervor", List.of("Zeal", "Fervour", "Ardour")),
            Map.entry("quicken", List.of("Stride", "Haste", "Wings")),
            Map.entry("mend", List.of("Balm", "Salve", "Comfort")),
            Map.entry("spite", List.of("Spite", "Grudge", "Thorn")),
            Map.entry("thirst", List.of("Thirst", "Hunger", "Feast")),
            Map.entry("keen", List.of("Eye", "Glint", "Keenness")),
            Map.entry("shell", List.of("Shell", "Carapace", "Husk")),
            Map.entry("poise", List.of("Poise", "Footing", "Root")),
            Map.entry("radiance", List.of("Radiance", "Halo", "Glow")),
            // rf71 consume rules
            Map.entry("rally", List.of("Rally", "Chorus", "Banner")),
            Map.entry("overdrive", List.of("Overdrive", "Frenzy", "Rush")));

    /** An element's owner word ("Frost's", "the Tide's"), for the signatures that build no stacks (rf119). */
    public static String owner(String element, SeededRandom rng) {
        return rng.pick(BLESSING_OWNER.getOrDefault(element, DEFAULT_OWNER));
    }

    /** A lone rite whose kind gives no name (rf63): its element's rite, such as "Storm's Rite". */
    public static String riteName(String element, SeededRandom rng) {
        return rng.pick(BLESSING_OWNER.getOrDefault(element, DEFAULT_OWNER)) + " Rite";
    }

    public static String name(Signature.Side side, String element, List<Signature.Facet> facets, String consume,
                              SeededRandom rng) {
        String lead = facets.isEmpty() ? "" : facets.get(0).kind();
        if (side == Signature.Side.AFFLICTION) {
            String adj = rng.pick(AFFLICTION_ADJECTIVE.getOrDefault(lead, List.of("Lingering")));
            String noun = rng.pick(AFFLICTION_NOUN.getOrDefault(element, DEFAULT_NOUN));
            return adj + " " + noun;
        }
        String owner = rng.pick(BLESSING_OWNER.getOrDefault(element, DEFAULT_OWNER));
        String word = rng.pick(BLESSING_WORD.getOrDefault(consume.isEmpty() ? lead : consume, List.of("Blessing")));
        String full = owner + " " + word;
        return Character.toUpperCase(full.charAt(0)) + full.substring(1);
    }
}
