package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * Where every part of a Hegemon is at a moment (part 3, section 12): deterministic in its genome, act and time, so
 * the server's hitboxes and the client's drawing come from this one function and can't disagree. Parts move in
 * unison: crowns and cages turn, plates step round on the beat, filaments sway, buds and shells orbit, a Coil's
 * spine slithers; a Strider's feet stay planted (two-bone IK) while its body moves over them.
 */
public final class HegemonPose {
    private HegemonPose() {}

    /** What it's doing: at rest, or bringing a core into reach (a Strider kneels, a Drifter dips, a Roller unfolds). */
    public enum Act { REST, EXPOSE }

    /** A posed part: its pivot, its far end (long parts) and its axis, in the body's frame. */
    public record Posed(int index, HegemonPart part, V3 at, V3 end, V3 axis) {}

    /** A rigid move: v -> r v + t (r a row-major 3x3 rotation). */
    record Xf(double[] r, V3 t) {
        static final Xf ID = new Xf(new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1}, V3.ZERO);

        V3 rot(V3 v) {
            return new V3(r[0] * v.x() + r[1] * v.y() + r[2] * v.z(), r[3] * v.x() + r[4] * v.y() + r[5] * v.z(),
                    r[6] * v.x() + r[7] * v.y() + r[8] * v.z());
        }

        V3 apply(V3 v) {
            return rot(v).add(t);
        }

        /** This after {@code o}: v -> this(o(v)). */
        Xf then(Xf o) {
            double[] m = new double[9];
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) m[i * 3 + j] = r[i * 3] * o.r[j] + r[i * 3 + 1] * o.r[3 + j] + r[i * 3 + 2] * o.r[6 + j];
            return new Xf(m, rot(o.t).add(t));
        }

        /** A turn of {@code angle} about {@code axis} through {@code pivot}. */
        static Xf turn(V3 axis, double angle, V3 pivot) {
            V3 a = axis.unit();
            double c = Math.cos(angle), s = Math.sin(angle), t = 1 - c, x = a.x(), y = a.y(), z = a.z();
            double[] m = {t * x * x + c, t * x * y - s * z, t * x * z + s * y,
                    t * x * y + s * z, t * y * y + c, t * y * z - s * x,
                    t * x * z - s * y, t * y * z + s * x, t * z * z + c};
            Xf r = new Xf(m, V3.ZERO);
            return new Xf(m, pivot.sub(r.rot(pivot)));
        }

        static Xf move(V3 by) {
            return new Xf(ID.r, by);
        }
    }

    /**
     * How it stands in the world, beyond its genome, act and time (step 4's gaits): where a Strider's feet are planted
     * (by shin part index, in the body's frame; a missing one stands where it stood at rest), a lean of {@code tilt}
     * radians about {@code tiltAxis} (a Strider listing on cut legs), how far a Roller has rolled ({@code roll},
     * radians; NaN: it turns on its own clock), how fast it moves (0-1: a Coil's spine slithers harder) and how far
     * its spine's wave has travelled ({@code wave}, radians; NaN: on the clock). The wave is the sum of its speed over
     * time rather than time times its speed, so a change of pace never jumps the spine.
     */
    public record Stance(java.util.Map<Integer, V3> feet, V3 tiltAxis, double tilt, double roll, double moving, double wave) {
        public static final Stance NONE = new Stance(java.util.Map.of(), V3.X, 0, Double.NaN, 0);

        public Stance(java.util.Map<Integer, V3> feet, V3 tiltAxis, double tilt, double roll, double moving) {
            this(feet, tiltAxis, tilt, roll, moving, Double.NaN);
        }
    }

    /** How far a Coil's spine wave has travelled by {@code time} at a steady {@code moving}. */
    public static double wave(double time, double moving) {
        return time * (0.06 + 0.12 * moving);
    }

    /** Its parts posed at {@code time} (ticks), {@code amount} (0-1) of the way into {@code act}. */
    public static List<Posed> at(HegemonGenome g, Act act, double amount, double time) {
        return at(g, act, amount, time, Stance.NONE);
    }

    /** As {@link #at(HegemonGenome, Act, double, double)}, standing as {@code stance} says. */
    public static List<Posed> at(HegemonGenome g, Act act, double amount, double time, Stance stance) {
        List<HegemonPart> parts = g.parts();
        HegemonPart root = parts.get(0);
        Locomotion loco = g.locomotion();
        double ex = act == Act.EXPOSE ? Math.max(0, Math.min(1, amount)) : 0;
        // The whole body: a slow turn and bob when it hovers, a roll when it's a wheel, and down to expose a core.
        Xf body = Xf.ID;
        if (loco == Locomotion.DRIFTER || loco == Locomotion.ORRERY) {
            body = Xf.turn(V3.UP, time * 0.004, V3.ZERO);
            body = Xf.move(new V3(0, Math.sin(time * 0.05) * 0.5 * (1 - ex), 0)).then(body);
        } else if (loco == Locomotion.ROLLER) {
            // Opening, it rocks back upright (to the nearest whole turn) as its rim fans, so the rim always opens upward.
            double roll = Double.isNaN(stance.roll()) ? time * 0.02 : stance.roll();
            double upright = Math.rint(roll / (2 * Math.PI)) * 2 * Math.PI;
            body = Xf.turn(V3.Z, -(roll + (upright - roll) * ex), root.at());
        }
        if (stance.tilt() != 0) body = Xf.turn(stance.tiltAxis(), stance.tilt(), new V3(root.at().x(), 0, root.at().z())).then(body);
        if (ex > 0 && loco != Locomotion.COIL && loco != Locomotion.ANCHOR) {
            double drop = Math.max(0, root.at().y() - root.size() - 2.5);
            body = Xf.move(new V3(0, -drop * ex, 0)).then(body);
        }
        Xf[] xf = new Xf[parts.size()];
        List<Posed> out = new ArrayList<>(parts.size());
        for (int i = 0; i < parts.size(); i++) {
            HegemonPart p = parts.get(i);
            Xf parent = p.parent() < 0 ? body : xf[p.parent()];
            Xf local = local(g, p, i, time, ex, stance.moving(), Double.isNaN(stance.wave()) ? wave(time, stance.moving()) : stance.wave());
            xf[i] = local == null ? parent : parent.then(local);
            V3 at = xf[i].apply(p.at()), axis = xf[i].rot(p.dir());
            // A shell's plate faces out from what it orbits (its dir is the orbit's axis).
            if (p.has(HegemonPart.ORBIT) && p.kind() == Kind.PLATE && p.parent() >= 0) axis = at.sub(out.get(p.parent()).at()).unit();
            out.add(new Posed(i, p, at, at.add(axis.mul(longPart(p) ? p.size() : 0)), axis));
        }
        if (loco == Locomotion.STRIDER) legs(parts, out, stance.feet());
        return out;
    }

    /**
     * Its body coming apart (a Rewrite's unspooling, section 6), {@code f} of the way (0-1): every part lifts off
     * from its root core along the line out to it and up, the deeper parts further, so it hangs as a slow cloud round
     * its cores. Run backwards it's the assembly, from the outside in.
     */
    public static List<Posed> unspool(List<Posed> posed, double f) {
        if (f <= 0 || posed.isEmpty()) return posed;
        V3 root = posed.get(0).at();
        List<Posed> out = new ArrayList<>(posed.size());
        for (Posed p : posed) {
            double d = p.part().depth() + (p.part().has(HegemonPart.BUDDED) ? 1 : 0);
            V3 off = p.at().sub(root);
            V3 move = off.mul(f * (0.35 + 0.2 * d)).add(new V3(0, f * (1.5 + d), 0));
            out.add(new Posed(p.index(), p.part(), p.at().add(move), p.end().add(move), p.axis()));
        }
        return out;
    }

    static boolean longPart(HegemonPart p) {
        return p.kind() == Kind.SPAR || p.kind() == Kind.FILAMENT || p.kind() == Kind.LOOM;
    }

    /** A part's own motion about its pivot, or null for none. */
    private static Xf local(HegemonGenome g, HegemonPart p, int i, double time, double ex, double moving, double wave) {
        HegemonPart parent = p.parent() >= 0 ? g.parts().get(p.parent()) : null;
        if (p.has(HegemonPart.ORBIT) && parent != null) {
            // Round its own shell's axis (its dir), the inner shells faster.
            double r = Math.max(1, p.at().sub(parent.at()).length());
            Xf orbit = Xf.turn(p.dir(), time * 0.35 / Math.sqrt(r), parent.at());
            if (ex > 0 && g.locomotion() == Locomotion.ORRERY) {
                // The core dips; its shells hold their height round where it was.
                HegemonPart root = g.parts().get(0);
                double drop = Math.max(0, root.at().y() - root.size() - 2.5);
                return Xf.move(new V3(0, drop * ex, 0)).then(orbit);
            }
            return orbit;
        }
        if (p.has(HegemonPart.RIM) && parent != null) {
            // Unfolding: the rim fans up over the hub, every plate to half its angle round.
            V3 off = p.at().sub(parent.at());
            double angle = Math.atan2(off.y(), off.x());
            if (angle < 0) angle += 2 * Math.PI;
            return ex > 0 ? Xf.turn(V3.Z, -angle / 2 * ex, parent.at()) : null;
        }
        return switch (p.kind()) {
            case BUD -> parent == null ? null : Xf.turn(p.dir(), time * 0.025, parent.at());
            case CROWN -> Xf.turn(p.dir(), time * 0.03, p.at());
            case CAGE -> Xf.turn(p.dir(), time * 0.01, p.at());
            case PLATE -> {
                if (p.has(HegemonPart.BUDDED)) yield null;
                // It steps round on the beat (every 40 ticks), easing into each step.
                double beat = time / 40, f = beat - Math.floor(beat), ease = f * f * (3 - 2 * f);
                double step = Math.floor(beat) + ease;
                yield Xf.turn(V3.UP, 0.3 * Math.sin(step * 1.3 + i), p.at());
            }
            case FILAMENT -> p.has(HegemonPart.LEG) || p.has(HegemonPart.FOOT) ? null
                    : Xf.turn(p.dir().perpendicular(), 0.18 * Math.sin(time * 0.07 + i * 0.9), p.at());
            // A Coil's spine: a slow sway at rest, a travelling wave while it slithers.
            case SPAR -> p.has(HegemonPart.CHAIN) ? Xf.turn(V3.UP, (0.12 + 0.22 * moving) * Math.sin(wave - i * 0.5), p.at()) : null;
            default -> null;
        };
    }

    /** A Strider's legs: each foot stays where it stands, the knee found from the hip by two-bone IK. */
    private static void legs(List<HegemonPart> parts, List<Posed> out, java.util.Map<Integer, V3> feet) {
        for (int i = 0; i < parts.size(); i++) {
            HegemonPart shin = parts.get(i);
            if (!shin.has(HegemonPart.FOOT)) continue;
            HegemonPart thigh = parts.get(shin.parent());
            V3 hip = out.get(shin.parent()).at(), foot = feet.getOrDefault(i, shin.end());
            double l1 = thigh.size(), l2 = shin.size();
            V3 to = foot.sub(hip);
            double d = Math.max(Math.abs(l1 - l2) + 1e-3, Math.min(l1 + l2 - 1e-3, to.length()));
            V3 u = to.unit();
            // Bend the way it bent at rest: up and out.
            V3 restMid = thigh.at().add(shin.end()).mul(0.5);
            V3 pole = shin.at().sub(restMid);
            V3 v = pole.sub(u.mul(pole.dot(u)));
            v = v.length() < 1e-6 ? V3.UP : v.unit();
            double a = (l1 * l1 - l2 * l2 + d * d) / (2 * d), h = Math.sqrt(Math.max(0, l1 * l1 - a * a));
            V3 knee = hip.add(u.mul(a)).add(v.mul(h));
            V3 footAt = hip.add(u.mul(d));
            out.set(shin.parent(), new Posed(shin.parent(), thigh, hip, knee, knee.sub(hip).unit()));
            out.set(i, new Posed(i, shin, knee, footAt, footAt.sub(knee).unit()));
        }
    }
}
