package com.jams.relicforge.core.blight.annex;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves.Move;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves.Option;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A Construct (part 5, project file blight/blight-annex-design.md section 4; step 4c): the Annex's elite, a small body
 * grown by the Hegemon grammar (one core, a smaller budget) and shrunk to 3 to 8 blocks across, with 2 to 4 of the
 * moves its parts give. Nothing like it appears outside the Annex. Pure: the same seed and strain always grow the same
 * Construct, so the game only sends those two.
 */
public final class ConstructPlan {
    private ConstructPlan() {}

    /** What it is: its body (shrunk to its span), its span, and the moves it uses (each from the parts that give it). */
    public record Plan(long seed, int strain, HegemonGenome genome, double span, List<Option> moves) {
        public double height() {
            return HegemonGen.bounds(genome)[4];
        }
    }

    /** The fewest and most blocks across. */
    public static final double MIN_SPAN = 3, MAX_SPAN = 8;
    /** The Hegemon grammar's budget for one: few parts, one core. */
    static final HegemonGen.Limits LIMITS = new HegemonGen.Limits(26, 1, 0);
    /** What it grows as (no Anchors: they're rooted, and a Construct hunts). */
    static final List<Locomotion> CLASSES = List.of(Locomotion.STRIDER, Locomotion.DRIFTER, Locomotion.COIL, Locomotion.ROLLER, Locomotion.ORRERY);
    /** How long a move's tell lasts (ticks) before it lands. */
    public static final int TELL = 18;
    /** No move reaches further than this. */
    public static final double MAX_REACH = 24;

    /** Its span: 3 blocks at the Annex's lowest strain, growing to 8. */
    public static double span(int strain) {
        double t = (strain - 125) / 225.0;
        return MIN_SPAN + (MAX_SPAN - MIN_SPAN) * Math.max(0, Math.min(1, t));
    }

    /** Health: forty times a creature's multiplier at its strain (about 300 at the Annex's first tier). */
    public static double health(int strain) {
        return 40 * Strain.health(strain);
    }

    public static double armour(int strain) {
        return Strain.armour(strain);
    }

    /** A move's damage: half what a Hegemon's would be. */
    public static double damage(Move m, int strain, int copies) {
        return HegemonMoves.damage(m, strain, copies) * 0.5;
    }

    /** How far a move reaches from its part, at its span. */
    public static double reach(Move m, HegemonPart p, double span) {
        return Math.min(MAX_REACH, HegemonMoves.reach(m, p, span) * 0.6 + 2);
    }

    private static final Map<Long, Plan> CACHE = new ConcurrentHashMap<>();

    /** The Construct grown from {@code seed} at {@code strain} (kept: client and server ask often). */
    public static Plan of(long seed, int strain) {
        long key = Seeds.combine(seed, strain);
        Plan p = CACHE.get(key);
        if (p != null) return p;
        if (CACHE.size() > 256) CACHE.clear();
        p = grow(seed, strain);
        CACHE.put(key, p);
        return p;
    }

    /** Forgets the Constructs it has grown (tests). */
    public static void clear() {
        CACHE.clear();
    }

    static Plan grow(long seed, int strain) {
        double span = span(strain);
        Plan fallback = null;
        for (int attempt = 0; attempt < 8; attempt++) {
            long s = Seeds.combine(seed, 0xC0457L + attempt);
            SeededRandom rng = new SeededRandom(s);
            Locomotion loco = CLASSES.get(rng.nextInt(CLASSES.size()));
            HegemonGenome g = HegemonGen.generate(s, 100, Aspect.ANNEX, loco, LIMITS);
            g = shrink(g, span);
            List<Option> all = HegemonMoves.options(g, null);
            List<Option> moves = pick(all, 2 + rng.nextInt(3), rng);
            Plan p = new Plan(seed, strain, g, span, moves);
            if (moves.size() >= 2 && g.cores() == 1) return p;
            if (fallback == null || moves.size() > fallback.moves().size()) fallback = p;
        }
        return fallback;
    }

    /** Up to {@code n} of its moves, by their weights, none twice. */
    private static List<Option> pick(List<Option> all, int n, SeededRandom rng) {
        List<Option> left = new ArrayList<>(all), out = new ArrayList<>();
        while (out.size() < n && !left.isEmpty()) {
            Option o = rng.pickWeighted(left, x -> x.move().weight);
            left.remove(o);
            out.add(o);
        }
        return List.copyOf(out);
    }

    /** The body scaled about its foot so its widest (or tallest) measure is {@code span}, standing on the floor. */
    static HegemonGenome shrink(HegemonGenome g, double span) {
        double[] b = HegemonGen.bounds(g);
        double size = Math.max(Math.max(b[3] - b[0], b[5] - b[2]), b[4] - Math.min(0, b[1]));
        double k = span / Math.max(1e-3, size);
        double lift = Math.min(0, b[1]) * -k;
        List<HegemonPart> parts = new ArrayList<>();
        for (HegemonPart p : g.parts()) {
            V3 at = new V3(p.at().x() * k, p.at().y() * k + lift, p.at().z() * k);
            parts.add(new HegemonPart(p.kind(), p.parent(), at, p.dir(), p.size() * k, p.copy(), p.depth(), p.flags()));
        }
        return new HegemonGenome(g.version(), g.seed(), g.strain(), g.aspect(), g.locomotion(), g.symmetry(), g.name(), parts, g.fallback());
    }
}
