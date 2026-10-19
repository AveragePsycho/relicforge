package com.jams.relicforge.core.release;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.List;
import java.util.Map;

/**
 * The spirit's true name and the word that wakes it (Release, core.rite.ReleaseRite), from the relic's seed and lead
 * element: "the Weeping Heron", woken with "Drown". The rite rolls them once and keeps them; a player learns them by
 * beating the spirit for the first time.
 */
public final class SpiritNames {
    private SpiritNames() {}

    static final Map<String, List<String>> ADJECTIVES = Map.ofEntries(
            Map.entry("fire", List.of("Burning", "Ashen", "Scorched", "Smouldering")),
            Map.entry("ice", List.of("Frozen", "Pale", "Rimed", "Silent")),
            Map.entry("water", List.of("Drowned", "Rising", "Weeping", "Tidal")),
            Map.entry("earth", List.of("Unbroken", "Iron", "Buried", "Granite")),
            Map.entry("lightning", List.of("Howling", "Thundering", "Bright", "Restless")),
            Map.entry("blood", List.of("Crimson", "Thirsting", "Bled", "Red")),
            Map.entry("necrotic", List.of("Hollow", "Mourning", "Rotting", "Grave")),
            Map.entry("void", List.of("Lightless", "Starving", "Empty", "Endless")),
            Map.entry("psychic", List.of("Dreaming", "Whispering", "Veiled", "Waking")),
            Map.entry("force", List.of("Shattering", "Heavy", "Roaring", "Steadfast")),
            Map.entry("spatial", List.of("Folded", "Distant", "Severing", "Wandering")),
            Map.entry("corrosive", List.of("Melting", "Bitter", "Gnawing", "Sour")),
            Map.entry("verdant", List.of("Coiling", "Blooming", "Thorned", "Rooted")));
    static final List<String> DEFAULT_ADJECTIVES = List.of("Sleeping", "Nameless", "Patient", "Old");
    static final List<String> NOUNS = List.of("Heron", "Wolf", "Serpent", "Moth", "Tiger", "Crane", "Widow", "Sparrow", "Monk",
            "Bride", "Hound", "Lantern", "Dragon", "Fox", "Mantis", "Raven");
    static final Map<String, List<String>> CALLS = Map.ofEntries(
            Map.entry("fire", List.of("Burn", "Kindle", "Blaze")), Map.entry("ice", List.of("Freeze", "Hush", "Still")),
            Map.entry("water", List.of("Drown", "Rise", "Flow")), Map.entry("earth", List.of("Break", "Stand", "Crush")),
            Map.entry("lightning", List.of("Howl", "Strike", "Flash")), Map.entry("blood", List.of("Bleed", "Feast", "Drink")),
            Map.entry("necrotic", List.of("Mourn", "Wither", "Rot")), Map.entry("void", List.of("Devour", "Vanish", "Hunger")),
            Map.entry("psychic", List.of("Dream", "Wake", "Whisper")), Map.entry("force", List.of("Shatter", "Roar", "Press")),
            Map.entry("spatial", List.of("Sever", "Fold", "Wander")), Map.entry("corrosive", List.of("Melt", "Gnaw", "Eat")),
            Map.entry("verdant", List.of("Bloom", "Coil", "Grow")));
    static final List<String> DEFAULT_CALLS = List.of("Wake", "Rise", "Answer");

    /** The relic's signature name, before anyone knows the spirit's: "the Sealed Fang". */
    static final List<String> SEAL_WORDS = List.of("Sealed", "Sleeping", "Bound", "Silent", "Sheathed");
    static final List<String> SEAL_NOUNS = List.of("Fang", "Oath", "Edge", "Vow", "Grudge", "Promise", "Blade");

    /** The spirit's name ("Weeping Heron", no article). */
    public static String name(String element, SeededRandom rng) {
        return rng.fork("adjective").pick(ADJECTIVES.getOrDefault(element, DEFAULT_ADJECTIVES)) + " " + rng.fork("noun").pick(NOUNS);
    }

    /** The word that wakes it ("Drown"). */
    public static String call(String element, SeededRandom rng) {
        return rng.fork("call").pick(CALLS.getOrDefault(element, DEFAULT_CALLS));
    }

    /** The relic's name while sealed. */
    public static String sealedName(SeededRandom rng) {
        return "the " + rng.fork("seal").pick(SEAL_WORDS) + " " + rng.fork("seal_noun").pick(SEAL_NOUNS);
    }
}
