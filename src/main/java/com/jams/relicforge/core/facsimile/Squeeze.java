package com.jams.relicforge.core.facsimile;

/**
 * How small a Facsimile can make itself to get through a gap: no smaller than its torso. Arms,
 * legs, a head and growths fold, bend and drag; the torso doesn't. An upright body lies down and
 * crawls ({@code prone}), so the gap must take its torso's breadth and its depth (chest to back);
 * a body that already lies along the ground (a crawler, a centipede) keeps its stance and presses
 * itself flat, so the gap must take its torso's breadth and height. The widest and tallest torso of
 * a body in segments sets it.
 *
 * <p>Before it crawls it stoops: bent down to {@code stoop} of its height, still on its feet. And
 * standing, it moves about in a box no wider than its trunk ({@code core}); its arms, head and the
 * rest are hit where they are (Facsimile's body parts), not by a box round its widest reach.
 *
 * @param width  blocks across while it crawls (its hitbox's width then)
 * @param height blocks high while it crawls
 * @param core   blocks across while it stands or stoops: its trunk seen from above
 * @param stoop  blocks high while it stoops
 */
public record Squeeze(double width, double height, boolean prone, double core, double stoop) {

    /** It never gets smaller than this, whatever its torso; and a little room round the torso itself. */
    public static final double MIN = 0.35, PAD = 1.05;
    /** Stooping, it's this share of its height (or its crawling height, if that's more). */
    public static final double STOOP = 0.6;
    /** Its box standing is never narrower than this. */
    public static final double CORE_MIN = 0.5;

    public static Squeeze of(BodyAssembly.Assembled body) {
        Mat4[] world = BodyPose.fk(body, null).world();
        int segments = 0;
        for (BodyAssembly.Placed p : body.bones()) segments = Math.max(segments, p.segment() + 1);
        double[][] lo = new double[segments][], hi = new double[segments][];
        for (int i = 0; i < body.bones().size(); i++) {
            BodyAssembly.Placed p = body.bones().get(i);
            if (p.kind() != BodyAssembly.Kind.TORSO || p.cubes().isEmpty()) continue;
            Mat4 m = world[i].scale(1, p.stretch(), 1);
            int s = p.segment();
            if (lo[s] == null) {
                lo[s] = new double[]{Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
                hi[s] = new double[]{-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            }
            for (BodyPart.Cube c : p.cubes()) {
                for (int corner = 0; corner < 8; corner++) {
                    double[] w = m.apply((corner & 1) == 0 ? c.from()[0] : c.to()[0], (corner & 2) == 0 ? c.from()[1] : c.to()[1],
                            (corner & 4) == 0 ? c.from()[2] : c.to()[2]);
                    for (int k = 0; k < 3; k++) {
                        lo[s][k] = Math.min(lo[s][k], w[k]);
                        hi[s][k] = Math.max(hi[s][k], w[k]);
                    }
                }
            }
        }
        double across = 0, up = 0, deep = 0, foot = 0;
        for (int s = 0; s < segments; s++) {
            if (lo[s] == null) continue;
            across = Math.max(across, hi[s][0] - lo[s][0]);
            up = Math.max(up, hi[s][1] - lo[s][1]);
            deep = Math.max(deep, hi[s][2] - lo[s][2]);
            foot = Math.max(foot, Math.max(hi[s][0] - lo[s][0], hi[s][2] - lo[s][2]));
        }
        double px = body.scale() / 16.0;
        double fullW = body.widthBlocks(), fullH = body.heightBlocks(), length = (body.max()[2] - body.min()[2]) * px;
        boolean prone = fullH > length;
        double w = clamp(across * px * PAD, MIN, Math.max(MIN, fullW));
        double h = clamp((prone ? deep : up) * px * PAD, MIN, Math.max(MIN, fullH));
        double core = clamp(foot * px * PAD, CORE_MIN, Math.max(CORE_MIN, Math.min(fullW, 2.4)));
        double stoop = clamp(Math.max(h, STOOP * fullH), MIN, Math.max(MIN, fullH));
        return new Squeeze(w, h, prone, core, stoop);
    }

    /** Room a stooping trunk keeps under its stooped height, blocks. */
    public static final double CLEAR = 0.1;

    /**
     * How far down its body is drawn, blocks, with its feet left where they are (the legs fold to take
     * it). Stooping, its knees bend to bring its trunk under its stooped height (a neck and head still
     * above that duck instead). Crawling, a body that lies along the ground (a centipede, a crawler)
     * presses itself flat, its trunk down under its crawling height; an upright one tips forward
     * onto its front instead (Facsimile#crawlPitch), so it isn't lowered for it.
     *
     * @param trunk   how high the top of its trunk stands, blocks
     * @param full    its full standing height, blocks
     * @param stooped how far into a stoop it is (0 to 1)
     * @param crawled how far into a crawl it is (0 to 1)
     */
    public double drop(double trunk, double full, double stooped, double crawled) {
        double d = Math.max(0, Math.min(full - stoop, trunk + CLEAR - stoop)) * stooped;
        // (Its crawling height is already its trunk's own, padded: its top goes to that, no lower.)
        if (!prone) d += Math.max(0, Math.min(full - height, trunk - height)) * crawled;
        return d;
    }

    /** Whether it fits a gap this many blocks wide and high. */
    public boolean fits(double gapWidth, double gapHeight) {
        return width <= gapWidth && height <= gapHeight;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
