package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What every Department Head's sheet promises, whatever its level: it rolls a boss that wears its crown and its parts
 * and fits its room, its parts are its level's own, and its relics carry its level's origin and read well. Each level's
 * own test keeps its lair and what only that boss does.
 */
class BossContractTest {
    private static final AxisPool AXES = DefaultAxisPool.create();
    private static final RelicGenerator GEN = new RelicGenerator(AXES);
    private static BodyPool bodies;

    static Stream<BossSheet> sheets() {
        // Plan 3: the Research Floor's Head of Security keeps the same contract, though it isn't a Backrooms level's.
        return Stream.concat(BossSheet.ALL.values().stream(), BossSheet.OTHERS.values().stream()).sorted(Comparator.comparing(BossSheet::level));
    }

    /** The bosses built of parts (the Leviathan rolls its own body: LeviathanTest). */
    static Stream<BossSheet> bodied() {
        return sheets().filter(s -> s.startParts() > 0);
    }

    private static synchronized BodyPool bodies() throws IOException {
        if (bodies == null) bodies = FacsimileTest.pool();
        return bodies;
    }

    private static List<String> crown(String part) {
        return List.of(part.split("\\+"));
    }

    @ParameterizedTest
    @MethodSource("sheets")
    void theSheetIsItsLevels(BossSheet sheet) {
        assertSame(sheet, BossSheet.of(sheet.level()));
        assertEquals("relicforge:" + sheet.level(), sheet.origin());
        assertFalse(Provenance.isFloor(sheet.origin()));
        assertTrue(sheet.health() > 0 && sheet.attackScale() > 0);
        assertTrue(String.format(sheet.title(), 7).endsWith(" 7"), sheet.title());
        for (long seed = 0; seed < 200; seed++) assertTrue(sheet.titleNumber(seed) >= 1 && sheet.titleNumber(seed) <= 99);
    }

    /** It rises the same for a seed: a crown first with what comes with it, its parts once each, its signature and two moves more. */
    @ParameterizedTest
    @MethodSource("bodied")
    void itRisesWithACrownAndItsMoves(BossSheet sheet) {
        Set<String> crowns = new HashSet<>(), moves = new HashSet<>();
        for (long seed = 0; seed < 500; seed++) {
            List<String> parts = sheet.startParts(seed);
            assertEquals(parts, sheet.startParts(seed), "same seed, same boss");
            assertTrue(sheet.crowns().stream().anyMatch(c -> crown(c).get(0).equals(parts.get(0)) && parts.containsAll(crown(c))),
                    "its crown first, with what comes with it: " + parts);
            assertTrue(parts.size() >= sheet.startParts(), parts.toString());
            assertEquals(parts.size(), new HashSet<>(parts).size(), "no part twice");
            Map<String, Integer> slots = new HashMap<>();
            for (String p : parts) if (!BossSheet.slot(p).equals("fixture")) slots.merge(BossSheet.slot(p), 1, Integer::sum);
            assertTrue(slots.values().stream().allMatch(n -> n == 1), "one head, one pair of legs: " + parts);
            Set<String> m = sheet.moves(parts);
            assertTrue(m.contains(sheet.signature()));
            assertTrue(m.size() >= 3, "three moves: " + parts + " " + m);
            crowns.add(parts.get(0));
            moves.addAll(m);
        }
        assertEquals(new HashSet<>(sheet.crowns().stream().map(c -> crown(c).get(0)).toList()), crowns, "every crown turns up");
        Set<String> all = new HashSet<>(sheet.partMoves().values());
        all.add(sheet.signature());
        assertEquals(all, moves, "every move turns up");
    }

    /** Each stage takes a fixture it hasn't got off the room, its pulls in order, and runs out only once it has them all. */
    @ParameterizedTest
    @MethodSource("bodied")
    void stagesPullTheRoomInOrder(BossSheet sheet) {
        for (long seed = 0; seed < 200; seed++) {
            List<String> has = new ArrayList<>(sheet.startParts(seed));
            for (int stage = 1; stage <= 2; stage++) {
                String p = sheet.pull(has, stage);
                if (p == null) {
                    for (String f : sheet.parts()) if (BossSheet.slot(f).equals("fixture")) assertTrue(has.contains(f), has + " lacks " + f);
                    break;
                }
                assertEquals("fixture", BossSheet.slot(p));
                assertFalse(has.contains(p));
                for (String earlier : sheet.pulls()) {
                    if (earlier.equals(p)) break;
                    assertTrue(has.contains(earlier), "pulls in order: " + p + " before " + earlier);
                }
                has.add(p);
            }
        }
    }

    /** 100 of it: each wears its crown and every part it rolled, keeps its moves and fits its room; stages' pulls go on. */
    @ParameterizedTest
    @MethodSource("bodied")
    void bodiesWearTheirPartsAndFit(BossSheet sheet) throws IOException {
        BodyPool pool = bodies();
        BossFixture.Room room = BossFixture.room(sheet);
        int pulls = 0, pulled = 0;
        for (long seed = 0; seed < 100; seed++) {
            List<String> want = sheet.startParts(seed);
            BossBodies.Rolled r = BossBodies.roll(pool, sheet, want, seed);
            assertNotNull(r);
            assertTrue(r.parts().contains(want.get(0)), "crown worn: " + want + " -> " + r.parts());
            assertEquals(want.size(), r.parts().size(), "every part worn: " + want + " -> " + r.parts());
            assertTrue(sheet.moves(r.parts()).size() >= 3);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, r.body());
            double h = Math.min(Mutant.MAX_HEIGHT, a.heightBlocks()), w = Math.min(Mutant.MAX_WIDTH, a.widthBlocks());
            assertTrue(h < room.height(), "fits under its roof: " + h + " in " + room);
            assertTrue(w < room.width(), "fits across its room: " + w + " in " + room);
            // Each stage wears what it takes off the room, trying the next pull when one won't go on, as DepartmentHead does.
            List<String> has = new ArrayList<>(r.parts());
            BodyGenome g = r.body();
            for (int stage = 1; stage <= 2; stage++) {
                if (sheet.pull(has, stage) != null) pulls++;
                for (String p = sheet.pull(has, stage); p != null; p = sheet.pull(has, stage)) {
                    BodyGenome next = BossBodies.wear(pool, g, p, seed + stage);
                    has.add(p);
                    if (next != null) {
                        g = next;
                        pulled++;
                        break;
                    }
                }
            }
        }
        assertTrue(pulled >= pulls * 0.6, "stage pulls go on: " + pulled + "/" + pulls);
    }

    /** Ordinary parts a boss borrows: the Attendant's car rides on hand-legs, the Floorwalker is a mannequin. */
    private static final Set<String> BORROWED = Set.of("legs:hand_feet", "skin:mannequin");
    /** A level's fixtures its boss doesn't wear: the Floorwalker's puppets' clothes (Puppets). */
    private static final Set<String> NOT_THE_BOSSES = Set.of("price_tag", "rack_garment",
            // plan 3: the Research Floor's defenders' kit (core.secret.DefenderBodies)
            "power_cell", "sensor_mast", "chest_plate", "shoulder_lamp");

    /** Every part it can wear is its level's: tagged with it, its fixtures all of the level's, its head and legs never on an ordinary body. */
    @ParameterizedTest
    @MethodSource("bodied")
    void itsPartsAreTheLevelsOwn(BossSheet sheet) throws IOException {
        BodyPool pool = bodies();
        String tag = BodyGenerator.LEVEL_TAG + sheet.level();
        Set<String> all = new LinkedHashSet<>(sheet.parts());
        for (String c : sheet.crowns()) all.addAll(crown(c));
        all.addAll(sheet.pulls());
        Set<String> fixtures = new HashSet<>(), gated = new HashSet<>();
        for (String p : all) {
            BodyPart.Slot slot = switch (BossSheet.slot(p)) {
                case "head" -> BodyPart.Slot.HEAD;
                case "legs" -> BodyPart.Slot.LEG;
                case "skin" -> BodyPart.Slot.SKIN;
                case "arm" -> BodyPart.Slot.ARM;
                default -> BodyPart.Slot.FIXTURE;
            };
            BodyPart part = pool.get(slot, BossSheet.id(p)).orElseThrow(() -> new AssertionError("no part " + p));
            if (BORROWED.contains(p)) continue;
            assertTrue(part.provides().contains(tag), p + " lacks " + tag);
            if (slot == BodyPart.Slot.FIXTURE) fixtures.add(part.id());
            else {
                assertTrue(BodyGenerator.levelGated(part), p + " must never roll on an ordinary body");
                gated.add(part.id());
            }
        }
        Set<String> levels = new HashSet<>();
        for (BodyPart p : BodyGenerator.fixtures(pool, tag)) if (!NOT_THE_BOSSES.contains(p.id())) levels.add(p.id());
        assertEquals(fixtures, levels);
        for (long seed = 0; seed < 400; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            for (String id : new String[] {g.head(), g.legL(), g.skin()}) assertFalse(gated.contains(id), id + " on an ordinary body");
        }
    }

    private static List<AxisEntry> entries(BossSheet sheet) {
        List<AxisEntry> out = new ArrayList<>();
        for (AxisType axis : AxisType.values()) for (AxisEntry e : AXES.entries(axis)) if (sheet.origin().equals(e.origin())) out.add(e);
        return out;
    }

    /** Its level's entries come at its relic rank, valid, with words, and each its own id on its axis. */
    @ParameterizedTest
    @MethodSource("sheets")
    void itsOriginEntriesAreValid(BossSheet sheet) {
        List<AxisEntry> entries = entries(sheet);
        assertTrue(entries.size() >= 5, "its entries: " + entries.size());
        for (AxisEntry e : entries) {
            if (e.axis() != AxisType.BOON) assertEquals(sheet.relic(), e.minRarity(), e.id() + " comes at its boss's relic rank");
            assertFalse(e.words().isEmpty(), e.id() + " needs words");
            assertNull(AxisJson.problem(e), e.id());
            assertNull(DeliverySpec.problem(e), e.id());
            assertEquals(1, AXES.entries(e.axis()).stream().filter(o -> o.id().equals(e.id())).count(), e.id() + " clashes");
        }
    }

    /** Its relic carries its level's origin and no other (its floor stock may join), each of its entries turns up, and every line reads. */
    @ParameterizedTest
    @MethodSource("sheets")
    void itsRelicsCarryItsOriginAndReadWell(BossSheet sheet) {
        Set<String> rollable = new HashSet<>(), seen = new HashSet<>();
        for (AxisEntry e : entries(sheet))
            if (e.axis() == AxisType.DELIVERY || e.axis() == AxisType.PAYLOAD || e.axis() == AxisType.MOTIF) rollable.add(e.id());
        Set<String> allowed = Set.of(sheet.origin(), Provenance.floorOf(sheet.origin()));
        for (Rarity r : Rarity.values()) {
            if (!r.atLeast(sheet.relic())) continue;
            for (long seed = 0; seed < 400; seed++) {
                RelicGenome g = GEN.generate(r, seed, Set.of(), sheet.origin());
                Set<String> origins = Provenance.originsOf(g, AXES);
                assertTrue(origins.contains(sheet.origin()), "no " + sheet.level() + " entry: " + g);
                assertTrue(allowed.containsAll(origins), "another origin: " + g);
                if (seed < 20) assertEquals(g, GEN.generate(r, seed, Set.of(), sheet.origin()), "deterministic");
                for (String id : rollable) if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) seen.add(id);
                List<PowerExplainer.Line> lines = PowerExplainer.explain(g, AXES);
                TestLang.checkLines(lines, g.toString());
            }
        }
        assertEquals(rollable, seen, "each of its entries turns up");
    }
}
