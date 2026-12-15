package com.jams.relicforge.core.infected;

import com.jams.relicforge.core.facsimile.BodyGenome;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds a Bloomed's body (a Facsimile genome) from its seed: the parts its kind's recipe names (generated with them by
 * tools/gen_infected.py) and, from the rest of the seed, the small things that keep a crowd from looking cloned: which
 * way round its arms grew, its size and its gait.
 */
public final class BloomBodies {
    private BloomBodies() {}

    /** Gaits by stage: the newly Turned stutter, the Rooted limp, the Fruiting sway under what they carry. */
    private static final String[][] GAITS = {{"stutter", "offbeat"}, {"limp", "stutter"}, {"sway", "limp"}};
    /** Skin tints by biome (the skin parts carry the same). */
    private static final int[] TINTS = {0xB4B898, 0xCAC4BA};

    public static BodyGenome genome(long seed) {
        BloomKind kind = BloomKind.of(seed);
        BloomRecipes.Recipe r = BloomRecipes.ALL.get(kind.key());
        if (r == null) throw new IllegalStateException("no Bloomed recipe " + kind.key());
        long h = mix(seed);
        List<BodyGenome.Growth> growths = new ArrayList<>();
        for (String[] g : r.growths()) growths.add(new BodyGenome.Growth(g[0], g[1].startsWith("inf_h") ? -1 : 0, g[1]));
        // Arms: a lopsided strain's growth arm comes on either side (arm parts are written left and mirrored right).
        boolean swap = !r.armL().equals(r.armR()) && (h & 1) == 1;
        String armL = swap ? r.armR() : r.armL(), armR = swap ? r.armL() : r.armR();
        String[] gaits = GAITS[kind.stage() - 1];
        String gait = kind.strain() == BloomStrain.BLIND ? "offbeat" : gaits[(int) ((h >>> 1) & 3) == 0 ? 1 : 0];
        double scale = 0.94 + ((h >>> 8) & 0xFF) / 255.0 * 0.12;
        return new BodyGenome(seed, r.plan(), r.torso(), 1, r.head(), armL, armR, r.leg(), r.leg(), List.copyOf(growths),
                r.skin(), gait, List.of(), scale, TINTS[kind.biome()]);
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }
}
