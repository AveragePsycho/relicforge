package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.cast.ProjectileSpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * rf291: the School's Department Head, the Principal: its lair (the gym, two storeys with its balcony, lockers, bleachers
 * and a scoreboard), its sheet and body, its five relic entries.
 */
class SchoolBossTest {
    private static final BossSheet SHEET = BossSheet.SCHOOL;
    private static final List<String> ENTRIES = List.of("dodgeball", "detention", "hall_pass", "the_bell", "pop_quiz");

    private static Epochs at(int epoch) {
        return (rx, rz) -> epoch;
    }

    /** One region in each 4x4 group can hold a lair, open about 60% of its epochs, and its gym is always drawn there. */
    @Test
    void lairsAreRareAndAlwaysHaveTheirGym() {
        SchoolLevel level = new SchoolLevel(1234);
        int groups = 0, open = 0, drawn = 0;
        for (int gx = -5; gx < 5; gx++) {
            for (int gz = -5; gz < 5; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < SchoolLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < SchoolLevel.LAIR_GROUP; dz++) {
                        int rx = gx * SchoolLevel.LAIR_GROUP + dx, rz = gz * SchoolLevel.LAIR_GROUP + dz;
                        boolean any = false;
                        for (int ep = 0; ep < 5; ep++) {
                            if (!level.lair(rx, rz, ep)) {
                                assertNull(level.lairArena(rx, rz, ep), "an arena where there's no lair");
                                assertTrue(level.lairDoors(rx, rz, ep).isEmpty());
                                continue;
                            }
                            any = true;
                            open++;
                            if (level.lairArena(rx, rz, ep) != null) drawn++;
                        }
                        if (any) named++;
                    }
                assertTrue(named <= 1, "at most one lair region per group");
            }
        }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.4 && rate < 0.8, "lair epochs open about 60% of the time: " + rate);
        assertEquals(open, drawn, "a lair's gym is always drawn");
    }

    /**
     * Over a grid of regions and epochs: the arena is the gym, court to roof, three cells a side, inside its region; the
     * court is whole and open to the roof in the middle; it has two ways in at least, on the court, and its lockers,
     * bleachers and scoreboard are there.
     */
    @Test
    void arenasAreTheGymAndItsFittings() {
        SchoolLevel level = new SchoolLevel(77);
        int checked = 0, doors = 0, scoreboards = 0, bleachers = 0;
        for (int rx = -10; rx < 10; rx++) {
            for (int rz = -10; rz < 10; rz++) {
                for (int ep = 0; ep < 3; ep++) {
                    int[] a = level.lairArena(rx, rz, ep);
                    if (a == null) continue;
                    checked++;
                    Epochs e = at(ep);
                    int w = a[3] - a[0] - 1, d = a[5] - a[2] - 1;
                    assertTrue(w >= 3 * SchoolLevel.MIN_CELL - 2 && w <= 3 * SchoolLevel.MAX_CELL + 2 && d >= 3 * SchoolLevel.MIN_CELL - 2
                            && d <= 3 * SchoolLevel.MAX_CELL + 2, "a gym three cells a side: " + w + " x " + d);
                    int floor = level.floorOf(a[1]);
                    assertEquals(level.base(floor), a[1], "the court");
                    assertTrue(floor + 1 < SchoolLevel.FLOORS, "two storeys");
                    assertEquals(level.base(floor + 1) + SchoolLevel.STOREY - 1, a[4], "the roof over the balcony");
                    assertEquals(rx, level.regionOf(a[0]));
                    assertEquals(rx, level.regionOf(a[3]));
                    assertEquals(rz, level.regionOf(a[2]));
                    assertEquals(rz, level.regionOf(a[5]));
                    for (int x = a[0] + 1; x < a[3]; x += 2)
                        for (int z = a[2] + 1; z < a[5]; z += 2)
                            assertNotEquals(Tile.AIR, Tile.kind(level.tile(x, a[1], z, e)), "a hole in the court at " + x + "," + z);
                    int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2;
                    for (int y = a[1] + 1; y < a[4]; y++)
                        assertEquals(Tile.AIR, Tile.kind(level.tile(cx, y, cz, e)), "open court at y " + y);
                    // The fittings, on the court.
                    int lockers = 0, steps = 0;
                    for (int x = a[0] + 1; x < a[3]; x++)
                        for (int z = a[2] + 1; z < a[5]; z++) {
                            for (int y = a[1] + 1; y <= a[1] + 2; y++) {
                                int k = Tile.kind(level.tile(x, y, z, e));
                                if (k == Tile.LOCKER) lockers++;
                                if (k == Tile.SCHOOL_STAIR) steps++;
                            }
                        }
                    assertTrue(lockers >= 8, "banks of lockers: " + lockers);
                    if (steps >= 6) bleachers++;
                    int up = level.base(floor + 1);
                    for (int x = a[0]; x <= a[3]; x++)
                        if (Tile.kind(level.tile(x, up + 2, a[2], e)) == Tile.CHALKBOARD
                                && Tile.kind(level.tile(x, up + 3, a[2], e)) == Tile.CHALKBOARD) {
                            scoreboards++;
                            break;
                        }
                    List<int[]> ways = level.lairDoors(rx, rz, ep);
                    assertTrue(ways.size() >= 2, "The Bell needs two doors at least: " + ways.size() + " at " + rx + "," + rz + " ep " + ep + " " + java.util.Arrays.toString(a));
                    for (int[] door : ways) {
                        doors++;
                        assertEquals(a[1] + 1, door[1], "on the court");
                        assertTrue(door[0] > a[0] && door[0] < a[3] && door[2] > a[2] && door[2] < a[5], "inside the arena");
                        assertTrue(door[3] == Tile.N || door[3] == Tile.E || door[3] == Tile.S || door[3] == Tile.W);
                        assertNotEquals(Tile.AIR, Tile.kind(level.tile(door[0], a[1], door[2], e)), "floor under it");
                        int k = Tile.kind(level.tile(door[0], door[1], door[2], e));
                        assertNotEquals(Tile.LOCKER, k, "a locker in a doorway");
                        assertNotEquals(Tile.SCHOOL_STAIR, k, "a bleacher in a doorway");
                    }
                }
            }
        }
        assertTrue(checked >= 20, "lairs checked: " + checked);
        assertTrue(doors >= checked * 2, "a few doors each: " + doors + " in " + checked);
        assertTrue(bleachers >= checked * 3 / 4, "bleachers, nearly always: " + bleachers + " in " + checked);
        assertTrue(scoreboards >= checked * 3 / 4, "the scoreboard is up, nearly always: " + scoreboards + " in " + checked);
    }

    /** The fittings are the lair's alone: an ordinary region has no lockers on its court and no arena. */
    @Test
    void ordinaryRegionsHaveNoLair() {
        SchoolLevel level = new SchoolLevel(91);
        for (int rx = -6; rx < 6; rx++)
            for (int rz = -6; rz < 6; rz++)
                if (!level.lair(rx, rz, 0)) {
                    assertTrue(level.lairDoors(rx, rz, 0).isEmpty());
                    assertNull(level.lairArena(rx, rz, 0));
                }
    }

    /** Every Principal rises with its crown first, four parts and at least three moves, The Bell among them. */
    @Test
    void principalRolls() {
        Set<String> crowns = new HashSet<>();
        Map<String, Integer> moves = new HashMap<>();
        int four = 0;
        for (long seed = 0; seed < 500; seed++) {
            List<String> parts = SHEET.startParts(seed);
            assertEquals(parts, SHEET.startParts(seed), "same seed, same boss");
            assertTrue(SHEET.crowns().stream().anyMatch(c -> c.split("\\+")[0].equals(parts.get(0))), "crown first: " + parts);
            assertTrue(parts.size() >= SHEET.startParts(), "four parts: " + parts);
            assertEquals(parts.size(), new HashSet<>(parts).size());
            Set<String> m = SHEET.moves(parts);
            assertTrue(m.contains(BossSheet.SchoolMoves.THE_BELL));
            assertTrue(m.size() >= 3, "three moves: " + parts + " " + m);
            if (m.size() >= 4) four++;
            for (String mv : m) moves.merge(mv, 1, Integer::sum);
            int heads = 0, legs = 0;
            for (String p : parts) {
                if (BossSheet.slot(p).equals("head")) heads++;
                if (BossSheet.slot(p).equals("legs")) legs++;
            }
            assertTrue(heads <= 1 && legs <= 1);
            crowns.add(parts.get(0));
        }
        assertEquals(SHEET.crowns().size(), crowns.size(), "every crown turns up");
        assertEquals(5, moves.size(), "every move turns up: " + moves);
        assertTrue(four >= 250, "four moves to start, mostly: " + four);
        assertEquals("the Principal of Homeroom 7", String.format(SHEET.title(), 7));
        assertEquals("relicforge:locker_key", SHEET.material());
        assertSame(SHEET, BossSheet.of("school"));
        assertEquals(Rarity.RARE, SHEET.relic());
    }

    /** 100 Principals: each wears its crown and every part it rolled, has its moves, and fits the gym; stages pull fixtures on. */
    @Test
    void principalBodiesWearTheirPartsAndFit() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        SchoolLevel level = new SchoolLevel(5);
        int[] arena = null;
        for (int r = 0; arena == null && r < 256; r++) arena = level.lairArena(r % 16, r / 16, 0);
        assertNotNull(arena);
        int roomHeight = arena[4] - arena[1] - 1, roomWidth = Math.min(arena[3] - arena[0], arena[5] - arena[2]) - 1;
        int pulled = 0;
        double tallest = 0;
        for (long seed = 0; seed < 100; seed++) {
            List<String> want = SHEET.startParts(seed);
            BossBodies.Rolled r = BossBodies.roll(pool, SHEET, want, seed);
            assertNotNull(r);
            assertTrue(r.parts().contains(want.get(0)), "crown worn: " + want + " -> " + r.parts());
            assertEquals(want.size(), r.parts().size(), "every part worn: " + want + " -> " + r.parts());
            assertTrue(SHEET.moves(r.parts()).size() >= 3);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, r.body());
            double h = Math.min(Mutant.MAX_HEIGHT, a.heightBlocks()), wd = Math.min(Mutant.MAX_WIDTH, a.widthBlocks());
            tallest = Math.max(tallest, h);
            assertTrue(h < roomHeight && h < 9, "fits the gym: " + h);
            assertTrue(wd < roomWidth / 2.0, "fits the court, room to spare: " + wd);
            List<String> has = new ArrayList<>(r.parts());
            var g = r.body();
            for (int stage = 1; stage <= 2; stage++) {
                for (String p = SHEET.pull(has, stage); p != null; p = SHEET.pull(has, stage)) {
                    assertEquals("fixture", BossSheet.slot(p));
                    var next = BossBodies.wear(pool, g, p, seed + stage);
                    has.add(p);
                    if (next != null) {
                        g = next;
                        pulled++;
                        break;
                    }
                }
            }
        }
        assertTrue(pulled >= 120, "stage pulls go on: " + pulled + "/200");
        assertTrue(tallest > 3, "tall: " + tallest);
    }

    /** Its parts are the School's own: tagged with the level, never on an ordinary body. */
    @Test
    void schoolPartsAreTheLevelsOwn() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> fixtures = new HashSet<>();
        for (BodyPart p : BodyGenerator.fixtures(pool, "level:school")) fixtures.add(p.id());
        Set<String> want = new HashSet<>();
        Set<String> all = new HashSet<>(SHEET.parts());
        for (String c : SHEET.crowns()) all.addAll(List.of(c.split("\\+")));
        for (String p : SHEET.pulls()) all.add(p);
        for (String p : all) {
            BodyPart.Slot slot = switch (BossSheet.slot(p)) {
                case "head" -> BodyPart.Slot.HEAD;
                case "legs" -> BodyPart.Slot.LEG;
                default -> BodyPart.Slot.FIXTURE;
            };
            BodyPart part = pool.get(slot, BossSheet.id(p)).orElseThrow(() -> new AssertionError("no part " + p));
            assertTrue(part.provides().contains("level:school"), p);
            if (slot == BodyPart.Slot.FIXTURE) want.add(part.id());
            else assertTrue(BodyGenerator.levelGated(part), p + " must never roll on an ordinary body");
        }
        assertEquals(want, fixtures);
        for (long seed = 0; seed < 400; seed++) {
            var g = BodyGenerator.generate(pool, seed);
            assertNotEquals("pa_horn", g.head(), "a level's head on an ordinary body");
            assertNotEquals("desk_legs", g.legL());
        }
    }

    // --- the five entries ---------------------------------------------------------------------------------------

    private final AxisPool axes = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(axes);

    private AxisEntry entry(String id) {
        for (AxisType t : AxisType.values()) {
            var e = axes.get(t, id);
            if (e.isPresent() && Provenance.SCHOOL.equals(e.get().origin())) return e.get();
        }
        throw new AssertionError(id);
    }

    @Test
    void theFiveCarryTheSchoolOrigin() {
        int n = 0;
        for (AxisType axis : AxisType.values())
            for (AxisEntry e : axes.entries(axis)) if (Provenance.SCHOOL.equals(e.origin())) n++;
        assertEquals(ENTRIES.size(), n);
        for (String id : ENTRIES) {
            AxisEntry e = entry(id);
            assertEquals(Provenance.SCHOOL, e.origin(), id);
            assertEquals(Rarity.RARE, e.minRarity(), id);
            assertFalse(e.words().isEmpty(), id);
            assertNull(AxisJson.problem(e), id);
        }
        // No clash with the School's floor stock (relicforge:floor/school) or anything else of the same axis.
        for (String id : ENTRIES) {
            AxisEntry e = entry(id);
            int same = 0;
            for (AxisEntry o : axes.entries(e.axis())) if (o.id().equals(id)) same++;
            assertEquals(1, same, id + " clashes");
        }
        assertEquals(AxisType.DELIVERY, entry("dodgeball").axis());
        assertEquals(AxisType.PAYLOAD, entry("detention").axis());
        assertEquals(AxisType.PAYLOAD, entry("hall_pass").axis());
        assertEquals(AxisType.MOTIF, entry("the_bell").axis());
        assertEquals(AxisType.MOTIF, entry("pop_quiz").axis());
        assertEquals(ProjectileSpec.Look.BALL, ProjectileSpec.Look.valueOf("BALL"));
    }

    @Test
    void aPrincipalsRelicCarriesOneOfThem() {
        int[] seen = new int[ENTRIES.size()];
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of(), Provenance.SCHOOL);
                assertTrue(Provenance.originsOf(g, axes).contains(Provenance.SCHOOL), "no school entry: " + g);
                assertTrue(Set.of(Provenance.SCHOOL, Provenance.floorOf(Provenance.SCHOOL)).containsAll(Provenance.originsOf(g, axes)),
                        "another origin: " + g);
                for (int i = 0; i < ENTRIES.size(); i++) {
                    String id = ENTRIES.get(i);
                    if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) seen[i]++;
                }
            }
        }
        for (int i = 0; i < ENTRIES.size(); i++) assertTrue(seen[i] > 0, ENTRIES.get(i) + " never came up");
        for (long seed = 0; seed < 2000; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed * 7919, Set.of());
            assertFalse(Provenance.originsOf(g, axes).contains(Provenance.SCHOOL), "a school entry on an ordinary relic");
        }
    }

    /** Each reads through the explainer with every line and name in the lang file; the boss's own keys are there. */
    @Test
    void theyReadWell() throws IOException {
        Map<String, String> lang = lang();
        for (String id : ENTRIES) assertTrue(lang.containsKey("relicforge." + entry(id).axis().id() + "." + id), id + " has no name");
        for (long seed = 0; seed < 300; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed, Set.of(), Provenance.SCHOOL);
            for (PowerExplainer.Line l : PowerExplainer.explain(g, axes)) check(l.key(), l.args(), lang);
        }
        for (String payload : List.of("detention", "hall_pass")) {
            RelicGenome p = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of(payload), List.of(), List.of(), List.of("force"),
                    List.of(), List.of(), "x");
            List<PowerExplainer.Line> lines = PowerExplainer.explain(p, axes);
            for (PowerExplainer.Line l : lines) check(l.key(), l.args(), lang);
            assertFalse(lines.isEmpty(), payload);
        }
        for (String motif : List.of("the_bell", "pop_quiz")) {
            RelicGenome m = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of(motif), List.of(), List.of("force"),
                    List.of(), List.of(), "x");
            List<PowerExplainer.Line> lines = PowerExplainer.explain(m, axes);
            for (PowerExplainer.Line l : lines) check(l.key(), l.args(), lang);
            assertFalse(lines.isEmpty(), motif);
        }
        RelicGenome ball = new RelicGenome(1, Rarity.RARE, 1, 1.0, "dodgeball", List.of("burst_damage"), List.of(), List.of(), List.of("force"),
                List.of(), List.of(), "x");
        for (PowerExplainer.Line l : PowerExplainer.explain(ball, axes)) check(l.key(), l.args(), lang);
        for (String k : List.of("entity.relicforge.department_head.principal", "item.relicforge.name_badge.level.school",
                "item.relicforge.requisition_school", "item.relicforge.requisition_school.desc", "item.relicforge.requisition_school.wrong_level",
                "message.relicforge.backrooms.boss.wake.school", "item.relicforge.locker_key",
                "message.relicforge.backrooms.boss.principal.pop_quiz", "message.relicforge.backrooms.boss.principal.detention",
                "message.relicforge.backrooms.boss.principal.roll_call", "message.relicforge.backrooms.boss.principal.shape.circle",
                "message.relicforge.backrooms.boss.principal.shape.square", "message.relicforge.backrooms.boss.principal.shape.triangle")) {
            assertTrue(lang.containsKey(k), k);
        }
    }

    private static void check(String key, List<Object> args, Map<String, String> lang) {
        for (String vanilla : List.of("effect.minecraft.", "entity.minecraft.", "block.minecraft.", "attribute.name.", "biome.minecraft.", "item.minecraft.", "enchantment.minecraft.")) {
            if (key.startsWith(vanilla)) return;
        }
        String template = lang.get(key);
        assertNotNull(template, "missing lang " + key);
        assertEquals(args.size(), template.replace("%%", "").split("%s", -1).length - 1, key + " argument count");
        for (Object a : args) if (a instanceof PowerExplainer.Key k) check(k.key(), k.args(), lang);
    }

    private static Map<String, String> lang() throws IOException {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Map<String, String> out = new HashMap<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"").matcher(json);
        while (m.find()) out.put(m.group(1), m.group(2));
        return out;
    }
}
