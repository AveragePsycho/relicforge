package com.jams.relicforge.core;

import com.jams.relicforge.core.party.Combo;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.core.signature.Tenets;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Crews (party system): the pure rules and the shipped cross-cast combos. */
class CrewRulesTest {
    @Test
    void roomAndLocks() {
        assertTrue(CrewRules.room(3, 4));
        assertFalse(CrewRules.room(4, 4));
        assertTrue(CrewRules.room(1, 0), "a cap under two still lets a pair form");
        long until = CrewRules.lockUntil(1000, 5);
        assertEquals(1000 + 5 * 60 * 20, until);
        assertFalse(CrewRules.unlocked(until, until - 1));
        assertTrue(CrewRules.unlocked(until, until));
        assertTrue(CrewRules.recentMate(0, CrewRules.RECENT_MATE_TICKS - 1));
        assertFalse(CrewRules.recentMate(0, CrewRules.RECENT_MATE_TICKS));
        assertFalse(CrewRules.recentMate(Long.MIN_VALUE, 0), "never parted is not a recent mate");
    }

    @Test
    void leadPassesToWhoeverIsHere() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        assertEquals(c, CrewRules.nextLeader(List.of(a, b, c), a, u -> u.equals(c)));
        assertEquals(b, CrewRules.nextLeader(List.of(a, b, c), a, u -> false), "nobody here: next in joining order");
        assertNull(CrewRules.nextLeader(List.of(a), a, u -> true));
    }

    @Test
    void namesAreCleaned() {
        assertEquals("Night Shift", CrewRules.cleanName("  Night\u0007 Shift "));
        assertEquals("cRed", CrewRules.cleanName("\u00a7cRed"), "no formatting codes");
        assertEquals(CrewRules.NAME_MAX, CrewRules.cleanName("x".repeat(80)).length());
        assertEquals("", CrewRules.cleanName(null));
    }

    @Test
    void sharedNumbers() {
        assertEquals(900, CrewRules.sharedOvertime(100, List.of(900L, 400L)), "a fresh arrival doesn't reset the floor");
        assertEquals(100, CrewRules.sharedOvertime(100, List.of()));
        assertEquals(0.5, CrewRules.reviveShare(CrewRules.REVIVE_TICKS / 2), 1e-9);
        assertEquals(1, CrewRules.reviveShare(CrewRules.REVIVE_TICKS * 3), 1e-9);
        assertEquals(CrewRules.COMBO_DAMAGE_CAP, CrewRules.comboDamage(1000, 2), 1e-9);
        assertEquals(6, CrewRules.comboDamage(4, 1.5), 1e-9);
        assertNotEquals(CrewRules.colour(0), CrewRules.colour(1));
        assertEquals(CrewRules.colour(0), CrewRules.colour(CrewRules.COLOURS.size()));
    }

    @Test
    void orderedCombosWinAndNeedTheirOrder() {
        Combo loose = new Combo("a:loose", "fire", "frost", false, "burst", 1, 3, 0);
        Combo strict = new Combo("a:strict", "frost", "fire", true, "shatter", 1, 3, 0);
        List<Combo> all = List.of(loose, strict);
        assertEquals(strict, Combo.find(all, "frost", "fire"));
        assertEquals(loose, Combo.find(all, "fire", "frost"));
        assertNull(Combo.find(all, "fire", "fire"));
        assertNull(Combo.find(all, "fire", "void"));
        assertThrows(IllegalArgumentException.class, () -> new Combo("a:b", "x", "y", false, "explode", 1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Combo("a:b", "x", "x", false, "burst", 1, 1, 0));
    }

    @Test
    void shippedCombosAreSound() throws IOException {
        Path dir = Path.of("src/main/resources/data/relicforge/crew_combo");
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Pattern field = Pattern.compile("\"(first|second|effect)\"\\s*:\\s*\"([a-z_]+)\"");
        Set<String> pairs = new HashSet<>();
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(p -> p.toString().endsWith(".json")).forEach(files::add);
        }
        assertFalse(files.isEmpty());
        for (Path f : files) {
            String id = f.getFileName().toString().replace(".json", "");
            String json = Files.readString(f);
            String first = null, second = null, effect = null;
            Matcher m = field.matcher(json);
            while (m.find()) {
                switch (m.group(1)) {
                    case "first" -> first = m.group(2);
                    case "second" -> second = m.group(2);
                    default -> effect = m.group(2);
                }
            }
            assertNotNull(first, id);
            assertNotNull(second, id);
            assertTrue(Combo.EFFECTS.contains(effect), id + ": " + effect);
            assertNotEquals(first, second, id);
            String key = first.compareTo(second) < 0 ? first + "+" + second : second + "+" + first;
            assertTrue(pairs.add(key + (json.contains("\"ordered\": true") ? ":" + first : "")), id + " repeats a pair");
            assertTrue(lang.contains("\"crew.relicforge.combo." + id + "\""), id + " has no name");
        }
    }

    @Test
    void crewBondsCountMates() {
        assertTrue(Tenets.COUNTS.contains("crew"));
        assertEquals(3, Tenets.COUNT_MOST.get("crew"));
    }
}
