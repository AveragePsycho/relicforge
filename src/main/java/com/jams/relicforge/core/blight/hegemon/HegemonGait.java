package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleBiFunction;

/**
 * How each class moves over the ground (part 3, section 5). A Strider's feet are planted in the world and step, a
 * group at a time on the Hive's counts, toward where they'd stand under its body (leading the way it's going), lifted
 * in an arc; cut legs make it list toward them, and with half its legs gone it kneels. The other classes' rules here
 * are their speeds and how they turn.
 */
public final class HegemonGait {
    private HegemonGait() {}

    /** Ticks a foot takes to step; feet step on these counts (half a beat). */
    public static final int STEP = 10;
    /** A foot steps once it's this far (blocks) from where it would stand. */
    public static final double STRIDE = 1.2;

    /** A planted foot (its shin's part index), stepping from {@code from} to {@code to} (world) from {@code start}. */
    public record Foot(int part, V3 from, V3 to, long start) {
        /** Where it is at {@code time}: planted, or in the air on its way, lifted at most {@code lift}. */
        public V3 at(double time, double lift) {
            double t = (time - start) / STEP;
            if (t >= 1) return to;
            if (t <= 0) return from;
            double e = t * t * (3 - 2 * t);
            return from.add(to.sub(from).mul(e)).add(new V3(0, lift * Math.sin(Math.PI * t), 0));
        }

        public boolean stepping(double time) {
            return time >= start && time < start + STEP;
        }
    }

    /** A point of the body's frame in the world, the body at {@code origin} turned to {@code yaw} degrees. */
    public static V3 toWorld(V3 v, V3 origin, double yaw) {
        double a = Math.toRadians(-yaw), c = Math.cos(a), s = Math.sin(a);
        return new V3(origin.x() + v.x() * c + v.z() * s, origin.y() + v.y(), origin.z() - v.x() * s + v.z() * c);
    }

    /** A world point in the body's frame (the inverse of {@link #toWorld}). */
    public static V3 toBody(V3 w, V3 origin, double yaw) {
        double a = Math.toRadians(-yaw), c = Math.cos(a), s = Math.sin(a);
        double x = w.x() - origin.x(), z = w.z() - origin.z();
        return new V3(x * c - z * s, w.y() - origin.y(), x * s + z * c);
    }

    /** Its shins (the parts that end in feet), standing ones only. */
    public static List<Integer> shins(HegemonGenome g, boolean[] alive) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < g.parts().size(); i++) {
            if (g.parts().get(i).has(HegemonPart.FOOT) && (alive == null || alive[i])) out.add(i);
        }
        return out;
    }

    /** Its legs all told, and standing. */
    public static int legs(HegemonGenome g) {
        return shins(g, null).size();
    }

    /** Whether a Strider has lost so many legs it kneels (half or more). */
    public static boolean kneels(HegemonGenome g, boolean[] alive) {
        int all = legs(g);
        return g.locomotion() == Locomotion.STRIDER && all > 0 && shins(g, alive).size() * 2 <= all;
    }

    /** Feet planted where it stands at rest (a fresh Strider). */
    public static List<Foot> plant(HegemonGenome g, V3 origin, double yaw, ToDoubleBiFunction<Double, Double> ground) {
        List<Foot> out = new ArrayList<>();
        for (int i : shins(g, null)) {
            V3 home = home(g, i, origin, yaw, V3.ZERO, ground);
            out.add(new Foot(i, home, home, Long.MIN_VALUE / 2));
        }
        return out;
    }

    /** Where foot {@code shin} would stand now (on the ground under its rest place, {@code lead} ahead). */
    static V3 home(HegemonGenome g, int shin, V3 origin, double yaw, V3 lead, ToDoubleBiFunction<Double, Double> ground) {
        V3 w = toWorld(g.parts().get(shin).end(), origin, yaw).add(lead);
        double y = ground.applyAsDouble(w.x(), w.z());
        return new V3(w.x(), Double.isNaN(y) ? origin.y() : y, w.z());
    }

    /**
     * Its feet a tick on: on each count of {@link #STEP}, the group whose turn it is (alternate copies) steps any foot
     * that has fallen {@link #STRIDE} behind where it would stand, toward that place plus {@code velocity} (blocks a
     * tick) a step and a half ahead. Feet of cut legs are dropped.
     */
    public static List<Foot> step(HegemonGenome g, boolean[] alive, List<Foot> feet, V3 origin, double yaw, V3 velocity, long now,
                                  ToDoubleBiFunction<Double, Double> ground) {
        Map<Integer, Foot> by = new HashMap<>();
        for (Foot f : feet) by.put(f.part(), f);
        List<Foot> out = new ArrayList<>();
        boolean count = now % STEP == 0;
        long group = (now / STEP) % 2;
        V3 lead = velocity.mul(STEP * 1.5);
        for (int i : shins(g, alive)) {
            Foot f = by.get(i);
            if (f == null) {
                V3 home = home(g, i, origin, yaw, V3.ZERO, ground);
                out.add(new Foot(i, home, home, Long.MIN_VALUE / 2));
                continue;
            }
            if (count && !f.stepping(now) && g.parts().get(i).copy() % 2 == group) {
                V3 home = home(g, i, origin, yaw, lead, ground);
                V3 planted = f.to();
                double off = Math.hypot(home.x() - planted.x(), home.z() - planted.z());
                if (off > STRIDE) f = new Foot(i, planted, home, now);
            }
            out.add(f);
        }
        return out;
    }

    /** Its feet in its body's frame at {@code time}, for the pose. */
    public static Map<Integer, V3> inBody(List<Foot> feet, V3 origin, double yaw, double time, double lift) {
        Map<Integer, V3> out = new HashMap<>();
        for (Foot f : feet) out.put(f.part(), toBody(f.at(time, lift), origin, yaw));
        return out;
    }

    /**
     * The lean of a Strider with legs cut: about the horizontal axis that tips it toward where the cut legs stood, up to
     * a quarter radian (by the share of legs cut). Returns {axisX, axisZ, angle}; angle 0 for none.
     */
    public static double[] list(HegemonGenome g, boolean[] alive) {
        if (g.locomotion() != Locomotion.STRIDER || alive == null) return new double[]{1, 0, 0};
        double x = 0, z = 0;
        int cut = 0, all = 0;
        for (int i : shins(g, null)) {
            all++;
            if (alive[i]) continue;
            cut++;
            V3 e = g.parts().get(i).end();
            x += e.x();
            z += e.z();
        }
        double len = Math.hypot(x, z);
        if (cut == 0 || len < 1e-6) return new double[]{1, 0, 0};
        // Tipping toward (x, z): the axis is up x (x, z), turning by a positive angle drops that side.
        return new double[]{-z / len, x / len, -0.25 * cut / Math.max(1, all)};
    }

    /** Blocks a tick it moves at, for its class and how many legs it has left. */
    public static double speed(HegemonGenome g, boolean[] alive) {
        return switch (g.locomotion()) {
            case DRIFTER -> 0.12;
            case STRIDER -> {
                int all = legs(g);
                yield kneels(g, alive) ? 0 : 0.14 * (all == 0 ? 1 : shins(g, alive).size() / (double) all);
            }
            case COIL -> 0.1;
            case ROLLER -> 0.22;
            case ORRERY -> 0.02;
            case ANCHOR -> 0;
        };
    }
}
