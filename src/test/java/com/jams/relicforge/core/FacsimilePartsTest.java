package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.BodyTraits;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.facsimile.FacsimileKit.Move;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf49's parts: wings, gills, a fin, a rib maw, blisters and a cord; and the sunken and winged kinds. */
class FacsimilePartsTest {
    private static BodyGenome body(List<BodyGenome.Growth> growths, String skin) {
        return new BodyGenome(3, "upright", "slender", 1, "blank", "gaunt", "gaunt", "human", "human", growths, skin, "offbeat",
                List.of("stare"), 1.0, 0xFFFFFF);
    }

    private static BodyGenome.Growth on(String part, String socket) {
        return new BodyGenome.Growth(part, 0, socket);
    }

    @Test
    void thePartsGiveTheirMovesAndTraits() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = body(List.of(on("wings", "back"), on("fin", "side_l"), on("rib_maw", "chest"), on("umbilical", "belly")), "waxy");
        BodyStats s = BodyStats.of(pool, g, BodyAssembly.assemble(pool, g));
        assertEquals(EnumSet.of(Move.SWOOP, Move.DROWN, Move.DEVOUR, Move.TETHER), s.moves());
        BodyTraits t = BodyTraits.of(pool, g);
        assertTrue(t.winged() && t.aquatic() && t.finned() && !t.blistered());
        BodyTraits gills = BodyTraits.of(pool, body(List.of(on("gills", "side_l"), on("pustules", "back")), "waxy"));
        assertTrue(gills.aquatic() && !gills.finned() && !gills.winged() && gills.blistered());
        assertTrue(gills.swimSpeed() > 1 && t.swimSpeed() > gills.swimSpeed());
        assertEquals(BodyTraits.NONE, BodyTraits.of(pool, body(List.of(), "waxy")));
    }

    @Test
    void theSunkenAndWingedKindsAlwaysGrowTheirParts() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int fins = 0, drowned = 0;
        for (long seed = 0; seed < 400; seed++) {
            BodyGenome sea = BodyGenerator.generate(pool, seed, BodyGenerator.variantGrowths("aquatic", seed));
            assertTrue(sea.growths().stream().anyMatch(gr -> gr.part().equals("gills")), "no gills: " + sea.toJson());
            assertTrue(BodyTraits.of(pool, sea).aquatic());
            if (sea.growths().stream().anyMatch(gr -> gr.part().equals("fin"))) fins++;
            if (sea.skin().equals("waterlogged")) drowned++;
            BodyGenome sky = BodyGenerator.generate(pool, seed, BodyGenerator.variantGrowths("aerial", seed));
            assertTrue(BodyTraits.of(pool, sky).winged(), "no wings: " + sky.toJson());
            assertTrue(sky.growths().size() <= 3);
            // Nothing required: exactly the body it always was.
            assertEquals(BodyGenerator.generate(pool, seed).toJson(), BodyGenerator.generate(pool, seed, List.of()).toJson());
        }
        assertTrue(fins > 150 && fins < 330, "fins " + fins);
        assertTrue(drowned > 80, "waterlogged " + drowned);
    }

    @Test
    void waterloggedSkinOnlyOnSwimmers() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 3000; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 7919 + 3);
            if (g.skin().equals("waterlogged")) assertTrue(BodyTraits.of(pool, g).aquatic(), g.toJson());
        }
    }

    @Test
    void foldedWingsBarelyWidenItButOpenWide() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyAssembly.Assembled bare = BodyAssembly.assemble(pool, body(List.of(), "waxy"));
        BodyAssembly.Assembled winged = BodyAssembly.assemble(pool, body(List.of(on("wings", "back")), "waxy"));
        assertTrue(winged.widthBlocks() - bare.widthBlocks() < 0.5, bare.widthBlocks() + " -> " + winged.widthBlocks());
        // Grounded they stay folded; in the air the wing bones turn out by the fold.
        double[][] ground = BodyAnimator.pose(winged, input(false, null, FacsimileKit.Phase.NONE));
        double[][] air = BodyAnimator.pose(winged, input(true, null, FacsimileKit.Phase.NONE));
        boolean opened = false;
        for (int i = 0; i < winged.bones().size(); i++) {
            String role = winged.bones().get(i).role();
            if (role.equals("wing_l")) {
                assertEquals(0, ground[i][1], 1e-9);
                assertTrue(air[i][1] < -BodyAnimator.WING_FOLD + 40, "left wing open: " + air[i][1]);
                opened = true;
            }
        }
        assertTrue(opened);
    }

    @Test
    void ribsGapeBeforeTheySnapShut() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, body(List.of(on("rib_maw", "chest")), "waxy"));
        int rib = -1;
        for (int i = 0; i < a.bones().size(); i++) if (a.bones().get(i).role().equals("rib_l")) rib = i;
        assertTrue(rib >= 0);
        double gape = BodyAnimator.pose(a, input(false, Move.DEVOUR, FacsimileKit.Phase.WINDUP))[rib][2];
        double idle = BodyAnimator.pose(a, input(false, null, FacsimileKit.Phase.NONE))[rib][2];
        assertTrue(gape > 50 && idle < 10, gape + " / " + idle);
    }

    @Test
    void everyNewGrowthHasALootTableOfItsOwn() throws IOException {
        for (String part : List.of("wings", "gills", "fin", "rib_maw", "pustules", "umbilical")) {
            assertTrue(Files.exists(Path.of("src/main/resources/data/relicforge/loot_tables/facsimile_parts/" + part + ".json")), part);
        }
    }

    private static BodyAnimator.Input input(boolean airborne, Move move, FacsimileKit.Phase phase) {
        // age 100: its idle stretch of the wings is closed then.
        return new BodyAnimator.Input(0, 0, 100, 0, 0, false, false, false, false, 0, 7, "offbeat", false, 0,
                airborne, false, move, phase, 1);
    }
}
