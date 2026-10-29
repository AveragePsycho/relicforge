package com.jams.relicforge.core;

import com.jams.relicforge.core.season.PlayerKeys;
import com.jams.relicforge.core.season.SeasonStores;
import com.jams.relicforge.core.season.WipeSection;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Season soft wipe (2026-10-29): nothing a player earns can slip past a wipe. Every saved-data class has a fate in
 * SeasonStores, and every String constant in a file that touches an entity's persistent data is either a player key
 * PlayerKeys sorts (or keeps) or listed there as not a player's.
 */
public class SeasonKeysTest {
    private static final Path ROOT = Path.of("src/main/java/com/jams/relicforge");
    private static final Pattern CONSTANT = Pattern.compile("static final String\\s+([A-Z_0-9]+\\s*=[^;]*);");
    private static final Pattern LITERAL = Pattern.compile("\"([^\"]*)\"");

    private static List<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            return files.filter(p -> p.toString().endsWith(".java") && !p.toString().contains("/client/")).toList();
        }
    }

    private static String rel(Path p) {
        String s = ROOT.relativize(p).toString().replace('\\', '/');
        return s.substring(0, s.length() - ".java".length());
    }

    @Test
    void everySavedDataHasAFate() throws IOException {
        List<String> missing = new ArrayList<>();
        for (Path p : sources()) {
            if (Files.readString(p).contains("extends SavedData") && !SeasonStores.FATES.containsKey(rel(p))) missing.add(rel(p));
        }
        assertTrue(missing.isEmpty(), "SavedData with no season fate (add it to core.season.SeasonStores): " + missing);
    }

    @Test
    void everyPersistentKeyIsSorted() throws IOException {
        List<String> missing = new ArrayList<>();
        for (Path p : sources()) {
            String src = Files.readString(p);
            if (!src.contains("getPersistentData()") || rel(p).startsWith("core/season")) continue;
            Matcher m = CONSTANT.matcher(src);
            while (m.find()) {
                // A constant may hold several names (A = "x", B = "y") or be built from the mod id ("relicforge" + "_x").
                Matcher l = LITERAL.matcher(m.group(1));
                while (l.find()) {
                    String key = l.group(1);
                    if (key.contains(" ") || key.startsWith("message.") || key.startsWith("key.") || key.isEmpty()) continue;
                    if (!PlayerKeys.known(key)) missing.add(rel(p) + ": " + key);
                }
            }
        }
        assertTrue(missing.isEmpty(), "Persistent-data keys no season wipe has sorted (add them to core.season.PlayerKeys): " + missing);
    }

    @Test
    void keysSortAsDocumented() {
        assertEquals(WipeSection.KNOWLEDGE, PlayerKeys.section("RelicforgeAlloys"));
        assertEquals(WipeSection.KNOWLEDGE, PlayerKeys.section("ArchivistHand"));
        assertEquals(WipeSection.RITES, PlayerKeys.section("RelicSomethingNew"), "an unsorted Relicforge key goes with the rites");
        assertNull(PlayerKeys.section("RelicforgeReturn"), "the way home is never wiped");
        assertNull(PlayerKeys.section("relicforge_resist_grace_stun"));
        assertNull(PlayerKeys.section("create_backtank"), "another mod's key");
    }
}
