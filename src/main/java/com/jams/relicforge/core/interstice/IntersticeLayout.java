package com.jams.relicforge.core.interstice;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything the Interstice puts in one chunk (Nether/End expansion 4.1, 4.2), in the order it must go down: the
 * Seams' islands first (soft, so the End's own islands keep their shape), then the Strands and their knots through
 * whatever rock is in the way (soft: air, end stone and the End's plants only, never an End city), then the Seams' looks
 * over the top. Worldgen and the retrofit both draw through here, so a chunk built either way is the same.
 */
public final class IntersticeLayout {
    private IntersticeLayout() {}

    /** Where the chunk's blocks go. */
    public interface Sink extends StrandWeb.CellSink, SeamPlan.BlockSink {}

    /** Every Seam whose blocks reach the columns x0..x1, z0..z1. */
    public static List<SeamPlan.Seam> seamsIn(StrandWeb web, int x0, int z0, int x1, int z1) {
        List<SeamPlan.Seam> out = new ArrayList<>();
        for (StrandWeb.Strand s : web.strandsIn(x0, z0, x1, z1, SeamPlan.OFFSET + SeamPlan.REACH + 4)) {
            SeamPlan.Seam seam = SeamPlan.of(s);
            if (seam.placeable() && SeamPlan.touches(seam, x0, z0, x1, z1)) out.add(seam);
        }
        return out;
    }

    /** Draws chunk (cx, cz). */
    public static void drawChunk(StrandWeb web, int cx, int cz, Sink sink) {
        int x0 = cx << 4, z0 = cz << 4, x1 = x0 + 15, z1 = z0 + 15;
        List<SeamPlan.Seam> seams = seamsIn(web, x0, z0, x1, z1);
        for (SeamPlan.Seam seam : seams) SeamPlan.drawIsland(seam, web.webSeed(), x0, z0, x1, z1, sink);
        for (StrandWeb.Strand s : web.strandsIn(x0, z0, x1, z1, 0)) s.draw(x0, z0, x1, z1, sink);
        web.drawKnots(x0, z0, x1, z1, sink);
        for (SeamPlan.Seam seam : seams) SeamPlan.drawLook(seam, web.webSeed(), x0, z0, x1, z1, sink);
        UpStrand.draw(UpStrand.of(web), web.webSeed(), x0, z0, x1, z1, sink);
    }

    /** Whether chunk (cx, cz) holds any of the Interstice (the retrofit skips the rest without a look). */
    public static boolean any(StrandWeb web, int cx, int cz) {
        boolean[] hit = {false};
        Sink probe = new Sink() {
            @Override
            public void cell(int x, int y, int z, int code) {
                hit[0] = true;
            }

            @Override
            public void block(int x, int y, int z, String state, boolean soft) {
                hit[0] = true;
            }
        };
        drawChunk(web, cx, cz, probe);
        return hit[0];
    }

    /** The Seam nearest (x, z) within {@code reach} blocks of its island's middle, or null. */
    public static SeamPlan.Seam seamNear(StrandWeb web, int x, int z, int reach) {
        SeamPlan.Seam best = null;
        double bestD = (double) reach * reach;
        for (SeamPlan.Seam seam : seamsIn(web, x - reach, z - reach, x + reach, z + reach)) {
            double d = (double) (seam.ix() - x) * (seam.ix() - x) + (double) (seam.iz() - z) * (seam.iz() - z);
            if (d <= bestD) {
                bestD = d;
                best = seam;
            }
        }
        return best;
    }
}
