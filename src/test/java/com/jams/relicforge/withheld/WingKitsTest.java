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
}
