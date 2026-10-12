package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyTraits;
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

/** rf282: the Pool Rooms' Department Head, the Lifeguard: its lair (a hall), its sheet and body, its five relic entries. */
class PoolBossTest {
    private static final BossSheet SHEET = BossSheet.POOL_ROOMS;
    private static final List<String> ENTRIES = List.of("lane_rope", "undertow", "chlorine", "wet_floor", "deep_end");

    private static Epochs at(int epoch) {
        return (rx, rz) -> epoch;
    }

    /** One region in each 4x4 group can hold a lair, open about 60% of its epochs, and its hall is drawn there. */
    @Test
    void lairsAreRareAndAlwaysHaveTheirHall() {
        PoolLevel level = new PoolLevel(1234);
        int groups = 0, open = 0, drawn = 0;
        for (int gx = -5; gx < 5; gx++) {
            for (int gz = -5; gz < 5; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < PoolLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < PoolLevel.LAIR_GROUP; dz++) {
                        int rx = gx * PoolLevel.LAIR_GROUP + dx, rz = gz * PoolLevel.LAIR_GROUP + dz;
                        boolean any = false;
                        for (int ep = 0; ep < 5; ep++) {
                            if (!level.lair(rx, rz, ep)) {
                                assertNull(level.lairArena(rx, rz, ep), "an arena where there's no lair");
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
        assertTrue(drawn >= open * 0.97, "a lair's hall is nearly always drawn: " + drawn + "/" + open);
    }

    /**
     * Over many lairs: the arena is the hall, deck to skylight, inside its region; the deep end is water down to its tank;
     * the deck has no hole the risen water could drain through; the wall ring is wall, door or arch (kerbed when it floods).
     */
    @Test
    void arenasAreTheHall() {
        PoolLevel level = new PoolLevel(77);
        int checked = 0;
        for (int rx = -12; rx < 12 && checked < 40; rx++) {
            for (int rz = -12; rz < 12 && checked < 40; rz++) {
                for (int ep = 0; ep < 3; ep++) {
                    int[] a = level.lairArena(rx, rz, ep);
                    if (a == null) continue;
                    checked++;
                    Epochs e = at(ep);
                    int w = a[3] - a[0] - 1, d = a[5] - a[2] - 1;
                    assertTrue(w >= 18 && w <= 46 && d >= 18 && d <= 46, "a hall three or four cells a side: " + w + " x " + d);
                    assertEquals(level.base(1), a[1], "the deck");
                    assertEquals(level.height() - 2, a[4], "the skylit ceiling");
                    assertEquals(rx, level.regionOf(a[0]));
                    assertEquals(rx, level.regionOf(a[3]));
                    assertEquals(rz, level.regionOf(a[2]));
                    assertEquals(rz, level.regionOf(a[5]));
                    int[] deep = PoolLevel.deepEnd(a);
                    for (int y = deep[1]; y <= a[1]; y++) {
                        assertEquals(Tile.WATER, Tile.kind(level.tile(deep[0], y, deep[2], e)), "the deep end is water at y " + y);
                    }
                    assertNotEquals(Tile.WATER, Tile.kind(level.tile(deep[0], deep[1] - 1, deep[2], e)), "the tank has a floor");
                    // Nothing under the deck to drain into: every inside column's deck block is floor or pool water.
                    for (int x = a[0] + 1; x < a[3]; x += 2)
                        for (int z = a[2] + 1; z < a[5]; z += 2) {
                            int k = Tile.kind(level.tile(x, a[1], z, e));
                            assertNotEquals(Tile.AIR, k, "a hole in the deck at " + x + "," + z);
                        }
                    // The ring stands on solid floor, so a kerb laid in its arches holds the water in.
                    for (int x = a[0]; x <= a[3]; x++) {
                        for (int z : new int[] {a[2], a[5]}) {
                            assertNotEquals(Tile.AIR, Tile.kind(level.tile(x, a[1], z, e)));
                            assertNotEquals(Tile.WATER, Tile.kind(level.tile(x, a[1], z, e)));
                        }
                    }
                }
            }
        }
        assertTrue(checked >= 10, "lairs checked: " + checked);
    }

    /** Every Lifeguard rises with its crown first, three parts and at least three moves, Undertow among them. */
    @Test
    void lifeguardRolls() {
        Set<String> crowns = new HashSet<>();
        Map<String, Integer> moves = new HashMap<>();
        for (long seed = 0; seed < 500; seed++) {
            List<String> parts = SHEET.startParts(seed);
            assertEquals(parts, SHEET.startParts(seed), "same seed, same boss");
            assertTrue(SHEET.crowns().contains(parts.get(0)), "crown first: " + parts);
            assertEquals(SHEET.startParts(), parts.size());
            assertEquals(parts.size(), new HashSet<>(parts).size());
            Set<String> m = SHEET.moves(parts);
            assertTrue(m.contains(BossSheet.PoolMoves.UNDERTOW));
            assertTrue(m.size() >= 3, "three moves: " + parts + " " + m);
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
        assertEquals("the Lifeguard of Lane 7", String.format(SHEET.title(), 7));
        assertEquals("relicforge:lane_rope_float", SHEET.material());
    }

    /** 100 Lifeguards: each wears every part it rolled (its crown always), stands and fits the hall; stages pull fixtures on. */
    @Test
    void lifeguardBodiesWearTheirPartsAndFit() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        PoolLevel level = new PoolLevel(5);
        int[] arena = null;
        for (int r = 0; arena == null && r < 64; r++) arena = level.lairArena(r % 8, r / 8, 0);
        assertNotNull(arena);
        int roomHeight = arena[4] - arena[1] - 1, roomWidth = Math.min(arena[3] - arena[0], arena[5] - arena[2]) - 1;
        int pulled = 0;
        for (long seed = 0; seed < 100; seed++) {
            List<String> want = SHEET.startParts(seed);
            BossBodies.Rolled r = BossBodies.roll(pool, SHEET, want, seed);
            assertNotNull(r);
            assertTrue(r.parts().contains(want.get(0)), "crown worn: " + want + " -> " + r.parts());
            assertEquals(want.size(), r.parts().size(), "every part worn: " + want + " -> " + r.parts());
            assertTrue(SHEET.moves(r.parts()).size() >= 3);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, r.body());
            double h = Math.min(Mutant.MAX_HEIGHT, a.heightBlocks()), wd = Math.min(Mutant.MAX_WIDTH, a.widthBlocks());
            assertTrue(h < roomHeight && h < 9, "fits under the gallery and the ceiling: " + h);
            assertTrue(wd < roomWidth, "fits the hall: " + wd);
            // Both stages take a fixture off the room and wear it (while it has a socket for one), trying the next
            // pull when one won't go on, as DepartmentHead does.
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
        assertTrue(pulled >= 150, "stage pulls go on: " + pulled + "/200");
        // rf285 (Jams): it walks on the water (DepartmentHead.walkOnWater); its own gills are only for show.
        assertFalse(pool.get(BodyPart.Slot.FIXTURE, "gills").orElseThrow().provides().contains("aquatic"));
    }

    /** Its parts are the Pool Rooms' own: tagged with the level, drawn in its textures, never on an ordinary body. */
    @Test
    void poolPartsAreTheLevelsOwn() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> fixtures = new HashSet<>();
        for (BodyPart p : BodyGenerator.fixtures(pool, "level:pool_rooms")) fixtures.add(p.id());
        Set<String> want = new HashSet<>();
        for (String p : SHEET.parts()) {
            BodyPart.Slot slot = switch (BossSheet.slot(p)) {
                case "head" -> BodyPart.Slot.HEAD;
                case "legs" -> BodyPart.Slot.LEG;
                default -> BodyPart.Slot.FIXTURE;
            };
            BodyPart part = pool.get(slot, BossSheet.id(p)).orElseThrow(() -> new AssertionError("no part " + p));
            assertTrue(part.provides().contains("level:pool_rooms"), p);
            if (slot == BodyPart.Slot.FIXTURE) want.add(part.id());
            else assertTrue(BodyGenerator.levelGated(part), p + " must never roll on an ordinary body");
        }
        assertEquals(want, fixtures);
        for (long seed = 0; seed < 400; seed++) {
            var g = BodyGenerator.generate(pool, seed);
            assertFalse(Set.of("drain_face", "springboard_jaw").contains(g.head()), "a level's head on an ordinary body");
            assertNotEquals("lifeguard_chair", g.legL());
        }
    }

    // --- the five entries ---------------------------------------------------------------------------------------

    private final AxisPool axes = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(axes);

    private AxisEntry entry(String id) {
        for (AxisType t : AxisType.values()) {
            var e = axes.get(t, id);
            if (e.isPresent() && e.get().hasOrigin()) return e.get();
        }
        throw new AssertionError(id);
    }

    @Test
    void theFiveCarryThePoolRoomsOrigin() {
        int n = 0;
        for (AxisType axis : AxisType.values())
            for (AxisEntry e : axes.entries(axis)) if (Provenance.POOL_ROOMS.equals(e.origin())) n++;
        assertEquals(ENTRIES.size(), n);
        for (String id : ENTRIES) {
            AxisEntry e = entry(id);
            assertEquals(Provenance.POOL_ROOMS, e.origin(), id);
            assertEquals(Rarity.RARE, e.minRarity(), id);
            assertFalse(e.words().isEmpty(), id);
            assertNull(AxisJson.problem(e), id);
        }
        assertEquals(AxisType.DELIVERY, entry("lane_rope").axis());
        assertEquals("rope", entry("lane_rope").settings().look());
        assertEquals("chain", entry("lane_rope").settings().shape());
    }

    @Test
    void aLifeguardsRelicCarriesOneOfThem() {
        int[] seen = new int[ENTRIES.size()];
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of(), Provenance.POOL_ROOMS);
                // rf281 (94A): the level's floor stock may join its own entries.
                assertTrue(Provenance.originsOf(g, axes).contains(Provenance.POOL_ROOMS), "no pool entry: " + g);
                assertTrue(Set.of(Provenance.POOL_ROOMS, Provenance.floorOf(Provenance.POOL_ROOMS)).containsAll(Provenance.originsOf(g, axes)), "another origin: " + g);
                for (int i = 0; i < ENTRIES.size(); i++) {
                    String id = ENTRIES.get(i);
                    if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) seen[i]++;
                }
            }
        }
        for (int i = 0; i < ENTRIES.size(); i++) assertTrue(seen[i] > 0, ENTRIES.get(i) + " never came up");
        for (long seed = 0; seed < 2000; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed * 7919, Set.of());
            assertFalse(Provenance.originsOf(g, axes).contains(Provenance.POOL_ROOMS), "a pool entry on an ordinary relic");
        }
    }

    /** Each reads through the explainer with every line and name in the lang file; the two new phrases come up. */
    @Test
    void theyReadWell() throws IOException {
        Map<String, String> lang = lang();
        for (String id : ENTRIES) assertTrue(lang.containsKey("relicforge." + entry(id).axis().id() + "." + id), id + " has no name");
        Set<String> keys = new HashSet<>();
        Map<String, Integer> found = new HashMap<>();
        for (long seed = 0; seed < 300; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed, Set.of(), Provenance.POOL_ROOMS);
            for (PowerExplainer.Line l : PowerExplainer.explain(g, axes)) {
                keys.add(l.key());
                check(l.key(), l.args(), lang);
            }
            for (String id : ENTRIES) if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) found.merge(id, 1, Integer::sum);
        }
        assertTrue(keys.contains("explain.relicforge.delivery.look.rope"), "the rope is explained");
        assertTrue(keys.stream().anyMatch(k -> k.contains("custom")) || found.getOrDefault("wet_floor", 0) == 0);
        String said = String.valueOf(keys);
        assertTrue(said.contains("delivery.chain"), said);
        // Undertow's well says what it does in water.
        RelicGenome undertow = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("undertow"), List.of(), List.of(), List.of("water"),
                List.of(), List.of(), "x");
        assertTrue(flat(PowerExplainer.explain(undertow, axes)).contains("explain.relicforge.effect.gravity_well.drown"));
        RelicGenome deep = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of("deep_end"), List.of(),
                List.of("water"), List.of(), List.of(), "x");
        String text = flat(PowerExplainer.explain(deep, axes));
        assertTrue(text.contains("explain.relicforge.word.in_water") || text.contains("in_water"), text);
        assertTrue(text.contains("explain.relicforge.do.refund"), text);
    }

    private static String flat(List<PowerExplainer.Line> lines) {
        StringBuilder sb = new StringBuilder();
        for (PowerExplainer.Line l : lines) {
            sb.append(l.key()).append(' ');
            for (Object a : l.args()) flatArg(a, sb);
        }
        return sb.toString();
    }

    private static void flatArg(Object a, StringBuilder sb) {
        if (a instanceof PowerExplainer.Key k) {
            sb.append(k.key()).append(' ');
            for (Object x : k.args()) flatArg(x, sb);
        } else sb.append(a).append(' ');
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
