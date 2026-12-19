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

    static {
        // The mould pass (R6) rides every bake of a Bloomed body; the bake asks bloomed() before it asks for a coat.
        if (!Boolean.getBoolean("relicforge.noMould")) BloomMould.install();   // previews can compare without it
    }

    /**
     * Its body: the kind's recipe (growths, arm growths, plan, stage skin) worn over the person its seed says it was
     * (BloomDress: outfit cut, skin tone, hair and what it carried). Its walking gait: all shamble, and one in four of
     * the Rooted and Fruiting limps on a bad leg (a sprinter runs in "sprint" once it gets going, entity.BloomedFacsimile).
     */
    /**
     * Plain bodies (Jams 2026-12-19): no growths, a plain head and limbs under the mould (style B), so gore carves them
     * as it does vanilla mobs. {@code -Drelicforge.plainBloom=false} brings back the grown bodies (previews only).
     */
    public static final boolean PLAIN = !"false".equals(System.getProperty("relicforge.plainBloom"));

    public static BodyGenome genome(long seed) {
        BloomKind kind = BloomKind.of(seed);
        BloomRecipes.Recipe r = BloomRecipes.ALL.get(kind.key());
        if (r == null) throw new IllegalStateException("no Bloomed recipe " + kind.key());
        BloomDress dress = BloomDress.of(seed);
        long h = mix(seed);
        List<BodyGenome.Growth> growths = new ArrayList<>();
        int nextHead = 0, nextTorso = 0;
        for (String[] g : PLAIN ? new String[0][] : r.growths()) {
            boolean head = g[1].startsWith("inf_h");
            growths.add(new BodyGenome.Growth(g[0], head ? -1 : 0, g[1]));
            int at = Integer.parseInt(g[1].substring(5)) + 1;
            if (head) nextHead = Math.max(nextHead, at);
            else nextTorso = Math.max(nextTorso, at);
        }
        // What it wore over the fungus: on the next free sockets (the generator leaves room: gen_infected asserts it).
        for (String w : dress.wear()) {
            boolean head = BloomDress.headWear(w);
            growths.add(new BodyGenome.Growth("inf_wear_" + w, head ? -1 : 0, head ? "inf_h" + nextHead++ : "inf_t" + nextTorso++));
        }
        // Arms: a lopsided strain's growth arm comes on either side (arm parts are written left and mirrored right).
        boolean swap = !r.armL().equals(r.armR()) && (h & 1) == 1;
        String arm = "inf_arm_" + dress.armCut();
        String armL = arm + (swap ? r.armR() : r.armL()), armR = arm + (swap ? r.armL() : r.armR());
        String leg = "inf_leg_" + dress.legCut() + (r.plated() ? "_plated_" + kind.biomeId() : "");
        String head = r.head();
        if (PLAIN) {
            // A plain body under the mould, no growths; clouded eyes once Rooted (BloomMould.decals).
            armL = arm;
            armR = arm;
            leg = "inf_leg_" + dress.legCut();
            head = BloomMould.PLAIN_HEAD;
        }
        String gait = kind.stage() > 1 && ((h >>> 1) & 3) == 0 ? "limp" : "shamble";
        double scale = 0.94 + ((h >>> 8) & 0xFF) / 255.0 * 0.12;
        return new BodyGenome(seed, r.plan(), dress.torso(), 1, head, armL, armR, leg, leg, List.copyOf(growths),
                r.skin(), gait, List.of(), scale, dress.skin());
    }

    /** Whether a genome is a Bloomed's (its parts are the infected ones). */
    public static boolean bloomed(BodyGenome g) {
        return g != null && g.torso().startsWith("inf_torso_");
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }
}
