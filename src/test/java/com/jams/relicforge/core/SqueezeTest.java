package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.Squeeze;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class SqueezeTest {

    @Test
    void itNeverSqueezesBiggerThanItStands() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 400; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            BodyStats s = BodyStats.of(pool, g, a);
            Squeeze q = Squeeze.of(a);
            assertTrue(q.width() <= Math.max(s.width(), Squeeze.MIN) + 1e-9, seed + ": " + q + " vs " + s.width());
            assertTrue(q.height() <= Math.max(s.height(), Squeeze.MIN) + 1e-9, seed + ": " + q + " vs " + s.height());
            assertTrue(q.width() >= Squeeze.MIN && q.height() >= Squeeze.MIN);
        }
    }

    @Test
    void mostBodiesCrawlThroughAOneBlockHoleAndUprightOnesLieDown() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int fit = 0, prone = 0, tall = 0, n = 400;
        for (long seed = 0; seed < n; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            Squeeze q = Squeeze.of(a);
            if (q.fits(0.98, 0.98)) fit++;
            if (a.heightBlocks() > 1.5 && (a.max()[2] - a.min()[2]) * a.scale() / 16 < 1) {
                tall++;
                if (q.prone()) prone++;
            }
        }
        System.out.println("SqueezeTest: " + fit + "/" + n + " fit a 1x1 hole; " + prone + "/" + tall + " tall bodies lie down");
        assertTrue(fit >= n * 0.8, fit + "/" + n);
        assertEquals(tall, prone);
    }

    @Test
    void aMutantsTorsoIsTooBigForAOneBlockHole() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int fit = 0;
        for (long seed = 0; seed < 60; seed++) {
            BodyGenome g = com.jams.relicforge.core.facsimile.Mutant.body(pool, seed);
            if (Squeeze.of(BodyAssembly.assemble(pool, g)).fits(0.98, 0.98)) fit++;
        }
        assertTrue(fit < 30, fit + "/60");
    }
}
