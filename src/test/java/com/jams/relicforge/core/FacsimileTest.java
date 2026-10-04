package com.jams.relicforge.core;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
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
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class FacsimileTest {
    static final Path DATA = Path.of("src/main/resources/data/relicforge/relicforge");

    static List<PoolLoader.RawFile> shipped() throws IOException {
        List<PoolLoader.RawFile> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(DATA.resolve("facsimile"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                out.add(new PoolLoader.RawFile("relicforge", DATA.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
            }
        }
        return out;
    }

    static BodyPool pool() throws IOException {
        BodyPool.Result r = BodyPool.load(shipped());
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        return r.pool();
    }

    @Test
    void shippedPartsLoadAndUseRealMaterials() throws IOException {
        BodyPool pool = pool();
        assertTrue(pool.complete());
        for (BodyPart.Slot s : BodyPart.Slot.values()) assertFalse(pool.parts(s).isEmpty(), "no " + s.id());
        for (BodyPart.Slot s : BodyPart.Slot.values()) {
            for (BodyPart p : pool.parts(s)) {
                for (BodyPart.Bone b : p.bones()) {
                    for (BodyPart.Cube c : b.cubes()) {
                        assertTrue(c.mat().equals("skin") || FacsimileAtlas.has(c.mat()) || FacsimileAtlas.special(c.mat()),
                                p.id() + " uses unknown material " + c.mat());
                        for (String m : c.faces().values()) assertTrue(m.equals("skin") || FacsimileAtlas.has(m), p.id() + ": " + m);
                    }
                }
                if (p.skin() != null) assertTrue(FacsimileAtlas.has(p.skin().material()), p.id());
                if (s == BodyPart.Slot.GROWTH) assertFalse(p.attach().isEmpty(), p.id() + " can attach nowhere");
            }
        }
    }

    @Test
    void axisLoaderIgnoresBodyParts() throws IOException {
        PoolLoader.Result r = PoolLoader.load(shipped());
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        assertEquals(0, r.entries());
    }

    @Test
    void bodiesBuildStandOnTheGroundAndFitAHitbox() throws IOException {
        BodyPool pool = pool();
        Map<String, Integer> plans = new HashMap<>();
        Set<String> quirks = new HashSet<>(), gaits = new HashSet<>();
        int mismatched = 0;
        for (long seed = 0; seed < 600; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 7919 + 13);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            assertEquals(0.0, a.min()[1], 1e-6, "lowest point on the ground: " + g.toJson());
            assertTrue(a.max()[1] > 8, "has some height: " + g.toJson());
            assertTrue(a.eyeY() > 0 && a.eyeY() <= a.max()[1] + 1e-6, "eyes inside the body: " + g.toJson());
            BodyStats st = BodyStats.of(pool, g, a);
            assertTrue(st.width() >= 0.5 && st.width() <= 2.4 && st.height() >= 0.5 && st.height() <= 3.4);
            assertTrue(st.eyeHeight() < st.height());
            plans.merge(g.plan(), 1, Integer::sum);
            quirks.addAll(g.quirks());
            gaits.add(g.gait());
            if (g.armL() != null && !g.armL().equals(g.armR())) mismatched++;
            // Gaits respect the body plan's family.
            if (g.gait().equals("scuttle")) assertTrue(g.plan().equals("crawler") || g.plan().equals("centipede"), g.toJson());
            if (g.gait().equals("drag")) assertEquals("dragger", g.plan());
            if (g.plan().equals("dragger")) assertNull(g.legL(), "draggers have no legs");
            if ("mantis".equals(g.armL())) assertFalse(g.plan().equals("crawler") || g.plan().equals("centipede"));
        }
        assertEquals(6, plans.size(), "every plan comes up: " + plans);
        assertTrue(quirks.size() >= 5 && gaits.size() >= 5);
        assertTrue(mismatched > 40, "some bodies have mismatched arms: " + mismatched);
    }

    @Test
    void sameSeedSameBodyAndTheGenomeRoundTrips() throws IOException {
        BodyPool pool = pool();
        for (long seed : new long[]{1, 42, -7, Long.MAX_VALUE}) {
            BodyGenome a = BodyGenerator.generate(pool, seed), b = BodyGenerator.generate(pool, seed);
            assertEquals(a.toJson(), b.toJson());
            BodyGenome back = BodyGenome.fromJson(a.toJson());
            assertEquals(a.toJson(), back.toJson());
            assertEquals(a.seed(), back.seed());
        }
    }

    @Test
    void crawlersAreLowAndCentipedesLong() throws IOException {
        BodyPool pool = pool();
        for (long seed = 0; seed < 400; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            double h = a.max()[1] - a.min()[1], len = a.max()[2] - a.min()[2];
            if (g.plan().equals("centipede")) assertTrue(len > h, "a centipede is longer than it is tall: " + g.toJson());
            if (g.plan().equals("upright") && "human".equals(g.legL()) && "human".equals(g.legR())) {
                assertTrue(h > 34, "an upright body stands at least person height: " + h + " " + g.toJson());
            }
        }
    }

    @Test
    void animationIsFiniteAndAStatueDoesNotMove() throws IOException {
        BodyPool pool = pool();
        for (long seed = 0; seed < 200; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            for (float t = 0; t < 60; t += 7.3f) {
                double[][] pose = BodyAnimator.pose(a, new BodyAnimator.Input(t * 0.4f, 0.8f, t, 170, -30, false, false,
                        seed % 3 == 0, seed % 5 == 0, (t % 10) / 10f, seed, g.gait(), g.has("owl")));
                assertEquals(a.bones().size(), pose.length);
                for (double[] o : pose) for (double v : o) assertTrue(Double.isFinite(v) && Math.abs(v) < 400, g.toJson());
            }
            double[][] still = BodyAnimator.pose(a, new BodyAnimator.Input(3, 1, 50, 40, 10, true, true, false, false, 0, seed, g.gait(), false));
            for (double[] o : still) for (double v : o) assertEquals(0.0, v, 0.0);
        }
    }

    @Test
    void packsCanOverrideAndDisableParts() throws IOException {
        List<PoolLoader.RawFile> files = new ArrayList<>(shipped());
        files.add(new PoolLoader.RawFile("relicforge", "facsimile/quirk/mirror.json", "{\"disabled\": true}"));
        files.add(new PoolLoader.RawFile("mypack", "facsimile/gait/shamble.json", "{\"weight\": 5, \"mode\": \"limp\"}"));
        files.add(new PoolLoader.RawFile("mypack", "facsimile/head/broken.json", "{\"bones\": [{\"name\": \"a\", \"parent\": \"b\"}]}"));
        BodyPool.Result r = BodyPool.load(files);
        assertTrue(r.pool().get(BodyPart.Slot.QUIRK, "mirror").isEmpty());
        assertTrue(r.pool().get(BodyPart.Slot.GAIT, "mypack:shamble").isPresent());
        assertEquals(1, r.errors().size(), r.errors().toString());
    }
}
