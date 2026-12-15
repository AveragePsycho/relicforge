package com.jams.relicforge.core;

import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.city.LootRoutes;
import com.jams.relicforge.core.city.SiteMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Zombie outbreak brief C: city sites from container loot tables, the nearest-container rule, loot routes. */
class CitySitesTest {
    @Test
    void tablesNameSites() {
        assertEquals(CitySite.HOSPITAL, CitySite.fromTable("groundzero:chests/hospital"));
        assertEquals(CitySite.SEWER, CitySite.fromTable("groundzero:chests/sewer"));
        assertEquals(CitySite.NONE, CitySite.fromTable("minecraft:chests/simple_dungeon"));
        assertEquals(CitySite.NONE, CitySite.fromTable("groundzero:chests/unknown_kind"));
        assertEquals(CitySite.NONE, CitySite.fromTable("groundzero:entities/zombie"));
        assertEquals(CitySite.NONE, CitySite.fromTable(null));
        assertEquals(CitySite.NONE, CitySite.fromTable("nonsense"));
    }

    @Test
    void marksRoundTrip() {
        for (CitySite s : CitySite.values()) for (int y : new int[] {-64, 0, 319, -2048, 2047}) {
            int m = SiteMap.pack(s, 13, 2, y);
            assertEquals(s, SiteMap.site(m));
            assertEquals(13, SiteMap.localX(m));
            assertEquals(2, SiteMap.localZ(m));
            assertEquals(y, SiteMap.y(m));
        }
    }

    @Test
    void nearestContainerWinsAndHeightCountsDouble() {
        Long2ObjectOpenHashMap<int[]> marks = new Long2ObjectOpenHashMap<>();
        // A house at street level, a sewer under it, in chunk (0,0); a hospital next door in chunk (1,0).
        marks.put(SiteMap.chunkKey(0, 0), new int[] {SiteMap.pack(CitySite.HOME, 8, 8, 70), SiteMap.pack(CitySite.SEWER, 8, 8, 50)});
        marks.put(SiteMap.chunkKey(1, 0), new int[] {SiteMap.pack(CitySite.HOSPITAL, 10, 8, 70)});
        assertEquals(CitySite.HOME, SiteMap.at(8, 68, 8, marks::get));
        assertEquals(CitySite.SEWER, SiteMap.at(8, 52, 8, marks::get));
        assertEquals(CitySite.HOSPITAL, SiteMap.at(25, 70, 8, marks::get));
        // Too far away from anything: open street.
        assertEquals(CitySite.NONE, SiteMap.at(80, 70, 80, marks::get));
        assertEquals(CitySite.NONE, SiteMap.at(8, 100, 8, marks::get));
        // Chunks never read and negative coordinates.
        marks.put(SiteMap.chunkKey(-1, -1), new int[] {SiteMap.pack(CitySite.METRO, 15, 15, 30)});
        assertEquals(CitySite.METRO, SiteMap.at(-3, 30, -3, marks::get));
        assertEquals(CitySite.NONE, SiteMap.at(500, 30, 500, k -> null));
    }

    @Test
    void lootRoutes() {
        Map<String, String> r = Map.of("groundzero:chests/*", "relicforge:chests/city/*",
                "groundzero:chests/military", "relicforge:chests/city/armoury",
                "groundzero:chests/metro_*", "relicforge:chests/city/underground");
        assertEquals("relicforge:chests/city/hospital", LootRoutes.route(r, "groundzero:chests/hospital"));
        assertEquals("relicforge:chests/city/armoury", LootRoutes.route(r, "groundzero:chests/military"));
        assertEquals("relicforge:chests/city/underground", LootRoutes.route(r, "groundzero:chests/metro_car"));
        assertNull(LootRoutes.route(r, "minecraft:chests/simple_dungeon"));
    }
}
