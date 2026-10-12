package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.Puppets;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf289: the Mall's Department Head, the Floorwalker: its lair in an atrium, its knot and puppets, and its five relic entries. */
class MallBossTest {
    private static final long SEED = 4242;
    private static final List<String> ENTRIES = List.of("window_display", "five_finger_discount", "closing_time", "clearance", "mannequin_challenge");

    // --- the lair ---------------------------------------------------------------------------------

    /** One region in each 4x4 group holds a lair, open at about 60% of its epochs; its arena is a three-storey atrium. */
    @Test
    void lairArenasAreSaneOverAGrid() {
        MallLevel level = new MallLevel(SEED);
        int span = level.span(), open = 0, groups = 0;
        for (int gx = -4; gx < 4; gx++)
            for (int gz = -4; gz < 4; gz++) {
                groups++;
                Set<String> named = new HashSet<>();
                for (int dx = 0; dx < MallLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < MallLevel.LAIR_GROUP; dz++)
                        for (int ep = 0; ep < 5; ep++) {
                            int rx = gx * MallLevel.LAIR_GROUP + dx, rz = gz * MallLevel.LAIR_GROUP + dz;
                            int[] a = level.lairArena(rx, rz, ep);
                            assertEquals(level.lair(rx, rz, ep), a != null, "an arena exactly where there's a lair");
                            if (a == null) continue;
                            open++;
                            named.add(rx + "," + rz);
                            assertEquals(6, a.length);
                            assertEquals(level.base(0), a[1], "the floor is the ground storey's");
                            assertEquals(a[1] + MallLevel.FLOORS * MallLevel.STOREY - 1, a[4], "up to the skylight, three storeys");
                            int w = a[3] - a[0], d = a[5] - a[2];
                            assertTrue(Math.min(w, d) >= 2 * MallLevel.MIN_CELL, "two cells across at least: " + w + "x" + d);
                            assertTrue(Math.min(w, d) - 2 - 2 * MallLevel.GALLERY >= 6, "an open middle for the knot: " + w + "x" + d);
                            assertTrue(a[0] >= rx * span && a[3] < (rx + 1) * span && a[2] >= rz * span && a[5] < (rz + 1) * span,
                                    "inside its region");
                        }
                assertTrue(named.size() <= 1, "one lair region per group: " + named);
            }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.35 && rate < 0.85, "open about 60% of epochs: " + rate);
    }

    /**
     * A lair's atrium is drawn for it: mannequins along its walls and round the middle on the ground floor, the middle open
     * from the first gallery up to the skylight (the knot's track), and the place says it's a lair.
     */
    @Test
    void lairsAreFoundAndDrawn() {
        MallLevel level = new MallLevel(SEED);
        int lairs = 0, plain = 0;
        for (int rx = -8; rx < 8 && (lairs < 6 || plain < 3); rx++)
            for (int rz = -8; rz < 8 && (lairs < 6 || plain < 3); rz++) {
                int ep = Math.floorMod(rx * 3 + rz, 3);
                boolean lair = level.lair(rx, rz, ep);
                if (lair ? lairs >= 6 : plain >= 3) continue;
                Region r = new Region(level, rx, rz, ep);
                if (lair) {
                    lairs++;
                    int[] a = level.lairArena(rx, rz, ep);
                    int y = a[1] + 1;
                    int feet = 0, tops = 0;
                    for (int x = a[0]; x <= a[3]; x++)
                        for (int z = a[2]; z <= a[5]; z++) {
                            int t = r.at(x, y, z);
                            if (Tile.kind(t) != Tile.MALL_FIXTURE || Tile.piecePart(t) != Tile.FIX_MANNEQUIN) continue;
                            feet++;
                            int top = r.at(x, y + 1, z);
                            if (Tile.kind(top) == Tile.MALL_FIXTURE && Tile.piecePart(top) == Tile.FIX_MANNEQUIN_TOP) tops++;
                        }
                    assertTrue(feet >= Puppets.MOST, "enough mannequins to string up: " + feet);
                    assertEquals(feet, tops, "every mannequin whole");
                    // The knot's track: the middle open from the first gallery's level up to the skylight.
                    int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2;
                    for (int yy = a[1] + MallLevel.STOREY + 1; yy < a[4]; yy++) {
                        assertTrue(Tile.open(r.at(cx, yy, cz)), "open over the atrium at " + yy + " " + java.util.Arrays.toString(a));
                    }
                    // Open enough to fight in on the ground floor.
                    int clear = 0, all = 0;
                    for (int x = a[0] + 1; x < a[3]; x++)
                        for (int z = a[2] + 1; z < a[5]; z++) {
                            all++;
                            if (Tile.open(r.at(x, y, z)) && Tile.open(r.at(x, y + 1, z))) clear++;
                        }
                    assertTrue(clear > all * 0.5, "mostly open: " + clear + "/" + all);
                    assertTrue(level.describe(a[0] + 1, y, a[2] + 1, (x, z) -> ep).contains("lair"));
                } else {
                    plain++;
                    assertFalse(level.describe(rx * level.span() + 1, 1, rz * level.span() + 1, (x, z) -> ep).contains("lair"));
                }
            }
        assertTrue(lairs >= 3 && plain >= 3, "found " + lairs + " lairs");
    }

    /** One region, filled at one epoch. */
    private static final class Region {
        final int x0, z0, n, h;
        final int[] tiles;

        Region(MallLevel level, int rx, int rz, int ep) {
            n = level.span();
            h = level.height();
            x0 = rx * n;
            z0 = rz * n;
            tiles = new int[n * n * h];
            level.fill(x0, z0, n, n, (x, z) -> ep, (x, y, z, t) -> {
                if (y >= 0 && y < h && x >= x0 && z >= z0 && x < x0 + n && z < z0 + n) tiles[(x - x0) + n * ((z - z0) + n * y)] = t;
            });
        }

        int at(int x, int y, int z) {
            return tiles[(x - x0) + n * ((z - z0) + n * y)];
        }
    }

    // --- the boss ---------------------------------------------------------------------------------

    @Test
    void theSheetIsRegistered() {
        BossSheet s = BossSheet.of("mall");
        assertNotNull(s);
        assertEquals("floorwalker", s.role());
        assertEquals(Provenance.MALL, s.origin());
        assertEquals(420, s.health());
        assertEquals(Rarity.RARE, s.relic());
        assertEquals("relicforge:mannequin_hand", s.material());
        assertEquals(BossSheet.MallMoves.DISPLAY, s.signature());
        assertEquals(Set.of("display", "closing_time", "clearance", "escalator", "mark_down"), new HashSet<>(s.partMoves().values()));
    }

    /** Every Floorwalker rises as the knot (shutter, head, arms, skin) on one of its tracks, with three moves or more. */
    @Test
    void floorwalkerRolls() {
        BossSheet sheet = BossSheet.MALL;
        Map<String, Integer> crowns = new HashMap<>();
        for (long seed = 0; seed < 500; seed++) {
            List<String> parts = sheet.startParts(seed);
            assertEquals(sheet.startParts(seed), parts, "same seed, same boss");
            String crown = parts.get(0);
            assertTrue(sheet.crowns().stream().anyMatch(c -> c.split("\\+")[0].equals(crown)), "crown first: " + parts);
            for (String p : List.of("fixture:shutter_chest", "head:mannequin_head", "fixture:arm_knot", "skin:mannequin")) {
                assertTrue(parts.contains(p), "the knot comes with every track: " + parts);
            }
            assertEquals(parts.size(), new HashSet<>(parts).size(), "no part twice");
            Set<String> moves = sheet.moves(parts);
            assertTrue(moves.contains(sheet.signature()));
            assertTrue(moves.size() >= 3, "three moves: " + parts + " " + moves);
            crowns.merge(crown, 1, Integer::sum);
        }
        assertEquals(3, crowns.size(), "every track turns up: " + crowns);
        assertTrue(crowns.get("legs:trolley_hangers") > 175, "the trolley is the default: " + crowns);
    }

    /** 100 Floorwalkers: each wears every part it rolled (its crown always), with three moves, and hangs in the atrium. */
    @Test
    void floorwalkerBodiesWearTheirCrowns() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BossSheet sheet = BossSheet.MALL;
        for (long seed = 0; seed < 100; seed++) {
            List<String> want = sheet.startParts(seed);
            BossBodies.Rolled r = BossBodies.roll(pool, sheet, want, seed);
            assertNotNull(r);
            assertTrue(r.parts().contains(want.get(0)), "crown worn: " + want + " -> " + r.parts());
            assertEquals(want.size(), r.parts().size(), "every part worn: " + want + " -> " + r.parts());
            assertEquals("mannequin", r.body().skin());
            assertEquals("mannequin_head", r.body().head());
            assertTrue(sheet.moves(r.parts()).size() >= 3);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, r.body());
            double h = Math.min(Mutant.MAX_HEIGHT, a.heightBlocks());
            // Hung from the skylight it has to clear the ground floor's heads with room to come down.
            assertTrue(h < MallLevel.FLOORS * MallLevel.STOREY - 1 - 4, "fits the atrium's height: " + h);
        }
    }

    /** Its stages take the mannequins, the shutters, then a sign, while there's a fixture left. */
    @Test
    void stagesPullTheRoom() {
        BossSheet sheet = BossSheet.MALL;
        for (long seed = 0; seed < 200; seed++) {
            List<String> has = new ArrayList<>(sheet.startParts(seed));
            for (int stage = 1; stage <= 2; stage++) {
                String p = sheet.pull(has, stage);
                assertNotNull(p, "always another fixture to take: " + has);
                assertEquals("fixture", BossSheet.slot(p));
                assertFalse(has.contains(p));
                has.add(p);
            }
        }
    }

    // --- the puppets ------------------------------------------------------------------------------

    /** Four to six to start, one more a stage, eight at most; each a share of its health; half damage behind three. */
    @Test
    void puppetNumbers() {
        Set<Integer> starts = new HashSet<>();
        for (long seed = 0; seed < 300; seed++) {
            int c = Puppets.count(seed, 0);
            starts.add(c);
            assertTrue(c >= Puppets.FEWEST && c <= Puppets.MOST_AT_START, "start " + c);
            assertEquals(Math.min(Puppets.MOST, c + 1), Puppets.count(seed, 1));
            assertEquals(Math.min(Puppets.MOST, c + 2), Puppets.count(seed, 2));
            assertTrue(Puppets.count(seed, 5) <= Puppets.MOST);
        }
        assertEquals(Set.of(4, 5, 6), starts);
        assertEquals(10f, Puppets.knotHurt(20, 3));
        assertEquals(20f, Puppets.knotHurt(20, 2));
        assertTrue(Puppets.low(2) && !Puppets.low(3));
        assertTrue(Puppets.health(420) >= Puppets.MIN_HEALTH && Puppets.health(420) < 420 * 0.1);
        assertTrue(Puppets.regrowTicks(2) < Puppets.regrowTicks(0));
    }

    /** A puppet is one of the Mall's mannequins on legs: person-sized, its blank head, mannequin skin, dressed or bare. */
    @Test
    void puppetBodies() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<Integer> dressed = new HashSet<>();
        for (long seed = 0; seed < 60; seed++) {
            BodyGenome g = BossBodies.puppet(pool, seed);
            assertEquals("mannequin", g.skin());
            assertEquals("mannequin_head", g.head());
            dressed.add(g.fixtures().size());
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            assertTrue(a.heightBlocks() > 1.7 && a.heightBlocks() < 2.6, "person-sized: " + a.heightBlocks());
        }
        assertTrue(dressed.contains(0) && dressed.contains(1), "some bare, some dressed: " + dressed);
    }

    // --- its relics -------------------------------------------------------------------------------

    @Test
    void theMallsFiveCarryItsOriginAndAreValid() {
        AxisPool pool = DefaultAxisPool.create();
        Set<String> found = new HashSet<>();
        for (AxisType axis : AxisType.values())
            for (AxisEntry e : pool.entries(axis)) {
                if (!e.hasOrigin() || !e.origin().equals(Provenance.MALL)) continue;
                found.add(e.id());
                assertEquals(Rarity.RARE, e.minRarity(), e.id());
                assertFalse(e.words().isEmpty(), e.id() + " needs words");
                assertNull(AxisJson.problem(e), e.id());
            }
        assertEquals(new HashSet<>(ENTRIES), found);
        assertTrue(DeliverySpec.LOOKS.contains("mannequin"));
        assertEquals("mannequin", pool.get(AxisType.DELIVERY, "window_display").orElseThrow().settings().look());
    }

    /** A Mall relic always carries one of its five, and each of them turns up; all of them read through the explainer. */
    @Test
    void mallRelicsCarryAndExplainTheirEntries() throws IOException {
        AxisPool pool = DefaultAxisPool.create();
        RelicGenerator gen = new RelicGenerator(pool);
        Map<String, String> lang = lang();
        Map<String, RelicGenome> example = new HashMap<>();
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of(), Provenance.MALL);
                assertTrue(Provenance.originsOf(g, pool).contains(Provenance.MALL), "no mall entry: " + g);
                assertTrue(Set.of(Provenance.MALL, Provenance.floorOf(Provenance.MALL)).containsAll(Provenance.originsOf(g, pool)), "another origin: " + g);
                for (String id : ENTRIES) {
                    if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) example.putIfAbsent(id, g);
                }
                checkLines(PowerExplainer.explain(g, pool), lang);
            }
        }
        assertEquals(new HashSet<>(ENTRIES), example.keySet(), "each turns up");
        assertTrue(says(example.get("window_display"), pool, "explain.relicforge.delivery.look.mannequin"));
        for (String id : ENTRIES) {
            String kind = pool.get(AxisType.DELIVERY, id).isPresent() ? "delivery" : pool.get(AxisType.PAYLOAD, id).isPresent() ? "payload" : "motif";
            assertNotNull(lang.get("relicforge." + kind + "." + id), "a name for " + id);
        }
        if (Boolean.getBoolean("mall.print")) {
            for (String id : ENTRIES) {
                System.out.println("== " + id);
                for (PowerExplainer.Line l : PowerExplainer.explain(example.get(id), pool)) System.out.println("  " + render(l.key(), l.args(), lang));
            }
        }
    }

    /** The boss's own words are there: its title, its badge, its Requisition, its wake and its PA lines. */
    @Test
    void itsWordsAreThere() throws IOException {
        Map<String, String> lang = lang();
        for (String k : List.of("entity.relicforge.department_head.floorwalker", "item.relicforge.name_badge.level.mall",
                "item.relicforge.requisition_mall", "item.relicforge.requisition_mall.desc", "item.relicforge.requisition_mall.wrong_level",
                "message.relicforge.backrooms.boss.wake.mall", "item.relicforge.mannequin_hand",
                "message.relicforge.backrooms.boss.floorwalker.closing", "message.relicforge.backrooms.boss.floorwalker.clearance",
                "message.relicforge.backrooms.boss.floorwalker.marked")) {
            assertNotNull(lang.get(k), "missing lang " + k);
        }
        assertTrue(Files.exists(Path.of("src/main/resources/data/relicforge/recipes/requisition_mall.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/models/item/mannequin_hand.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/models/item/requisition_mall.json")));
    }

    private static boolean says(RelicGenome g, AxisPool pool, String key) {
        for (PowerExplainer.Line l : PowerExplainer.explain(g, pool)) if (mentions(l.key(), l.args(), key)) return true;
        return false;
    }

    private static boolean mentions(String k, List<Object> args, String key) {
        if (k.equals(key)) return true;
        for (Object a : args) if (a instanceof PowerExplainer.Key kk && mentions(kk.key(), kk.args(), key)) return true;
        return false;
    }

    private static Map<String, String> lang() throws IOException {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Map<String, String> out = new HashMap<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"").matcher(json);
        while (m.find()) out.put(m.group(1), m.group(2));
        return out;
    }

    private static void checkLines(List<PowerExplainer.Line> lines, Map<String, String> lang) {
        for (PowerExplainer.Line l : lines) check(l.key(), l.args(), lang);
    }

    private static void check(String key, List<Object> args, Map<String, String> lang) {
        for (String vanilla : List.of("effect.minecraft.", "entity.minecraft.", "block.minecraft.", "attribute.name.", "enchantment.minecraft.",
                "biome.minecraft.")) if (key.startsWith(vanilla)) return;
        String t = lang.get(key);
        assertNotNull(t, "missing lang " + key);
        assertEquals(args.size(), t.replace("%%", "").split("%s", -1).length - 1, key + " argument count");
        for (Object a : args) if (a instanceof PowerExplainer.Key k) check(k.key(), k.args(), lang);
    }

    private static String render(String key, List<Object> args, Map<String, String> lang) {
        String t = lang.getOrDefault(key, key);
        StringBuilder out = new StringBuilder();
        int i = 0, from = 0;
        for (int at = t.indexOf("%s"); at >= 0; at = t.indexOf("%s", from)) {
            out.append(t, from, at);
            Object a = i < args.size() ? args.get(i++) : "?";
            out.append(a instanceof PowerExplainer.Key k ? render(k.key(), k.args(), lang)
                    : a instanceof PowerExplainer.Literal l ? l.text() : String.valueOf(a));
            from = at + 2;
        }
        return out.append(t.substring(from)).toString().replace("%%", "%");
    }
}
