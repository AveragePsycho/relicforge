package com.jams.relicforge.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * rf558: the mod's own key defaults never clash with each other, so a fresh install needs no pack options file, and no
 * lang line names a key by its letter (a player who rebinds would read the wrong one). Key mappings are client classes,
 * so this reads their declarations from source.
 */
public class KeyDefaultsTest {
    /** Every file that declares a Relic Forge key mapping. */
    private static final List<Path> SOURCES = List.of(
            Path.of("src/main/java/com/jams/relicforge/client/ModKeys.java"),
            Path.of("src/main/java/com/jams/relicforge/client/archivist/setpieces/SetPieceClientSetup.java"));
    private static final Pattern MAPPING = Pattern.compile(
            "new KeyMapping\\(\"(key\\.relicforge\\.[a-z_]+)\",\\s*KeyConflictContext\\.([A-Z_]+),\\s*(?:net\\.minecraftforge\\.client\\.settings\\.KeyModifier\\.([A-Z]+),\\s*)?(?:InputConstants\\.Type\\.KEYSYM,\\s*GLFW\\.GLFW_KEY_([A-Z0-9_]+)|InputConstants\\.UNKNOWN)");

    record Mapping(String id, String context, String modifier, String key) {}

    /**
     * Assemblies step 4: a gun's keys (ModKeys.GUN) are live only with a gun in hand, and the radial (ModKeys.NOT_GUN)
     * steps aside then, so those two may share a key; any other key still clashes with a gun's.
     */
    static final java.util.Set<String> GUN_KEYS = java.util.Set.of("key.relicforge.reload", "key.relicforge.fire_mode");
    static final java.util.Set<String> YIELDS_TO_GUN = java.util.Set.of("key.relicforge.radial");

    static List<Mapping> mappings() throws IOException {
        List<Mapping> out = new ArrayList<>();
        for (Path p : SOURCES) {
            Matcher m = MAPPING.matcher(Files.readString(p));
            while (m.find()) out.add(new Mapping(m.group(1), m.group(2), m.group(3) == null ? "NONE" : m.group(3), m.group(4)));
        }
        return out;
    }

    /** Forge's rule: UNIVERSAL conflicts with everything, otherwise only the same context. */
    static boolean overlap(String a, String b) {
        return a.equals("UNIVERSAL") || b.equals("UNIVERSAL") || a.equals(b);
    }

    @Test
    void everyMappingIsRead() throws IOException {
        int declared = 0;
        for (Path p : SOURCES) declared += Files.readString(p).split("new KeyMapping\\(", -1).length - 1;
        assertEquals(declared, mappings().size(), "a KeyMapping this test can't read: keep the declaration shape");
        assertTrue(declared >= 12);
    }

    @Test
    void noTwoDefaultsShareAKey() throws IOException {
        List<Mapping> all = mappings();
        StringBuilder clashes = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                Mapping a = all.get(i), b = all.get(j);
                boolean apart = GUN_KEYS.contains(a.id()) && YIELDS_TO_GUN.contains(b.id()) || GUN_KEYS.contains(b.id()) && YIELDS_TO_GUN.contains(a.id());
                if (a.key() != null && a.key().equals(b.key()) && a.modifier().equals(b.modifier()) && overlap(a.context(), b.context()) && !apart)
                    clashes.append(' ').append(a.id()).append('/').append(b.id()).append(" on ").append(a.key());
            }
        }
        assertEquals("", clashes.toString(), "default key clashes:");
    }

    @Test
    void clearOfCommonPackKeys() throws IOException {
        // G Curios, J JourneyMap's map, B JourneyMap waypoints and Sophisticated Backpacks, V Simple Voice Chat.
        // Vanilla's own in-game keys too (the movement, inventory, chat, drop, swap, perspective and social keys).
        List<String> taken = List.of("G", "J", "B", "V", "W", "A", "S", "D", "E", "Q", "F", "T", "L", "P", "C", "SLASH", "TAB", "SPACE");
        Map<String, String> bad = new HashMap<>();
        for (Mapping m : mappings()) if (m.key() != null && taken.contains(m.key())) bad.put(m.id(), m.key());
        assertEquals(Map.of(), bad);
    }

    /** "(G)", "press G", "H steps": a letter standing for a key the player may have rebound. */
    private static final Pattern LETTER_KEY = Pattern.compile("\\([A-Z]\\)|\\b[Pp]ress [A-Z]\\b|\\b[A-Z] (steps|out there|opens)\\b");

    @Test
    void langNamesKeysByBinding() {
        StringBuilder found = new StringBuilder();
        for (Map.Entry<String, String> e : TestLang.map().entrySet()) {
            if (LETTER_KEY.matcher(e.getValue()).find()) found.append("\n  ").append(e.getKey()).append(": ").append(e.getValue());
        }
        assertEquals("", found.toString(), "write {key.relicforge.*} (client text) or pass Component.keybind (server text):");
    }
}
