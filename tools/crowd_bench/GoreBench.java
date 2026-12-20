import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.horde.AgentEvents;

import java.lang.management.ManagementFactory;
import java.util.Arrays;

/**
 * R5 crowd gore at its caps, offline (core only), in horde.render.crowd terms:
 *   1. 64 corpses lying within 32 blocks: the crowd frame with them (kept pose) against the same 64 standing (posed
 *      every frame);
 *   2. 28 gore events a frame (24 HITs + 4 LOSTs) written down by a Gore hook as client/gore/CrowdGore does (the
 *      sprays themselves are spawned at the client tick, outside the frame);
 *   3. 24 gibs in flight: their pose (CrowdGore.pose's math) and BodyEmitter into a 36-byte vertex buffer.
 * Prints ms per frame and bytes allocated per frame.  java GoreBench [frames=3000]
 */
public final class GoreBench {
    static final int N = 64;

    public static void main(String[] args) throws Exception {
        int frames = args.length > 0 ? Integer.parseInt(args[0]) : 3000;
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        BakeCache cache = new BakeCache(512, CrowdBench.pool(), 2);
        CrowdFrame f = new CrowdFrame();
        f.cache(cache);
        f.farCells = false;
        // GORE_FIXED=1: no promotions into headroom (wanted tiers only): the floor of what the corpses cost.
        f.governor.promote = System.getenv("GORE_FIXED") == null;
        QueueHook hook = new QueueHook();
        f.gore = hook;
        double[] x = new double[N], z = new double[N];
        for (int i = 0; i < N; i++) {
            int s = f.bodies.add(i + 1, 0);
            f.bodies.seed[s] = CrowdBench.KINDS[i % CrowdBench.KINDS.length].stamp(1000 + i);
            f.bodies.hasSeed[s] = true;
            f.bodies.seenAt[s] = 1000;
            double a = (i % 8 - 3.5) * 0.12, d = 4 + 26.0 * (i / 8) / 7.0;   // 8 rows, 4..30 blocks in front (+x)
            x[i] = Math.cos(a) * d;
            z[i] = Math.sin(a) * d;
        }
        float[] view = {0, 0, 1, 0, 0, 1, 0, 0, -1, 0, 0, 0}, normal = {0, 0, 1, 0, 1, 0, -1, 0, 0};
        f.frustum.set(CrowdBench.clip(view));
        BodyEmitter e = new BodyEmitter();
        e.view(view, normal);
        CrowdBench.BufferSink sink = new CrowdBench.BufferSink();
        CrowdFrame.Draw draw = (body, tier, world, bx, by, bz, yaw, light, overlay, alpha, mask, lost) ->
                e.body(sink, body, tier, world, bx, by, bz, yaw, light, overlay, alpha, lost, bx * bx + bz * bz > 36, true);
        CrowdFrame.Light light = (lx, ly, lz) -> 0xF000F0;
        java.util.concurrent.Executor direct = Runnable::run;
        f.timing = true;
        long[] tick = {1000};
        float[] t = {1000};
        Runnable step = () -> {
            t[0] += 1 / 3f;
            if ((long) t[0] != tick[0]) {
                tick[0] = (long) t[0];
                f.bodies.clock((int) tick[0], tick[0] - 0.5);
                for (int i = 0; i < N; i++) {
                    if (tick[0] % 4 != i % 4) continue;
                    int s = f.bodies.slot(i + 1);
                    if (s < 0) continue;
                    f.bodies.sample(s, (int) tick[0], (float) x[i], 64, (float) z[i], (float) Math.PI);
                    f.bodies.seenAt[s] = tick[0];
                }
            }
            cache.pump(direct);
            f.frame(tick[0], t[0], 0, 65, 0, false, false, draw, light);
        };
        for (int i = 0; i < 1500; i++) step.run();

        // 1a. Standing.
        long[] stand = new long[frames], standPose = new long[frames];
        long sv0 = sink.verts;
        long standBytes = run(mx, frames, step, f, stand, standPose);
        long standVerts = (sink.verts - sv0) / frames;
        int drawnStanding = f.drawn; String tiersStanding = f.heroes + "/" + f.mids + "/" + f.fars; long vStand = sink.verts;
        BakedBody[] bodies = new BakedBody[N];
        for (int i = 0; i < N; i++) bodies[i] = f.bodies.body[f.bodies.slot(i + 1)];
        // 1b. All dead: past the fall they lie, kept.
        for (int i = 0; i < N; i++) f.event(i + 1, AgentEvents.DIED, 0, (int) tick[0]);
        for (int i = 0; i < 60; i++) step.run();   // (20 ticks: the fall is over, each lying pose made once)
        long[] dead = new long[frames], deadPose = new long[frames];
        long dv0 = sink.verts;
        long deadBytes = run(mx, Math.min(frames, 1500), step, f, dead, deadPose);
        long deadVerts = (sink.verts - dv0) / Math.min(frames, 1500);   // (corpses last 600 ticks = 1800 frames)
        int drawnDead = f.drawn, keptDead = f.bodies.n; String tiersDead = f.heroes + "/" + f.mids + "/" + f.fars;

        // 2. Events written down: 24 HITs and 4 LOSTs a frame on bodies that are drawn.
        CrowdFrame g = new CrowdFrame();
        g.gore = hook;
        for (int i = 0; i < N; i++) g.bodies.add(i + 1, 0);
        int hitArg = AgentEvents.hit(AgentEvents.LOST_ARM_L, 5, 20, 2, 1, 1, true);
        long[] ev = new long[frames];
        long evBytes = 0;
        for (int k = 0; k < 2000 + frames; k++) {
            long a0 = mx.getCurrentThreadAllocatedBytes(), s0 = System.nanoTime();
            for (int i = 0; i < 24; i++) g.event(i + 1, AgentEvents.HIT, hitArg, 1);
            for (int i = 24; i < 28; i++) g.event(i + 1, AgentEvents.LOST, AgentEvents.LOST_ARM_L, 1);
            long d = System.nanoTime() - s0;
            hook.n = 0;   // (the client tick takes them)
            for (int i = 24; i < 28; i++) g.bodies.lost[g.bodies.slot(i + 1)] = 0;
            if (k >= 2000) { ev[k - 2000] = d; evBytes += mx.getCurrentThreadAllocatedBytes() - a0; }
        }

        // 3. 24 gibs: the bodies drawn above, an arm or a leg each, tumbling.
        Gib[] gibs = new Gib[24];
        int made = 0;
        for (int i = 0; i < N && made < 24; i++) {
            BakedBody body = bodies[i];
            if (body == null || body.mid == null) continue;
            gibs[made] = new Gib(body, made % 2 == 0 ? AgentEvents.LOST_ARM_L : AgentEvents.LOST_LEG_R, 3 + made * 0.5, made * 0.3 - 3);
            made++;
        }
        if (made < 24) throw new IllegalStateException("only " + made + " bodies for gibs");
        long[] gib = new long[frames];
        long gibBytes = 0, v0 = sink.verts;
        for (int k = 0; k < 2000 + frames; k++) {
            long a0 = mx.getCurrentThreadAllocatedBytes(), s0 = System.nanoTime();
            for (Gib q : gibs) {
                q.angle += 0.08f;
                q.pose();
                double gx = q.x, gz = q.z;
                e.body(sink, q.body, Governor.MID, q.drawn, gx, -1, gz, 0.3f, 0xF000F0, 0, 1f, 0, gx * gx + gz * gz > 36, false);
            }
            long d = System.nanoTime() - s0;
            if (k >= 2000) { gib[k - 2000] = d; gibBytes += mx.getCurrentThreadAllocatedBytes() - a0; }
            if (k == 1999) v0 = sink.verts;
        }
        long gibVerts = (sink.verts - v0) / frames;

        // 4. Crowd wounds on 100 wounded FULL bodies (8 kept blows each: gashes, shafts, a Broken bullet hole, a burn, a stab; a Broken
        //    left arm hanging; every third a lost right arm, every tenth cut in two): what the wounds add to a frame.
        int W = 100;
        CrowdBodies cb = new CrowdBodies();
        BakedBody[] wb = new BakedBody[W];
        int[] wl = new int[W];
        float[][] ww = new float[W][];
        for (int i = 0; i < W; i++) {
            BakedBody body = bodies[i % N];
            wb[i] = body;
            int s = cb.add(5000 + i, 0);
            cb.setHits(s, new int[]{
                    AgentEvents.hit(0, 1, 16, -3, com.jams.relicforge.core.gore.WoundStyle.SLASH.ordinal(), 1, false),
                    AgentEvents.hit(0, -2, 20, -3, com.jams.relicforge.core.gore.WoundStyle.ARROW.ordinal(), 3, false),
                    AgentEvents.hit(AgentEvents.LOST_LEG_R, -2, 6, -2, com.jams.relicforge.core.gore.WoundStyle.BULLET.ordinal(), 3, true),
                    AgentEvents.hit(AgentEvents.LOST_HEAD, 0, 28, -3, 0, com.jams.relicforge.core.gore.WoundFamily.BURN.ordinal(), false),
                    AgentEvents.hit(0, 4, 12, -3, com.jams.relicforge.core.gore.WoundStyle.STAB.ordinal(), 3, false),
                    AgentEvents.hit(AgentEvents.LOST_ARM_L, 6, 18, -1, com.jams.relicforge.core.gore.WoundStyle.SLASH.ordinal(), 1, true),
                    AgentEvents.hit(AgentEvents.LOST_LEG_L, 2, 4, -2, com.jams.relicforge.core.gore.WoundStyle.CHOP.ordinal(), 1, false),
                    AgentEvents.hit(0, -4, 16, 3, com.jams.relicforge.core.gore.WoundStyle.BOLT.ordinal(), 3, false)});
            wl[i] = i % 10 == 0 ? AgentEvents.LOST_HALF : i % 3 == 0 ? AgentEvents.LOST_ARM_R : 0;
            ww[i] = new float[body.parts * 12];
        }
        com.jams.relicforge.core.crowd.WoundDecals placer = new com.jams.relicforge.core.crowd.WoundDecals();
        com.jams.relicforge.core.crowd.HangingArms hang = new com.jams.relicforge.core.crowd.HangingArms();
        long[] tPose = new long[frames], tHang = new long[frames], tPlain = new long[frames], tDecal = new long[frames],
                tExtra = new long[frames], tPlace = new long[frames];
        long woundBytes = 0, plainV = 0, decalV = 0, extraV = 0;
        for (int k = 0; k < 2000 + frames; k++) {
            boolean on = k >= 2000;
            int fi = k - 2000;
            long a0 = mx.getCurrentThreadAllocatedBytes();
            long s0 = System.nanoTime();
            for (int i = 0; i < W; i++) Pose.compute(wb[i], wb[i].clips, ClipSet.WALK, (k * 0.01f + i * 0.1f) % 1f, ww[i]);
            long s1 = System.nanoTime();
            for (int i = 0; i < W; i++) {
                Pose.compute(wb[i], wb[i].clips, ClipSet.WALK, (k * 0.01f + i * 0.1f) % 1f, ww[i]);
                hang.apply(wb[i], ww[i], AgentEvents.LOST_ARM_L, k * 0.1, 0.12f, k, 1000 + i);
            }
            long s2 = System.nanoTime();
            long w0 = sink.verts;
            for (int i = 0; i < W; i++) {
                double gx = 3 + (i % 10) * 0.8, gz = (i / 10) * 0.8 - 4;
                e.body(sink, wb[i], Governor.FULL, ww[i], gx, -1, gz, 0.3f, 0xF000F0, 0, 1f, wl[i], gx * gx + gz * gz > 36, true);
            }
            long s3 = System.nanoTime();
            long v1 = sink.verts;
            for (int i = 0; i < W; i++) {
                double gx = 3 + (i % 10) * 0.8, gz = (i / 10) * 0.8 - 4;
                e.decals(cb.decalPos, cb.decalAux, i * com.jams.relicforge.core.horde.WoundRecord.KEEP, cb.decalN[i]);
                e.body(sink, wb[i], Governor.FULL, ww[i], gx, -1, gz, 0.3f, 0xF000F0, 0, 1f, wl[i], gx * gx + gz * gz > 36, true);
            }
            long s4 = System.nanoTime();
            long v2 = sink.verts;
            for (int i = 0; i < W; i++) {
                double gx = 3 + (i % 10) * 0.8, gz = (i / 10) * 0.8 - 4;
                e.decals(cb.decalPos, cb.decalAux, i * com.jams.relicforge.core.horde.WoundRecord.KEEP, cb.decalN[i]);
                e.extras(sink, wb[i], Governor.FULL, ww[i], gx, -1, gz, 0.3f, 0xF000F0, 0, 1f, wl[i]);
            }
            long s5 = System.nanoTime();
            long v3 = sink.verts;
            // Placing: only when a record or a bake changes (here: all 100 every frame, the worst case).
            for (int i = 0; i < W; i++) placer.place(cb, i, wb[i]);
            long s6 = System.nanoTime();
            if (on) {
                tPose[fi] = s1 - s0; tHang[fi] = s2 - s1; tPlain[fi] = s3 - s2; tDecal[fi] = s4 - s3; tExtra[fi] = s5 - s4; tPlace[fi] = s6 - s5;
                woundBytes += mx.getCurrentThreadAllocatedBytes() - a0;
                plainV += v1 - w0; decalV += v2 - v1; extraV += v3 - v2;
            }
        }

        System.out.printf("64 bodies 4-30 blocks in front: standing drawn %d (full/mid/far %s), corpses drawn %d (kept %d, %s)%n", drawnStanding, tiersStanding, drawnDead, keptDead, tiersDead);
        System.out.printf("vertices a frame: standing %d, corpses %d%n", standVerts, deadVerts);
        line("crowd frame, 64 standing", stand, standBytes, frames);
        line("  of it pose", standPose, -1, frames);
        line("crowd frame, 64 corpses (kept pose)", dead, deadBytes, Math.min(frames, 1500));
        line("  of it pose", deadPose, -1, Math.min(frames, 1500));
        line("28 gore events written down (hook)", ev, evBytes, frames);
        line("24 gibs posed + emitted (" + gibVerts + " verts)", gib, gibBytes, frames);
        System.out.printf("crowd wounds, %d wounded FULL bodies (vertices a frame: plain %d, with decals %d, GPU-path extras %d):%n",
                W, plainV / frames, decalV / frames, extraV / frames);
        line("Pose x100", tPose, -1, frames);
        line("Pose + hanging-arm fix-up x100", tHang, -1, frames);
        line("emitter, meshes + caps x100", tPlain, -1, frames);
        line("emitter, meshes + caps + decals x100", tDecal, -1, frames);
        line("GPU path: caps + decals only x100", tExtra, -1, frames);
        line("placing 100 records (only on a change)", tPlace, -1, frames);
        System.out.printf("  allocated in the wounds runs: %.1f B/frame%n", woundBytes / (double) frames);
        System.out.println("sink checksum " + sink.b.position() + " " + sink.sum);
    }

    static long run(com.sun.management.ThreadMXBean mx, int frames, Runnable step, CrowdFrame f, long[] whole, long[] pose) {
        long bytes = 0;
        for (int i = 0; i < whole.length && i < frames; i++) {
            long a0 = mx.getCurrentThreadAllocatedBytes(), s0 = System.nanoTime();
            step.run();
            whole[i] = System.nanoTime() - s0;
            bytes += mx.getCurrentThreadAllocatedBytes() - a0;
            pose[i] = f.poseNs;
        }
        return bytes;
    }

    static void line(String name, long[] ns, long bytes, int n) {
        long[] s = Arrays.copyOf(ns, n);
        Arrays.sort(s);
        double mean = Arrays.stream(s).average().orElse(0);
        System.out.printf("  %-44s mean %.4f ms  p50 %.4f  p99 %.4f%s%n", name, mean / 1e6, s[n / 2] / 1e6, s[(int) (n * 0.99)] / 1e6,
                bytes < 0 ? "" : String.format("  alloc %.1f B/frame", bytes / (double) n));
    }

    /** As client/gore/CrowdGore's event: fixed arrays, no allocation. */
    static final class QueueHook implements CrowdFrame.Gore {
        final byte[] type = new byte[64];
        final int[] arg = new int[64], lost = new int[64];
        final double[] x = new double[64], y = new double[64], z = new double[64], dist = new double[64];
        final float[] yaw = new float[64];
        final BakedBody[] body = new BakedBody[64];
        int n;
        @Override
        public void event(CrowdBodies b, int s, int agentId, byte t, int a, float now) {
            if (t != AgentEvents.HIT && t != AgentEvents.LOST) return;
            double dx = b.px[s], dy = b.py[s] - 65, dz = b.pz[s];
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > 40 || n == 64) return;
            int q = n++;
            type[q] = t; arg[q] = a; lost[q] = b.lost[s];
            x[q] = b.px[s]; y[q] = b.py[s]; z[q] = b.pz[s]; yaw[q] = b.pyaw[s]; body[q] = b.body[s]; dist[q] = d;
        }
    }

    /** As client/gore/CrowdGore's Gib: rest pose once, the piece turned about its root each frame. */
    static final class Gib {
        final BakedBody body;
        final int limb;
        final float[] rest, drawn;
        final double x, z;
        float cx, cy, cz, angle, ax = 0.6f, ay = 0.48f, az = 0.64f;
        Gib(BakedBody body, int limb, double x, double z) {
            this.body = body;
            this.limb = limb;
            this.x = x;
            this.z = z;
            rest = new float[body.parts * 12];
            drawn = new float[body.parts * 12];
            Pose.compute(body, body.clips, ClipSet.IDLE_STAND, 0, rest);
            for (int p = 0; p < body.parts; p++) {
                if (!BodyEmitter.lostRole(body.role[p], limb)) continue;
                int pp = body.parent[p];
                if (pp < 0 || !BodyEmitter.lostRole(body.role[pp], limb)) { cx = rest[p * 12 + 3]; cy = rest[p * 12 + 7]; cz = rest[p * 12 + 11]; break; }
            }
        }
        void pose() {
            float c = (float) Math.cos(angle), s = (float) Math.sin(angle), t = 1 - c, x = ax, y = ay, z = az;
            float r00 = t * x * x + c, r01 = t * x * y - s * z, r02 = t * x * z + s * y;
            float r10 = t * x * y + s * z, r11 = t * y * y + c, r12 = t * y * z - s * x;
            float r20 = t * x * z - s * y, r21 = t * y * z + s * x, r22 = t * z * z + c;
            for (int p = 0; p < body.parts; p++) {
                int o = p * 12;
                boolean in = false;
                for (int q = p; q >= 0; q = body.parent[q]) if (BodyEmitter.lostRole(body.role[q], limb)) { in = true; break; }
                if (!in) { for (int k = 0; k < 12; k++) drawn[o + k] = 0; continue; }
                for (int row = 0; row < 3; row++) {
                    float ra = row == 0 ? r00 : row == 1 ? r10 : r20, rb = row == 0 ? r01 : row == 1 ? r11 : r21, rc = row == 0 ? r02 : row == 1 ? r12 : r22;
                    for (int col = 0; col < 3; col++) drawn[o + row * 4 + col] = ra * rest[o + col] + rb * rest[o + 4 + col] + rc * rest[o + 8 + col];
                }
                float tx = rest[o + 3] - cx, ty = rest[o + 7] - cy, tz = rest[o + 11] - cz;
                drawn[o + 3] = r00 * tx + r01 * ty + r02 * tz + cx;
                drawn[o + 7] = r10 * tx + r11 * ty + r12 * tz + cy;
                drawn[o + 11] = r20 * tx + r21 * ty + r22 * tz + cz;
            }
        }
    }
}
