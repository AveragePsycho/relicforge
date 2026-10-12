package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.Primitives;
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
 * rf284: the Hotel's Department Head, the Night Manager: its lair (the atrium, a ring of numbered doors round its lobby),
 * its sheet and body, its five relic entries.
 */
class HotelBossTest {
    private static final BossSheet SHEET = BossSheet.HOTEL;
    private static final List<String> ENTRIES = List.of("room_service", "do_not_disturb", "check_out", "late_check_out", "turndown");

    private static Epochs at(int epoch) {
        return (rx, rz) -> epoch;
    }

    /** One region in each 4x4 group can hold a lair, open about 60% of its epochs, and its atrium is always drawn there. */
    @Test
    void lairsAreRareAndAlwaysHaveTheirAtrium() {
        HotelLevel level = new HotelLevel(1234);
        int groups = 0, open = 0, drawn = 0;
        for (int gx = -5; gx < 5; gx++) {
            for (int gz = -5; gz < 5; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < HotelLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < HotelLevel.LAIR_GROUP; dz++) {
                        int rx = gx * HotelLevel.LAIR_GROUP + dx, rz = gz * HotelLevel.LAIR_GROUP + dz;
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
        assertEquals(open, drawn, "a lair's atrium is always drawn");
    }

    /**
     * Over a grid of regions and epochs: the arena is the atrium, lobby floor to laylight, inside its region; the lobby
     * floor is whole; its ring of doors is drawn (shut numbered doors, a corridor's floor behind and the lobby's in
     * front), at least two of them, all on the lobby floor and inside the arena.
     */
    @Test
    void arenasAreTheAtriumAndItsDoors() {
        HotelLevel level = new HotelLevel(77);
        int checked = 0, doors = 0;
        for (int rx = -10; rx < 10; rx++) {
            for (int rz = -10; rz < 10; rz++) {
                for (int ep = 0; ep < 3; ep++) {
                    int[] a = level.lairArena(rx, rz, ep);
                    if (a == null) continue;
                    checked++;
                    Epochs e = at(ep);
                    int w = a[3] - a[0] - 1, d = a[5] - a[2] - 1;
                    assertTrue(w >= 3 * HotelLevel.MIN_CELL - 2 && w <= 3 * HotelLevel.MAX_CELL + 2 && d >= 3 * HotelLevel.MIN_CELL - 2
                            && d <= 3 * HotelLevel.MAX_CELL + 2, "an atrium three cells a side: " + w + " x " + d);
                    assertEquals(level.base(0), a[1], "the lobby floor");
                    assertEquals(level.base(HotelLevel.FLOORS - 1) + HotelLevel.STOREY - 1, a[4], "the laylight");
                    assertEquals(rx, level.regionOf(a[0]));
                    assertEquals(rx, level.regionOf(a[3]));
                    assertEquals(rz, level.regionOf(a[2]));
                    assertEquals(rz, level.regionOf(a[5]));
                    for (int x = a[0] + 1; x < a[3]; x += 2)
                        for (int z = a[2] + 1; z < a[5]; z += 2) {
                            assertNotEquals(Tile.AIR, Tile.kind(level.tile(x, a[1], z, e)), "a hole in the lobby floor at " + x + "," + z);
                        }
                    // The middle of the atrium is open to the laylight (room for the tallest of it).
                    int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2;
                    for (int y = a[1] + 1; y < a[1] + 10; y++) {
                        int k = Tile.kind(level.tile(cx, y, cz, e));
                        assertTrue(k == Tile.AIR || k == Tile.CHANDELIER || k == Tile.CHAIN || y <= a[1] + 2, "open atrium at y " + y + ": " + k);
                    }
                    List<int[]> ring = level.lairDoors(rx, rz, ep);
                    assertTrue(ring.size() >= 2, "Room Service needs two doors at least: " + ring.size());
                    for (int[] door : ring) {
                        doors++;
                        int dx = door[3] == Tile.E ? 1 : door[3] == Tile.W ? -1 : 0, dz = door[3] == Tile.S ? 1 : door[3] == Tile.N ? -1 : 0;
                        assertTrue(dx != 0 || dz != 0, "a door opens N, E, S or W");
                        assertEquals(a[1] + 1, door[1], "on the lobby floor");
                        assertTrue(door[0] > a[0] && door[0] < a[3] && door[2] > a[2] && door[2] < a[5], "inside the arena");
                        int x = door[0] - dx, z = door[2] - dz;
                        assertEquals(Tile.ROOM_DOOR, Tile.kind(level.tile(x, door[1], z, e)), "the door's lower half");
                        assertEquals(Tile.ROOM_DOOR, Tile.kind(level.tile(x, door[1] + 1, z, e)), "its upper half");
                        assertNotEquals(Tile.AIR, Tile.kind(level.tile(door[0], a[1], door[2], e)), "floor in front");
                        assertNotEquals(Tile.AIR, Tile.kind(level.tile(x - dx, a[1], z - dz, e)), "floor behind");
                        assertEquals(Tile.AIR, Tile.kind(level.tile(x - dx, door[1] + 1, z - dz, e)), "a corridor behind");
                    }
                }
            }
        }
        assertTrue(checked >= 20, "lairs checked: " + checked);
        assertTrue(doors >= checked * 3, "a few doors each: " + doors + " in " + checked);
    }

    /** The ring of doors is the lair's alone: an ordinary atrium's lobby walls have none. */
    @Test
    void ordinaryAtriumsHaveNoRing() {
        HotelLevel level = new HotelLevel(91);
        for (int rx = -6; rx < 6; rx++)
            for (int rz = -6; rz < 6; rz++)
                if (!level.lair(rx, rz, 0)) assertTrue(level.lairDoors(rx, rz, 0).isEmpty());
    }

    /** Every Night Manager rises with its crown first, four parts and at least three moves (mostly four), Room Service among them. */
    @Test
    void nightManagerRolls() {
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
            assertTrue(m.contains(BossSheet.HotelMoves.ROOM_SERVICE));
            assertTrue(m.size() >= 3, "three moves: " + parts + " " + m);
            if (m.size() >= 4) four++;
            for (String mv : m) moves.merge(mv, 1, Integer::sum);
            int heads = 0, legs = 0;
            for (String p : parts) {
                if (BossSheet.slot(p).equals("head")) heads++;
                if (BossSheet.slot(p).equals("legs")) legs++;
            }
            assertTrue(heads <= 1 && legs <= 1);
            if (parts.contains("legs:luggage_cart")) assertTrue(parts.contains("fixture:cart_frame"), "the cart comes with its frame");
            crowns.add(parts.get(0));
        }
        assertEquals(SHEET.crowns().size(), crowns.size(), "every crown turns up");
        assertEquals(5, moves.size(), "every move turns up: " + moves);
        assertTrue(four >= 450, "four moves to start, nearly always: " + four);
        assertEquals("the Night Manager of Room 7", String.format(SHEET.title(), 7));
        assertEquals("relicforge:hotel_room_key", SHEET.material());
        assertSame(SHEET, BossSheet.of("hotel"));
    }

    /** 100 Night Managers: each wears its crown and every part it rolled, has its moves, and fits the atrium; stages pull fixtures on. */
    @Test
    void nightManagerBodiesWearTheirPartsAndFit() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        HotelLevel level = new HotelLevel(5);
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
            assertTrue(h < roomHeight && h < 9, "fits the atrium: " + h);
            assertTrue(wd < roomWidth / 2.0, "fits the lobby, room to spare: " + wd);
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

    /** Its parts are the Hotel's own: tagged with the level, never on an ordinary body. */
    @Test
    void hotelPartsAreTheLevelsOwn() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> fixtures = new HashSet<>();
        for (BodyPart p : BodyGenerator.fixtures(pool, "level:hotel")) fixtures.add(p.id());
        Set<String> want = new HashSet<>();
        Set<String> all = new HashSet<>(SHEET.parts());
        for (String c : SHEET.crowns()) all.addAll(List.of(c.split("\\+")));
        for (String p : all) {
            BodyPart.Slot slot = switch (BossSheet.slot(p)) {
                case "head" -> BodyPart.Slot.HEAD;
                case "legs" -> BodyPart.Slot.LEG;
                default -> BodyPart.Slot.FIXTURE;
            };
            BodyPart part = pool.get(slot, BossSheet.id(p)).orElseThrow(() -> new AssertionError("no part " + p));
            assertTrue(part.provides().contains("level:hotel"), p);
            if (slot == BodyPart.Slot.FIXTURE) want.add(part.id());
            else assertTrue(BodyGenerator.levelGated(part), p + " must never roll on an ordinary body");
        }
        assertEquals(want, fixtures);
        for (long seed = 0; seed < 400; seed++) {
            var g = BodyGenerator.generate(pool, seed);
            assertNotEquals("dumbwaiter_head", g.head(), "a level's head on an ordinary body");
            assertNotEquals("luggage_cart", g.legL());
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
    void theFiveCarryTheHotelOrigin() {
        int n = 0;
        for (AxisType axis : AxisType.values())
            for (AxisEntry e : axes.entries(axis)) if (Provenance.HOTEL.equals(e.origin())) n++;
        assertEquals(ENTRIES.size(), n);
        for (String id : ENTRIES) {
            AxisEntry e = entry(id);
            assertEquals(Provenance.HOTEL, e.origin(), id);
            assertEquals(Rarity.RARE, e.minRarity(), id);
            assertFalse(e.words().isEmpty(), id);
            assertNull(AxisJson.problem(e), id);
        }
        // No clash with the Hotel's floor stock (relicforge:floor/hotel) or anything else of the same axis.
        for (String id : ENTRIES) {
            AxisEntry e = entry(id);
            int same = 0;
            for (AxisEntry o : axes.entries(e.axis())) if (o.id().equals(id)) same++;
            assertEquals(1, same, id + " clashes");
        }
        assertEquals(AxisType.DELIVERY, entry("room_service").axis());
        assertEquals("door", entry("room_service").settings().look());
        assertEquals("blink", entry("room_service").settings().shape());
        assertTrue(DeliverySpec.LOOKS.contains("door"));
        assertTrue(Primitives.EFFECTS.contains("silence") && Primitives.EFFECTS.contains("banish") && Primitives.EFFECTS.contains("undying"));
    }

    @Test
    void aNightManagersRelicCarriesOneOfThem() {
        int[] seen = new int[ENTRIES.size()];
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of(), Provenance.HOTEL);
                assertTrue(Provenance.originsOf(g, axes).contains(Provenance.HOTEL), "no hotel entry: " + g);
                assertTrue(Set.of(Provenance.HOTEL, Provenance.floorOf(Provenance.HOTEL)).containsAll(Provenance.originsOf(g, axes)), "another origin: " + g);
                for (int i = 0; i < ENTRIES.size(); i++) {
                    String id = ENTRIES.get(i);
                    if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) seen[i]++;
                }
            }
        }
        for (int i = 0; i < ENTRIES.size(); i++) assertTrue(seen[i] > 0, ENTRIES.get(i) + " never came up");
        for (long seed = 0; seed < 2000; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed * 7919, Set.of());
            assertFalse(Provenance.originsOf(g, axes).contains(Provenance.HOTEL), "a hotel entry on an ordinary relic");
        }
    }

    /** Each reads through the explainer with every line and name in the lang file; the new phrases come up. */
    @Test
    void theyReadWell() throws IOException {
        Map<String, String> lang = lang();
        for (String id : ENTRIES) assertTrue(lang.containsKey("relicforge." + entry(id).axis().id() + "." + id), id + " has no name");
        Set<String> keys = new HashSet<>();
        for (long seed = 0; seed < 300; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed, Set.of(), Provenance.HOTEL);
            for (PowerExplainer.Line l : PowerExplainer.explain(g, axes)) {
                keys.add(l.key());
                check(l.key(), l.args(), lang);
            }
        }
        assertTrue(keys.contains("explain.relicforge.delivery.look.door"), "Room Service is explained");
        RelicGenome dnd = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("do_not_disturb"), List.of(), List.of(), List.of("force"),
                List.of(), List.of(), "x");
        String text = flat(PowerExplainer.explain(dnd, axes));
        assertTrue(text.contains("explain.relicforge.effect.silence") && text.contains("explain.relicforge.effect.disarm"), text);
        RelicGenome out = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("check_out"), List.of(), List.of(), List.of("force"),
                List.of(), List.of(), "x");
        assertTrue(flat(PowerExplainer.explain(out, axes)).contains("explain.relicforge.effect.banish"));
        for (String motif : List.of("late_check_out", "turndown")) {
            RelicGenome m = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of(motif), List.of(), List.of("force"),
                    List.of(), List.of(), "x");
            List<PowerExplainer.Line> lines = PowerExplainer.explain(m, axes);
            for (PowerExplainer.Line l : lines) check(l.key(), l.args(), lang);
            assertFalse(lines.isEmpty(), motif);
        }
        assertTrue(lang.containsKey("effect.relicforge.silenced") && lang.containsKey("message.relicforge.silenced"));
        for (String k : List.of("entity.relicforge.department_head.night_manager", "item.relicforge.name_badge.level.hotel",
                "item.relicforge.requisition_hotel", "item.relicforge.requisition_hotel.desc", "item.relicforge.requisition_hotel.wrong_level",
                "message.relicforge.backrooms.boss.wake.hotel", "item.relicforge.hotel_room_key")) {
            assertTrue(lang.containsKey(k), k);
        }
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
