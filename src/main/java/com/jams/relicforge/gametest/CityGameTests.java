package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.city.CityOutbreak;
import com.jams.relicforge.city.CitySites;
import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.secret.Containment;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Zombie outbreak brief C in game, without Ground Zero installed: the season flag holds the Research Floor shut, and a
 * container given a {@code groundzero:chests/<kind>} table (as Ground Zero's builder leaves them) names its site.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class CityGameTests {
    private CityGameTests() {}

    private static final String PLOT = "workshop_empty";

    private static void check(GameTestHelper t, boolean ok, String what) {
        if (!ok) t.fail(what);
    }

    /** While the city outbreak is on, no cell opens; with it off, the Hive cell does. Leaves the flag as it found it. */
    @GameTest(template = PLOT)
    public static void theCityOutbreakHoldsTheResearchFloor(GameTestHelper t) {
        MinecraftServer server = t.getLevel().getServer();
        CityOutbreak.Mode was = CityOutbreak.of(server).mode();
        int outWas = Containment.outCell(server);
        try {
            CityOutbreak.setMode(server, CityOutbreak.Mode.ON);
            check(t, CityOutbreak.active(server), "forced on is active");
            if (outWas < 0) {
                check(t, !Containment.release(server, 0), "the Hive cell must not open while the city outbreak holds");
                check(t, Containment.outCell(server) < 0, "nothing out");
            }
            check(t, Containment.failing(server) == 0, "the cell doesn't fail by itself");
            CityOutbreak.quiet(server, true);
            check(t, !CityOutbreak.active(server), "quieted is not active");
            check(t, CityOutbreak.present(server), "a quieted Bloom still holds the cities (H4 A)");
            check(t, !CityOutbreak.holdsFloor(server), "a quieted Bloom frees the floor");
            CityOutbreak.quiet(server, false);
            CityOutbreak.setMode(server, CityOutbreak.Mode.OFF);
            check(t, !CityOutbreak.holdsFloor(server), "off frees the floor");
        } finally {
            if (outWas < 0 && Containment.outCell(server) >= 0) Containment.seasonReset(server);
            CityOutbreak.setMode(server, was);
            CityOutbreak.quiet(server, false);
        }
        t.succeed();
    }

    /** A chest carrying Ground Zero's hospital table makes its corner of the chunk a hospital, read once. */
    @GameTest(template = PLOT)
    public static void aCityChestNamesItsSite(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        BlockPos chest = t.absolutePos(new BlockPos(4, 2, 4));
        t.setBlock(4, 2, 4, Blocks.CHEST);
        if (!(level.getBlockEntity(chest) instanceof RandomizableContainerBlockEntity be)) {
            t.fail("no chest");
            return;
        }
        be.setLootTable(new ResourceLocation("groundzero", "chests/hospital"), 1L);
        ChunkPos cp = new ChunkPos(chest);
        CitySites.forget(level, cp);
        try {
            int[] marks = CitySites.read(level, level.getChunkAt(chest));
            check(t, marks.length >= 1, "the chest is read, got " + marks.length);
            check(t, CitySites.at(level, chest.above()) == CitySite.HOSPITAL, "a hospital here, got " + CitySites.at(level, chest.above()).id);
            check(t, CitySites.at(level, chest.above(40)) == CitySite.NONE, "nothing far above it");
            // Opened (table gone): Ground Zero's own Forge-data note still names the kind.
            be.setLootTable(null, 0L);
            be.getPersistentData().putString("groundzero_table", "military");
            CitySites.read(level, level.getChunkAt(chest));
            check(t, CitySites.at(level, chest.above()) == CitySite.MILITARY, "an opened military chest still names its site, got " + CitySites.at(level, chest.above()).id);
        } finally {
            CitySites.forget(level, cp);
            be.setLootTable(null, 0L);
            be.getPersistentData().remove("groundzero_table");
        }
        t.succeed();
    }
}
