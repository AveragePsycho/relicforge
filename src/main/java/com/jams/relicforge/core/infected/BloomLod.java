package com.jams.relicforge.core.infected;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The horde's far body for a seed (outbreak thread A, wardrobe sheet approved 2026-12-16): the same person as the close
 * body (BloomDress: clothes, skin, hair, a bag) and a flat box round its biggest growths, in at most {@link #MAX} flat
 * boxes, so a body seen far off and then up close is the same one.
 *
 * @param boxes each {host, x0, y0, z0, x1, y1, z1, rgb}: host 0 torso (from the hips), 1 head (from the neck), 2 left
 *              arm, 3 right arm (from the shoulder), 4 each leg (from the hip); pixels, facing -Z, the right arm's
 *              mirrored from the left's. The first are the whole figure (chest, hips, head, arms, legs); the rest lie over
 *              them a hair proud
 * @param lean  how far forward it stoops, degrees (its plan's)
 */
public record BloomLod(float[][] boxes, double lean) {
    /** Boxes drawn at most (a leg box is drawn twice). */
    public static final int MAX = 14;
    public static final int TORSO = 0, HEAD = 1, ARM_L = 2, ARM_R = 3, LEG = 4;
    private static final double[] LEANS = {6, 18, 30};
    private static final float PAD = 0.15f;

    public static BloomLod of(long seed) {
        BloomKind k = BloomKind.of(seed);
        BloomRecipes.Recipe r = BloomRecipes.ALL.get(k.key());
        BloomDress d = BloomDress.of(seed);
        int[] dye = d.dyes();
        int skin = d.skinShown(), top = dye[BloomDress.TOP], low = dye[BloomDress.LOW];
        String legs = d.legs();
        boolean lowLegs = legs.equals("trousers");
        List<float[]> out = new ArrayList<>();
        // The figure.
        out.add(box(TORSO, -4, 3, -2, 4, 12, 2, top));
        out.add(box(TORSO, -4, 0, -2, 4, 3, 2,
                d.bib() || legs.equals("trousers") || legs.equals("shorts") || legs.equals("skirt") ? low : top));
        out.add(box(HEAD, -4, 0, -4, 4, 8, 4, skin));
        int s = d.sleeve();
        int arm = s >= 11 ? top : skin;
        out.add(box(ARM_L, -2, -10, -2, 2, 2, 2, arm));
        out.add(box(ARM_R, -2, -10, -2, 2, 2, 2, arm));
        out.add(box(LEG, -2, -12, -2, 2, 0, 2, lowLegs ? low : skin));

        // The details, most telling first.
        List<float[]> more = new ArrayList<>();
        List<float[]> growths = new ArrayList<>(r == null ? List.of() : Arrays.asList(r.lod()));
        growths.sort(Comparator.comparingDouble(b -> -(b[4] - b[1]) * (b[5] - b[2]) * (b[6] - b[3])));
        for (int i = 0; i < Math.min(3, growths.size()); i++) more.add(growths.get(i));
        List<String> wear = d.wear();
        if (wear.contains("hard_hat")) more.add(box(HEAD, -5, 8, -5, 5, 10, 5, dye[BloomDress.HAT]));
        else if (wear.contains("cap") || wear.contains("beanie")) more.add(box(HEAD, -4 - PAD, 7, -4 - PAD, 4 + PAD, 9, 4 + PAD, dye[BloomDress.HAT]));
        else if (k.strain() != BloomStrain.BLIND && !d.hair().equals("bald")) {
            int hair = dye[BloomDress.HAIR];
            if (wear.contains("long")) more.add(box(HEAD, -4 - PAD, 2, 3, 4 + PAD, 8 + PAD, 5, hair));
            else more.add(box(HEAD, -4 - PAD, 7, -4 - PAD, 4 + PAD, 8 + PAD, 4 + PAD, hair));
        }
        if (!legs.equals("trousers") && !legs.equals("shorts"))
            more.add(box(TORSO, -4.5f, -5, -2.5f, 4.5f, 0, 2.5f, legs.equals("skirt") ? low : top));
        if (s > 0 && s < 11) {
            more.add(box(ARM_L, -2 - PAD, 2 - s, -2 - PAD, 2 + PAD, 2 + PAD, 2 + PAD, top));
            more.add(box(ARM_R, -2 - PAD, 2 - s, -2 - PAD, 2 + PAD, 2 + PAD, 2 + PAD, top));
        }
        if (legs.equals("shorts")) more.add(box(LEG, -2 - PAD, -5, -2 - PAD, 2 + PAD, PAD, 2 + PAD, low));
        if (wear.contains("bag")) more.add(box(TORSO, -3, 3, 2, 3, 10, 5, dye[BloomDress.ACC]));
        more.add(box(LEG, -2 - PAD, -12 - PAD, -2 - PAD, 2 + PAD, -10, 2 + PAD, dye[BloomDress.SHOE]));
        for (int i = 3; i < growths.size(); i++) more.add(growths.get(i));

        int drawn = 0;
        for (float[] b : out) drawn += b[0] == LEG ? 2 : 1;
        for (float[] b : more) {
            int cost = b[0] == LEG ? 2 : 1;
            if (drawn + cost > MAX) continue;
            out.add(b);
            drawn += cost;
        }
        double lean = r != null && r.plan().endsWith("low") ? 42 : LEANS[k.stage() - 1];
        return new BloomLod(out.toArray(new float[0][]), lean);
    }

    private static float[] box(int host, float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
        return new float[]{host, x0, y0, z0, x1, y1, z1, rgb};
    }
}
