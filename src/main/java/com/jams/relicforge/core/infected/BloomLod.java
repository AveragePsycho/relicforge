package com.jams.relicforge.core.infected;

/**
 * The horde's far body for a seed (outbreak thread A, approved sheet: "the same pose in about 8 flat boxes, one box per
 * growth"): the biome's skin, the clothes' two colours and a flat box round each growth, from the same recipe the full
 * body is built from, so a body seen far off and then up close is the same one.
 *
 * @param boxes each {host, x0, y0, z0, x1, y1, z1, rgb}: host 0 torso (from the hips), 1 head (from the neck), 2 left
 *              arm, 3 right arm (from the shoulder); pixels, facing -Z, the right arm's mirrored from the left's
 * @param lean  how far forward it stoops, degrees (its plan's)
 */
public record BloomLod(int skin, int top, int low, float[][] boxes, double lean) {
    private static final int[] SKINS = {0xB4B898, 0xCAC4BA};
    private static final double[] LEANS = {6, 18, 30};

    public static BloomLod of(long seed) {
        BloomKind k = BloomKind.of(seed);
        BloomRecipes.Recipe r = BloomRecipes.ALL.get(k.key());
        if (r == null) return new BloomLod(SKINS[0], 0x555555, 0x333333, new float[0][], 6);
        double lean = r.plan().endsWith("low") ? 42 : LEANS[k.stage() - 1];
        return new BloomLod(SKINS[k.biome()], r.top(), r.low(), r.lod(), lean);
    }
}
