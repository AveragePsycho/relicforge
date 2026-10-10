package com.jams.relicforge.core.visual;

import com.jams.relicforge.core.element.ElementBook;
import java.util.List;

/**
 * The numbers behind physical rubble (client side, rf73): how the turf heaves in a travelling ring
 * when something hits the ground, how thrown chunks bounce and come to rest, and how much of each
 * an element throws. Ticks throughout; distances in blocks.
 */
public final class GroundMotion {
    private GroundMotion() {}

    /** The heave ring travels out at this many ticks per block (about 14 blocks a second). */
    public static final float WAVE_TICKS_PER_BLOCK = 1.4f;
    /** How long one block takes to rise and fall back. */
    public static final float HEAVE_TICKS = 6f;
    /** The block the hit lands on is broken, not heaved: the ring starts this far out. */
    public static final float HEAVE_INNER = 0.8f;
    /** Lift at the heart of the ring, in blocks, for amplitude 1. */
    public static final float HEAVE_LIFT = 0.75f;
    /** Tilt, in radians per block of lift: blocks lean away from the impact as they rise. */
    public static final float TILT_PER_LIFT = 0.55f;

    /**
     * How far the block at {@code dist} from the impact is lifted, {@code age} ticks after it.
     * Zero inside {@link #HEAVE_INNER}, beyond {@code radius}, and before and after its wave passes.
     */
    public static float lift(double dist, float age, float radius, float amplitude) {
        if (age < 0 || dist < HEAVE_INNER || dist > radius) return 0;
        float phase = age - (float) dist * WAVE_TICKS_PER_BLOCK;
        if (phase <= 0 || phase >= HEAVE_TICKS) return 0;
        float falloff = 1 - 0.6f * (float) (dist / Math.max(1, radius));
        return amplitude * HEAVE_LIFT * falloff * (float) Math.sin(Math.PI * phase / HEAVE_TICKS);
    }

    /** Ticks until the outermost block of a heave of {@code radius} has settled. */
    public static float heaveLife(float radius) {
        return radius * WAVE_TICKS_PER_BLOCK + HEAVE_TICKS + 1;
    }

    // --- thrown chunks -----------------------------------------------------------------------

    public static final double GRAVITY = 0.045;
    public static final double AIR_DRAG = 0.98;
    /** Share of the downward speed kept as upward speed on a bounce. */
    public static final double RESTITUTION = 0.35;
    /** Share of the sideways speed kept per bounce, and per tick while sliding on the ground. */
    public static final double FRICTION = 0.65;
    /** Below this landing speed a chunk stops bouncing. */
    public static final double REST_SPEED = 0.1;
    /** Below this sliding speed a grounded chunk comes to rest. */
    public static final double SLIDE_STOP = 0.02;
    /** Spin kept per bounce. */
    public static final float SPIN_KEEP = 0.55f;

    /** Vertical speed after landing at {@code vy} (negative, falling): a bounce, or 0 to rest. */
    public static double bounce(double vy) {
        if (vy >= 0) return vy;
        return -vy < REST_SPEED ? 0 : -vy * RESTITUTION;
    }

    /** Speed after hitting a wall at {@code v} along that axis: a weak rebound. */
    public static double rebound(double v) {
        return -v * 0.4;
    }

    // --- what each element throws ---------------------------------------------------------------

    /**
     * @param chunks share of the full chunk count (1 = an earth relic)
     * @param heave  heave amplitude on ground hits (0 = the ground stays still)
     * @param bone   throws bone chips along with the ground it hit
     */
    public record Profile(float chunks, float heave, boolean bone) {
        public static final Profile NONE = new Profile(0, 0, false);
    }

    /** The strongest element wins each part: an earth-and-fire relic heaves like earth. */
    public static Profile of(List<String> elements) {
        float chunks = 0.3f, heave = 0;
        boolean bone = false;
        for (String e : elements) {
            switch (ElementBook.base(e)) {
                case "earth" -> { chunks = Math.max(chunks, 1f); heave = Math.max(heave, 1f); }
                case "force" -> { chunks = Math.max(chunks, 0.7f); heave = Math.max(heave, 0.8f); }
                case "necrotic" -> { chunks = Math.max(chunks, 0.6f); bone = true; }
                case "verdant" -> { chunks = Math.max(chunks, 0.6f); heave = Math.max(heave, 0.5f); }
                default -> { }
            }
        }
        return new Profile(chunks, heave, bone);
    }
}
