package com.jams.relicforge.core.flight;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.form.FormWorld;
import com.jams.relicforge.core.form.MeshSink;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * A flier's wings (rf98): a three-bone arm on each side of the back, clad in its element's material,
 * simulated on the client tick by tick. Fire, earth, ice and verdant are feathered: overlapping feathers
 * of charred plumage with ember edges, slate plates, ice blades, or leaves. Blood, necrotic, water, void and
 * corrosive are membranes stretched between finger bones (necrotic and corrosive ones are torn).
 *
 * <p>Wings grow out of the back on take-off, beat on each wingbeat (the tips lag the shoulders), fold
 * along the back for a dive, sweep back as a soarer picks up speed, and fold away on landing. What
 * makes them physical is what comes off them: feathers that see-saw down and lie where they land,
 * pebbles that bounce, shards that stick, embers and drips, and vapour trailing from the tips of a
 * fast soarer. Pure Java, no Minecraft types, so the offline previews draw the same wings.
 */
public final class WingRig {

    /** Where the wings hang from: a point between the shoulder blades and the body's axes (unit vectors). */
    public record Mount(double[] origin, double[] right, double[] up, double[] back, double scale) {}

    private enum Clad { FEATHER, PLATE, BLADE, MEMBRANE }

    private enum Shed { FEATHER, EMBER, PEBBLE, SHARD, DRIP, TATTER }

    private record Look(Clad clad, Shed shed, int main, int under, int edge, float alpha, boolean glowEdge, double torn, double size) {}

    private static final double[] BONE = {0.46, 0.66, 0.60};
    private static final double[] FOLD_AZ = {70, 92, 98}, FOLD_EL = {-35, -58, -66};
    private static final double[] OPEN_AZ = {14, 18, 26}, SWEEP_AZ = {22, 30, 40};
    /** Held open: the shoulders raised, the hands level, as wings are drawn on a figure that stands upright. */
    private static final double[] GLIDE_EL = {28, 12, -4};
    /** The wing's trailing edge hangs this far back from straight down (degrees), so an upright flier's wings fan downwards. */
    private static final double CHORD_BACK = 28;
    private static final int BEAT_TICKS = 10;
    private static final int GROW_TICKS = 6, SHRINK_TICKS = 8, FOLD_FIRST = 6;
    private static final int MAX_BITS = 48, MAX_TRAIL = 60;

    private final Random random;
    private final Look look;

    private double spread, lastSpread, sweep, lastSweep, size, lastSize;
    private int age, beatAge = 99, lastBeatAge = 99, leaving = -1;
    private Mount mount;
    private final List<Bit> bits = new ArrayList<>();
    private final List<Puff> trail = new ArrayList<>();

    private WingRig(long seed, Look look) {
        this.random = new Random(seed);
        this.look = look;
    }

    /** Wings for a relic whose first element is {@code element}, in its colours. */
    public static WingRig of(String element, long seed, int primary, int secondary, int highlight) {
        Look l = switch (ElementBook.base(element)) {
            case "fire" -> new Look(Clad.FEATHER, Shed.EMBER, mix(primary, 0x1A1410, 0.75), 0x2A2018, mix(highlight, 0xFF8A20, 0.5), 1f, true, 0, 1.0);
            // Verdant: wings of overlapping leaves, which come loose and see-saw down as leaves do.
            case "verdant" -> new Look(Clad.FEATHER, Shed.FEATHER, mix(primary, 0x3E8A2E, 0.6), 0x2A4A1C, mix(highlight, 0x9AD060, 0.5), 1f, false, 0, 1.05);
            case "earth" -> new Look(Clad.PLATE, Shed.PEBBLE, mix(primary, 0x6E6A62, 0.6), 0x4A4640, mix(highlight, 0xA89880, 0.5), 1f, false, 0, 1.1);
            case "ice" -> new Look(Clad.BLADE, Shed.SHARD, mix(primary, 0xBFE6FF, 0.5), 0x8CC8F0, 0xE8F8FF, 0.72f, true, 0, 1.0);
            case "necrotic" -> new Look(Clad.MEMBRANE, Shed.TATTER, mix(primary, 0x3A4030, 0.6), 0x22261C, mix(highlight, 0xC8C0A0, 0.6), 0.95f, false, 0.45, 1.0);
            case "water" -> new Look(Clad.MEMBRANE, Shed.DRIP, mix(primary, 0x3C7FD0, 0.5), 0x2A5A9A, 0xCFEAFF, 0.58f, false, 0, 1.15);
            case "void" -> new Look(Clad.MEMBRANE, Shed.TATTER, mix(primary, 0x140F1E, 0.7), 0x0A0810, mix(highlight, 0x8A70D0, 0.5), 1f, false, 0.1, 1.15);
            case "corrosive" -> new Look(Clad.MEMBRANE, Shed.DRIP, mix(primary, 0x5A7A22, 0.6), 0x3A4A18, mix(highlight, 0xB8E040, 0.5), 0.92f, false, 0.25, 1.15);
            default -> new Look(Clad.MEMBRANE, Shed.DRIP, mix(primary, 0x6A1018, 0.6), 0x3A0810, mix(highlight, 0xC03040, 0.5), 0.97f, false, 0, 1.0); // blood
        };
        return new WingRig(seed, l);
    }

    /** A wingbeat: the downstroke starts now, and something may come off. */
    public void beat() {
        beatAge = 0;
    }

    /** Folds the wings away; {@link #gone()} once they're folded, shrunk into the back and nothing they shed is left. */
    public void leave() {
        if (leaving < 0) leaving = 0;
    }

    public boolean leaving() {
        return leaving >= 0;
    }

    public boolean gone() {
        return leaving >= FOLD_FIRST + SHRINK_TICKS && bits.isEmpty() && trail.isEmpty();
    }

    /**
     * One tick. {@code open} is how far the wings want to spread (0 folded, 1 open), {@code sweep} how far
     * back they sweep (0..1), {@code speed} the flier's speed in blocks per tick (for the vapour trail).
     */
    public void tick(Mount m, double open, double sweepTo, double speed, FormWorld world) {
        age++;
        mount = m;
        lastSpread = spread;
        lastSweep = sweep;
        lastSize = size;
        lastBeatAge = beatAge;
        beatAge++;
        if (leaving >= 0) {
            leaving++;
            open = 0;
            size = Math.max(0, 1 - Math.max(0, leaving - FOLD_FIRST) / (double) SHRINK_TICKS);
        } else {
            size = Math.min(1, size + 1.0 / GROW_TICKS);
        }
        spread += (clamp01(open) - spread) * (open < spread ? 0.35 : 0.25);
        sweep += (clamp01(sweepTo) - sweep) * 0.15;

        // What comes off: on the downstroke of a beat, now and then in fast flight, and as the wings fold away.
        if (size > 0.3) {
            if (beatAge == 3 && random.nextDouble() < 0.8) shed(1 + random.nextInt(2));
            if (speed > 0.5 && random.nextDouble() < 0.03) shed(1);
            if (leaving == FOLD_FIRST + 2) shed(2);
            if (look.shed == Shed.EMBER && random.nextDouble() < 0.25) shed(1);
            if (look.shed == Shed.DRIP && random.nextDouble() < 0.12) shed(1);
            if (speed > 0.55 && spread > 0.6 && leaving < 0) contrail(speed);
        }
        for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) if (!it.next().step(world)) it.remove();
        for (Iterator<Puff> it = trail.iterator(); it.hasNext(); ) {
            Puff p = it.next();
            p.last = p.pos.clone();
            p.age++;
            p.pos[1] += 0.004;
            if (p.age > Puff.LIFE) it.remove();
        }
    }

    // --- the pose ------------------------------------------------------------------------------

    /** Elevation (degrees) of bone {@code i} at {@code beat} ticks into a wingbeat (or gliding, past one). */
    private double flapElevation(int i, double beat, double t) {
        double lag = i * 0.9;
        double b = beat - lag;
        if (b < 0 || b > BEAT_TICKS) {
            // Gliding: held a little above level, trembling in the air.
            return GLIDE_EL[i] + 3 * Math.sin(t * 0.15 + i * 0.5);
        }
        double k = b / BEAT_TICKS;
        // Up to the top of the stroke, a hard downstroke, and a slower recovery.
        if (k < 0.2) return lerp(GLIDE_EL[i], 60 + 8 * i, k / 0.2);
        if (k < 0.55) return lerp(60 + 8 * i, -30 - 14 * i, smooth((k - 0.2) / 0.35));
        return lerp(-30 - 14 * i, GLIDE_EL[i], smooth((k - 0.55) / 0.45));
    }

    /** The wing on {@code side} (+1 right): four joints, and each bone's direction and chord (trailing) vector. */
    private Pose pose(Mount m, int side, double sp, double sw, double sz, double beat, double t) {
        double s = m.scale * look.size * sz;
        double[] out = scale(m.right, side);
        Pose p = new Pose();
        p.joints[0] = add(m.origin, scale(m.right, side * 0.08 * m.scale));
        for (int i = 0; i < 3; i++) {
            double az = Math.toRadians(lerp(FOLD_AZ[i], OPEN_AZ[i] + SWEEP_AZ[i] * sw, sp));
            double el = Math.toRadians(lerp(FOLD_EL[i], flapElevation(i, beat, t), sp));
            double[] a = add(scale(out, Math.cos(az)), scale(m.back, Math.sin(az)));
            double[] d = add(scale(a, Math.cos(el)), scale(m.up, Math.sin(el)));
            double cb = Math.toRadians(CHORD_BACK);
            double[] c = add(scale(m.up, -Math.cos(cb)), scale(m.back, Math.sin(cb)));
            if (Math.abs(dot(c, d)) > 0.97) c = scale(out, -1);
            // Tip the chord with the bone so the wing surface stays a surface when it beats.
            c = normalize(sub(c, scale(d, dot(c, d))));
            p.dir[i] = d;
            p.chord[i] = c;
            p.joints[i + 1] = add(p.joints[i], scale(d, BONE[i] * s));
        }
        p.s = s;
        return p;
    }

    private static final class Pose {
        final double[][] joints = new double[4][], dir = new double[3][], chord = new double[3][];
        double s;
    }

    // --- drawing -------------------------------------------------------------------------------

    /** Draws the wings on {@code m} (where the body is this frame) and everything they've shed. */
    public void draw(MeshSink sink, Mount m, double partial) {
        double sz = lerp(lastSize, size, partial);
        if (sz > 0.02 && m != null) {
            double sp = lerp(lastSpread, spread, partial), sw = lerp(lastSweep, sweep, partial);
            double beat = lerp(lastBeatAge, beatAge, partial), t = age - 1 + partial;
            for (int side = -1; side <= 1; side += 2) {
                Pose p = pose(m, side, sp, sw, sz, beat, t);
                if (look.clad == Clad.MEMBRANE) membrane(sink, p, sp, m);
                else feathers(sink, p, sp);
            }
        }
        for (Bit b : bits) b.draw(sink, partial);
        for (Puff p : trail) {
            double k = (p.age + partial) / Puff.LIFE;
            if (k >= 1) continue;
            sink.puff(lerp3(p.last, p.pos, partial), 0.05 + 0.22 * k, p.rgb, (float) (0.32 * (1 - k)));
        }
    }

    /** Feathers, plates or blades: a covert row over the bones, then the long flight feathers fanning to the tip. */
    private void feathers(MeshSink sink, Pose p, double sp) {
        double s = p.s;
        // The arm itself: a narrow strip along the bones.
        for (int i = 0; i < 3; i++) strip(sink, p.joints[i], p.joints[i + 1], p.chord[i], 0.05 * s, look.under, 1f);
        int n = 0;
        // Tertials on the upper arm, secondaries on the forearm, primaries on the hand.
        int[] count = {4, 9, 9};
        for (int i = 0; i < 3; i++) {
            for (int k = 0; k < count[i]; k++) {
                double f = (k + 0.5) / count[i];
                double[] base = lerp3(p.joints[i], p.joints[i + 1], f);
                double fan;
                double len;
                if (i == 2) {
                    fan = 18 + 60 * f;
                    len = 0.66 + 0.34 * f;
                } else if (i == 1) {
                    fan = 2 + 14 * f;
                    len = 0.50 + 0.12 * f;
                } else {
                    fan = -8 + 6 * f;
                    len = 0.36 + 0.08 * f;
                }
                double ang = Math.toRadians(lerp(84, fan, sp));
                double[] dir = add(scale(p.chord[i], Math.cos(ang)), scale(p.dir[i], Math.sin(ang)));
                feather(sink, base, dir, p.dir[i], len * s * jitter(n++), 0.095 * s, look.main, look.alpha, true);
            }
        }
        // Coverts: a short row lying over the roots, a shade lighter, so the wing reads in layers.
        double[] lift = normalize(cross(p.dir[1], p.chord[1]));
        for (int i = 1; i < 3; i++) {
            for (int k = 0; k < 7; k++) {
                double f = (k + 0.3) / 7;
                double[] base = add(lerp3(p.joints[i], p.joints[i + 1], f), scale(lift, 0.012 * s));
                double ang = Math.toRadians(lerp(84, 10 + 25 * f * (i - 1), sp));
                double[] dir = add(scale(p.chord[i], Math.cos(ang)), scale(p.dir[i], Math.sin(ang)));
                feather(sink, base, dir, p.dir[i], 0.26 * s, 0.10 * s, mix(look.main, look.edge, 0.25), look.alpha, false);
            }
        }
    }

    /** One feather (or plate or blade) from {@code base} along {@code dir}, {@code across} its width. */
    private void feather(MeshSink sink, double[] base, double[] dir, double[] across, double len, double width, int rgb, float alpha,
                         boolean edged) {
        double[] tip = add(base, scale(dir, len));
        double[] h = scale(across, width / 2);
        switch (look.clad) {
            case BLADE -> {
                sink.quad(sub(base, h), add(base, h), tip, tip, rgb, alpha);
                if (edged && look.glowEdge) {
                    double[] mid = lerp3(base, tip, 0.55);
                    sink.glow(mid, add(mid, scale(h, 0.25)), tip, tip, look.edge, 0.35f);
                }
            }
            case PLATE -> {
                // Flat-ended slabs of slate, wider at the tip, overlapping like scales.
                sink.quad(sub(base, scale(h, 0.8)), add(base, scale(h, 0.8)), add(tip, h), sub(tip, h), rgb, alpha);
                if (edged) {
                    double[] e = lerp3(base, tip, 0.88);
                    sink.quad(sub(e, h), add(e, h), add(tip, h), sub(tip, h), look.edge, alpha);
                }
            }
            default -> {
                double[] mid = lerp3(base, tip, 0.6);
                sink.quad(sub(base, scale(h, 0.5)), add(base, scale(h, 0.5)), add(mid, h), sub(mid, h), rgb, alpha);
                sink.quad(sub(mid, h), add(mid, h), add(tip, scale(h, 0.3)), sub(tip, scale(h, 0.3)), rgb, alpha);
                if (edged && look.glowEdge) {
                    // Fire's feathers are charred, their ends still burning.
                    double[] e = lerp3(base, tip, 0.82);
                    sink.glow(sub(e, scale(h, 0.8)), add(e, scale(h, 0.8)), add(tip, scale(h, 0.3)), sub(tip, scale(h, 0.3)),
                            look.edge, 0.55f + 0.2f * (float) Math.sin(age * 0.4 + len * 40));
                }
            }
        }
    }

    /** A membrane: finger bones fanned from the wrist with skin stretched between them, scalloped (or torn) at the edge. */
    private void membrane(MeshSink sink, Pose p, double sp, Mount m) {
        double s = p.s;
        double[] wrist = p.joints[2];
        // Finger directions from the wrist: the hand bone itself out to the tip, then three more fanning back.
        double[][] tips = new double[5][];
        tips[0] = p.joints[3];
        double[] fanAng = {0, 32, 62, 96};
        double[] fanLen = {0, 0.42, 0.40, 0.34};
        for (int k = 1; k <= 3; k++) {
            double ang = Math.toRadians(lerp(8 * k, fanAng[k], sp));
            double[] dir = add(scale(p.dir[2], Math.cos(ang)), scale(p.chord[2], Math.sin(ang)));
            tips[k] = add(wrist, scale(dir, fanLen[k] * s));
        }
        // The last panel runs from the forearm back to the flank.
        double[] flank = add(m.origin(), add(scale(m.up(), -0.55 * m.scale()), scale(m.back(), 0.06 * m.scale())));
        flank = add(flank, scale(sub(p.joints[1], p.joints[0]), 0.25));
        tips[4] = flank;
        for (int k = 0; k < 4; k++) {
            double[] a = tips[k], b = tips[k + 1];
            double depth = 0.22 + look.torn * 0.25 * hash(k * 7 + 3);
            double[] scallop = lerp3(lerp3(a, b, 0.5), k == 3 ? p.joints[1] : wrist, depth);
            double[] root = k == 3 ? p.joints[1] : wrist;
            if (look.torn > 0 && hash(k * 13 + 1) < look.torn) {
                // Torn: the outer half of this panel hangs in strips.
                double[] ra = lerp3(root, a, 0.55), rb = lerp3(root, b, 0.55);
                sink.quad(root, ra, lerp3(ra, rb, 0.5), rb, look.main, look.alpha);
                for (int j = 0; j < 3; j++) {
                    double f0 = j / 3.0 + 0.04, f1 = (j + 1) / 3.0 - 0.04;
                    double[] u0 = lerp3(ra, rb, f0), u1 = lerp3(ra, rb, f1);
                    double hang = 0.5 + 0.4 * hash(k * 31 + j);
                    double[] d0 = lerp3(u0, lerp3(a, b, f0), hang), d1 = lerp3(u1, lerp3(a, b, f1), hang * 0.9);
                    sink.quad(u0, u1, d1, d0, look.main, look.alpha);
                }
            } else {
                sink.quad(root, a, scallop, b, look.main, look.alpha);
            }
            // The inner panel (forearm to wrist to this finger) so there is no gap at the root.
            if (k == 3) sink.quad(p.joints[0], p.joints[1], flank, flank, look.main, look.alpha);
        }
        sink.quad(p.joints[1], wrist, tips[3], p.joints[1], look.main, look.alpha);
        // Bones over the skin, and the claw at the thumb.
        double w = 0.045 * s;
        for (int i = 0; i < 3; i++) strip(sink, p.joints[i], p.joints[i + 1], p.chord[i], w, look.under, 1f);
        for (int k = 1; k <= 3; k++) strip(sink, wrist, tips[k], p.chord[2], w * 0.6, look.under, 1f);
        double[] claw = add(wrist, scale(sub(p.joints[2], p.joints[1]), 0.18));
        sink.quad(wrist, add(wrist, scale(p.chord[1], -0.03 * s)), claw, claw, look.edge, 1f);
    }

    /** A narrow band from {@code a} to {@code b}, {@code w} wide along {@code across}. */
    private static void strip(MeshSink sink, double[] a, double[] b, double[] across, double w, int rgb, float alpha) {
        double[] h = scale(across, w / 2);
        sink.quad(sub(a, h), add(a, h), add(b, h), sub(b, h), rgb, alpha);
    }

    // --- shedding --------------------------------------------------------------------------------

    private void shed(int n) {
        if (mount == null || bits.size() >= MAX_BITS) return;
        int side = random.nextBoolean() ? 1 : -1;
        Pose p = pose(mount, side, spread, sweep, size, beatAge, age);
        for (int i = 0; i < n && bits.size() < MAX_BITS; i++) {
            int bone = 1 + random.nextInt(2);
            double[] at = add(lerp3(p.joints[bone], p.joints[bone + 1], random.nextDouble()), scale(p.chord[bone], (0.15 + 0.25 * random.nextDouble()) * p.s));
            double[] vel = add(scale(p.chord[bone], 0.03), new double[]{(random.nextDouble() - 0.5) * 0.04, -0.02, (random.nextDouble() - 0.5) * 0.04});
            bits.add(new Bit(look.shed, at, vel, random.nextDouble() * Math.PI * 2, mount.scale * look.size, random.nextLong()));
        }
    }

    private void contrail(double speed) {
        if (mount == null) return;
        int rgb = switch (look.shed) {
            case SHARD -> 0xEAF6FF;
            case DRIP -> look.clad == Clad.MEMBRANE && look.alpha < 0.7f ? 0xDDEEFF : mix(look.edge, 0xFFFFFF, 0.5);
            case TATTER -> mix(look.main, 0x302838, 0.5);
            default -> 0xF0F0F0;
        };
        for (int side = -1; side <= 1; side += 2) {
            Pose p = pose(mount, side, spread, sweep, size, beatAge, age);
            if (trail.size() < MAX_TRAIL) trail.add(new Puff(p.joints[3].clone(), rgb));
        }
        while (trail.size() > MAX_TRAIL) trail.remove(0);
    }

    private static final class Puff {
        static final int LIFE = 24;
        double[] pos, last;
        final int rgb;
        int age;

        Puff(double[] pos, int rgb) {
            this.pos = pos;
            this.last = pos.clone();
            this.rgb = rgb;
        }
    }

    /** Something come off a wing, with its own little physics and its own end. */
    private final class Bit {
        final Shed kind;
        double[] pos, last, vel;
        double turn, tilt;
        final double scale, phase;
        int life;
        final int maxLife;
        boolean landed;

        Bit(Shed kind, double[] pos, double[] vel, double turn, double scale, long seed) {
            this.kind = kind;
            this.pos = pos;
            this.last = pos.clone();
            this.vel = vel;
            this.turn = turn;
            this.scale = scale;
            this.phase = (seed & 0xFFFF) / 65535.0 * Math.PI * 2;
            this.maxLife = switch (kind) {
                case FEATHER, TATTER -> 160;
                case PEBBLE -> 120;
                case SHARD -> 100;
                case EMBER -> 26;
                case DRIP -> 40;
            };
            if (kind == Shed.EMBER) vel[1] = 0.03;
        }

        /** One tick; false once it's done. */
        boolean step(FormWorld world) {
            last = pos.clone();
            life++;
            if (life > maxLife) return false;
            if (landed) return true;
            switch (kind) {
                case FEATHER, TATTER -> {
                    // See-saws down: slow fall, a swing from side to side, tilting with the swing.
                    vel[1] = Math.max(vel[1] - 0.006, -0.055);
                    double sw = Math.cos(life * 0.22 + phase);
                    vel[0] = vel[0] * 0.9 + Math.cos(turn) * sw * 0.012;
                    vel[2] = vel[2] * 0.9 + Math.sin(turn) * sw * 0.012;
                    tilt = sw * 0.6;
                    turn += 0.03;
                }
                case EMBER -> {
                    vel[1] = vel[1] * 0.92 - 0.002;
                    vel[0] *= 0.95;
                    vel[2] *= 0.95;
                }
                case PEBBLE, SHARD -> {
                    vel[1] -= 0.04;
                    turn += 0.3;
                }
                case DRIP -> vel[1] -= 0.03;
            }
            double[] next = add(pos, vel);
            if (world.solid(next[0], next[1], next[2])) {
                if (kind == Shed.DRIP || kind == Shed.EMBER) return false;
                if (kind == Shed.PEBBLE && Math.abs(vel[1]) > 0.08 && !world.solid(next[0], pos[1], next[2])) {
                    vel[1] = -vel[1] * 0.35;
                    vel[0] *= 0.6;
                    vel[2] *= 0.6;
                    next = new double[]{next[0], pos[1], next[2]};
                } else {
                    landed = true;
                    tilt = 0;
                    // Lie on the surface.
                    double y = pos[1];
                    for (int i = 0; i < 6 && !world.solid(pos[0], y - 0.03, pos[2]); i++) y -= 0.03;
                    next = new double[]{pos[0], y + 0.01, pos[2]};
                    if (kind == Shed.PEBBLE || kind == Shed.SHARD) life = Math.max(life, maxLife - 80);
                }
            }
            pos = next;
            return true;
        }

        void draw(MeshSink sink, double partial) {
            double[] c = lerp3(last, pos, partial);
            double fade = Math.min(1, (maxLife - life) / 30.0);
            if (fade <= 0) return;
            double s = scale;
            double[] fwd = {Math.cos(turn), 0, Math.sin(turn)};
            double[] side = {-Math.sin(turn), 0, Math.cos(turn)};
            fwd = normalize(add(fwd, new double[]{0, Math.sin(tilt), 0}));
            switch (kind) {
                case FEATHER, TATTER -> {
                    double len = (kind == Shed.TATTER ? 0.10 : 0.16) * s, w = (kind == Shed.TATTER ? 0.07 : 0.045) * s;
                    double[] a = add(c, scale(fwd, -len / 2)), b = add(c, scale(fwd, len / 2));
                    double[] h = scale(side, w);
                    int rgb = kind == Shed.TATTER ? look.main : look.clad == Clad.FEATHER ? look.main : look.main;
                    sink.quad(sub(a, scale(h, 0.4)), add(a, scale(h, 0.4)), add(b, h), sub(b, h), rgb, (float) (look.alpha * fade));
                    if (look.glowEdge && kind == Shed.FEATHER) {
                        double glowFade = Math.max(0, 1 - life / 40.0);
                        if (glowFade > 0) sink.glow(sub(b, scale(h, 0.8)), add(b, scale(h, 0.8)), add(b, scale(fwd, 0.02 * s)), add(b, scale(fwd, 0.02 * s)),
                                look.edge, (float) (0.6 * glowFade));
                    }
                }
                case EMBER -> {
                    double r = 0.03 * s * fade;
                    double[] u = {0, r, 0}, h = scale(side, r);
                    float heat = (float) Math.max(0.2, 1 - life / (double) maxLife);
                    sink.glow(sub(c, h), sub(c, u), add(c, h), add(c, u), look.edge, heat);
                }
                case PEBBLE -> {
                    double r = 0.045 * s;
                    double[] u = {0, r, 0}, h = scale(side, r), f = scale(fwd, r);
                    sink.quad(sub(sub(c, h), u), add(sub(c, h), u), add(add(c, h), u), sub(add(c, h), u), look.main, (float) fade);
                    sink.quad(sub(sub(c, f), u), add(sub(c, f), u), add(add(c, f), u), sub(add(c, f), u), look.under, (float) fade);
                    sink.quad(sub(sub(c, h), f), add(sub(c, h), f), add(add(c, h), f), sub(add(c, h), f), look.edge, (float) fade);
                }
                case SHARD -> {
                    double len = 0.12 * s;
                    double[] a = add(c, scale(fwd, -len / 2)), b = add(c, scale(fwd, len / 2)), h = scale(side, 0.025 * s);
                    sink.quad(sub(a, h), add(a, h), b, b, look.main, (float) (look.alpha * fade));
                }
                case DRIP -> sink.puff(c, 0.035 * s, look.main, (float) (0.85 * fade));
            }
        }
    }

    // --- small maths ------------------------------------------------------------------------------

    /** How many things this rig has shed that are still about (tests). */
    public int shedCount() {
        return bits.size();
    }

    public int trailCount() {
        return trail.size();
    }

    public double spread() {
        return spread;
    }

    private double jitter(int n) {
        return 0.94 + 0.12 * hash(n * 17 + 5);
    }

    private static double hash(int n) {
        int h = n * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x85EBCA77;
        h ^= h >>> 13;
        return (h & 0xFFFF) / 65535.0;
    }

    private static int mix(int a, int b, double t) {
        int r = (int) lerp((a >> 16) & 0xFF, (b >> 16) & 0xFF, t);
        int g = (int) lerp((a >> 8) & 0xFF, (b >> 8) & 0xFF, t);
        int bl = (int) lerp(a & 0xFF, b & 0xFF, t);
        return (r << 16) | (g << 8) | bl;
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double t) {
        t = clamp01(t);
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double[] lerp3(double[] a, double[] b, double t) {
        return new double[]{lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)};
    }

    private static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] scale(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalize(double[] a) {
        double l = Math.sqrt(dot(a, a));
        return l < 1e-9 ? new double[]{0, -1, 0} : scale(a, 1 / l);
    }

    /** The mount for a body standing upright at {@code feet}, facing {@code yaw}, pitched forward by {@code tilt} degrees. */
    public static Mount mount(double x, double y, double z, double yaw, double tilt, double scale) {
        double r = Math.toRadians(yaw), p = Math.toRadians(tilt);
        double[] fwd = {-Math.sin(r), 0, Math.cos(r)};
        double[] right = {-fwd[2], 0, fwd[0]};
        // Tilt forward about the right axis: up leans towards forward, back towards up.
        double[] up = add(scale(new double[]{0, 1, 0}, Math.cos(p)), scale(fwd, Math.sin(p)));
        double[] back = add(scale(fwd, -Math.cos(p)), scale(new double[]{0, 1, 0}, Math.sin(p)));
        // Between the shoulder blades: up the spine from the hips (which the tilt turns about), and a touch behind.
        double hip = 0.7 * scale;
        double[] pivot = {x, y + hip, z};
        double[] origin = add(pivot, add(scale(up, 0.6 * scale), scale(back, 0.16 * scale)));
        return new Mount(origin, right, up, back, scale);
    }
}
