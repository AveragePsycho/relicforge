package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.LibraryMoves;
import com.jams.relicforge.core.backrooms.boss.Hearing;
import com.jams.relicforge.core.cast.ProjectileSpec;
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
 * rf291: the Library's Department Head, the Archivist: its lair (the reading hall under a dome), its sheet and body, how
 * it hears, and its five relic entries.
 */
class LibraryBossTest {
    private static final BossSheet SHEET = BossSheet.LIBRARY;
    private static final List<String> ENTRIES = List.of("card_fan", "shush", "overdue", "marginalia", "quiet_study");

    private static Epochs at(int epoch) {
        return (rx, rz) -> epoch;
    }

    /** One region in each 4x4 group can hold a lair, open about 60% of its epochs, and its reading hall is always drawn there. */
    @Test
    void lairsAreRareAndAlwaysHaveTheirHall() {
        LibraryLevel level = new LibraryLevel(1234);
        int groups = 0, open = 0, drawn = 0;
        for (int gx = -5; gx < 5; gx++) {
            for (int gz = -5; gz < 5; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < LibraryLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < LibraryLevel.LAIR_GROUP; dz++) {
                        int rx = gx * LibraryLevel.LAIR_GROUP + dx, rz = gz * LibraryLevel.LAIR_GROUP + dz;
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
        assertEquals(open, drawn, "a lair's hall is always drawn");
    }

    /**
     * Over a grid of regions and epochs: the arena is the reading hall, floor to dome, inside its region; its floor is
     * whole; its middle is open from head height to the top of the dome; the dome is drawn (coffers or pendants up in
     * the level's last block), and there are bookcases at floor level for Avalanche.
     */
    @Test
    void arenasAreTheHallUnderItsDome() {
        LibraryLevel level = new LibraryLevel(77);
        int checked = 0;
        for (int rx = -10; rx < 10; rx++) {
            for (int rz = -10; rz < 10; rz++) {
                for (int ep = 0; ep < 3; ep++) {
                    int[] a = level.lairArena(rx, rz, ep);
                    if (a == null) continue;
                    checked++;
                    Epochs e = at(ep);
                    int w = a[3] - a[0] - 1, d = a[5] - a[2] - 1;
                    assertTrue(w >= 3 * LibraryLevel.MIN_CELL - 2 && w <= 3 * LibraryLevel.MAX_CELL + 2 && d >= 3 * LibraryLevel.MIN_CELL - 2
                            && d <= 3 * LibraryLevel.MAX_CELL + 2, "a hall three cells a side: " + w + " x " + d);
                    assertEquals(level.base(0), a[1], "the hall floor");
                    assertEquals(LibraryLevel.HEIGHT - 1, a[4], "the top of the dome");
                    assertEquals(rx, level.regionOf(a[0]));
                    assertEquals(rx, level.regionOf(a[3]));
                    assertEquals(rz, level.regionOf(a[2]));
                    assertEquals(rz, level.regionOf(a[5]));
                    for (int x = a[0] + 1; x < a[3]; x += 2)
                        for (int z = a[2] + 1; z < a[5]; z += 2) {
                            assertNotEquals(Tile.AIR, Tile.kind(level.tile(x, a[1], z, e)), "a hole in the hall floor at " + x + "," + z);
                        }
                    int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2;
                    for (int y = a[1] + 5; y < a[4]; y++) {
                        assertEquals(Tile.AIR, Tile.kind(level.tile(cx, y, cz, e)), "open under the dome at y " + y);
                    }
                    int top = Tile.kind(level.tile(cx, a[4], cz, e));
                    assertTrue(top == Tile.LIBRARY_WALL || top == Tile.PENDANT, "the dome's crown: " + top);
                    int shelves = 0;
                    for (int x = a[0]; x <= a[3]; x++)
                        for (int z = a[2]; z <= a[5]; z++) if (Tile.kind(level.tile(x, a[1] + 1, z, e)) == Tile.BOOKSHELF) shelves++;
                    assertTrue(shelves >= 20, "bookcases to pull down: " + shelves);
                }
            }
        }
        assertTrue(checked >= 20, "lairs checked: " + checked);
    }

    /** The dome is the lair's alone: everywhere else the level's last two blocks are filler. */
    @Test
    void ordinaryHallsHaveNoDome() {
        LibraryLevel level = new LibraryLevel(91);
        Epochs e = at(0);
        for (int rx = -4; rx < 4; rx++)
            for (int rz = -4; rz < 4; rz++) {
                if (level.lair(rx, rz, 0)) continue;
                for (int x = rx * level.span(); x < (rx + 1) * level.span(); x += 3)
                    for (int z = rz * level.span(); z < (rz + 1) * level.span(); z += 3) {
                        assertEquals(Tile.FILLER, level.tile(x, LibraryLevel.HEIGHT - 1, z, e));
                    }
            }
    }

    /** Every Archivist rises with its crown first, the revised look, four parts and four moves, Shush among them. */
    @Test
    void archivistRolls() {
        Set<String> crowns = new HashSet<>();
        Map<String, Integer> moves = new HashMap<>();
        for (long seed = 0; seed < 500; seed++) {
            List<String> parts = SHEET.startParts(seed);
            assertEquals(parts, SHEET.startParts(seed), "same seed, same boss");
            assertTrue(SHEET.crowns().stream().anyMatch(c -> c.split("\\+")[0].equals(parts.get(0))), "crown first: " + parts);
            assertTrue(parts.size() >= SHEET.startParts(), "four parts: " + parts);
            assertEquals(parts.size(), new HashSet<>(parts).size());
            assertTrue(parts.containsAll(List.of("head:lamp_head", "fixture:page_ruff", "fixture:open_book")), "the look: " + parts);
            Set<String> m = SHEET.moves(parts);
            assertTrue(m.contains(LibraryMoves.SHUSH));
            assertTrue(m.size() >= 4, "four moves: " + parts + " " + m);
            for (String mv : m) moves.merge(mv, 1, Integer::sum);
            crowns.add(parts.get(0));
        }
        assertEquals(new HashSet<>(SHEET.crowns().stream().map(c -> c.split("\\+")[0]).toList()), crowns, "every crown turns up");
        assertEquals(5, moves.size(), "every move turns up: " + moves);
        assertEquals("the Under-Archivist of Stack 7", String.format(SHEET.title(), 7));
        assertEquals("relicforge:library_card", SHEET.material());
        assertEquals(500, SHEET.health());
        assertEquals(1.2, SHEET.attackScale());
        assertSame(SHEET, BossSheet.of("library"));
    }

    /** 100 Archivists: each wears its crown and every part it rolled, has its moves, and fits the hall; stages pull fixtures on. */
    @Test
    void archivistBodiesWearTheirPartsAndFit() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        LibraryLevel level = new LibraryLevel(5);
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
            assertTrue(h < roomHeight && h < 9, "fits the hall: " + h);
            assertTrue(wd < roomWidth / 2.0, "fits the hall, room to spare: " + wd);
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

    /** Its parts are the Library's own: tagged with the level, never on an ordinary body. */
    @Test
    void libraryPartsAreTheLevelsOwn() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> fixtures = new HashSet<>();
        for (BodyPart p : BodyGenerator.fixtures(pool, "level:library")) fixtures.add(p.id());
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
            assertTrue(part.provides().contains("level:library"), p);
            if (slot == BodyPart.Slot.FIXTURE) want.add(part.id());
            else assertTrue(BodyGenerator.levelGated(part), p + " must never roll on an ordinary body");
        }
        assertEquals(want, fixtures);
        for (long seed = 0; seed < 400; seed++) {
            var g = BodyGenerator.generate(pool, seed);
            assertNotEquals("lamp_head", g.head(), "a level's head on an ordinary body");
            assertNotEquals("ladder_legs", g.legL());
        }
    }

    // --- hearing ------------------------------------------------------------------------------------------------

    /** Sprinting gets you heard in a second or two; sneaking, or standing still, you go quiet; it keeps its quarry longer. */
    @Test
    void itHearsTheLoudAndLosesTheQuiet() {
        double m = 0;
        int ticks = 0;
        while (!Hearing.hears(m, 10, false) && ticks < 200) {
            m = Hearing.step(m, Hearing.moving(true, true, false));
            ticks++;
        }
        assertTrue(ticks > 10 && ticks < 50, "sprinting is heard from 10 blocks in a second or two: " + ticks);
        // Walking or sneaking never builds up.
        double w = 0;
        for (int i = 0; i < 400; i++) w = Hearing.step(w, Hearing.moving(false, true, false));
        assertEquals(0, w);
        assertEquals(0, Hearing.moving(true, true, true));
        // One cast is heard close by but not across the hall.
        double c = Hearing.step(0, Hearing.CAST);
        assertTrue(Hearing.hears(c, 6, false));
        assertFalse(Hearing.hears(c, 20, false));
        // Its quarry, gone quiet, is let go within a few seconds; heard again only above the full line.
        double q = Hearing.MAX;
        int lost = 0;
        while (Hearing.hears(q, 8, true) && lost < 400) {
            q = Hearing.step(q, 0);
            lost++;
        }
        assertTrue(lost > 40 && lost < 120, "lost after a few quiet seconds: " + lost);
        assertTrue(Hearing.threshold(8) * Hearing.KEEP < Hearing.threshold(8));
        // Right next to it, it finds you anyway.
        assertTrue(Hearing.hears(0, 2, false));
        assertTrue(Hearing.loudness(50, 5) > Hearing.loudness(50, 20));
        assertEquals(10, Hearing.bars(Hearing.MAX, 10));
        assertEquals(0, Hearing.bars(0, 10));
        // rf291: striking it gives you away across its hall, and it keeps you a second or more after.
        for (double d = 3; d <= LibraryRoomNumbers.LISTEN; d += 1) {
            double g = Hearing.givenAway(d);
            assertTrue(Hearing.hears(g, d, false), "heard after striking it from " + d);
            int kept = 0;
            while (Hearing.hears(g, d, true) && kept < 400) {
                g = Hearing.step(g, 0);
                kept++;
            }
            assertTrue(kept >= 20, "kept a second from " + d + ": " + kept);
        }
    }

    /** rf291: LibraryRoom's listening reach (it's package-private there). */
    private static final class LibraryRoomNumbers {
        static final double LISTEN = 40;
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
    void theFiveCarryTheLibraryOrigin() {
        int n = 0;
        for (AxisType axis : AxisType.values())
            for (AxisEntry e : axes.entries(axis)) if (Provenance.LIBRARY.equals(e.origin())) n++;
        assertEquals(ENTRIES.size(), n);
        for (String id : ENTRIES) {
            AxisEntry e = entry(id);
            assertEquals(Provenance.LIBRARY, e.origin(), id);
            assertEquals(Rarity.RARE, e.minRarity(), id);
            assertFalse(e.words().isEmpty(), id);
            assertNull(AxisJson.problem(e), id);
            int same = 0;
            for (AxisEntry o : axes.entries(e.axis())) if (o.id().equals(id)) same++;
            assertEquals(1, same, id + " clashes");
        }
        assertEquals(AxisType.DELIVERY, entry("card_fan").axis());
        RelicGenome fan = new RelicGenome(1, Rarity.RARE, 1, 1.0, "card_fan", List.of("burst_damage"), List.of(), List.of(), List.of("force"),
                List.of(), List.of(), "x");
        ProjectileSpec spec = ProjectileSpec.of(fan, axes);
        assertEquals(ProjectileSpec.Look.CARD, spec.look());
        assertEquals(7, spec.count());
        assertEquals(1, spec.pierce());
        assertTrue(Primitives.EFFECTS.contains("silence") && Primitives.MOTIF_ACTIONS.contains("quiet")
                && Primitives.MOTIF_ACTIONS.contains("afterimage"));
    }

    @Test
    void anArchivistsRelicCarriesOneOfThem() {
        int[] seen = new int[ENTRIES.size()];
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of(), Provenance.LIBRARY);
                assertTrue(Provenance.originsOf(g, axes).contains(Provenance.LIBRARY), "no library entry: " + g);
                assertTrue(Set.of(Provenance.LIBRARY, Provenance.floorOf(Provenance.LIBRARY)).containsAll(Provenance.originsOf(g, axes)),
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
            assertFalse(Provenance.originsOf(g, axes).contains(Provenance.LIBRARY), "a library entry on an ordinary relic");
        }
    }

    /** Each reads through the explainer with every line and name in the lang file; the new phrases come up. */
    @Test
    void theyReadWell() throws IOException {
        Map<String, String> lang = lang();
        for (String id : ENTRIES) assertTrue(lang.containsKey("relicforge." + entry(id).axis().id() + "." + id), id + " has no name");
        for (long seed = 0; seed < 300; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed, Set.of(), Provenance.LIBRARY);
            for (PowerExplainer.Line l : PowerExplainer.explain(g, axes)) check(l.key(), l.args(), lang);
        }
        RelicGenome shush = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("shush"), List.of(), List.of(), List.of("force"),
                List.of(), List.of(), "x");
        assertTrue(flat(PowerExplainer.explain(shush, axes)).contains("explain.relicforge.effect.silence"));
        RelicGenome late = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("overdue"), List.of(), List.of(), List.of("force"),
                List.of(), List.of(), "x");
        String text = flat(PowerExplainer.explain(late, axes));
        assertTrue(text.contains("explain.relicforge.effect.vulnerable") && text.contains("explain.relicforge.effect.mark"), text);
        RelicGenome margins = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of("marginalia"), List.of(),
                List.of("force"), List.of(), List.of(), "x");
        assertTrue(flat(PowerExplainer.explain(margins, axes)).contains("explain.relicforge.do.afterimage"));
        for (String motif : List.of("marginalia", "quiet_study")) {
            RelicGenome m = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of(motif), List.of(), List.of("force"),
                    List.of(), List.of(), "x");
            List<PowerExplainer.Line> lines = PowerExplainer.explain(m, axes);
            for (PowerExplainer.Line l : lines) check(l.key(), l.args(), lang);
            assertFalse(lines.isEmpty(), motif);
        }
        assertTrue(lang.containsKey("explain.relicforge.do.quiet"));
        for (String k : List.of("entity.relicforge.department_head.archivist", "item.relicforge.name_badge.level.library",
                "item.relicforge.requisition_library", "item.relicforge.requisition_library.desc", "item.relicforge.requisition_library.wrong_level",
                "message.relicforge.backrooms.boss.wake.library", "item.relicforge.library_card", "message.relicforge.library.noise",
                "message.relicforge.library.overdue", "message.relicforge.library.fine", "message.relicforge.library.paid")) {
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
