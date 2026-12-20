package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Clips per rig (horde rework W1): built on first use from BodyAnimator (walk, limp, sprint, crawl, lunge, grab:
 * sampled with the inputs that make that motion in game) and {@link ClipAuthoring} (standing life, twitches, climb,
 * flinch, fall), then shared by every body of the rig. Bodies with the same animated skeleton share a rig, whatever they
 * wear (two Dwellers in different clothes); a few rigs exist in practice. Thread-safe.
 *
 * <p>Clips are sampled at age 0 with seed 0: the slow age-driven drifts BodyAnimator adds (breathing, a head's puzzled
 * tilt) come from the authored idle clips instead, so every clip loops cleanly.
 */
public final class ClipLibrary {
    private ClipLibrary() {}

    private static final Map<String, ClipSet> RIGS = new ConcurrentHashMap<>();
    private static final Map<String, Motion> MOTIONS = new ConcurrentHashMap<>();

    /**
     * How a skeleton moves under every sampled clip, per bone: the offsets of each keyframe, the still pose, and which
     * bones never move in any of them. Keyed by what BodyAnimator reads of the bones (so bodies differing only in
     * cubes or pivots share it); the baker welds bones by it.
     *
     * @param still   per bone: the same offsets in every keyframe of every sampled clip and the still pose
     * @param base    per bone: offsets standing still
     * @param samples [clip][frame] -> bones * 3 offsets (null for authored clips)
     */
    record Motion(boolean[] still, double[][] base, float[][][] samples) {}

    static Motion motion(BodyAssembly.Assembled body) {
        String key = motionKey(body);
        Motion m = MOTIONS.get(key);
        if (m != null) return m;
        return MOTIONS.computeIfAbsent(key, k -> sample(body));
    }

    private static String motionKey(BodyAssembly.Assembled body) {
        List<BodyAssembly.Placed> bones = body.bones();
        StringBuilder k = new StringBuilder(bones.size() * 24 + 32);
        k.append(body.family()).append('|').append(Math.round(body.pitch() * 16)).append('|').append(body.head());
        for (BodyAssembly.Placed b : bones) {
            k.append(';').append(b.parent()).append(',').append(b.kind().ordinal()).append(',').append(b.role()).append(',')
                    .append(b.side()).append(',').append(b.segment()).append(',').append(b.chain());
        }
        return k.toString();
    }

    private static Motion sample(BodyAssembly.Assembled body) {
        int n = body.bones().size(), frames = ClipSet.FRAMES;
        double[][] base = BodyAnimator.pose(body, baseInput());
        boolean[] still = new boolean[n];
        java.util.Arrays.fill(still, true);
        float[][][] samples = new float[ClipSet.COUNT][][];
        for (int clip = 0; clip < ClipSet.COUNT; clip++) {
            if (!sampled(clip)) continue;
            samples[clip] = new float[frames][];
            for (int f = 0; f < frames; f++) {
                double[][] pose = BodyAnimator.pose(body, input(body, clip, time(clip, f)));
                float[] row = new float[n * 3];
                for (int i = 0; i < n; i++) {
                    for (int a = 0; a < 3; a++) {
                        row[i * 3 + a] = (float) pose[i][a];
                        if (Math.abs(pose[i][a] - base[i][a]) > 1e-9) still[i] = false;
                    }
                }
                samples[clip][f] = row;
            }
        }
        return new Motion(still, base, samples);
    }

    /** The walking stride's amount (how fast, 0..1) the walk and limp clips are sampled at; the sprint's. */
    public static final float WALK_AMOUNT = 0.5f, SPRINT_AMOUNT = 0.9f, CRAWL_AMOUNT = 0.6f;
    /** The crawl's arms pull at 0.8 of the stride's rate (BodyAnimator's gore_crawl): one pull pair per loop. */
    private static final double CRAWL_RATE = 0.8;

    /** Clips for the rig of a baked body. */
    public static ClipSet of(BodyAssembly.Assembled body, BakedBody baked) {
        return baked.clips != null ? baked.clips : of(body, baked.bone, baked.role, rigKey(body, baked.bone, baked.parent));
    }

    /** How many rigs have clips so far (for tests and the bench). */
    public static int rigs() {
        return RIGS.size();
    }

    static ClipSet of(BodyAssembly.Assembled body, int[] bone, byte[] role, String key) {
        ClipSet c = RIGS.get(key);
        if (c != null) return c;
        return RIGS.computeIfAbsent(key, k -> build(body, bone, role));
    }

    private static final Map<String, ClipSet> SWUNG = new ConcurrentHashMap<>();

    /**
     * A rig's clips with the arms' swing scaled (horde rework R3: per-seed arm swing, {@link Posture#swingScale}): in
     * the walk, limp and sprint, each arm part's offsets are moved from the still stance by {@code scale} of what they
     * were. Shared by every body of the rig with that step; the step that scales by 1 is the rig's own clips.
     */
    static ClipSet swung(ClipSet c, byte[] role, String key, int step) {
        float scale = Posture.swingScale(step);
        if (Math.abs(scale - 1) < 1e-6) return c;
        return SWUNG.computeIfAbsent(key + "#" + step, k -> {
            float[] rot = c.rot.clone();
            int parts = c.parts, frames = c.frames;
            for (int clip : new int[]{ClipSet.WALK, ClipSet.LIMP, ClipSet.SPRINT}) {
                for (int f = 0; f < frames; f++) {
                    for (int p = 0; p < parts; p++) {
                        byte r = role[p];
                        if (r < BakedBody.ARM_UPPER_L || r > BakedBody.ARM_LOWER_R) continue;
                        for (int a = 0; a < 3; a++) {
                            int i = ((clip * frames + f) * parts + p) * 3 + a;
                            float b = c.base[p * 3 + a];
                            rot[i] = b + (rot[i] - b) * scale;
                        }
                    }
                }
            }
            boolean[] loops = new boolean[ClipSet.COUNT];
            for (int i = 0; i < ClipSet.COUNT; i++) loops[i] = c.loops(i);
            return new ClipSet(parts, rot, c.root, c.base, loops);
        });
    }

    /**
     * The rig's key: what BodyAnimator reads to move the animated parts (their bones' kind, role, side, segment, chain
     * and index, parents, rest turn, pivots to 1/16 pixel) and the body's own (family, lean, head, neck count).
     */
    static String rigKey(BodyAssembly.Assembled body, int[] bone, int[] parent) {
        StringBuilder k = new StringBuilder(256);
        k.append(body.family()).append('|').append(Math.round(body.pitch() * 16)).append('|').append(body.head()).append('|');
        int necks = 0;
        for (BodyAssembly.Placed b : body.bones()) if (isNeck(b)) necks++;
        k.append(necks).append('|').append(bone.length);
        List<BodyAssembly.Placed> bones = body.bones();
        for (int p = 0; p < bone.length; p++) {
            BodyAssembly.Placed b = bones.get(bone[p]);
            k.append(';').append(bone[p]).append(',').append(parent[p]).append(',').append(b.kind().ordinal()).append(',')
                    .append(b.role()).append(',').append(b.side()).append(',').append(b.segment()).append(',').append(b.chain());
            for (int a = 0; a < 3; a++) k.append(',').append(Math.round(b.pivot()[a] * 16)).append(',').append(Math.round(b.rot()[a] * 16));
            int pb = b.parent();
            k.append(',').append(pb < 0 ? -1 : bones.get(pb).kind().ordinal());
        }
        return k.toString();
    }

    private static boolean isNeck(BodyAssembly.Placed b) {
        return b.kind() == BodyAssembly.Kind.NECK || (b.kind() == BodyAssembly.Kind.HEAD && b.role().equals("neck"));
    }

    /** Whether a clip is sampled from BodyAnimator (the rest are authored). */
    public static boolean sampled(int clip) {
        return !ClipAuthoring.authored(clip);
    }

    /** One-shots: played once, phase clamped. */
    static boolean oneShot(int clip) {
        return clip == ClipSet.LUNGE || clip == ClipSet.GRAB || clip == ClipSet.HIT || clip == ClipSet.FALL
                || clip == ClipSet.STUMBLE || clip == ClipSet.ALERT_SNAP || clip == ClipSet.PILE_CREST || clip == ClipSet.PILE_DROP;
    }

    /** Time 0..1 through a clip at keyframe {@code frame}: a loop's last keyframe stops one short of its first again. */
    public static double time(int clip, int frame) {
        return oneShot(clip) ? frame / (double) (ClipSet.FRAMES - 1) : frame / (double) ClipSet.FRAMES;
    }

    /** The input of a body standing still: what every authored clip and every additive one-shot is laid over. */
    public static BodyAnimator.Input baseInput() {
        return new BodyAnimator.Input(0, 0, 0, 0, 0, false, false, false, false, 0, 0, "shamble", false);
    }

    /**
     * The BodyAnimator input that makes sampled clip {@code clip} at time {@code t} (0..1), for this body (its tempo
     * sets how far a stride pair walks). Public so tests pose the same frame the old way.
     */
    public static BodyAnimator.Input input(BodyAssembly.Assembled body, int clip, double t) {
        double tempo = BodyAnimator.tempo(body.scale());
        double stride = Math.PI * 2 / (0.6662 * tempo);   // limbSwing for one full stride pair
        return switch (clip) {
            case ClipSet.WALK -> walk(t * stride, WALK_AMOUNT, "shamble");
            case ClipSet.LIMP -> walk(t * stride, WALK_AMOUNT, "limp");
            case ClipSet.SPRINT -> walk(t * stride, SPRINT_AMOUNT, "sprint");
            case ClipSet.CRAWL -> walk(t * stride / CRAWL_RATE, CRAWL_AMOUNT, "gore_crawl");
            // Lunging: reaching for you, the blow's swing run through 0..1.
            case ClipSet.LUNGE -> new BodyAnimator.Input(0, 0, 0, 0, 0, false, false, false, true, (float) t, 0, "shamble", false);
            // Grabbing: reaching out, a short pull in and back.
            case ClipSet.GRAB -> new BodyAnimator.Input(0, 0, 0, 0, 0, false, false, false, true,
                    (float) (0.3 * Math.sin(Math.PI * t)), 0, "shamble", false);
            default -> baseInput();
        };
    }

    private static BodyAnimator.Input walk(double limbSwing, float amount, String gait) {
        return new BodyAnimator.Input((float) limbSwing, amount, 0, 0, 0, false, false, false, false, 0, 0, gait, false);
    }

    /**
     * The root channel of a sampled clip (what the game does to the whole body for that motion): the limp's dip onto
     * the bad leg, the crawl lying on its front (Facsimile.crawlPitch, -70), the lunge's pitch into the blow.
     */
    static void sampledRoot(int clip, double t, double[] r) {
        switch (clip) {
            case ClipSet.LIMP -> r[0] -= 1.2 * Math.max(0, Math.sin(t * Math.PI * 2));
            case ClipSet.CRAWL -> r[1] -= 70;
            case ClipSet.LUNGE -> r[1] -= 12 * Math.sin(Math.PI * t);
            default -> { }
        }
    }

    /** The root adjust of a clip at a keyframe as Mat4 (for tests: BodyPose.fk's {@code adjust}). */
    public static com.jams.relicforge.core.facsimile.Mat4 rootFrame(ClipSet clips, int clip, int frame) {
        return com.jams.relicforge.core.facsimile.Mat4.identity().translate(0, clips.rootChannel(clip, frame, 0), 0)
                .rotate(clips.rootChannel(clip, frame, 1), clips.rootChannel(clip, frame, 3), clips.rootChannel(clip, frame, 2));
    }

    private static ClipSet build(BodyAssembly.Assembled body, int[] bone, byte[] role) {
        int parts = bone.length, frames = ClipSet.FRAMES;
        float[] rot = new float[ClipSet.COUNT * frames * parts * 3];
        float[] root = new float[ClipSet.COUNT * frames * 4];
        Motion m = motion(body);
        double[][] base = m.base();
        float[] baseRow = new float[parts * 3];
        for (int p = 0; p < parts; p++) for (int a = 0; a < 3; a++) baseRow[p * 3 + a] = (float) base[bone[p]][a];
        boolean[] loops = new boolean[ClipSet.COUNT];
        double[] o = new double[3], r = new double[4];
        boolean hasChest = false;
        for (byte x : role) if (x == BakedBody.CHEST) hasChest = true;
        double lean = HuntClips.lean(body.pitch());
        for (int clip = 0; clip < ClipSet.COUNT; clip++) {
            loops[clip] = !oneShot(clip);
            boolean sampled = sampled(clip);
            for (int f = 0; f < frames; f++) {
                double t = time(clip, f);
                float[] row = sampled ? m.samples()[clip][f] : null;
                for (int p = 0; p < parts; p++) {
                    int b = bone[p];
                    o[0] = sampled ? row[b * 3] : base[b][0];
                    o[1] = sampled ? row[b * 3 + 1] : base[b][1];
                    o[2] = sampled ? row[b * 3 + 2] : base[b][2];
                    if (!sampled) ClipAuthoring.part(clip, role[p], t, o, hasChest, lean);
                    int at = ((clip * frames + f) * parts + p) * 3;
                    rot[at] = (float) o[0];
                    rot[at + 1] = (float) o[1];
                    rot[at + 2] = (float) o[2];
                }
                r[0] = r[1] = r[2] = r[3] = 0;
                if (sampled) sampledRoot(clip, t, r);
                else ClipAuthoring.root(clip, t, r, lean);
                int at = (clip * frames + f) * 4;
                for (int k = 0; k < 4; k++) root[at + k] = (float) r[k];
            }
        }
        return new ClipSet(parts, rot, root, baseRow, loops);
    }
}
