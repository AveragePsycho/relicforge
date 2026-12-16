package com.jams.relicforge.core.martial;

import java.util.ArrayList;
import java.util.List;

/**
 * How a martial art moves the body: keyframed poses of the player model (angles in degrees, the model's own
 * conventions: an arm's x-rotation of -90 points it forward, -170 straight up; a right arm's positive y-rotation
 * swings it out to the right, positive z-rotation lifts it out sideways). The client poses the model with them, and
 * the weapon trail is drawn along the path the held weapon's tip takes ({@link #weapon}), so the slash you see is the
 * swing itself. Pure and unit tested; the same numbers on every machine.
 */
public final class ArtMotion {
    /**
     * One pose. Arms: x, y, z rotation (right, then left). {@code twist} turns the torso, {@code lean} tips the whole
     * body forward, {@code spin} turns the whole body round (whirlwinds), {@code kick} swings the right leg forward,
     * {@code crouch} lowers the body (pixels).
     */
    public record Pose(float rx, float ry, float rz, float lx, float ly, float lz, float twist, float lean, float spin,
                       float kick, float crouch) {
        public static final Pose REST = new Pose(-30, 0, 8, -20, 0, -8, 0, 0, 0, 0, 0);

        public Pose lerp(Pose o, float t) {
            return new Pose(l(rx, o.rx, t), l(ry, o.ry, t), l(rz, o.rz, t), l(lx, o.lx, t), l(ly, o.ly, t), l(lz, o.lz, t),
                    l(twist, o.twist, t), l(lean, o.lean, t), l(spin, o.spin, t), l(kick, o.kick, t), l(crouch, o.crouch, t));
        }

        private static float l(float a, float b, float t) {
            return a + (b - a) * t;
        }
    }

    /** A keyframe: reach {@code pose} by {@code tick}; {@code cut} marks the stroke into it as a blow (it leaves a trail). */
    public record Key(float tick, Pose pose, boolean cut) {}

    private final List<Key> keys;
    /** For held motions (a draw, a spin, a grip): the tick the loop restarts from once the end is reached, or -1. */
    private final float loopFrom;

    private ArtMotion(List<Key> keys, float loopFrom) {
        this.keys = keys;
        this.loopFrom = loopFrom;
    }

    public float duration() {
        return keys.get(keys.size() - 1).tick();
    }

    public boolean loops() {
        return loopFrom >= 0;
    }

    /** The pose at {@code tick} ticks in, eased between keys; held motions loop, others rest on their last pose. */
    public Pose pose(float tick) {
        return sample(tick).pose;
    }

    /** True while a blow is being struck at {@code tick} (the weapon trails). */
    public boolean cutting(float tick) {
        return sample(tick).cut;
    }

    private record Sample(Pose pose, boolean cut) {}

    private Sample sample(float tick) {
        float end = duration();
        if (loopFrom >= 0 && tick > end && end > loopFrom) tick = loopFrom + (tick - loopFrom) % (end - loopFrom);
        if (tick <= keys.get(0).tick()) return new Sample(keys.get(0).pose(), false);
        for (int i = 1; i < keys.size(); i++) {
            Key a = keys.get(i - 1), b = keys.get(i);
            if (tick <= b.tick()) {
                float span = Math.max(1e-3f, b.tick() - a.tick());
                float t = (tick - a.tick()) / span;
                // Blows snap through fast and settle (ease-out); recoveries and wind-ups ease in and out.
                float e = b.cut() ? 1 - (1 - t) * (1 - t) * (1 - t) : t * t * (3 - 2 * t);
                return new Sample(a.pose().lerp(b.pose(), e), b.cut() && t < 0.95f);
            }
        }
        return new Sample(keys.get(keys.size() - 1).pose(), false);
    }

    // --- the weapon in hand ----------------------------------------------------------------------

    /** Model pixels: the right arm's pivot, the grip below it, and the way a held weapon points out of the fist. */
    private static final double[] PIVOT_R = {-5, 2, 0}, PIVOT_L = {5, 2, 0};
    private static final double[] GRIP_R = {-1, 9.5, -1}, GRIP_L = {1, 9.5, -1};
    private static final double[] POINT = norm(new double[]{0, -0.55, -0.84});
    /** The model's origin sits this far up from the feet (LivingEntityRenderer's -1.501 offset). */
    private static final double MODEL_TOP = 1.501;

    /**
     * Where the weapon is at this pose: the grip and the tip, in blocks, in the body's own frame (x to the body's
     * left, y up from the feet, z forward), before the body's facing and any spin are applied.
     *
     * @param length how far the weapon reaches past the hand (0 for fists: the tip is the knuckles)
     * @param left   the left hand instead of the right
     */
    public static double[] weapon(Pose p, double length, boolean left) {
        double ax = Math.toRadians(left ? p.lx : p.rx), ay = Math.toRadians(left ? p.ly : p.ry), az = Math.toRadians(left ? p.lz : p.rz);
        double[] pivot = left ? PIVOT_L : PIVOT_R;
        double[] grip = rotate(left ? GRIP_L : GRIP_R, ax, ay, az);
        double[] point = rotate(POINT, ax, ay, az);
        double reach = Math.max(0.25, length) * 16;
        double[] g = {pivot[0] + grip[0], pivot[1] + grip[1], pivot[2] + grip[2]};
        double[] t = {g[0] + point[0] * reach, g[1] + point[1] * reach, g[2] + point[2] * reach};
        double[] gl = toBody(g), tl = toBody(t);
        // The torso's twist turns the shoulders with it.
        double tw = Math.toRadians(-p.twist);
        gl = turn(gl, tw);
        tl = turn(tl, tw);
        return new double[]{gl[0], gl[1] - p.crouch / 16.0, gl[2], tl[0], tl[1] - p.crouch / 16.0, tl[2]};
    }

    /** Model pixels to the body frame: the model's x points to the body's left, y down from the top, z backward. */
    private static double[] toBody(double[] m) {
        return new double[]{m[0] / 16.0, MODEL_TOP - m[1] / 16.0, -m[2] / 16.0};
    }

    private static double[] turn(double[] v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[]{v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c};
    }

    /** The model's ZYX order: x-rotation first, then y, then z. */
    static double[] rotate(double[] v, double ax, double ay, double az) {
        double x = v[0], y = v[1], z = v[2];
        double y1 = y * Math.cos(ax) - z * Math.sin(ax), z1 = y * Math.sin(ax) + z * Math.cos(ax);
        y = y1; z = z1;
        double x2 = x * Math.cos(ay) + z * Math.sin(ay), z2 = -x * Math.sin(ay) + z * Math.cos(ay);
        x = x2; z = z2;
        double x3 = x * Math.cos(az) - y * Math.sin(az), y3 = x * Math.sin(az) + y * Math.cos(az);
        return new double[]{x3, y3, z};
    }

    /** Body frame to world offset for a body facing {@code yawDeg} (Minecraft's yaw: 0 faces +z). */
    public static double[] toWorld(double x, double y, double z, double yawDeg) {
        double yaw = Math.toRadians(yawDeg);
        double c = Math.cos(yaw), s = Math.sin(yaw);
        return new double[]{x * c - z * s, y, x * s + z * c};
    }

    private static double[] norm(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    // --- the arts' motions ---------------------------------------------------------------------------

    /** What the server tells watchers to play. */
    public enum Phase {
        /** The blow itself (or the whole cast for one-press arts). */
        STRIKE,
        /** Drawing back while the key is held (heavy blow, severance): held until the strike. */
        DRAW,
        /** Held for as long as the key is (whirlwind spins, grab holds). */
        HOLD,
        /** The art's second act: launcher's air strike, rend's rupture, the weapon caught, a grab thrown. */
        FOLLOW,
        STOP
    }

    private static Pose p(float rx, float ry, float rz, float lx, float ly, float lz) {
        return new Pose(rx, ry, rz, lx, ly, lz, 0, 0, 0, 0, 0);
    }

    private static Pose p(float rx, float ry, float rz, float lx, float ly, float lz, float twist, float lean) {
        return new Pose(rx, ry, rz, lx, ly, lz, twist, lean, 0, 0, 0);
    }

    private static final class B {
        final List<Key> keys = new ArrayList<>();

        B k(float tick, Pose pose) {
            keys.add(new Key(tick, pose, false));
            return this;
        }

        B cut(float tick, Pose pose) {
            keys.add(new Key(tick, pose, true));
            return this;
        }

        ArtMotion once() {
            return new ArtMotion(List.copyOf(keys), -1);
        }

        ArtMotion loop(float from) {
            return new ArtMotion(List.copyOf(keys), from);
        }
    }

    private static final Pose OVERHEAD = p(-172, 0, 4, -168, 0, -4, 0, -8);
    private static final Pose READY = p(-55, 10, 10, -45, -10, -10);
    private static final Pose IMPALE_BACK = new Pose(20, -55, 40, -40, 10, -20, 55, -8, 0, 0, 2);
    private static final Pose IMPALE_THRUST = new Pose(60, 50, 40, -50, 20, -20, -55, 8, 0, 0, 2);

    /**
     * The motion for an art's phase. {@code hits} is how many strikes a flurry throws (others ignore it); {@code
     * twoHanded} brings the off hand along on heavy swings.
     */
    public static ArtMotion of(MartialArt art, Phase phase, int hits, boolean twoHanded) {
        float off = twoHanded ? 1 : 0;
        return switch (art) {
            case SWEEPING_ARC -> new B().k(0, p(-80, 75, 30, -40, 20, -10, 35, 0))
                    .cut(5, p(-85, -70, 25, -30, -10, -10, -40, 5)).k(12, Pose.REST).once();
            case HEAVY_BLOW -> phase == Phase.DRAW
                    ? new B().k(0, Pose.REST).k(8, OVERHEAD).k(14, p(-176, 0, 6, -172, 0, -6, 0, -12)).loop(8)
                    : new B().k(0, OVERHEAD).cut(4, p(-30, 0, 0, -30 * off - 20 * (1 - off), 0, 0, 0, 22))
                    .k(8, p(-25, 0, 0, -25, 0, 0, 0, 18)).k(16, Pose.REST).once();
            case FLURRY -> {
                B b = new B().k(0, READY);
                int gap = MartialRules.FLURRY_GAP;
                for (int i = 0; i < hits; i++) {
                    boolean right = i % 2 == 0;
                    float t = 1 + i * gap;
                    // Alternating diagonal cuts and thrusts, the body rocking with them.
                    Pose wind = right ? p(-120, 55, 25, -50, -20, -10, 20, 0) : p(-70, -45, 10, -60, 10, -15, -18, 0);
                    Pose blow = right ? p(-60, -50, 5, -45, -10, -10, -22, 6) : p(-115, 50, 30, -70, 0, -10, 18, 6);
                    if (i == hits - 1) blow = p(-90, 0, 0, -50, 0, -10, 0, 14); // the last one drives straight through
                    b.k(t, wind).cut(t + gap * 0.7f, blow);
                }
                yield b.k(1 + hits * gap + 6, Pose.REST).once();
            }
            case CRESCENT_WAVE -> new B().k(0, p(-150, 70, 40, -40, 0, -10, 40, -5))
                    .cut(5, p(-50, -80, 20, -30, 0, -10, -45, 10)).k(14, Pose.REST).once();
            // The Bloom's: both arms thrown out ahead at the lunge's end; a shoulder dropped and driven in.
            case LURCH -> new B().k(0, new Pose(-40, 0, 10, -40, 0, -10, 0, 10, 0, 0, 0))
                    .cut(4, new Pose(-95, 10, 15, -95, -10, -15, 0, 25, 0, 0, 0))
                    .k(14, Pose.REST).once();
            case SHOULDER_SHOVE -> new B().k(0, new Pose(-20, 0, 30, -20, 0, -10, 0, 5, -30, 0, 0))
                    .cut(4, new Pose(-10, 0, 50, -30, 0, -10, 0, 18, 35, 0, 0))
                    .k(12, Pose.REST).once();
            case SHOVE -> new B().k(0, new Pose(-60, 10, 20, -60, -10, -20, 0, -10, 0, -30, 0))
                    .cut(4, new Pose(-40, 30, 40, -40, -30, -40, 0, -14, 0, 95, 0))
                    .k(12, Pose.REST).once();
            // Arms flung out level to both sides, the blade held flat ahead of the right hand: the body turns under them.
            case WHIRLWIND -> new B().k(0, new Pose(20, 0, 88, 10, 0, -88, 0, 5, 0, 0, 0))
                    .cut(4, new Pose(20, 0, 88, 10, 0, -88, 0, 5, 120, 0, 0))
                    .cut(8, new Pose(20, 0, 88, 10, 0, -88, 0, 5, 240, 0, 0))
                    .cut(12, new Pose(20, 0, 88, 10, 0, -88, 0, 5, 360, 0, 0)).loop(0);
            case LAUNCHER -> phase == Phase.FOLLOW
                    ? new B().k(0, OVERHEAD).cut(5, p(-20, 0, 0, -30, 0, 0, 0, 30)).k(12, Pose.REST).once()
                    : new B().k(0, new Pose(-10, 20, 15, -20, 0, -10, 15, 10, 0, 0, 4))
                    .cut(5, p(-175, -20, 10, -120, 0, -10, -10, -18)).k(14, Pose.REST).once();
            case REND -> phase == Phase.FOLLOW
                    ? new B().k(0, p(-160, 0, 60, -160, 0, -60)).cut(4, p(-60, 0, -10, -60, 0, 10, 0, 10)).k(12, Pose.REST).once()
                    : new B().k(0, p(-140, 60, 35, -40, 0, -10, 25, 0)).cut(4, p(-40, -40, 0, -30, 0, -10, -25, 8))
                    .k(12, Pose.REST).once();
            case WEAPON_THROW -> phase == Phase.FOLLOW
                    ? new B().k(0, p(-100, 30, 20, -30, 0, -10)).k(3, p(-70, 0, 10, -30, 0, -10)).k(10, Pose.REST).once()
                    : new B().k(0, new Pose(-165, 40, 30, -60, -20, -20, 30, -10, 0, 0, 0))
                    .cut(5, new Pose(-60, -10, 10, -30, 0, -10, -25, 15, 0, 0, 0)).k(14, Pose.REST).once();
            // A stab: the point drawn back level at the hip, the shoulders turned away, then driven straight ahead as the
            // torso snaps round, and held out while whatever's on it is carried.
            case IMPALE -> phase == Phase.DRAW
                    ? new B().k(0, Pose.REST).k(3, IMPALE_BACK).k(8, IMPALE_BACK).loop(3)
                    : new B().k(0, IMPALE_BACK).cut(2, IMPALE_THRUST).k(12, IMPALE_THRUST).k(20, Pose.REST).once();
            case LEAP_SLAM -> phase == Phase.FOLLOW
                    ? new B().k(0, OVERHEAD).cut(3, new Pose(-20, 0, 0, -25 * off - 10, 0, 0, 0, 28, 0, 0, 5))
                    .k(10, new Pose(-20, 0, 0, -20, 0, 0, 0, 20, 0, 0, 4)).k(18, Pose.REST).once()
                    : new B().k(0, new Pose(-20, 0, 10, -20, 0, -10, 0, 12, 0, 0, 5)).k(6, OVERHEAD).loop(5);
            case GRAB -> phase == Phase.FOLLOW
                    ? new B().k(0, new Pose(-150, 30, 30, -150, -30, -30, 30, -10, 0, 0, 0))
                    .cut(5, p(-60, -20, 10, -60, 20, -10, -30, 15)).k(14, Pose.REST).once()
                    : new B().k(0, READY).cut(4, p(-95, 15, 10, -95, -15, -10, 0, 10)).k(8, p(-100, 10, 15, -100, -10, -15, 0, 4))
                    .k(16, p(-104, 10, 15, -104, -10, -15, 0, 2)).loop(8);
            case WARCRY -> new B().k(0, new Pose(-30, 0, 30, -30, 0, -30, 0, 10, 0, 0, 3))
                    .k(5, new Pose(-60, 30, 110, -60, -30, -110, 0, -20, 0, 0, 0))
                    .k(28, new Pose(-60, 30, 105, -60, -30, -105, 0, -18, 0, 0, 0)).k(36, Pose.REST).once();
            case EXECUTE -> new B().k(0, Pose.REST).k(4, OVERHEAD)
                    .cut(8, p(-15, 0, 0, -15 * off - 20, 0, 0, 0, 30)).k(14, p(-15, 0, 0, -20, 0, 0, 0, 24)).k(22, Pose.REST).once();
            case RIPOSTE -> phase == Phase.FOLLOW
                    ? new B().k(0, p(-130, -60, -20, -60, 20, -10, -25, -5)).cut(3, p(-90, 0, 0, -40, 0, -10, 5, 18))
                    .k(10, Pose.REST).once()
                    : new B().k(0, Pose.REST).k(3, new Pose(-125, -55, -25, -70, 30, -10, -20, -6, 0, 0, 2))
                    .k(16, new Pose(-125, -55, -25, -70, 30, -10, -20, -6, 0, 0, 2)).once();
            case BLADE_DANCE -> new B().k(0, p(-100, 60, 30, -40, 0, -10, 30, 5)).cut(3, p(-70, -60, 10, -30, 0, -10, -30, 12))
                    .k(4, p(-110, 70, 30, -40, 0, -10, 35, 5)).loop(0);
            case SEVERANCE -> phase == Phase.DRAW
                    ? new B().k(0, Pose.REST).k(10, new Pose(-60, 120, 70, -70, 40, -20, 70, 6, 0, 0, 6))
                    .k(20, new Pose(-62, 125, 72, -72, 42, -20, 75, 8, 0, 0, 7)).loop(10)
                    : new B().k(0, new Pose(-60, 120, 70, -70, 40, -20, 70, 6, 0, 0, 6))
                    .cut(3, new Pose(-95, -95, 15, -50, -10, -10, -70, 16, 0, 0, 3)).k(30, new Pose(-95, -95, 15, -50, -10, -10, -70, 16, 0, 0, 3))
                    .k(40, Pose.REST).once();
            case THOUSAND_CUTS -> new B().k(0, Pose.REST).k(4, new Pose(-40, -30, 5, -40, 30, -5, -15, 10, 0, 0, 6))
                    .k(28, new Pose(-40, -30, 5, -40, 30, -5, -15, 10, 0, 0, 6))
                    .cut(32, new Pose(-110, -80, 20, -40, 0, -10, -60, 12, 0, 0, 2)).k(44, Pose.REST).once();
        };
    }
}
