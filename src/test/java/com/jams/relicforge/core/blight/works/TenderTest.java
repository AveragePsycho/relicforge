package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TenderTest {
    @Test
    void capsRiseWithStrain() {
        for (int strain = 0; strain < 2000; strain += 10) {
            assertTrue(Tender.awakeCap(strain + 10) >= Tender.awakeCap(strain) && Tender.seers(strain + 10) >= Tender.seers(strain), "strain " + strain);
        }
        assertTrue(Tender.awakeCap(60) > Tender.awakeCap(10));
        assertEquals(Tender.awakeCap(1000), Tender.awakeCap(100_000), "capped");
        assertTrue(Tender.seers(0) >= 2 && Tender.seers(10000) <= 6);
    }

    @Test
    void aboutOneInThirteenPlatesSleeps() {
        int n = 0, total = 0;
        for (int x = 0; x < 60; x++) for (int y = 0; y < 20; y++) for (int z = 0; z < 60; z++, total++) if (Tender.sleeper(42, x, y, z)) n++;
        double rate = n / (double) total;
        assertTrue(rate > 1 / 18.0 && rate < 1 / 9.0, "rate " + rate);
    }

    @Test
    void swarmsAreMostlyLancets() {
        int lancets = 0;
        for (int i = 0; i < 100; i++) if (Tender.swarmKind(i) == Tender.Kind.LANCET) lancets++;
        assertTrue(lancets >= 60, "lancets " + lancets);
        assertEquals(Tender.Kind.LANCET, Tender.swarmKind(0));
    }

    @Test
    void everyKindHasABodyAndFoldsFlat() {
        for (Tender.Kind k : Tender.Kind.values()) {
            for (int arms = 3; arms <= 7; arms++) {
                assertFalse(Tender.body(k, Tender.Pose.standing(arms)).isEmpty());
                List<Tender.Box> flat = Tender.body(k, new Tender.Pose(arms, 0, 0, 0, 0));
                for (Tender.Box b : flat) {
                    // Folded, it lies in the wall's face: nothing stands more than a few pixels out of it.
                    double top = Math.abs(b.c()[1]) + Math.abs(b.ay()[1]) * b.hy() + Math.abs(b.ax()[1]) * b.hx() + Math.abs(b.az()[1]) * b.hz();
                    assertTrue(top < 0.12, k + " " + arms + " stands " + top);
                    // ...and within its panel.
                    assertTrue(Math.hypot(b.c()[0], b.c()[2]) < 0.5, k + " " + arms);
                }
            }
        }
    }

    @Test
    void constructIsWardenSized() {
        double top = 0;
        for (Tender.Box b : Tender.construct(6, 0, 0, 0)) top = Math.max(top, b.c()[1] + b.hy());
        assertTrue(top > 2.5 && top < 3.1, "top " + top);
    }

    @Test
    void rf329_plantedFeetKeepStillAsItWalks() {
        for (int arms = 3; arms <= 7; arms++) {
            double walked = 0;
            double[][] planted = new double[arms][];
            int plants = 0;
            for (int t = 0; t < 60; t++) {
                walked += 0.08;
                List<Tender.Box> boxes = Tender.body(Tender.Kind.MENDER, new Tender.Pose(arms, 1, walked * 2 * Math.PI / Tender.TENDER_CYCLE, 0, 0, 1));
                for (int i = 0; i < arms; i++) {
                    Tender.Box b = boxes.get(1 + arms + 4 * i + 1); // its shin
                    double[] f = {b.c()[0] + b.az()[0] * b.hz(), b.c()[1] + b.az()[1] * b.hz(), b.c()[2] + b.az()[2] * b.hz() + walked};
                    if (f[1] < 0.003) {
                        if (planted[i] == null) {
                            planted[i] = f;
                            plants++;
                        } else assertEquals(0, Math.hypot(f[0] - planted[i][0], f[2] - planted[i][2]), 1e-3, "a planted foot keeps still");
                    } else planted[i] = null;
                }
            }
            assertTrue(plants > arms * 3, "every leg steps: " + plants);
        }
    }
}
