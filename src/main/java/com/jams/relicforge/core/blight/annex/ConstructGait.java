package com.jams.relicforge.core.blight.annex;

import com.jams.relicforge.core.blight.hegemon.HegemonGait;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.jams.relicforge.core.blight.hegemon.V3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleBiFunction;

/**
 * How a Construct's body follows where it goes (step 4c; rf327, Jams: walkers' legs didn't move and the wheel slid
 * sideways). A Strider's feet are planted in the world and step, alternate copies on alternate counts, toward where they
 * would stand under it, the step and its timing in the Construct's own scale (a Hegemon's gait is many times larger).
 * A Roller's wheel stands with its axle across the way the Construct walks ({@link #bodyYaw}) and turns by the distance
 * it covers over its rim's radius, so it rolls without slipping. A Coil's wave runs with its pace. Pure and kept on
 * each side: the pose is cosmetic, so nothing is sent.
 */
public final class ConstructGait {
    /** A foot (its shin's part index) stepping from {@code from} to {@code to} (world) over {@code ticks} from {@code start}. */
    public record Foot(int part, V3 from, V3 to, long start, int ticks) {
        public V3 at(double time, double lift) {
            double t = (time - start) / ticks;
            if (t >= 1) return to;
            if (t <= 0) return from;
            double e = t * t * (3 - 2 * t);
            return from.add(to.sub(from).mul(e)).add(new V3(0, lift * Math.sin(Math.PI * t), 0));
        }

        public boolean stepping(long now) {
            return now >= start && now < start + ticks;
        }
    }

    private final HegemonGenome g;
    /** Its wheel's radius (a Roller), the ticks a step takes, how far a foot strays before it steps, and how high it lifts. */
    private final double radius, stray, lift;
    private final int stepTicks;
    private List<Foot> feet = List.of();
    private V3 last;
    private double rolled, rolledO, pace, paceO, wave, waveO;

    public ConstructGait(HegemonGenome g, double span) {
        this.g = g;
        double[] b = HegemonGen.bounds(g);
        radius = Math.max(0.5, (b[4] - Math.min(0, b[1])) / 2);
        stepTicks = (int) Math.round(Math.max(6, Math.min(10, 4 + span * 0.75)));
        stray = 0.2 + span * 0.04;
        lift = 0.25 + span * 0.08;
    }

    public HegemonGenome genome() {
        return g;
    }

    /**
     * The yaw (degrees) its body is drawn at when the Construct faces {@code yaw}: a wheel's body rolls along its own x,
     * so it's turned a quarter so that x runs the way the Construct walks (its forward, as the game reckons it).
     */
    public static double bodyYaw(HegemonGenome g, double yaw) {
        return g.locomotion() == Locomotion.ROLLER ? yaw + 90 : yaw;
    }

    /** A tick on: it's at {@code at} facing {@code yaw}; its pace, roll and wave run on and its feet step. */
    public void tick(V3 at, double yaw, long now, ToDoubleBiFunction<Double, Double> ground) {
        V3 moved = last == null ? V3.ZERO : new V3(at.x() - last.x(), 0, at.z() - last.z());
        boolean jumped = moved.length() > 2;
        if (jumped) moved = V3.ZERO;
        last = at;
        double dist = Math.min(1, moved.length());
        paceO = pace;
        waveO = wave;
        rolledO = rolled;
        pace += (Math.max(0, Math.min(1, dist / 0.2)) - pace) * 0.2;
        wave += 0.08 + 0.15 * pace;
        // Forward as the game has it: (-sin yaw, cos yaw). Backing up rolls it back.
        double a = Math.toRadians(yaw);
        rolled += (moved.x() * -Math.sin(a) + moved.z() * Math.cos(a)) / radius;
        if (wave > 1e4) {
            wave -= 2000 * Math.PI;
            waveO -= 2000 * Math.PI;
        }
        if (Math.abs(rolled) > 1e4) {
            double k = Math.rint(rolled / (2 * Math.PI)) * 2 * Math.PI;
            rolled -= k;
            rolledO -= k;
        }
        if (g.locomotion() == Locomotion.STRIDER) step(at, yaw, moved, now, ground, jumped);
    }

    private void step(V3 at, double yaw, V3 moved, long now, ToDoubleBiFunction<Double, Double> ground, boolean jumped) {
        List<Integer> shins = HegemonGait.shins(g, null);
        if (feet.isEmpty() || jumped) {
            List<Foot> out = new ArrayList<>();
            for (int i : shins) {
                V3 home = home(i, at, yaw, V3.ZERO, ground);
                out.add(new Foot(i, home, home, Long.MIN_VALUE / 2, stepTicks));
            }
            feet = out;
            return;
        }
        boolean count = now % stepTicks == 0;
        long group = (now / stepTicks) % 2;
        // It lands half a cycle's travel ahead, so a walking foot sweeps from ahead of its place to behind it.
        V3 lead = moved.mul(stepTicks);
        // Walking it steps once it strays; slowing to a stop it brings its feet in close (no splayed stance at rest).
        double strays = pace > 0.15 ? stray : stray * 0.35;
        List<Foot> out = new ArrayList<>(feet.size());
        for (Foot f : feet) {
            if (!f.stepping(now)) {
                V3 home = home(f.part(), at, yaw, lead, ground);
                V3 planted = f.to();
                double off = Math.hypot(home.x() - planted.x(), home.z() - planted.z());
                boolean turn = count && g.parts().get(f.part()).copy() % 2 == group;
                // Off its turn only when its leg is about to lose it (setting off, a sharp turn): planted nearly a full leg
                // from its hip, it steps now rather than slide.
                HegemonPart shin = g.parts().get(f.part()), thigh = g.parts().get(shin.parent());
                V3 hip = HegemonGait.toWorld(thigh.at(), at, yaw);
                boolean far = planted.sub(hip).length() > (thigh.size() + shin.size()) * 0.92;
                if (turn && (off > strays || Math.abs(home.y() - planted.y()) > 0.6) || far)
                    f = new Foot(f.part(), planted, home, now, stepTicks);
            }
            out.add(f);
        }
        feet = out;
    }

    /** Where foot {@code shin} would stand now: on the ground under its rest place, {@code lead} ahead. */
    private V3 home(int shin, V3 at, double yaw, V3 lead, ToDoubleBiFunction<Double, Double> ground) {
        V3 w = HegemonGait.toWorld(g.parts().get(shin).end(), at, yaw).add(lead);
        double y = ground.applyAsDouble(w.x(), w.z());
        if (Double.isNaN(y) || Math.abs(y - at.y()) > 3) y = at.y();
        return new V3(w.x(), y, w.z());
    }

    public List<Foot> feet() {
        return feet;
    }

    /**
     * How it stands at {@code time} (ticks plus the partial {@code pt}), with its body at {@code at} facing {@code yaw}
     * (both already eased by the partial): its feet in its body's frame, its roll, pace and wave.
     */
    public HegemonPose.Stance stance(V3 at, double yaw, double time, double pt) {
        Map<Integer, V3> inBody = new HashMap<>();
        if (g.locomotion() == Locomotion.STRIDER) {
            for (Foot f : feet) inBody.put(f.part(), HegemonGait.toBody(f.at(time, lift), at, yaw));
        }
        return new HegemonPose.Stance(inBody, V3.X, 0,
                g.locomotion() == Locomotion.ROLLER ? rolledO + (rolled - rolledO) * pt : Double.NaN, paceO + (pace - paceO) * pt,
                g.locomotion() == Locomotion.COIL ? waveO + (wave - waveO) * pt : Double.NaN);
    }
}
