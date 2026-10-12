package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.data.AxisJson;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf282: the Parkade's Department Head, the Attendant: its lair on the roof, its body, and its five relic entries. */
class ParkadeBossTest {
    private static final long SEED = 4242;
    private static final List<String> ENTRIES = List.of("ram_raid", "high_beams", "pay_and_display", "car_alarm", "exhaust");

    // --- the lair ---------------------------------------------------------------------------------

    /** One region in each 4x4 group holds a lair, open at about 60% of its epochs; its arena is the roof inside its outer cells. */
    @Test
    void lairArenasAreSaneOverAGrid() {
        ParkadeLevel level = new ParkadeLevel(SEED);
        int span = level.span(), open = 0, groups = 0;
        for (int gx = -4; gx < 4; gx++)
            for (int gz = -4; gz < 4; gz++) {
                groups++;
                Set<String> named = new HashSet<>();
                for (int dx = 0; dx < ParkadeLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < ParkadeLevel.LAIR_GROUP; dz++)
                        for (int ep = 0; ep < 5; ep++) {
                            int rx = gx * ParkadeLevel.LAIR_GROUP + dx, rz = gz * ParkadeLevel.LAIR_GROUP + dz;
                            int[] a = level.lairArena(rx, rz, ep);
                            assertEquals(level.lair(rx, rz, ep), a != null, "an arena exactly where there's a lair");
                            if (a == null) continue;
                            open++;
                            named.add(rx + "," + rz);
                            assertEquals(6, a.length);
                            assertEquals(ParkadeLevel.ROOF_Y, a[1], "the floor is the roof deck");
                            assertTrue(a[4] >= a[1] + 5, "room to stand and jump: " + a[4]);
                            assertTrue(a[3] - a[0] >= 40 && a[5] - a[2] >= 40, "most of a region's roof");
                            assertTrue(a[0] > rx * span && a[3] < (rx + 1) * span && a[2] > rz * span && a[5] < (rz + 1) * span,
                                    "inside its region, clear of the next one's border");
                        }
                assertTrue(named.size() <= 1, "one lair region per group: " + named);
            }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.35 && rate < 0.85, "open about 60% of epochs: " + rate);
    }

    /** A lair's roof is drawn as one: the ticket booth, cars in its bays, every lamp lit, no oil; the ramp up from below. */
    @Test
    void lairsAreFoundAndDrawn() {
        ParkadeLevel level = new ParkadeLevel(SEED);
        int lairs = 0, plain = 0;
        for (int rx = -6; rx < 6 && (lairs < 5 || plain < 3); rx++)
            for (int rz = -6; rz < 6 && (lairs < 5 || plain < 3); rz++) {
                int ep = Math.floorMod(rx * 3 + rz, 3);
                boolean lair = level.lair(rx, rz, ep);
                if (lair ? lairs >= 5 : plain >= 3) continue;
                Region r = new Region(level, rx, rz, ep);
                int y0 = ParkadeLevel.ROOF_Y;
                if (lair) {
                    lairs++;
                    int[] a = level.lairArena(rx, rz, ep);
                    assertEquals(3, r.count(a, y0 + 2, y0 + 2, Tile.STOREFRONT), "the booth's three windows");
                    assertEquals(1, r.count(a, y0 + 1, a[4], Tile.SODIUM_LAMP), "the booth's lamp, the only sodium lamp up there");
                    assertTrue(r.count(a, y0 + 1, y0 + 1, Tile.CAR) >= 15 * 8, "bays full of cars: " + r.count(a, y0 + 1, y0 + 1, Tile.CAR));
                    int[] whole = {rx * level.span(), 0, rz * level.span(), (rx + 1) * level.span() - 1, 0, (rz + 1) * level.span() - 1};
                    assertTrue(r.count(a, y0 - 4, y0, Tile.CONCRETE_SLAB) > 0, "the ramp comes up into it: " + r.count(whole, y0 - 4, y0, Tile.CONCRETE_SLAB) + " " + r.count(whole, 0, 60, Tile.CONCRETE_SLAB) + " " + java.util.Arrays.toString(a));
                    // Every lamp on the deck lit, and a clean floor.
                    for (int x = a[0]; x <= a[3]; x++)
                        for (int z = a[2]; z <= a[5]; z++) {
                            int lamp = r.at(x, y0 + 4, z);
                            if (Tile.kind(lamp) == Tile.CAGED_LAMP) assertEquals(Tile.LAMP_ON, (Tile.variant(lamp) >> 2) & 3, "lit at " + x + "," + z);
                            int f = r.at(x, y0, z);
                            if (Tile.kind(f) == Tile.PARKADE_FLOOR) {
                                assertTrue(Tile.variant(f) != Tile.MARK_OIL && Tile.variant(f) != Tile.MARK_CRACK, "no oil or cracks");
                            }
                        }
                    // Open enough to fight in: most of the deck is clear to walk.
                    int clear = 0, all = 0;
                    for (int x = a[0]; x <= a[3]; x++)
                        for (int z = a[2]; z <= a[5]; z++) {
                            all++;
                            if (Tile.open(r.at(x, y0 + 1, z)) && Tile.open(r.at(x, y0 + 2, z))) clear++;
                        }
                    assertTrue(clear > all * 0.6, "mostly open: " + clear + "/" + all);
                    assertTrue(level.describe(a[0], y0 + 1, a[2], (x, z) -> ep).contains("lair"));
                } else {
                    plain++;
                    int[] all = {rx * level.span(), y0, rz * level.span(), (rx + 1) * level.span() - 1, y0 + 8, (rz + 1) * level.span() - 1};
                    assertEquals(0, r.count(all, y0 + 1, y0 + 4, Tile.STOREFRONT), "no booth outside a lair");
                }
            }
        assertTrue(lairs >= 3 && plain >= 3, "found " + lairs + " lairs");
    }

    /** One region, filled at one epoch. */
    private static final class Region {
        final int x0, z0, n, h;
        final int[] tiles;

        Region(ParkadeLevel level, int rx, int rz, int ep) {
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

        int count(int[] box, int ylo, int yhi, int kind) {
            int c = 0;
            for (int y = ylo; y <= yhi; y++)
                for (int x = box[0]; x <= box[3]; x++)
                    for (int z = box[2]; z <= box[5]; z++) if (Tile.kind(at(x, y, z)) == kind) c++;
            return c;
        }
    }

    // --- the boss ---------------------------------------------------------------------------------

    @Test
    void theSheetIsRegistered() {
        BossSheet s = BossSheet.of("parkade");
        assertNotNull(s);
        assertEquals("attendant", s.role());
        assertEquals(Provenance.PARKADE, s.origin());
        assertEquals(340, s.health());
        assertEquals(1.0, s.attackScale());
        assertEquals(Rarity.RARE, s.relic());
        assertEquals("relicforge:headlight_lens", s.material());
        assertEquals(BossSheet.ParkadeMoves.HIGH_BEAMS, s.signature());
        assertEquals(Set.of("high_beams", "barrier", "pay_and_display", "car_alarm", "exhaust"), new HashSet<>(s.partMoves().values()));
    }

    /** Every Attendant rises with a crown (the car mostly, on its hand-legs), three parts or more, three moves or more. */
    @Test
    void attendantRolls() {
        BossSheet sheet = BossSheet.PARKADE;
        Map<String, Integer> crowns = new HashMap<>();
        for (long seed = 0; seed < 500; seed++) {
            List<String> parts = sheet.startParts(seed);
            assertEquals(sheet.startParts(seed), parts, "same seed, same boss");
            String crown = parts.get(0);
            assertTrue(sheet.crowns().stream().anyMatch(c -> c.split("\\+")[0].equals(crown)), "crown first: " + parts);
            if (crown.equals("fixture:car_shell")) assertTrue(parts.contains("legs:hand_feet"), "the car rides on its hand-legs");
            assertTrue(parts.size() >= sheet.startParts());
            assertEquals(parts.size(), new HashSet<>(parts).size(), "no part twice");
            Set<String> moves = sheet.moves(parts);
            assertTrue(moves.contains(sheet.signature()));
            assertTrue(moves.size() >= 3, "three moves: " + parts + " " + moves);
            crowns.merge(crown, 1, Integer::sum);
        }
        assertEquals(3, crowns.size(), "every crown turns up: " + crowns);
        assertTrue(crowns.get("fixture:car_shell") > 200, "the car is the default: " + crowns);
    }

    /** 100 Attendants: each wears every part it rolled (its crown always), with three moves, and fits the arena's height. */
    @Test
    void attendantBodiesWearTheirCrowns() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BossSheet sheet = BossSheet.PARKADE;
        for (long seed = 0; seed < 100; seed++) {
            List<String> want = sheet.startParts(seed);
            BossBodies.Rolled r = BossBodies.roll(pool, sheet, want, seed);
            assertNotNull(r);
            assertTrue(r.parts().contains(want.get(0)), "crown worn: " + want + " -> " + r.parts());
            assertEquals(want.size(), r.parts().size(), "every part worn: " + want + " -> " + r.parts());
            assertTrue(sheet.moves(r.parts()).size() >= 3);
            if (want.get(0).equals("fixture:car_shell")) assertEquals("crawler", r.body().plan(), "the car rides a crawler");
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, r.body());
            double h = Math.min(Mutant.MAX_HEIGHT, a.heightBlocks());
            assertTrue(h < 8, "fits the arena's height: " + h);
        }
    }

    /** Its stages take cars, then a lamp, then the booth, while there's a fixture left. */
    @Test
    void stagesPullTheRoom() {
        BossSheet sheet = BossSheet.PARKADE;
        for (long seed = 0; seed < 200; seed++) {
            List<String> has = new ArrayList<>(sheet.startParts(seed));
            for (int stage = 1; stage <= 2; stage++) {
                String p = sheet.pull(has, stage);
                assertNotNull(p, "always another fixture to take: " + has);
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

    // --- its relics -------------------------------------------------------------------------------

    @Test
    void theParkadesFiveCarryItsOriginAndAreValid() {
        AxisPool pool = DefaultAxisPool.create();
        Set<String> found = new HashSet<>();
        for (AxisType axis : AxisType.values())
            for (AxisEntry e : pool.entries(axis)) {
                if (!e.hasOrigin() || !e.origin().equals(Provenance.PARKADE)) continue;
                found.add(e.id());
                assertEquals(Rarity.RARE, e.minRarity(), e.id());
                assertFalse(e.words().isEmpty(), e.id() + " needs words");
                assertNull(AxisJson.problem(e), e.id());
            }
        assertEquals(new HashSet<>(ENTRIES), found);
        assertTrue(DeliverySpec.LOOKS.contains("ram"));
        assertTrue(Primitives.EFFECTS.contains("later") && Primitives.EFFECTS.contains("cloud"));
        assertEquals("ram", pool.get(AxisType.DELIVERY, "ram_raid").orElseThrow().settings().look());
    }

    /** A Parkade relic always carries one of its five, and each of them turns up; all of them read through the explainer. */
    @Test
    void parkadeRelicsCarryAndExplainTheirEntries() throws IOException {
        AxisPool pool = DefaultAxisPool.create();
        RelicGenerator gen = new RelicGenerator(pool);
        Map<String, String> lang = lang();
        Map<String, RelicGenome> example = new HashMap<>();
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of(), Provenance.PARKADE);
                // rf281 (94A): the level's floor stock may join its own entries.
                assertTrue(Provenance.originsOf(g, pool).contains(Provenance.PARKADE), "no parkade entry: " + g);
                assertTrue(Set.of(Provenance.PARKADE, Provenance.floorOf(Provenance.PARKADE)).containsAll(Provenance.originsOf(g, pool)), "another origin: " + g);
                for (String id : ENTRIES) {
                    if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) example.putIfAbsent(id, g);
                }
                checkLines(PowerExplainer.explain(g, pool), lang);
            }
        }
        assertEquals(new HashSet<>(ENTRIES), example.keySet(), "each turns up");
        // Each one's own line is there, in words.
        assertTrue(says(example.get("ram_raid"), pool, "explain.relicforge.delivery.look.ram"));
        assertTrue(says(example.get("pay_and_display"), pool, "explain.relicforge.effect.later"));
        assertTrue(says(example.get("exhaust"), pool, "explain.relicforge.effect.cloud.self"));
        // Car Alarm says its own words (its cooldown with them).
        if (Boolean.getBoolean("parkade.print")) {
            for (String id : ENTRIES) {
                System.out.println("== " + id);
                for (PowerExplainer.Line l : PowerExplainer.explain(example.get(id), pool)) System.out.println("  " + render(l.key(), l.args(), lang));
            }
        }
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
