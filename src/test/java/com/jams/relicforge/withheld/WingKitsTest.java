package com.jams.relicforge.withheld;

import com.jams.relicforge.core.withheld.dungeon.DungeonKit;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlanner;
import com.jams.relicforge.withheld.stacks.KitFiles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Vault dungeons steps 5-6: every wing's room files read as a kit, use only real blocks, and grow whole wings. */
class WingKitsTest {
    static final Path ROOT = Path.of("src/main/resources/data/relicforge/structures/withheld");

    static List<CompoundTag> files(com.jams.relicforge.core.withheld.Suite suite, List<String> names) throws IOException {
        List<CompoundTag> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(ROOT.resolve(suite.id))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".nbt")).sorted().toList()) {
                try (InputStream in = Files.newInputStream(p)) {
                    out.add(NbtIo.readCompressed(in));
                }
                names.add(p.getFileName().toString().replace(".nbt", ""));
            }
        }
        return out;
    }

    static DungeonKit kit(com.jams.relicforge.core.withheld.Suite suite) throws IOException {
        List<String> names = new ArrayList<>();
        List<CompoundTag> tags = files(suite, names);
        DungeonKit kit = new DungeonKit();
        for (int i = 0; i < tags.size(); i++) kit.add(KitFiles.room(tags.get(i), "relicforge:withheld/" + suite.id + "/" + names.get(i), names.get(i)));
        return kit;
    }

    @Test
    void everyKindButCorridorsHasARoom() throws IOException {
        for (com.jams.relicforge.core.withheld.Suite suite : com.jams.relicforge.core.withheld.Suite.values()) everyKind(suite);
    }

    static void everyKind(com.jams.relicforge.core.withheld.Suite suite) throws IOException {
        DungeonKit kit = kit(suite);
        for (DungeonKit.Kind k : DungeonKit.Kind.values()) {
            if (k == DungeonKit.Kind.CORRIDOR) continue;
            assertTrue(kit.has(k), "no " + suite.id + " room of kind " + k);
            for (DungeonKit.Room r : kit.of(k)) assertTrue(r.sockets().size() >= 2, r.id() + " has too few sockets");
        }
    }

    @Test
    void roomsUseOnlyBlocksThatExist() throws IOException {
        String blocks = Files.readString(Path.of("src/main/java/com/jams/relicforge/registry/ModBlocks.java"));
        List<String> ours = new ArrayList<>();
        Matcher m = Pattern.compile("BLOCKS\\.register\\(\"([a-z0-9_]+)\"").matcher(blocks);
        while (m.find()) ours.add(m.group(1));
        for (com.jams.relicforge.core.withheld.Suite suite : com.jams.relicforge.core.withheld.Suite.values()) {
        List<String> names = new ArrayList<>();
        List<CompoundTag> tags = files(suite, names);
        for (int i = 0; i < tags.size(); i++) {
            for (Tag t : tags.get(i).getList("palette", Tag.TAG_COMPOUND)) {
                String n = ((CompoundTag) t).getString("Name");
                if (n.startsWith("relicforge:")) assertTrue(ours.contains(n.substring(11)), names.get(i) + " uses " + n);
                else assertTrue(n.startsWith("minecraft:"), names.get(i) + " uses " + n);
            }
            assertEquals(3465, tags.get(i).getInt("DataVersion"));
        }
        }
    }

    @Test
    void theKitsGrowWholeWings() throws IOException {
        for (com.jams.relicforge.core.withheld.Suite suite : com.jams.relicforge.core.withheld.Suite.values()) {
        DungeonKit kit = kit(suite);
        for (int week = 1; week <= 25; week++) {
            String at = suite.id + " week " + week;
            DungeonPlan plan = DungeonPlanner.grow(kit, DungeonPlanner.seed(12345, suite.ordinal(), week), DungeonPlanner.Shape.WING);
            assertNotNull(plan, at);
            assertTrue(plan.solvable(), at + " can't be walked whole");
            assertTrue(plan.joinsMeet(), at);
            assertTrue(!plan.overlapping(), at);
            assertTrue(plan.roomCount() >= 15 && plan.roomCount() <= 30, at + ": " + plan.roomCount() + " rooms");
            for (DungeonPlan.Placed r : plan.rooms()) assertTrue(plan.depths()[r.index()] >= 0, at + " room unjoined");
        }
        }
    }
    /** rf797: a wing shows most of its kit before it repeats a room, hides its caches, and isn't all on one floor. */
    @Test
    void wingsAreVariedAndHideTheirCaches() throws IOException {
        for (com.jams.relicforge.core.withheld.Suite suite : com.jams.relicforge.core.withheld.Suite.values()) {
            DungeonKit kit = kit(suite);
            int levels = 0;
            for (int week = 1; week <= 12; week++) {
                String at = suite.id + " week " + week;
                DungeonPlan plan = DungeonPlanner.grow(kit, DungeonPlanner.seed(999, suite.ordinal(), week), DungeonPlanner.Shape.WING);
                assertNotNull(plan, at);
                java.util.Set<String> ids = new java.util.HashSet<>();
                int rooms = 0;
                for (DungeonPlan.Placed r : plan.rooms()) if (!r.room().drawn() && r.kind() != DungeonKit.Kind.CORRIDOR) {
                    ids.add(r.room().id());
                    rooms++;
                }
                assertTrue(ids.size() * 3 >= rooms * 2, at + ": " + ids.size() + " different rooms of " + rooms);
                List<DungeonPlan.Placed> caches = plan.of(DungeonKit.Kind.CACHE);
                assertTrue(!caches.isEmpty() && caches.size() <= 2, at + ": " + caches.size() + " caches");
                for (DungeonPlan.Placed c : caches)
                    for (DungeonPlan.Link l : plan.links()) if (l.a() == c.index() || l.b() == c.index()) assertTrue(l.secret(), at + ": a cache in plain sight");
                java.util.Set<Integer> floors = new java.util.HashSet<>();
                for (DungeonPlan.Placed r : plan.rooms()) floors.add(r.y());
                if (floors.size() >= 3) levels++;
            }
            assertTrue(levels >= 8, suite.id + ": only " + levels + " of 12 wings on three floor levels or more");
        }
    }

    /** rf797: the rooms every wing has are set up the way their blocks expect. */
    @Test
    void theSharedRoomsHoldTheirPieces() throws IOException {
        for (com.jams.relicforge.core.withheld.Suite suite : com.jams.relicforge.core.withheld.Suite.values()) {
            List<String> names = new ArrayList<>();
            List<CompoundTag> tags = files(suite, names);
            for (String need : List.of("puzzle_lamps", "puzzle_tiles", "puzzle_darts", "puzzle_watch", "cache_strongroom", "rest_mess", "arena_pit",
                    "corridor_stair", "junction_split", "junction_bridge")) assertTrue(names.contains(need), suite.id + " has no " + need);
            for (int i = 0; i < tags.size(); i++) {
                java.util.Map<String, Integer> count = new java.util.HashMap<>();
                java.util.Set<String> numbers = new java.util.HashSet<>();
                ListOf palette = new ListOf(tags.get(i));
                for (Tag t : tags.get(i).getList("blocks", Tag.TAG_COMPOUND)) {
                    CompoundTag state = palette.state(((CompoundTag) t).getInt("state"));
                    String n = state.getString("Name");
                    count.merge(n, 1, Integer::sum);
                    if (n.equals("relicforge:wing_lamp")) numbers.add(state.getCompound("Properties").getString("number"));
                }
                String name = suite.id + "/" + names.get(i);
                if (names.get(i).startsWith("puzzle_lamps")) {
                    assertEquals(5, count.getOrDefault("relicforge:wing_lamp", 0), name);
                    assertEquals(java.util.Set.of("0", "1", "2", "3", "4"), numbers, name);
                }
                if (names.get(i).startsWith("puzzle_watch")) assertEquals(1, count.getOrDefault("relicforge:muster_plate", 0), name);
                if (names.get(i).startsWith("puzzle_tiles")) {
                    assertTrue(count.getOrDefault("relicforge:false_tile", 0) >= 30, name);
                    assertTrue(count.getOrDefault("relicforge:house_tile", 0) >= 9, name);
                }
                if (names.get(i).startsWith("entry_")) assertEquals(2, count.getOrDefault("relicforge:vault_door", 0), name);
            }
        }
    }

    /** Create-tier plan 03 phase C: one-way shortcuts join a deep room back to a much nearer one through open ground. */
    @Test
    void shortcutsLeadBackThroughOpenGround() throws IOException {
        int total = 0;
        for (com.jams.relicforge.core.withheld.Suite suite : com.jams.relicforge.core.withheld.Suite.values()) {
            DungeonKit kit = kit(suite);
            for (int week = 1; week <= 25; week++) {
                String at = suite.id + " week " + week;
                DungeonPlan plan = DungeonPlanner.grow(kit, DungeonPlanner.seed(4242, suite.ordinal(), week), DungeonPlanner.Shape.WING);
                assertNotNull(plan, at);
                int[] d = plan.depths();
                java.util.Set<Integer> used = new java.util.HashSet<>();
                List<int[]> cuts = plan.shortcuts(2);
                assertTrue(cuts.size() <= 2, at);
                for (int[] c : cuts) {
                    total++;
                    assertTrue(used.add(c[0]) && used.add(c[2]), at + ": a room in two shortcuts");
                    assertTrue(d[c[0]] - d[c[2]] >= 3, at + ": a shortcut that saves nothing");
                    boolean sealed = false;
                    for (int[] s : plan.sealed()) if (s[0] == c[0] && s[1] == c[1]) sealed = true;
                    assertTrue(sealed, at + ": a shortcut through a join");
                    for (int r : new int[] {c[0], c[2]}) {
                        DungeonKit.Kind k = plan.room(r).kind();
                        assertTrue(k != DungeonKit.Kind.CACHE && k != DungeonKit.Kind.ARENA && k != DungeonKit.Kind.ENTRY, at + ": shortcut in a " + k);
                    }
                    DungeonPlan.Placed deep = plan.room(c[0]);
                    com.jams.relicforge.core.withheld.dungeon.Facing f = deep.facing(c[1]);
                    int[] cell = deep.cell(c[1]);
                    assertTrue(plan.room(c[2]).contains(c[3], c[4], c[5]), at + ": the cut comes out outside the near room");
                    for (int k = 1; k <= c[6]; k++) {
                        int x = cell[0] + f.dx * k, z = cell[2] + f.dz * k;
                        for (DungeonPlan.Placed p : plan.rooms()) assertTrue(!p.contains(x, cell[1], z), at + ": the passage runs through " + p.room().id());
                    }
                }
            }
        }
        assertTrue(total >= 10, "only " + total + " shortcuts in 200 wings");
    }

    record ListOf(CompoundTag file) {
        CompoundTag state(int i) {
            return file.getList("palette", Tag.TAG_COMPOUND).getCompound(i);
        }
    }
}
