package com.jams.relicforge.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the Department Head tests share: the room each boss has to stand in, a region of a level filled at an epoch,
 * relics to explain, and sounds.json with its subtitles.
 */
final class BossFixture {
    private static JsonObject sounds;

    private BossFixture() {}

    /** Every region at this epoch. */
    static Epochs at(int epoch) {
        return (rx, rz) -> epoch;
    }

    /** One region of a level, filled at one epoch. */
    static final class Region {
        final int x0, z0, n, h;
        final int[] tiles;

        Region(LevelPlan level, int rx, int rz, int ep) {
            n = level.span();
            h = level.height();
            x0 = rx * n;
            z0 = rz * n;
            tiles = new int[n * n * h];
            level.fill(x0, z0, n, n, BossFixture.at(ep), (x, y, z, t) -> {
                if (y >= 0 && y < h && x >= x0 && z >= z0 && x < x0 + n && z < z0 + n) tiles[(x - x0) + n * ((z - z0) + n * y)] = t;
            });
        }

        int at(int x, int y, int z) {
            return tiles[(x - x0) + n * ((z - z0) + n * y)];
        }

        /** Tiles of this kind in the box {x0, _, z0, x1, _, z1} between heights ylo and yhi. */
        int count(int[] box, int ylo, int yhi, int kind) {
            int c = 0;
            for (int y = ylo; y <= yhi; y++)
                for (int x = box[0]; x <= box[3]; x++)
                    for (int z = box[2]; z <= box[5]; z++) if (Tile.kind(at(x, y, z)) == kind) c++;
            return c;
        }
    }

    /** A Rare level 1 relic of just these entries (motif may be null), to explain. */
    static RelicGenome relic(String delivery, String payload, String motif, String element) {
        return new RelicGenome(1, Rarity.RARE, 1, 1.0, delivery, List.of(payload), motif == null ? List.of() : List.of(motif), List.of(),
                List.of(element), List.of(), List.of(), "x");
    }

    /** The relic's explanation, every line of it read (TestLang.checkLines), flattened for contains() checks. */
    static String explained(RelicGenome g, AxisPool pool) {
        List<PowerExplainer.Line> lines = PowerExplainer.explain(g, pool);
        TestLang.checkLines(lines, g.toString());
        return TestLang.flat(lines);
    }

    /** How tall and wide a level's boss may stand (blocks, exclusive): under its arena's roof, with room to move. */
    record Room(double height, double width) {}

    static Room room(BossSheet sheet) {
        return switch (sheet.level()) {
            case "lobby" -> new Room(2 * BackroomsLayout.STOREY - 2, Double.MAX_VALUE);
            // Under the lowest hall's roof.
            case "boiler_rooms" -> {
                BoilerLevel lv = new BoilerLevel(1234);
                int lowest = Integer.MAX_VALUE;
                for (int rx = -6; rx < 6; rx++)
                    for (int rz = -6; rz < 6; rz++)
                        for (int ep = 0; ep < 2; ep++) {
                            int[] a = lv.lairArena(rx, rz, ep);
                            if (a != null) lowest = Math.min(lowest, a[4] - a[1]);
                        }
                yield new Room(lowest, Double.MAX_VALUE);
            }
            // Hung from the skylight it has to clear the ground floor's heads with room to come down.
            case "mall" -> new Room(MallLevel.FLOORS * MallLevel.STOREY - 1 - 4, Double.MAX_VALUE);
            case "parkade" -> new Room(8, Double.MAX_VALUE);
            // Under the gallery and the ceiling, and across the hall.
            case "pool_rooms" -> inArena(new PoolLevel(5), 8, 1);
            // Half the room across, so it has room to spare.
            case "hotel" -> inArena(new HotelLevel(5), 16, 2);
            case "library" -> inArena(new LibraryLevel(5), 16, 2);
            case "school" -> inArena(new SchoolLevel(5), 16, 2);
            // Plan 3: the Research Floor's Security hall (not a Backrooms level): under the cradle ring, half the hall across.
            case "research_floor" -> {
                int[] h = com.jams.relicforge.core.secret.ResearchPlan.PLAN.hall;
                yield new Room(12, (h[5] - h[2] - 1) / 2.0);
            }
            default -> throw new AssertionError("no room for " + sheet.level());
        };
    }

    private static Room inArena(LevelPlan level, int span, double share) {
        int[] a = null;
        for (int r = 0; a == null && r < span * span; r++) a = level.lairArena(r % span, r / span, 0);
        assertNotNull(a, level.id() + " has no arena");
        return new Room(Math.min(9, a[4] - a[1] - 1), (Math.min(a[3] - a[0], a[5] - a[2]) - 1) / share);
    }

    static synchronized JsonObject sounds() {
        if (sounds == null) {
            try {
                sounds = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/relicforge/sounds.json"))).getAsJsonObject();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return sounds;
    }

    static void assertSound(String event) {
        assertTrue(sounds().has(event), "sounds.json lacks " + event);
    }

    /** The event is in sounds.json with a subtitle that has its text; returns the subtitle's key. */
    static String assertSubtitled(String event) {
        assertSound(event);
        JsonObject e = sounds().getAsJsonObject(event);
        assertTrue(e.has("subtitle"), event + " has no subtitle");
        String key = e.get("subtitle").getAsString();
        TestLang.assertHas(key);
        return key;
    }

    static void assertUnsubtitled(String event) {
        assertSound(event);
        assertFalse(sounds().getAsJsonObject(event).has("subtitle"), event + " has a subtitle of its own");
    }
}
