package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.demo.Schematic;
import com.jams.relicforge.core.site.SitePlan;
import com.jams.relicforge.core.site.SitePlans;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.core.workshop.WorkshopRoom;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Overworld sites (create-tier plan 06): the Abandoned Smithy is a real workshop room before it fell in (the mod's own
 * closed-room rule says so), the ruin differs only round its fallen corner, its blocks are real, it fits, and the
 * templates on disk match the plans (run tools/sites/run.sh when that fails).
 */
class SitePlanTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");
    private static final Path DATA = Path.of("src/main/resources/data/relicforge");

    /** The plan in the world: outside the template, the ground is solid up to its layer 0 and air above. */
    private static WorkshopRoom.World world(SitePlan p) {
        return new WorkshopRoom.World() {
            @Override
            public boolean air(int x, int y, int z) {
                String id = p.inside(x, y, z) ? p.id(x, y, z) : null;
                return id == null ? y > 0 : id.equals(SitePlan.AIR);
            }

            @Override
            public int floor(int x, int y, int z) {
                String id = p.inside(x, y, z) ? p.id(x, y, z) : null;
                if (id == null) return y > 0 ? -1 : 0;
                if (id.equals(SitePlan.AIR) || id.endsWith("_carpet") || id.startsWith("relicforge:") || id.equals("minecraft:barrel")) return -1;
                return id.endsWith("stone_bricks") || id.endsWith("cobblestone") || id.equals("minecraft:bricks") ? 1 : 0;
            }
        };
    }

    private static int[] find(SitePlan p, String id) {
        for (SitePlan.Block b : p.blocks()) if (b.id().equals(id)) return new int[]{b.x(), b.y(), b.z()};
        return null;
    }

    /** The room round the anvil, read as the game reads it. */
    private static WorkshopRoom.Room anvilRoom(SitePlan p) {
        int[] a = find(p, "relicforge:forge_anvil");
        assertNotNull(a, p.name() + " has no anvil");
        List<WorkshopRoom.P> starts = new ArrayList<>();
        WorkshopRoom.P core = new WorkshopRoom.P(a[0], a[1], a[2]);
        for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {0, 0, -1}}) starts.add(core.offset(d[0], d[1], d[2]));
        return WorkshopRoom.read(world(p), starts, Set.of());
    }

    @Test
    void theIntactSmithyIsAClosedWorkshopRoomOnAStoneFloor() {
        for (int v = 0; v < SitePlans.SMITHY_VARIANTS; v++) {
            SitePlan intact = SitePlans.smithyIntact(v);
            WorkshopRoom.Room room = anvilRoom(intact);
            assertTrue(room.closed(), intact.name() + " is not a closed room");
            assertEquals(1, room.grade(), intact.name() + ": the floor should set a stone grade");
            // The anvil's body block touches it, and the hammer rack is one of its room parts, as the guide teaches.
            int[] a = find(intact, "relicforge:forge_anvil"), bed = find(intact, "relicforge:anvil_bed");
            assertEquals(StationBody.of("forge_anvil").body(), "anvil_bed");
            assertEquals(1, Math.abs(a[0] - bed[0]) + Math.abs(a[1] - bed[1]) + Math.abs(a[2] - bed[2]), "the bed touches the anvil");
            assertTrue(StationBody.of("forge_anvil").part("hammer_rack").room());
            int[] rack = find(intact, "relicforge:hammer_rack");
            assertTrue(room.surfaces().contains(new WorkshopRoom.P(rack[0], rack[1], rack[2])), "the rack stands in the anvil's room");
        }
    }

    @Test
    void theRuinIsOpenAndDiffersOnlyRoundItsFallenCorner() {
        for (int v = 0; v < SitePlans.SMITHY_VARIANTS; v++) {
            SitePlan intact = SitePlans.smithyIntact(v), ruin = SitePlans.smithy(v);
            SitePlans.Corner c = SitePlans.smithyCorner(v);
            assertFalse(anvilRoom(ruin).closed(), ruin.name() + " should be open where it fell");
            Set<String> seen = new HashSet<>();
            int changed = 0;
            for (SitePlan s : List.of(intact, ruin)) for (SitePlan.Block b : s.blocks()) {
                if (!seen.add(b.x() + "," + b.y() + "," + b.z())) continue;
                SitePlan.Block was = intact.at(b.x(), b.y(), b.z()), now = ruin.at(b.x(), b.y(), b.z());
                if (was != null && was.equals(now)) continue;
                changed++;
                assertTrue(SitePlans.inCollapse(c, b.x(), b.z()), ruin.name() + " changed outside the collapse at " + b);
            }
            assertTrue(changed > 20, ruin.name() + " barely fell in");
            // Every station survives, so the room can be mended into a working smithy.
            for (String id : List.of("relicforge:forge_anvil", "relicforge:anvil_bed", "relicforge:bellows_furnace", "relicforge:hammer_rack", "minecraft:barrel"))
                assertNotNull(find(ruin, id), ruin.name() + " lost its " + id);
            // Moss creeps in, but over at most a quarter of the blocks.
            int solid = 0, moss = 0;
            for (SitePlan.Block b : ruin.blocks()) {
                if (b.air()) continue;
                solid++;
                if (b.id().contains("mossy") || b.id().contains("moss_") || b.id().endsWith("coarse_dirt") || b.id().endsWith("podzol")) moss++;
            }
            assertTrue(moss > 0 && moss * 4 <= solid, ruin.name() + ": moss " + moss + " of " + solid);
        }
    }

    @Test
    void everySiteFitsAndUsesRealBlocks() {
        for (int v = 0; v < SitePlans.SMITHY_VARIANTS; v++) {
            SitePlan p = SitePlans.smithy(v);
            int[] size = p.size();
            assertTrue(size[0] <= 15 && size[2] <= 15, p.name() + " is wider than a chunk allows");
            assertTrue(size[1] <= 13, p.name() + " is too tall");
            for (SitePlan.Block b : p.blocks()) {
                if (!b.id().startsWith("relicforge:")) continue;
                String path = b.id().substring("relicforge:".length());
                assertTrue(Files.exists(ASSETS.resolve("blockstates/" + path + ".json")), b.id() + " has no blockstate");
            }
            SitePlan.Block barrel = p.at(find(p, "minecraft:barrel")[0], find(p, "minecraft:barrel")[1], find(p, "minecraft:barrel")[2]);
            String table = barrel.nbt().get("LootTable");
            assertTrue(Files.exists(DATA.resolve("loot_tables/" + table.substring("relicforge:".length()) + ".json")), table + " is missing");
        }
    }

    @Test
    void templatesAreInStep() throws Exception {
        for (int v = 0; v < SitePlans.SMITHY_VARIANTS; v++) {
            Path f = DATA.resolve("structures/sites/" + SitePlans.smithyName(v) + ".nbt");
            assertTrue(Files.exists(f), f + " missing: run tools/sites/run.sh");
            assertArrayEquals(Schematic.of(SitePlans.smithy(v)), Files.readAllBytes(f), f + " is stale: run tools/sites/run.sh");
            String pool = Files.readString(DATA.resolve("worldgen/template_pool/sites/abandoned_smithy.json"));
            assertTrue(pool.contains("relicforge:sites/" + SitePlans.smithyName(v) + "\""), "the pool misses " + SitePlans.smithyName(v));
        }
    }
}
