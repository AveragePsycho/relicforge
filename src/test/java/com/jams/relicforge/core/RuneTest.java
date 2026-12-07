package com.jams.relicforge.core;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.Clause;
import com.jams.relicforge.core.rune.Focus;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.RuneTypes;
import com.jams.relicforge.core.rune.Scheduler;
import com.jams.relicforge.core.rune.Stroke;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Runic Awling's core (rf85): strokes, runes, the clause compiler, scheduling and signal links. */
class RuneTest {
    private static final Path RUNES = Path.of("src/main/resources/data/relicforge/relicforge/rune");
    private static final Awl MYTHIC = new Awl(4, 4, Set.of("lapidary", "wright", "verdant", "grave"));
    private static final Focus FIRE_BOLT = new Focus(Set.of("relic", "bolt", "projectile", "element:fire"), 20);

    static RuneBook shipped() throws Exception {
        Map<String, Map<String, Object>> entries = new LinkedHashMap<>();
        try (var files = Files.list(RUNES)) {
            for (Path f : files.sorted().toList()) {
                String id = f.getFileName().toString().replace(".json", "");
                entries.put(id, Json.parseObject(Files.readString(f)));
            }
        }
        List<String> problems = new ArrayList<>();
        RuneBook book = RuneBook.of(entries, problems::add);
        assertEquals(List.of(), problems);
        return book;
    }

    /** The strokes for these runes, drawn one under another. */
    /** The runes drawn one after another down the slate, each at its own turn. */
    static List<Stroke> carve(RuneBook book, String... ids) {
        List<Stroke> out = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            RuneDef r = book.get(ids[i]);
            assertNotNull(r, ids[i]);
            out.add(Stroke.draw(r.shape(), new Hex(0, i * 3), i % 6));
        }
        return out;
    }

    private static ArrayCompiler.Result compile(RuneBook book, Awl awl, Focus focus, String... ids) {
        return ArrayCompiler.compile(carve(book, ids), book, awl, focus);
    }

    private static Set<String> problemKeys(ArrayCompiler.Result r) {
        Set<String> out = new TreeSet<>();
        for (ArrayCompiler.Problem p : r.problems()) out.add(p.key());
        return out;
    }

    @Test
    void everyShippedRuneLoadsAndReadsTheSameHoweverItIsDrawn() throws Exception {
        RuneBook book = shipped();
        assertTrue(book.all().size() >= 45);
        for (RuneDef r : book.all()) {
            assertNotNull(r.kind(), r.id() + " has no type");
            for (int dir = 0; dir < 6; dir++) {
                Stroke s = Stroke.draw(r.shape(), new Hex(dir * 7 - 5, 3 - dir), dir);
                assertEquals(r, book.read(s), r.id() + " turned to " + dir);
                List<Hex> back = new ArrayList<>(s.points());
                java.util.Collections.reverse(back);
                assertEquals(r, book.read(new Stroke(back)), r.id() + " drawn from its other end");
                assertEquals(s, Stroke.decode(s.encode()));
            }
        }
        // Every type the runtime knows has a rune shipped for it.
        Set<String> shippedTypes = new HashSet<>();
        for (RuneDef r : book.all()) shippedTypes.add(r.clause().id() + ":" + r.type());
        for (RuneTypes.Type t : RuneTypes.all()) assertTrue(shippedTypes.contains(t.clause().id() + ":" + t.id()), "no rune for " + t.id());
    }

    @Test
    void theDataLoaderReadsRunesLikeTheGameDoes() throws Exception {
        List<com.jams.relicforge.core.data.PoolLoader.RawFile> files = new ArrayList<>();
        try (var fs = Files.list(RUNES)) {
            for (Path f : fs.sorted().toList()) files.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("relicforge", "rune/" + f.getFileName(), Files.readString(f)));
        }
        // A pack that adds a rune, clashes with one, and switches one off.
        files.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("mypack", "rune/blast.json", "{\"clause\": \"what\", \"type\": \"emit\", \"shape\": \"wqqqw\", \"params\": {\"share\": 2}}"));
        files.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("mypack", "rune/copycat.json", "{\"clause\": \"what\", \"type\": \"emit\", \"shape\": \"qaq\"}"));
        files.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("relicforge", "rune/kindle.json", "{\"disabled\": true}"));
        var result = com.jams.relicforge.core.rune.RuneData.load(files);
        assertEquals(1, result.errors().size(), result.errors().toString());
        assertTrue(result.errors().get(0).contains("copycat"));
        assertEquals(2.0, result.book().get("mypack:blast").num("share", 0));
        assertNull(result.book().get("kindle"));
        assertNotNull(result.book().get("ward"));
    }

    @Test
    void strokesMustBeDrawnProperly() {
        assertEquals("short", new Stroke(List.of(new Hex(0, 0), new Hex(1, 0))).problem());
        assertEquals("gap", new Stroke(List.of(new Hex(0, 0), new Hex(1, 0), new Hex(3, 0))).problem());
        assertEquals("retraced", new Stroke(List.of(new Hex(0, 0), new Hex(1, 0), new Hex(0, 0))).problem());
        assertNull(Stroke.draw("qqqqq", new Hex(0, 0), 0).problem(), "a closed hexagon is fine");
        assertNull(Stroke.decode("1,2;x"));
        for (int q = -6; q <= 6; q++) {
            for (int r = -6; r <= 6; r++) {
                double[] xy = new Hex(q, r).screen(14);
                assertEquals(new Hex(q, r), Hex.nearest(xy[0] + 3, xy[1] - 3, 14));
            }
        }
    }

    @Test
    void aSimpleTrapCompiles() throws Exception {
        RuneBook book = shipped();
        ArrayCompiler.Result r = compile(book, new Awl(0, 0, Set.of()), FIRE_BOLT, "ward", "emit");
        assertTrue(r.ok(), r.problems().toString());
        Program p = r.program();
        assertEquals(List.of("enemies"), p.filters(), "a trap that picks nobody named picks enemies");
        assertEquals("nearest", p.pick());
        assertEquals(3, p.triggers().get(0).num("radius", 0));
        assertEquals(20 * ArrayCompiler.FOCUS_COST_SHARE, p.cost(), 1e-9);
        assertEquals(ArrayCompiler.BASE_REST, p.restTicks());
        assertTrue(p.lines().size() >= 3);
    }

    @Test
    void theGrammarIsEnforced() throws Exception {
        RuneBook book = shipped();
        assertEquals(Set.of("order"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "ward", "emit", "enemies")));
        assertEquals(Set.of("no_trigger"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "enemies", "emit")));
        assertEquals(Set.of("no_action"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "ward", "enemies")));
        assertEquals(Set.of("and"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "and", "ward", "emit")));
        assertEquals(Set.of("and"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "ward", "and", "emit")));
        assertTrue(compile(book, MYTHIC, FIRE_BOLT, "ward", "and", "pressure", "emit").program().all());
        assertEquals(Set.of("not"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "ward", "not", "emit")));
        assertEquals(Set.of("only_not"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "not", "powered", "pulse_out")));
        Program p = compile(book, MYTHIC, FIRE_BOLT, "pulse", "and", "not", "powered", "pulse_out").program();
        assertTrue(p.triggers().get(1).negated());
        assertEquals(Set.of("two_picks"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "ward", "nearest", "weakest", "emit")));
        assertEquals(Set.of("too_much"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "ward", "emit", "repeat", "repeat", "fork")));
    }

    @Test
    void theAwlAndTheFocusLimitWhatCanBeCarved() throws Exception {
        RuneBook book = shipped();
        Awl wooden = new Awl(0, 0, Set.of());
        assertEquals(Set.of("tier"), problemKeys(compile(book, wooden, FIRE_BOLT, "sight", "emit")));
        assertEquals(Set.of("family"), problemKeys(compile(book, wooden, null, "powered", "pulse_out")));
        assertEquals(Set.of("too_many"), problemKeys(compile(book, wooden, FIRE_BOLT, "ward", "pressure", "struck", "tripwire",
                "enemies", "snare", "emit")));
        Awl stone = new Awl(1, 1, Set.of());
        assertTrue(compile(book, stone, FIRE_BOLT, "sight", "bolt").ok());
        assertEquals(Set.of("no_focus"), problemKeys(compile(book, stone, null, "sight", "bolt")));
        assertEquals(Set.of("focus_lacks"), problemKeys(compile(book, stone, new Focus(Set.of("relic", "touch"), 10), "sight", "bolt")));
        // Machines need no focus, except the ones that borrow its element.
        Awl wright = new Awl(1, 1, Set.of("wright"));
        assertTrue(compile(book, wright, null, "stocked", "ferry").ok());
        assertEquals(Set.of("no_focus"), problemKeys(compile(book, wright, null, "powered", "shove")));
        assertTrue(compile(book, wright, new Focus(Set.of("element:force"), 12), "powered", "shove").ok());
        assertTrue(MYTHIC.stackLanguage());
        assertFalse(wright.stackLanguage());
    }

    @Test
    void howRunesScaleTheNumbersAndTheCost() throws Exception {
        RuneBook book = shipped();
        Program plain = compile(book, MYTHIC, FIRE_BOLT, "ward", "snare", "emit").program();
        Program twisted = compile(book, MYTHIC, FIRE_BOLT, "ward", "snare", "emit", "widen", "extend", "amplify", "fork", "quicken").program();
        assertEquals(3 * 1.5, twisted.triggers().get(0).num("radius", 0), 1e-9);
        assertEquals(3 * 1.5, twisted.actions().get(0).num("seconds", 0), 1e-9);
        assertEquals(1.5, twisted.mods().power(), 1e-9);
        assertEquals(2, twisted.mods().forks());
        assertEquals(plain.cost() * 2 * 1.6, twisted.cost(), 0.11);
        assertEquals(6, twisted.restTicks());
        Program pulse = compile(book, MYTHIC, null, "pulse", "quicken", "quicken", "quicken", "quicken").program();
        assertNull(pulse, "nothing to do");
        Program fast = compile(book, MYTHIC, null, "pulse", "pulse_out", "quicken", "quicken", "quicken", "quicken").program();
        assertTrue(fast.triggers().get(0).num("seconds", 0) >= ArrayCompiler.MIN_REST / 20.0);
        assertEquals(ArrayCompiler.MIN_REST, fast.restTicks());
        Program every = compile(book, MYTHIC, null, "struck", "signal", "every").program();
        assertEquals(3, every.mods().every());
        assertTrue(every.filters().isEmpty(), "a signal relay picks nobody");
    }

    @Test
    void sustainHoldsAChannelAndPaysForEverySecondOfIt() throws Exception {
        RuneBook book = shipped();
        Focus beam = new Focus(Set.of("relic", "beam", "channel", "element:fire"), 7.5); // a Rare beam: 15 base, 7.5 a second
        Focus aura = new Focus(Set.of("relic", "aura", "toggle"), 7.5);
        assertEquals(Set.of("focus_lacks"), problemKeys(compile(book, MYTHIC, FIRE_BOLT, "sight", "sustain")));
        Program p = compile(book, MYTHIC, beam, "sight", "sustain").program();
        assertNotNull(p);
        assertEquals(3, p.actions().get(0).num("seconds", 0), 1e-9);
        assertEquals(7.5 * 3 * ArrayCompiler.FOCUS_COST_SHARE, p.cost(), 0.051);
        // The hold, then a Rare channel's lockout (1.5 + 15 x 0.1 s), then half the hold.
        assertEquals(60 + 60 + 30, p.restTicks());
        assertTrue(p.restTicks() > compile(book, MYTHIC, beam, "sight", "emit").program().restTicks());
        Program longer = compile(book, MYTHIC, beam, "sight", "sustain", "extend", "quicken").program();
        assertEquals(4.5, longer.actions().get(0).num("seconds", 0), 1e-9);
        assertEquals(p.cost() * 1.5, longer.cost(), 0.051);
        assertEquals(90 + 60 + 45, longer.restTicks(), "quicken can't shorten a relic's lockout");
        // A toggle waits its own (longer) lockout but a smaller share of the hold.
        assertEquals(60 + 70 + 15, compile(book, MYTHIC, aura, "sight", "sustain").program().restTicks());
        assertEquals(Set.of("sustain_repeat"), problemKeys(compile(book, MYTHIC, beam, "sight", "sustain", "repeat")));
        assertEquals(200, ArrayCompiler.holdTicks(new Program.Step("sustain", false, Map.of("seconds", 60.0))));
    }

    @Test
    void theSchedulerReachesEveryArrayAndKeepsToItsBudget() {
        Scheduler s = new Scheduler();
        List<Long> wanting = new ArrayList<>();
        for (long i = 0; i < 200; i++) wanting.add(i * 7 - 300);
        Map<Long, Integer> served = new HashMap<>();
        for (int tick = 0; tick < 4; tick++) {
            List<Long> ran = s.pick(wanting);
            assertTrue(ran.size() <= Scheduler.BUDGET);
            assertEquals(ran.size(), new HashSet<>(ran).size());
            for (long id : ran) served.merge(id, 1, Integer::sum);
        }
        assertEquals(200, served.size(), "every array ran within four ticks");
        assertEquals(List.of(), new Scheduler().pick(List.of()));
    }

    @Test
    void signalsReachTheNearestFewInRange() {
        Scheduler.Node from = new Scheduler.Node(1, 0, 0, 0);
        List<Scheduler.Node> listening = List.of(from, new Scheduler.Node(2, 1, 0, 0), new Scheduler.Node(3, 0, 7, 0),
                new Scheduler.Node(4, 0, 0, 9), new Scheduler.Node(5, 2, 2, 0), new Scheduler.Node(6, -3, 0, 0),
                new Scheduler.Node(7, 0, 0, -5));
        assertEquals(List.of(2L, 5L, 6L, 7L), Scheduler.links(from, listening));
    }

    @Test
    void everyRuneTextIsTranslated() throws Exception {
        Set<String> keys = new TreeSet<>();
        RuneBook book = shipped();
        for (RuneDef r : book.all()) keys.add("rune.relicforge.name." + r.id());
        for (RuneTypes.Type t : RuneTypes.all()) {
            if (t.clause() == Clause.WHEN && !t.id().equals("and") && !t.id().equals("not")) keys.add("rune.relicforge.when." + t.id());
            if (t.clause() == Clause.WHAT) keys.add("rune.relicforge.what." + t.id());
            if (t.clause() == Clause.HOW && !List.of("widen", "extend", "quicken").contains(t.id())) keys.add("rune.relicforge.how." + t.id());
        }
        for (String f : RuneTypes.FILTERS) keys.add("rune.relicforge.who." + f);
        for (String p : RuneTypes.PICKS) keys.add("rune.relicforge.pick." + p);
        for (String e : List.of("stroke_short", "stroke_long", "stroke_gap", "stroke_retraced", "unknown", "too_many", "order", "tier",
                "family", "no_focus", "focus_lacks", "and", "not", "no_trigger", "only_not", "no_action", "two_picks", "too_much", "seal_only",
                "body_only", "body_when", "body_who", "body_what", "flesh_awl", "flesh_room", "flesh_weak", "works_alone", "groove_alone",
                "works_gate", "works_who", "works_how", "filter_port")) {
            keys.add("rune.relicforge.error." + e);
        }
        for (Clause c : Clause.values()) keys.add("rune.relicforge.clause." + c.id());
        for (int t = 0; t <= 4; t++) keys.add("rune.relicforge.tier." + t);
        for (String f : List.of("lapidary", "wright", "verdant", "grave", "sanguine")) keys.add("rune.relicforge.family." + f);
        for (String k : List.of("not", "join.or", "join.and", "line.when", "line.who", "line.who_all", "line.cost", "line.blood",
                "line.only_when", "line.module", "line.works")) keys.add("rune.relicforge." + k);
        TestLang.assertHas(keys);
    }

    /** The guide's rune list names every shipped rune once, under its clause, with the shape it's drawn with. */
    @Test
    void guideRuneTableMatchesShippedRunes() throws Exception {
        String[] clauses = {"when", "who", "what", "how"};
        Map<String, String> listed = new HashMap<>();
        for (String[][][] table : List.of(com.jams.relicforge.core.guide.visual.RuneTable.RUNES,
                com.jams.relicforge.core.guide.visual.RuneTable.WORKS, com.jams.relicforge.core.guide.visual.RuneTable.GRAND,
                com.jams.relicforge.core.guide.visual.RuneTable.TAP, com.jams.relicforge.core.guide.visual.RuneTable.TENDER, com.jams.relicforge.core.guide.visual.RuneTable.TICKER, com.jams.relicforge.core.guide.visual.RuneTable.GOVERNOR,
                com.jams.relicforge.core.guide.visual.RuneTable.CONSERVATOR)) {
            for (int i = 0; i < 4; i++) {
                for (String[] r : table[i]) {
                    assertNull(listed.put(r[0], clauses[i] + ":" + Stroke.canonical(r[1])), "listed twice: " + r[0]);
                }
            }
        }
        Map<String, String> shipped = new HashMap<>();
        for (RuneDef d : shipped().all()) shipped.put(d.id(), d.clause().id() + ":" + d.shape());
        assertEquals(shipped, listed);
    }
}
