package com.jams.relicforge.core.prism;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a beam of light goes (cornerstone 28), pure: out of the hand along the look, into the first prism it passes
 * near, and out of that prism along the prism's own aim; a splitting prism sends it several ways, weaker, a focusing one
 * narrower and stronger. Each run of light between two points is a {@link Segment}; the runtime (prism.PrismService)
 * cuts each short at the first wall and hurts what stands along it.
 */
public final class PrismOptics {
    private PrismOptics() {}

    public static final String BEND = "bend", SPLIT = "split", FOCUS = "focus";
    public static final List<String> MODES = List.of(BEND, SPLIT, FOCUS);

    public record V(double x, double y, double z) {
        public V add(V o) {
            return new V(x + o.x, y + o.y, z + o.z);
        }

        public V sub(V o) {
            return new V(x - o.x, y - o.y, z - o.z);
        }

        public V scale(double s) {
            return new V(x * s, y * s, z * s);
        }

        public double dot(V o) {
            return x * o.x + y * o.y + z * o.z;
        }

        public double length() {
            return Math.sqrt(dot(this));
        }

        public V normal() {
            double l = length();
            return l < 1e-9 ? new V(0, 0, 1) : scale(1 / l);
        }

        /** Turned round the vertical by {@code deg} degrees. */
        public V yaw(double deg) {
            double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
            return new V(x * c - z * s, y, x * s + z * c);
        }
    }

    /** A prism standing at {@code at}, sending what it catches along {@code aim}, as {@code mode} says. */
    public record Prism(int id, V at, V aim, String mode) {}

    /** A run of light from {@code from} toward {@code to} at {@code power} (1 a plain beam), ending in prism {@code into} or none (-1). */
    public record Segment(V from, V to, double power, boolean focused, int into) {}

    /** A beam from {@code from} along {@code dir}: every run it makes. */
    public static List<Segment> trace(V from, V dir, List<Prism> prisms, double range, int splitArms) {
        return trace(from, dir, prisms, range, splitArms, (a, b) -> true);
    }

    /** As above, but light only reaches a prism when {@code clear} says nothing stands between (a wall stops it). */
    public static List<Segment> trace(V from, V dir, List<Prism> prisms, double range, int splitArms, java.util.function.BiPredicate<V, V> clear) {
        List<Segment> out = new ArrayList<>();
        run(from, dir.normal(), prisms, range, splitArms, 1, false, -1, 0, clear, out);
        return out;
    }

    private static void run(V from, V dir, List<Prism> prisms, double range, int arms, double power, boolean focused, int leaving, int hops,
                            java.util.function.BiPredicate<V, V> clear, List<Segment> out) {
        Prism hit = null;
        double best = range;
        for (Prism p : prisms) {
            if (p.id() == leaving) continue;
            V to = p.at().sub(from);
            double along = to.dot(dir);
            if (along <= 0.2 || along > best) continue;
            double off = to.sub(dir.scale(along)).length();
            if (off <= PrismSpec.CATCH && clear.test(from, p.at())) {
                best = along;
                hit = p;
            }
        }
        if (hit == null || hops >= PrismSpec.HOPS) {
            out.add(new Segment(from, from.add(dir.scale(range)), power, focused, -1));
            return;
        }
        out.add(new Segment(from, hit.at(), power, focused, hit.id()));
        V aim = hit.aim().normal();
        switch (hit.mode()) {
            case SPLIT -> {
                for (int i = 0; i < arms; i++) {
                    double deg = (i - (arms - 1) / 2.0) * PrismSpec.SPLIT_ANGLE;
                    run(hit.at(), aim.yaw(deg).normal(), prisms, range, arms, power * PrismSpec.SPLIT_SHARE, focused, hit.id(), hops + 1, clear, out);
                }
            }
            case FOCUS -> run(hit.at(), aim, prisms, range, arms, power * PrismSpec.FOCUS, true, hit.id(), hops + 1, clear, out);
            default -> run(hit.at(), aim, prisms, range, arms, power, focused, hit.id(), hops + 1, clear, out);
        }
    }

    /** The next mode on the panel's cycle. */
    public static String next(String mode) {
        int i = MODES.indexOf(mode);
        return MODES.get((i + 1) % MODES.size());
    }
}
