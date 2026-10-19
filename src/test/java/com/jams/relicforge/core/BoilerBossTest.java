package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.BlockShapes;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.facsimile.BodyAssembly;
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

/** rf282: the Boiler Rooms' Department Head, the Foreman: its processing hall, its body, and its five entries. */
class BoilerBossTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private static final List<String> BOILER = List.of("conveyor", "stamped", "scald", "overpressure", "quota");

    // --- the hall ---------------------------------------------------------------------------------

    /** Every lair the plan names over a grid of regions and epochs, as {rx, rz, epoch, x0, y0, z0, x1, y1, z1}. */
    private static List<int[]> lairs(BoilerLevel lv, int span, int epochs) {
        List<int[]> out = new ArrayList<>();
        for (int rx = -span; rx < span; rx++)
            for (int rz = -span; rz < span; rz++)
                for (int ep = 0; ep < epochs; ep++) {
                    int[] a = lv.lairArena(rx, rz, ep);
                    if (a != null) out.add(new int[] {rx, rz, ep, a[0], a[1], a[2], a[3], a[4], a[5]});
                }
        return out;
    }

    /** One region in each 4x4 group can hold the hall; it's open at about 60% of its epochs. */
    @Test
    void lairsAreRareAndOpenSometimes() {
        for (long seed : new long[] {1234, 77, -5}) {
            BoilerLevel lv = new BoilerLevel(seed);
            int groups = 0, open = 0;
            for (int gx = -4; gx < 4; gx++)
                for (int gz = -4; gz < 4; gz++) {
                    groups++;
                    int named = 0;
                    for (int dx = 0; dx < BoilerLevel.LAIR_GROUP; dx++)
                        for (int dz = 0; dz < BoilerLevel.LAIR_GROUP; dz++) {
                            boolean any = false;
                            for (int ep = 0; ep < 5; ep++) {
                                int[] a = lv.lairArena(gx * BoilerLevel.LAIR_GROUP + dx, gz * BoilerLevel.LAIR_GROUP + dz, ep);
                                if (a == null) continue;
                                any = true;
                                open++;
                                assertArrayEquals(a, lv.lairArena(gx * BoilerLevel.LAIR_GROUP + dx, gz * BoilerLevel.LAIR_GROUP + dz, ep), "deterministic");
                            }
                            if (any) named++;
                        }
                    assertTrue(named <= 1, "at most one lair region per group");
                }
            double rate = open / (double) (groups * 5);
            assertTrue(rate > 0.35 && rate < 0.85, "lair epochs open about 60% of the time: " + rate);
        }
    }

    /** Each hall is a sane box in its own region, two storeys tall, and drawn: its lines, its floor, its valves, room to stand. */
    @Test
    void lairArenasAreSaneAndDrawn() {
        int checked = 0;
        for (long seed : new long[] {1234, 77, -5, 900001}) {
            BoilerLevel lv = new BoilerLevel(seed);
            for (int[] l : lairs(lv, 6, 3)) {
                int[] a = {l[3], l[4], l[5], l[6], l[7], l[8]};
                String at = "seed " + seed + " region " + l[0] + "," + l[1] + " epoch " + l[2];
                int w = a[3] - a[0] + 1, d = a[5] - a[2] + 1, h = a[4] - a[1];
                assertTrue(w >= 8 && d >= 8 && w <= 48 && d <= 48, at + ": " + w + "x" + d);
                assertTrue(h >= 9, at + ": two storeys of headroom, " + h);
                assertEquals(l[0], lv.regionOf(a[0]), at);
                assertEquals(l[0], lv.regionOf(a[3]), at);
                assertEquals(l[1], lv.regionOf(a[2]), at);
                assertEquals(l[1], lv.regionOf(a[5]), at);
                Epochs ep = (rx, rz) -> rx == l[0] && rz == l[1] ? l[2] : 0;
                int[][][] t = new int[w + 2][a[4] + 2][d + 2];
                lv.fill(a[0] - 1, a[2] - 1, w + 2, d + 2, ep, (x, y, z, tile) -> {
                    if (y >= 0 && y < a[4] + 2) t[x - a[0] + 1][y][z - a[2] + 1] = tile;
                });
                int line = 0, valves = 0, floor = 0, standing = 0;
                for (int x = 0; x < w + 2; x++)
                    for (int z = 0; z < d + 2; z++) {
                        boolean inside = x >= 1 && x <= w && z >= 1 && z <= d;
                        for (int y = a[1]; y <= a[4]; y++) {
                            int k = Tile.kind(t[x][y][z]);
                            if (k == Tile.VALVE) valves++;
                            if (inside && k == Tile.PROCESS) line++;
                        }
                        if (!inside) continue;
                        if (Tile.kind(t[x][a[1]][z]) != Tile.AIR) floor++;
                        // Room for it: six blocks over the floor, or over a belt (a belt is floor to walk on), with
                        // nothing in them it can't pass through (the strip curtains and the hung forms it can).
                        boolean open = true;
                        int first = isBelt(t[x][a[1] + 1][z]) ? a[1] + 2 : a[1] + 1;
                        for (int y = first; y < first + 6; y++) if (!passable(t[x][y][z])) open = false;
                        if (open) standing++;
                    }
                assertTrue(line >= 10, at + ": its processing lines are drawn (" + line + ")");
                assertTrue(valves >= 2, at + ": at least two valves for Pressure (" + valves + ")");
                assertTrue(floor >= w * d * 0.9, at + ": a floor under it");
                assertTrue(standing >= w * d * 0.35, at + ": room for the Foreman to stand (" + standing + "/" + w * d + ")");
                checked++;
            }
        }
        assertTrue(checked >= 20, "enough halls looked at: " + checked);
    }

    private static boolean isBelt(int tile) {
        return Tile.kind(tile) == Tile.PROCESS && (Tile.piecePart(tile) == Tile.LINE_BELT || Tile.piecePart(tile) == Tile.LINE_BLADE);
    }

    private static boolean passable(int tile) {
        int k = Tile.kind(tile);
        if (k == Tile.AIR) return true;
        int p = Tile.piecePart(tile);
        return k == Tile.PROCESS && (p == Tile.LINE_FORM || p == Tile.LINE_FORM_LOW || p == Tile.LINE_CURTAIN);
    }

    // --- the Foreman ------------------------------------------------------------------------------

    @Test
    void foremanRolls() {
        BossSheet sheet = BossSheet.BOILER;
        assertSame(sheet, BossSheet.of("boiler_rooms"));
        Set<String> crowns = new HashSet<>();
        for (long seed = 0; seed < 500; seed++) {
            List<String> parts = sheet.startParts(seed);
            assertEquals(sheet.startParts(seed), parts);
            assertTrue(sheet.crowns().contains(parts.get(0)), "crown first");
            assertEquals(sheet.startParts(), parts.size());
            Set<String> moves = sheet.moves(parts);
            assertTrue(moves.contains(BossSheet.BoilerMoves.LINE_SPEED));
            assertTrue(moves.size() >= 3, parts + " " + moves);
            crowns.add(parts.get(0));
            for (int stage = 1; stage <= 2; stage++) {
                String p = sheet.pull(parts, stage);
                if (p == null) break;
                assertEquals("fixture", BossSheet.slot(p));
                parts = new ArrayList<>(parts);
                parts.add(p);
            }
        }
        assertEquals(sheet.crowns().size(), crowns.size(), "every crown turns up");
        assertEquals("the Foreman of Line %s", sheet.title());
        assertEquals("relicforge:pressure_gauge", sheet.material());
        assertEquals(Rarity.RARE, sheet.relic());
    }

    /** 100 Foremen: each wears every part it rolled (its crown always) and stands under its hall's roof. */
    @Test
    void foremanBodiesWearTheirPartsAndFit() throws IOException {
        BodyPool bodies = FacsimileTest.pool();
        BossSheet sheet = BossSheet.BOILER;
        int lowest = Integer.MAX_VALUE;
        for (int[] l : lairs(new BoilerLevel(1234), 6, 2)) lowest = Math.min(lowest, l[7] - l[4]);
        for (String p : sheet.parts()) assertTrue(bodies.get(com.jams.relicforge.core.facsimile.BodyPart.Slot.byId(BossSheet.slot(p)), BossSheet.id(p)).isPresent(), "part " + p + " exists");
        for (long seed = 0; seed < 100; seed++) {
            List<String> want = sheet.startParts(seed);
            BossBodies.Rolled r = BossBodies.roll(bodies, sheet, want, seed);
            assertNotNull(r);
            assertTrue(r.parts().contains(want.get(0)), "crown worn: " + want + " -> " + r.parts());
            assertEquals(want.size(), r.parts().size(), "every part worn: " + want + " -> " + r.parts());
            assertTrue(sheet.moves(r.parts()).size() >= 3);
            BodyAssembly.Assembled a = BodyAssembly.assemble(bodies, r.body());
            double h = Math.min(Mutant.MAX_HEIGHT, a.heightBlocks());
            assertTrue(h < lowest, "fits under the hall's roof: " + h + " < " + lowest);
        }
    }

    // --- its entries ------------------------------------------------------------------------------

    @Test
    void theBoilerRoomsFiveCarryTheirOriginAndAreValid() {
        int n = 0;
        for (AxisType axis : AxisType.values()) {
            for (AxisEntry e : pool.entries(axis)) {
                if (!e.hasOrigin() || !e.origin().equals(Provenance.BOILER_ROOMS)) continue;
                n++;
                assertTrue(BOILER.contains(e.id()), e.id());
                assertEquals(Rarity.RARE, e.minRarity(), e.id());
                assertFalse(e.words().isEmpty(), e.id() + " needs words");
                assertNull(AxisJson.problem(e), e.id());
                assertNull(DeliverySpec.problem(e), e.id());
            }
        }
        assertEquals(BOILER.size(), n);
    }

    @Test
    void aBoilerRelicCarriesItsEntriesAndIsExplained() throws IOException {
        RelicGenerator gen = new RelicGenerator(pool);
        Map<String, String> lang = lang();
        int[] seen = new int[BOILER.size()];
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of(), Provenance.BOILER_ROOMS);
                // rf281 (94A): the level's floor stock may join its own entries.
                assertTrue(Provenance.originsOf(g, pool).contains(Provenance.BOILER_ROOMS), "no boiler entry: " + g);
                assertTrue(Set.of(Provenance.BOILER_ROOMS, Provenance.floorOf(Provenance.BOILER_ROOMS)).containsAll(Provenance.originsOf(g, pool)), "another origin: " + g);
                for (int i = 0; i < BOILER.size(); i++) {
                    String id = BOILER.get(i);
                    if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) seen[i]++;
                }
                List<PowerExplainer.Line> lines = PowerExplainer.explain(g, pool);
                for (PowerExplainer.Line line : lines) {
                    String template = lang.get(line.key());
                    assertNotNull(template, "missing lang " + line.key());
                    assertEquals(line.args().size(), template.replace("%%", "").split("%s", -1).length - 1, line.key());
                }
                if (g.delivery().equals("conveyor")) {
                    assertTrue(lines.stream().anyMatch(l -> l.key().endsWith("delivery.shape.area.belt")), "the belt is explained: " + g);
                }
                // Its hits are steam, whatever the element; a form that strikes nothing (a bridge, a dome) names no type at all.
                if (g.payloads().contains("scald")) {
                    for (PowerExplainer.Line l : lines) for (Object a : l.args()) {
                        if (a instanceof PowerExplainer.Key k && k.key().contains("damage_type.") && l.key().contains(".damage.")) {
                            assertTrue(k.key().endsWith("damage_type.steam"), "steam is named: " + g);
                        }
                    }
                    if (!List.of("bridge", "dome").contains(g.form())) {
                        assertTrue(lines.stream().anyMatch(l -> l.args().stream().anyMatch(a -> a instanceof PowerExplainer.Key k
                                && k.key().endsWith("damage_type.steam"))), "steam is named: " + g);
                    }
                }
            }
        }
        for (int i = 0; i < BOILER.size(); i++) assertTrue(seen[i] > 0, BOILER.get(i) + " never came up");
        for (String id : BOILER) {
            String axis = pool.get(AxisType.DELIVERY, id).isPresent() ? "delivery" : pool.get(AxisType.PAYLOAD, id).isPresent() ? "payload" : "motif";
            assertTrue(lang.containsKey("relicforge." + axis + "." + id), "lang name for " + id);
        }
    }

    @Test
    void ordinaryRelicsNeverRollThem() {
        RelicGenerator gen = new RelicGenerator(pool);
        for (Rarity r : Rarity.values())
            for (long seed = 0; seed < 1500; seed++) {
                RelicGenome g = gen.generate(r, seed * 7919 + r.ordinal(), Set.of());
                assertTrue(Provenance.originsOf(g, pool).isEmpty(), g.toString());
            }
    }

    /** The scald's hit is steam (not fire: nothing resists it as fire); a damage type has to be one of the mod's. */
    @Test
    void steamIsADamageTypeOfItsOwn() {
        assertTrue(ElementBook.DAMAGE_TYPES.contains("steam"));
        assertEquals("", ElementBook.resistedAs("steam"), "fire resistance doesn't stop steam");
        assertEquals("steam", EffectProfile.hitType(List.of("scald"), pool));
        assertEquals("", EffectProfile.hitType(List.of("stamped"), pool));
        AxisEntry scald = pool.require(AxisType.PAYLOAD, "scald");
        assertEquals(0.7, Primitives.hitShare(scald.effects()), 1e-9);
        AxisEntry bad = new AxisEntry("bad_steam", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of("Bad"),
                List.of(EffectSpec.of("damage", "share", 0.5, "type", "hot_water")), List.of(), "");
        assertNotNull(AxisJson.problem(bad));
    }

    /** The conveyor's belt: a line of blocks straight ahead, settling on the ground, and "belt" only on an area. */
    @Test
    void theConveyorsLineAndBelt() {
        List<int[]> east = BlockShapes.offsets("line", 2, 6, 1, 1, 0);
        assertEquals(6, east.size());
        for (int i = 0; i < 6; i++) assertArrayEquals(new int[] {i, 0, 0}, east.get(i));
        assertTrue(BlockShapes.follows("line"));
        assertTrue(Primitives.REPLACE_WORDS.contains("ground"));
        assertEquals(6, pool.require(AxisType.DELIVERY, "conveyor").settings().num("belt", 2, 0), 1e-9);
        AxisEntry fan = pool.require(AxisType.DELIVERY, "fan");
        assertNotNull(AxisJson.problem(fan.withSettings(DeliverySpec.of("cone", "", "belt", 4))), "a belt is an area's");
        assertNotNull(DeliverySpec.problem(DeliverySpec.of("area", "", "belt", 40)), "too long");
        assertNull(DeliverySpec.problem(DeliverySpec.of("area", "", "belt", 4)));
    }

    private static Map<String, String> lang() throws IOException {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Map<String, String> out = new HashMap<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"").matcher(json);
        while (m.find()) out.put(m.group(1), m.group(2));
        return out;
    }
}
