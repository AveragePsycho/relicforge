package com.jams.relicforge.core;

import com.jams.relicforge.core.journey.JourneyJson;
import com.jams.relicforge.core.journey.JourneyLines;
import com.jams.relicforge.core.journey.JourneyReport;
import com.jams.relicforge.core.journey.JourneyState;
import com.jams.relicforge.core.journey.JourneySteps;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JourneyTest {
    @Test
    void linesReadBackAsWritten() {
        Map<String, Object> m = JourneyJson.read(JourneyLines.death(1000L, 3600L, "mob \"quoted\"\\path\n", "relicforge:facsimile", "relicforge:backrooms", 12));
        assertEquals("death", m.get("t"));
        assertEquals(1000L, m.get("at"));
        assertEquals(3600L, JourneyJson.num(m, "on"));
        assertEquals("mob \"quoted\"\\path\n", m.get("cause"));
        assertEquals("relicforge:facsimile", m.get("by"));
        assertEquals(12L, m.get("lvl"));
        Map<String, Object> s = JourneyJson.read(JourneyLines.step(5, 6, "hearth", true));
        assertEquals(Boolean.TRUE, s.get("pre"));
        assertFalse(JourneyJson.read(JourneyLines.step(5, 6, "hearth", false)).containsKey("pre"));
        assertFalse(JourneyJson.read(JourneyLines.death(1, 1, "fall", "", "minecraft:overworld", 1)).containsKey("by"));
    }

    @Test
    void halfWrittenLinesReadAsNothing() {
        assertTrue(JourneyJson.read("{\"t\":\"step\",\"id\":\"hea").isEmpty());
        assertTrue(JourneyJson.read("").isEmpty());
        assertTrue(JourneyJson.read("garbage").isEmpty());
        assertTrue(JourneyJson.read(null).isEmpty());
        assertEquals("x", JourneyJson.read(" { \"a\" : \"x\" , \"b\" : -2.5 } ").get("a"));
        assertEquals(-2.5, JourneyJson.read("{\"b\":-2.5}").get("b"));
    }

    @Test
    void stepsAreUniqueAndTheirAdvancementsExist() {
        Set<String> ids = new HashSet<>();
        for (JourneySteps.Step s : JourneySteps.all()) {
            assertTrue(ids.add(s.id()), s.id());
            for (String adv : s.advancements())
                assertTrue(Files.isRegularFile(Path.of("src/main/resources/data/relicforge/advancements", adv + ".json")), s.id() + " names a missing advancement " + adv);
        }
        assertEquals("first_cast", JourneySteps.forAdvancement("relics/cast"));
        assertEquals("head_custodian", JourneySteps.forAdvancement("personnel/head_custodian"));
        // main/artifact only fills in a forge from before the log: holding a looted artifact isn't forging one.
        assertEquals(null, JourneySteps.forAdvancement("main/artifact"));
        assertTrue(JourneySteps.of("forge").advancements().contains("main/artifact"));
        assertEquals(null, JourneySteps.forAdvancement("relics/no_such"));
    }

    @Test
    void dimensionsMarkTheirPlaces() {
        assertEquals(List.of("backrooms", "level_lobby"), JourneySteps.forDimension("relicforge:backrooms"));
        assertEquals(List.of("level_parkade"), JourneySteps.forDimension("relicforge:parkade"));
        assertEquals(List.of("level_abyss"), JourneySteps.forDimension("relicforge:abyss"));
        assertEquals(List.of("plenum"), JourneySteps.forDimension("minecraft:the_nether"));
        assertEquals(List.of("interstice"), JourneySteps.forDimension("minecraft:the_end"));
        assertEquals(List.of("annex"), JourneySteps.forDimension("relicforge:annex"));
        assertEquals(List.of("research_floor"), JourneySteps.forDimension("relicforge:research_floor"));
        assertTrue(JourneySteps.forDimension("minecraft:overworld").isEmpty());
        for (String d : List.of("relicforge:backrooms", "relicforge:parkade", "minecraft:the_nether", "relicforge:research_floor"))
            for (String id : JourneySteps.forDimension(d)) assertTrue(JourneySteps.of(id) != null, id);
    }

    @Test
    void stateReplaysStepsOnceAndKeepsTheMostTimeOnline() {
        JourneyState s = JourneyState.replay(List.of(
                JourneyLines.join(0, 0, 1, "minecraft:overworld"),
                JourneyLines.step(10, 600, "first_cast", false),
                "{\"t\":\"step\",\"id\":\"hea",
                JourneyLines.leave(20, 1800, 3, "minecraft:overworld", 1800)));
        assertTrue(s.has("first_cast"));
        assertFalse(s.has("hearth"));
        assertEquals(1800, s.online());
        assertFalse(s.touch("first_cast"));
        assertTrue(s.touch("hearth"));
        s.online(100);
        assertEquals(1800, s.online()); // never goes back
    }

    @Test
    void funnelCountsPlayersAndMediansSkipFilledInSteps() {
        Map<String, List<String>> by = new LinkedHashMap<>();
        by.put("a", List.of(JourneyLines.join(0, 0, 1, "minecraft:overworld"),
                JourneyLines.step(0, 3600, "first_cast", false),
                JourneyLines.step(0, 7200, "hearth", false),
                JourneyLines.dim(0, 7200, "minecraft:overworld", 7200),
                JourneyLines.death(0, 7000, "fall", "", "minecraft:overworld", 4),
                JourneyLines.leave(0, 36000, 9, "minecraft:overworld", 36000)));
        by.put("b", List.of(JourneyLines.step(0, 0, "first_cast", true),
                JourneyLines.step(0, 1800, "hearth", false),
                JourneyLines.step(0, 3000, "hearth", false), // a second line for the same step counts once, at the first
                JourneyLines.dim(0, 1800, "relicforge:backrooms", 1800),
                JourneyLines.death(0, 1800, "fall", "", "minecraft:overworld", 2),
                JourneyLines.death(0, 1800, "mob", "relicforge:facsimile", "relicforge:backrooms", 2),
                JourneyLines.leave(0, 3600, 2, "relicforge:backrooms", 3600)));
        by.put("c", List.of(JourneyLines.join(0, 0, 1, "minecraft:overworld")));
        JourneyReport.Report r = JourneyReport.build(by);
        assertEquals(3, r.players());
        assertEquals(1.0, r.medianHours(), 1e-9); // 10 h, 1 h, 0 h
        assertEquals(11.0, r.totalHours(), 1e-9);
        JourneyReport.Row cast = row(r, "first_cast"), hearth = row(r, "hearth"), athanor = row(r, "athanor");
        assertEquals(2, cast.reached());
        assertEquals(1, cast.pre());
        assertEquals(1.0, cast.medianHours(), 1e-9); // b's was filled in: only a's hour counts
        assertEquals(2, hearth.reached());
        assertEquals(1.25, hearth.medianHours(), 1e-9); // 2 h and 0.5 h
        assertEquals(0, athanor.reached());
        assertTrue(Double.isNaN(athanor.medianHours()));
        assertEquals(3, r.deathTotal());
        assertEquals(2, r.deaths().get("fall in minecraft:overworld"));
        assertEquals("fall in minecraft:overworld", r.deaths().keySet().iterator().next());
        assertEquals(List.of("minecraft:overworld", "relicforge:backrooms"), List.copyOf(r.dimensionSeconds().keySet()));
        List<String> lines = JourneyReport.lines(r);
        assertTrue(lines.get(0).startsWith("Journey report: 3 players"));
        assertTrue(lines.contains("  First relic cast: 2/3 (67%), 1.0 h, 1 before the log"), String.join("\n", lines));
        assertTrue(lines.contains("  Built an Athanor: 0/3 (0%)"));
        assertTrue(lines.contains("  minecraft:overworld: 2.0 h (80%)"));
    }

    @Test
    void emptyReportStillPrints() {
        List<String> lines = JourneyReport.lines(JourneyReport.build(Map.of()));
        assertTrue(lines.get(0).startsWith("Journey report: 0 players"));
        assertTrue(lines.contains("Deaths: 0"));
    }

    @Test
    void medianOfEvenAndOdd() {
        assertEquals(2.0, JourneyReport.median(List.of(3.0, 1.0, 2.0)), 1e-9);
        assertEquals(2.5, JourneyReport.median(List.of(4.0, 1.0, 2.0, 3.0)), 1e-9);
        assertTrue(Double.isNaN(JourneyReport.median(List.of())));
    }

    private static JourneyReport.Row row(JourneyReport.Report r, String id) {
        for (JourneyReport.Row row : r.funnel()) if (row.step().id().equals(id)) return row;
        throw new AssertionError(id);
    }
}
