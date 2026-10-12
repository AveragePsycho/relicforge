package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.random.SeededRandom;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Fixtures: a level's furniture grown into a Facsimile (the Backrooms bosses), drawn in real block textures. They
 * load, they go on free sockets only when a builder puts them there, they never roll on an ordinary body, and a body
 * made of them (the Custodian's) stands, looks and walks like any other.
 */
class FixtureTest {
    static final Path BLOCK_TEXTURES = Path.of("src/main/resources/assets/relicforge/textures/block");
    static final Path BLOCK_MODELS = Path.of("src/main/resources/assets/relicforge/models/block");
    static final String LOBBY = "level:lobby";

    /** Every block texture a block model names (so it's stitched onto the block atlas). */
    static Set<String> stitched() throws IOException {
        Set<String> out = new HashSet<>();
        java.util.regex.Pattern ref = java.util.regex.Pattern.compile("\"(relicforge:block/[a-z0-9_/]+)\"");
        try (Stream<Path> files = Files.walk(BLOCK_MODELS)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                java.util.regex.Matcher m = ref.matcher(Files.readString(p));
                while (m.find()) out.add(m.group(1));
            }
        }
        return out;
    }

    /** The Custodian's body: hunched, a slender torso, a monitor for a head, office-chair legs. */
    static BodyGenome custodian(BodyPool pool) {
        BodyGenome plain = new BodyGenome(77, "hunched", "slender", 1, "crt_head", "gaunt", "grasping", "swivel", "swivel",
                List.of(), "waxy", "glide", List.of("stare"), 1.0, 0xFFFFFF);
        SeededRandom rng = new SeededRandom(5);
        BodyGenome g = plain;
        for (String fx : List.of("troffer_carapace", "cubicle_pauldron", "cubicle_pauldron", "carpet_mantle", "ceiling_cables")) {
            g = BodyGenerator.withFixture(pool, g, fx, rng);
        }
        return g;
    }

    @Test
    void lobbyFixturesLoadWithStitchedTextures() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> ids = new HashSet<>();
        for (BodyPart p : BodyGenerator.fixtures(pool, LOBBY)) ids.add(p.id());
        assertEquals(Set.of("troffer_carapace", "cubicle_pauldron", "carpet_mantle", "ceiling_cables"), ids);
        Set<String> stitched = stitched();
        int textured = 0;
        for (BodyPart.Slot s : BodyPart.Slot.values()) {
            for (BodyPart p : pool.parts(s)) {
                if (s == BodyPart.Slot.FIXTURE) {
                    assertFalse(p.attach().isEmpty(), p.id() + " can attach nowhere");
                    assertFalse(p.affinity().isEmpty(), p.id() + " leans its relics nowhere");
                }
                for (BodyPart.Bone b : p.bones()) {
                    for (BodyPart.Cube c : b.cubes()) {
                        List<String> texs = new ArrayList<>(c.texFaces().values());
                        if (c.tex() != null) texs.add(c.tex());
                        for (String t : texs) {
                            textured++;
                            assertTrue(t.startsWith("relicforge:block/"), p.id() + ": " + t);
                            String name = t.substring("relicforge:block/".length());
                            assertTrue(Files.isRegularFile(BLOCK_TEXTURES.resolve(name + ".png")), p.id() + ": no texture " + t);
                            assertTrue(stitched.contains(t), p.id() + ": " + t + " is on no block model, so not on the block atlas");
                        }
                        for (String f : c.fit()) assertNotNull(c.texOf(f), p.id() + ": fits a face with no texture");
                        for (String f : c.glow()) assertNotNull(c.texOf(f), p.id() + ": a glowing face with no texture");
                    }
                }
            }
        }
        assertTrue(textured > 20, "textured faces: " + textured);
        // The troffers' lenses are fitted and lit; their frames aren't.
        BodyPart.Cube panel = pool.get(BodyPart.Slot.FIXTURE, "troffer_carapace").orElseThrow().bones().get(0).cubes().get(1);
        assertEquals("relicforge:block/fluorescent_lens_on", panel.texOf("up"));
        assertEquals("relicforge:block/fluorescent_frame", panel.texOf("north"));
        assertEquals(Set.of("up"), panel.fit());
        assertEquals(Set.of("up"), panel.glow());
        assertEquals("dark", panel.mat());
        // The monitor's screen glows; all its faces are fitted.
        BodyPart.Cube monitor = pool.get(BodyPart.Slot.HEAD, "crt_head").orElseThrow().bones().get(1).cubes().get(1);
        assertEquals("relicforge:block/office_monitor_front_on", monitor.texOf("north"));
        assertEquals(6, monitor.fit().size());
        assertEquals(Set.of("north"), monitor.glow());
        // Ordinary cubes carry none of it.
        BodyPart.Cube plain = pool.get(BodyPart.Slot.HEAD, "blank").orElseThrow().bones().get(1).cubes().get(0);
        assertFalse(plain.textured());
        assertNull(plain.texOf("north"));
    }

    @Test
    void badTexturesAreRefused() {
        Map<String, Object> ok = com.jams.relicforge.core.data.Json.parseObject(
                "{\"attach\": [\"back\"], \"bones\": [{\"name\": \"a\", \"cubes\": [{\"from\": [0,0,0], \"to\": [1,1,1], \"mat\": \"dark\","
                        + " \"tex\": \"relicforge:block/office_chrome\", \"tex_faces\": {\"east\": \"relicforge:block/office_chair\"},"
                        + " \"fit\": true, \"glow\": [\"east\"]}]}]}");
        BodyPart p = com.jams.relicforge.core.facsimile.BodyJson.read(BodyPart.Slot.FIXTURE, "t", ok);
        BodyPart.Cube c = p.bones().get(0).cubes().get(0);
        assertEquals(6, c.fit().size());
        assertEquals("relicforge:block/office_chair", c.texOf("east"));
        assertEquals("relicforge:block/office_chrome", c.texOf("west"));
        for (String bad : List.of("\"tex\": \"office_chrome\"", "\"tex_faces\": {\"sideways\": \"relicforge:block/x\"}", "\"glow\": [\"inside\"]")) {
            Map<String, Object> o = com.jams.relicforge.core.data.Json.parseObject(
                    "{\"bones\": [{\"name\": \"a\", \"cubes\": [{\"from\": [0,0,0], \"to\": [1,1,1], " + bad + "}]}]}");
            assertThrows(IllegalArgumentException.class, () -> com.jams.relicforge.core.facsimile.BodyJson.read(BodyPart.Slot.FIXTURE, "t", o), bad);
        }
    }

    @Test
    void mirroredCubesKeepTheirTexturesSidesSwapped() {
        BodyPart.Cube c = new BodyPart.Cube(new double[]{1, 0, -1}, new double[]{3, 2, 1}, "dark", Map.of("east", "eye"),
                "relicforge:block/office_chrome", Map.of("east", "relicforge:block/office_chair", "north", "relicforge:block/office_monitor_front_on"),
                Set.of("east", "north"), Set.of("east"));
        BodyPart.Cube m = BodyAssembly.mirrored(List.of(c)).get(0);
        assertArrayEquals(new double[]{-3, 0, -1}, m.from());
        assertArrayEquals(new double[]{-1, 2, 1}, m.to());
        assertEquals("relicforge:block/office_chrome", m.tex());
        assertEquals("relicforge:block/office_chair", m.texOf("west"));
        assertEquals("relicforge:block/office_chrome", m.texOf("east"));
        assertEquals("relicforge:block/office_monitor_front_on", m.texOf("north"));
        assertEquals(Set.of("west", "north"), m.fit());
        assertEquals(Set.of("west"), m.glow());
        assertEquals("eye", m.faces().get("west"));
        // Restyled (the Blight's copies and darkened cubes) it keeps them too.
        assertEquals(c.texFaces(), c.with(c.from(), c.to(), "bone", Map.of()).texFaces());
    }

    @Test
    void withFixtureTakesAFreeSocketItAttachesTo() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = custodian(pool);
        List<String> at = new ArrayList<>();
        for (BodyGenome.Growth fx : g.fixtures()) at.add(fx.part() + "@" + fx.segment() + "/" + fx.socket());
        assertEquals(List.of("troffer_carapace@0/back", "cubicle_pauldron@0/side_l", "cubicle_pauldron@0/side_r",
                "carpet_mantle@0/nape", "ceiling_cables@-1/crown"), at);
        // Nowhere left for another carapace: unchanged, never doubled up.
        assertSame(g, BodyGenerator.withFixture(pool, g, "troffer_carapace", new SeededRandom(1)));
        assertSame(g, BodyGenerator.withFixture(pool, g, "no_such_fixture", new SeededRandom(1)));
        // A growth on a socket keeps a fixture off it: the mantle falls back to the back, the next it takes.
        BodyGenome grown = new BodyGenome(1, "upright", "slender", 1, "blank", "gaunt", "gaunt", "human", "human",
                List.of(new BodyGenome.Growth("eye_cluster", 0, "back")), "waxy", "stutter", List.of(), 1, 0xFFFFFF);
        assertSame(grown, BodyGenerator.withFixture(pool, grown, "troffer_carapace", new SeededRandom(1)));
        BodyGenome mantled = BodyGenerator.withFixture(pool, grown, "carpet_mantle", new SeededRandom(1));
        assertEquals(List.of(new BodyGenome.Growth("carpet_mantle", 0, "nape")), mantled.fixtures());
        // Exactly where asked, only if it's free and the fixture takes it.
        assertEquals(1, BodyGenerator.withFixture(pool, grown, "cubicle_pauldron", 0, "side_r").fixtures().size());
        assertSame(grown, BodyGenerator.withFixture(pool, grown, "carpet_mantle", 0, "back"));
        assertSame(grown, BodyGenerator.withFixture(pool, grown, "cubicle_pauldron", 0, "chest"));
        // A growth never goes on the nape (only fixtures do), and a fixture's socket counts as taken for growths too.
        assertFalse(BodyAssembly.isGrowthSocket("nape"));
        assertTrue(BodyAssembly.isFixtureSocket("nape") && !BodyAssembly.isFixtureSocket("neck"));
        assertTrue(g.takenSockets().containsAll(Set.of("0/back", "0/side_l", "0/side_r", "0/nape", "-1/crown")));
    }

    @Test
    void ordinaryBodiesNeverGrowFixturesOrALevelsParts() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> gated = new HashSet<>();
        for (BodyPart.Slot s : BodyPart.Slot.values()) for (BodyPart p : pool.parts(s)) if (BodyGenerator.levelGated(p)) gated.add(p.id());
        assertTrue(gated.containsAll(Set.of("crt_head", "swivel")), String.valueOf(gated));   // and each later level's own
        for (long seed = 0; seed < 2000; seed++) {
            for (BodyGenome g : List.of(BodyGenerator.generate(pool, seed * 6151 + 3), BodyGenerator.minion(pool, seed),
                    BodyGenerator.generate(pool, seed, List.of("wings")))) {
                assertTrue(g.fixtures().isEmpty(), g.toJson());
                assertFalse(g.toJson().contains("fixtures"), g.toJson());
                for (BodyPart p : BodyStats.parts(pool, g)) {
                    assertNotEquals(BodyPart.Slot.FIXTURE, p.slot(), g.toJson());
                    assertFalse(BodyGenerator.levelGated(p) || p.provides().contains(LOBBY), p.id() + " on " + g.toJson());
                }
            }
            if (seed % 10 == 0) {
                BodyGenome fish = BodyGenerator.sea(pool, seed, 12);
                assertTrue(fish.fixtures().isEmpty());
                assertFalse(fish.head().equals("crt_head"));
            }
        }
    }

    @Test
    void theGenomeRoundTripsItsFixtures() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = custodian(pool);
        BodyGenome back = BodyGenome.fromJson(g.toJson());
        assertEquals(g.fixtures(), back.fixtures());
        assertEquals(g.toJson(), back.toJson());
        // An old genome (no key) has none.
        assertTrue(BodyGenome.fromJson(BodyGenerator.generate(pool, 9).toJson()).fixtures().isEmpty());
    }

    @Test
    void theCustodianAssemblesWithItsFixturesInBoundsAndCountsThem() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = custodian(pool);
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        BodyAssembly.Assembled bare = BodyAssembly.assemble(pool, g.withFixtures(List.of()));
        assertEquals(0.0, a.min()[1], 1e-6);
        int texturedCubes = 0;
        Mat4[] w = BodyPose.fk(a, null).world();
        for (int i = 0; i < a.bones().size(); i++) {
            BodyAssembly.Placed p = a.bones().get(i);
            Mat4 m = w[i].scale(1, p.stretch(), 1);
            for (BodyPart.Cube c : p.cubes()) {
                if (c.textured()) texturedCubes++;
                for (int corner = 0; corner < 8; corner++) {
                    double[] at = m.apply((corner & 1) == 0 ? c.from()[0] : c.to()[0], (corner & 2) == 0 ? c.from()[1] : c.to()[1],
                            (corner & 4) == 0 ? c.from()[2] : c.to()[2]);
                    for (int k = 0; k < 3; k++) {
                        assertTrue(at[k] >= a.min()[k] - 1e-6 && at[k] <= a.max()[k] + 1e-6, "bone " + i + " out of bounds on " + k);
                    }
                }
            }
        }
        // 3 troffers x 2, 2 pauldrons, 4 carpet pieces, the monitor's stand and screen, 2 legs x (2 + 2 + 1 + 3 casters x 3)
        // (the thigh is flesh; the cables are bare cord).
        assertEquals(6 + 2 + 4 + 2 + 2 * 14, texturedCubes);
        assertEquals(bare.bones().size() + 3 + 2 + 2 + 3, a.bones().size(), "fixture bones placed");
        assertTrue(a.max()[1] > bare.max()[1] + 10, "the cables rise over its head");
        assertTrue(a.max()[2] > bare.max()[2] + 2, "the carapace and mantle stand off its back");
        // Fixtures add their numbers, leanings and tags like any part.
        BodyStats with = BodyStats.of(pool, g, a), without = BodyStats.of(pool, g.withFixtures(List.of()), bare);
        assertEquals(without.armor() + 3 + 2 + 2, with.armor(), 1e-9);
        assertTrue(with.affinity().containsAll(Set.of("element:radiance", "wall", "element:water", "element:lightning", "element:psychic")));
        assertTrue(BodyStats.parts(pool, g).stream().filter(p -> p.slot() == BodyPart.Slot.FIXTURE).count() == 5);
    }

    /** Where the head bone looks (its -Z), world, posed with the head turned. */
    private static double[] look(BodyAssembly.Assembled a, float yaw, float pitch) {
        double[][] off = BodyAnimator.pose(a, new BodyAnimator.Input(0, 0, 0, yaw, pitch, false, false, false, false, 0, 1, "stutter", false));
        Mat4[] w = BodyPose.fk(a, off).world();
        double[] o = w[a.head()].origin(), f = w[a.head()].apply(0, 0, -1);
        return new double[]{f[0] - o[0], f[1] - o[1], f[2] - o[2]};
    }

    @Test
    void theMonitorSitsOnItsNeckAndTurnsLikeAPlainHead() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = custodian(pool);
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        assertTrue(a.head() >= 0);
        int neck = a.bones().get(a.head()).parent();
        assertEquals("neck", a.bones().get(neck).role());
        Mat4[] w = BodyPose.fk(a, null).world();
        BodyAssembly.Placed n = a.bones().get(neck);
        double[] tip = w[neck].scale(1, n.stretch(), 1).apply(0, 2.5, 0);
        assertArrayEquals(tip, w[a.head()].origin(), 1e-6, "the monitor's stand is on the neck's tip");
        BodyGenome plainHead = BodyGenome.fromJson(g.toJson().replace("\"head\": \"crt_head\"", "\"head\": \"blank\""));
        assertEquals("blank", plainHead.head());
        BodyAssembly.Assembled ref = BodyAssembly.assemble(pool, plainHead);
        for (float[] turn : new float[][]{{45, 0}, {-45, 0}, {0, 35}, {0, -35}}) {
            double[] x = look(a, turn[0], turn[1]), y = look(ref, turn[0], turn[1]);
            assertTrue(x[0] * y[0] + x[1] * y[1] + x[2] * y[2] > 0.95, "turn " + turn[0] + ", " + turn[1]);
        }
        assertTrue(a.eyeY() > 0 && a.eyeY() <= a.max()[1]);
    }

    @Test
    void theSwivelLegsWalkOnTheirCasters() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, custodian(pool));
        List<BodyLimbs.Limb> legs = BodyLimbs.walking(a);
        assertEquals(2, legs.size());
        for (BodyLimbs.Limb l : legs) {
            assertEquals(3, l.chain().length, "hip, knee and ankle");
            assertTrue(l.drop() > 2.5 && l.drop() < 3.5, "the wheels stand the ankle up: " + l.drop());
            assertTrue(l.length() > 23 && l.length() < 27, "a human leg's length: " + l.length());
        }
        assertEquals(-1, legs.get(0).side() * legs.get(1).side());
        // The casters splay out to each side, under the body.
        Mat4[] w = BodyPose.fk(a, null).world();
        double left = Double.MAX_VALUE, right = -Double.MAX_VALUE;
        for (int i = 0; i < a.bones().size(); i++) {
            if (!a.bones().get(i).role().equals("caster")) continue;
            double[] wheel = w[i].apply(0, -1.5, -6.7);
            assertEquals(0, wheel[1], 1.2, "wheels on the ground");
            left = Math.min(left, wheel[0]);
            right = Math.max(right, wheel[0]);
        }
        assertTrue(left < -6 && right > 6, "the base spreads wide: " + left + " to " + right);
        // It walks: the glide gait poses it without trouble.
        double[][] off = BodyAnimator.pose(a, new BodyAnimator.Input(3, 0.8f, 20, 0, 0, false, false, false, false, 0, 1, "glide", false));
        assertEquals(a.bones().size(), off.length);
    }
}
