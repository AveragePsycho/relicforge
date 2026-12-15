package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.drop.GroundRules;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Keepsakes lying loose in the world: caught from the void, and the tags and loot tables that keep them. */
class KeepsakeTest {
    @Test
    void caughtWellBeforeVanillaDeletesIt() {
        assertFalse(GroundRules.fellOut(-64, -64));
        assertFalse(GroundRules.fellOut(-70, -64));
        assertTrue(GroundRules.fellOut(-73, -64));
        // Vanilla removes items 64 under the floor; at about 4 blocks a tick there's plenty of margin.
        assertTrue(GroundRules.CATCH_DEPTH + 4 * 2 < 64);
    }

    @Test
    void onlySolidReachableGroundIsRemembered() {
        assertTrue(GroundRules.safeSpot(true, false, 70, -64));
        assertFalse(GroundRules.safeSpot(false, false, 70, -64), "falling");
        assertFalse(GroundRules.safeSpot(true, true, 70, -64), "on a lava lake's floor");
        assertFalse(GroundRules.safeSpot(true, false, -65, -64), "under the world");
    }

    @Test
    void putBackWhereItLayThenSpawnIfThatKeepsFailing() {
        assertEquals(GroundRules.Target.SPAWN, GroundRules.rescueTo(false, 0), "died in the void: never touched ground");
        for (int i = 0; i < GroundRules.MAX_RETURNS; i++) {
            assertEquals(GroundRules.Target.LAST_SAFE, GroundRules.rescueTo(true, i));
        }
        assertEquals(GroundRules.Target.SPAWN, GroundRules.rescueTo(true, GroundRules.MAX_RETURNS), "the ledge is gone");
    }

    @Test
    void everyRelicArtifactAndWorkpieceIsAKeepsake() throws IOException {
        String tag = Files.readString(Path.of("src/main/resources/data/relicforge/tags/items/keepsakes.json"));
        for (String id : new String[] {"relic", "workpiece"}) assertTrue(tag.contains("\"relicforge:" + id + "\""), id);
        for (ArtifactKind k : ArtifactKind.values()) {
            assertTrue(tag.contains("\"relicforge:artifact_" + k.id() + "\""), "artifact_" + k.id());
        }
        String sturdy = Files.readString(Path.of("src/main/resources/data/relicforge/tags/items/sturdy.json"));
        assertTrue(sturdy.contains("\"relicforge:relic_shard\""));
    }

    @Test
    void workshopBlocksAlwaysDropEvenInAnExplosion() throws IOException {
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/data/relicforge/loot_tables/blocks"))) {
            for (Path p : files.toList()) {
                if (p.getFileName().toString().startsWith("blight_")) continue; // the Blight's plain blocks have no tier
                if (p.getFileName().toString().startsWith("decor_")) continue; // decor (plan 05): building blocks, blown up like vanilla ones
                if (p.getFileName().toString().equals("ledger_board.json")) continue; // nor has the Ledger board (rf228)
                if (p.getFileName().toString().equals("barricade_boards.json")) continue; // nor Barricade Boards (outbreak thread D)
                if (p.getFileName().toString().equals("incident_board.json")) continue; // nor the Incident Board (secrets step 3)
                if (p.getFileName().toString().equals("breach_gate.json")) continue; // nor the Annex's Breach Gate (part 5)
                if (p.getFileName().toString().equals("ward_lantern.json")) continue; // nor the Annex's Ward Lantern (part 5)
                if (java.util.Set.of("mainsteel_plate.json", "mainsteel_band.json", "heat_seam.json", "main_hatch.json", "main_gauge.json")
                        .contains(p.getFileName().toString())) continue; // nor the Plenum's Mains (Nether step 1)
                if (p.getFileName().toString().startsWith("strand_")) continue; // nor the Interstice's Strands (they drop fibre)
                if (p.getFileName().toString().equals("sun_shard.json") || p.getFileName().toString().equals("sealed_eye.json"))
                    assertFalse(Files.readString(p).contains("survives_explosion"), p.getFileName() + " loses a finale trophy to creepers");
                if (p.getFileName().toString().equals("sun_shard.json") || p.getFileName().toString().equals("sealed_eye.json")) continue; // the finale trophies have no tier
                String json = Files.readString(p);
                assertFalse(json.contains("survives_explosion"), p.getFileName() + " loses upgraded stations to creepers");
                // rf750: the forge's parts (shelf, table, bench, chimney, rack) have no tier to keep.
                if (java.util.Set.of("casting_table.json", "forge_chimney.json", "forge_shelf.json", "hammer_rack.json", "pattern_bench.json",
                        // rf758: the expandable stations' body blocks have no tier either.
                        "anvil_bed.json", "axle_frame.json", "planishing_floor.json", "beam_span.json", "lathe_bed.json",
                        "frame_rail.json", "bench_section.json", "pour_channel.json", "font_rim.json", "circle_floor.json",
                        "lapidary_board.json", "draw_run.json", "inlay_desk.json",
                        "kiln_drain.json", "faucet.json", "output_spout.json", "kiln_tank.json", "kiln_duct.json", "casting_basin.json") // rf770/rf771: the kiln's parts
                        .contains(p.getFileName().toString())) continue;
                // rf765: nor the station parts' own blocks (tools/gen_station_parts.py).
                if (STATION_PARTS.contains(p.getFileName().toString().replace(".json", ""))) continue;
                assertTrue(json.contains("copy_state"), p.getFileName() + " keeps its tier");
            }
        }
    }

    private static final java.util.Set<String> STATION_PARTS = java.util.Set.of(
            "strain_gauge", "parts_rack", "test_butt", "rune_lamp", // Assemblies step 3: the Assembly Bench's parts
            "anvil_horn", "hardy_tool", "forge_brazier", "slack_tub", "oil_cask", "ice_chest", "quench_hoist",
            "grinding_wheel", "treadle", "drip_cooler", "water_wheel", "flat_stake", "dome_stake", "edge_stake",
            "rivet_set", "counterweight", "beam_lantern", "tool_rest", "flywheel", "spool_rack", "frame_loom",
            "bench_vise", "font_candles", "font_lantern", "loupe_stand", "cleaving_block", "iron_lap", "felt_buff",
            "angle_plate", "draw_plate", "annealing_furnace", "tallow_pot", "wire_ratchet", "rune_shelf",
            "rune_book_stand", "copper_tray", "amethyst_focus", "kiln_bellows");
}
