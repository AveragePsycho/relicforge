import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;

import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

/**
 * Horde rework W2 micro bench: plays N crowd bodies of mixed kinds through the real CrowdFrame (playback, culling,
 * governor, clips, pose) and BodyEmitter into a fake vertex sink that writes the entity vertex format to a ByteBuffer,
 * as BufferBuilder does. Prints ns per frame, per body and per vertex, and bytes allocated per frame.
 *   java CrowdBench bench [bodies=600] [frames=3000]
 *   java CrowdBench preview out.json
 */
public final class CrowdBench {
    /**
     * CROWD_INSTANCED=1 (W3): the GPU path's CPU side instead of the emitter: per drawn body an id lookup, the matrix
     * palette, the masks and the instance written as Flywheel's writer does (612 bytes into direct memory). The vertex
     * work itself is the GPU's and isn't timed here.
     */
    static final boolean INSTANCED = System.getenv("CROWD_INSTANCED") != null || System.getenv("CROWD_DIRECT") != null;
    /** CROWD_DIRECT=1 (round 7c): the Direct path's model bookkeeping (own buffer, uploads per model) instead of Flywheel's. */
    static final boolean DIRECT = System.getenv("CROWD_DIRECT") != null;
    /** CROWD_NULL_SINK=1: vertices go nowhere (the emitter's own math, without the buffer writes). */
    static final boolean NULL_SINK = System.getenv("CROWD_NULL_SINK") != null;
    static final BloomKind[] KINDS = {
            new BloomKind(BloomStrain.DWELLER, 1, 0), new BloomKind(BloomStrain.DWELLER, 2, 0), new BloomKind(BloomStrain.DWELLER, 3, 0),
            new BloomKind(BloomStrain.WARD, 2, 0), new BloomKind(BloomStrain.STACK, 3, 0), new BloomKind(BloomStrain.BULWARK, 3, 0),
            new BloomKind(BloomStrain.QUILLGUNNER, 2, 0), new BloomKind(BloomStrain.BLIND, 3, 1)};

    /** Entity format: position 12, colour 4, uv 8, overlay 4, light 4, normal 4 = 36 bytes. */
    static final class BufferSink implements BodyEmitter.VertexSink {
        final ByteBuffer b = ByteBuffer.allocateDirect(64 << 20).order(ByteOrder.nativeOrder());
        long verts;
        float sum;

        @Override
        public void vertex(float x, float y, float z, float r, float g, float bl, float a, float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
            if (NULL_SINK) { verts++; sum += x + y + z + u + v + nx; return; }
            if (b.remaining() < 36) b.clear();
            b.putFloat(x).putFloat(y).putFloat(z);
            b.put((byte) (r * 255)).put((byte) (g * 255)).put((byte) (bl * 255)).put((byte) (a * 255));
            b.putFloat(u).putFloat(v);
            b.putShort((short) (overlay & 0xFFFF)).putShort((short) (overlay >> 16));
            b.putShort((short) (light & 0xFFFF)).putShort((short) (light >> 16));
            b.put((byte) (nx * 127)).put((byte) (ny * 127)).put((byte) (nz * 127)).put((byte) 0);
            verts++;
        }
    }

    static BodyPool pool() throws Exception {
        Path data = Path.of("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        return BodyPool.load(files).pool();
    }

    public static void main(String[] args) throws Exception {
        String mode = args.length > 0 ? args[0] : "bench";
        if (mode.equals("preview")) { preview(args[1]); return; }
        if (mode.equals("wounds")) { woundSheet(args[1]); return; }
        int n = args.length > 1 ? Integer.parseInt(args[1]) : 600;
        int frames = args.length > 2 ? Integer.parseInt(args[2]) : 3000;
        boolean pack = args.length > 3 && args[3].equals("pack");
        BodyPool pool = pool();
        BakeCache cache = new BakeCache(512, pool, 2);
        CrowdFrame f = new CrowdFrame();
        f.cache(cache);
        f.farCells = false;   // as in game: agents draw to 128 blocks
        f.gpu = INSTANCED;
        // CROWD_FIXED=1: no promotions with headroom (the wanted tiers only), for a fixed amount of work per frame.
        f.governor.promote = System.getenv("CROWD_FIXED") == null;
        Random r = new Random(1);
        // Half in front of the camera (looking +x), half behind; distances weighted near, 3..96 blocks.
        double[] ang = new double[n], dist = new double[n], head = new double[n], speed = new double[n];
        for (int i = 0; i < n; i++) {
            int s = f.bodies.add(i + 1, 5.5f);
            f.bodies.seed[s] = KINDS[i % KINDS.length].stamp(1000 + i);
            f.bodies.hasSeed[s] = true;
            f.bodies.seenAt[s] = 1000;
            f.bodies.state[s] = (byte) (i % 3 == 0 ? 1 : 0);
            boolean front = i % 2 == 0;
            ang[i] = (front ? 0 : Math.PI) + (r.nextDouble() - 0.5) * 1.4;
            dist[i] = 3 + (RADIUS - 3) * Math.pow(r.nextDouble(), 1.6);
            head[i] = r.nextDouble() * Math.PI * 2;
            speed[i] = r.nextInt(4) == 0 ? 0 : 0.04 + r.nextDouble() * 0.16;
        }
        // Crowd wounds: CROWD_WOUNDED=k gives the k nearest bodies four kept blows (a gash, a shaft, a Broken bullet hole, a
        // burn), a Broken left arm (hanging), and to every third a lost right arm, every tenth cut in two.
        int wounded = System.getenv("CROWD_WOUNDED") == null ? 0 : Integer.parseInt(System.getenv("CROWD_WOUNDED"));
        if (wounded > 0) {
            Integer[] byDist = new Integer[n];
            for (int i = 0; i < n; i++) byDist[i] = i;
            Arrays.sort(byDist, (p1, p2) -> Double.compare(dist[p1], dist[p2]));
            for (int k = 0; k < Math.min(wounded, n); k++) {
                int i = byDist[k];
                f.bodies.setHits(i, new int[]{
                        AgentEvents.hit(0, 1, 16, -3, com.jams.relicforge.core.gore.WoundStyle.SLASH.ordinal(), 1, false),
                        AgentEvents.hit(0, -2, 20, -3, com.jams.relicforge.core.gore.WoundStyle.ARROW.ordinal(), 3, false),
                        AgentEvents.hit(AgentEvents.LOST_LEG_R, -2, 6, -2, com.jams.relicforge.core.gore.WoundStyle.BULLET.ordinal(), 3, true),
                        AgentEvents.hit(AgentEvents.LOST_HEAD, 0, 28, -3, 0, com.jams.relicforge.core.gore.WoundFamily.BURN.ordinal(), false)});
                f.bodies.broken[i] = (byte) AgentEvents.LOST_ARM_L;
                if (k % 3 == 0) f.bodies.lost[i] = AgentEvents.LOST_ARM_R;
                if (k % 10 == 0) f.bodies.lost[i] = AgentEvents.LOST_HALF;
            }
        }
        // Camera at the origin, eye 65, looking +x: view = Ry(90 deg) (x -> -z); projection 70 deg, 16:9.
        float[] view = {0, 0, 1, 0, 0, 1, 0, 0, -1, 0, 0, 0}, normal = {0, 0, 1, 0, 1, 0, -1, 0, 0};
        float[] clip = clip(view);
        f.frustum.set(clip);
        BodyEmitter e = new BodyEmitter();
        e.view(view, normal);
        BufferSink sink = new BufferSink();
        InstanceSink inst = new InstanceSink(f, e, sink);
        CrowdFrame.Draw draw = new CrowdFrame.Draw() {
            @Override
            public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int lt,
                             int overlay, float alpha, float mask, int lost) {
                DRAWN[f.drawingId] = frameNo;
                if (INSTANCED) inst.body(body, tier, world, x, y, z, yaw, lt, overlay, alpha, mask, lost);
                else e.body(sink, body, tier, world, x, y, z, yaw, lt, overlay, alpha, lost, x * x + z * z > 36, true);
            }

            @Override
            public void wounds(int[] pos, int[] aux, int off, int nn) {
                e.decals(pos, aux, off, nn);
            }
        };
        DRAWN = new int[n + 1];
        CrowdFrame.Light light = (x, y, z) -> 0xF000F0;
        java.util.concurrent.Executor direct = Runnable::run;
        f.timing = true;
        // Warm up: bake all, settle tiers, let the JIT finish.
        long tick = 1000;
        float t = tick;
        for (int i = 0; i < 1500; i++) {
            t += 1 / 3f;
            if ((long) t != tick) { tick = (long) t; feed(f, tick, n, ang, dist, head, speed); }
            cache.pump(direct);
            if (INSTANCED) inst.ledger.begin(i - 1500);
            f.frame(tick, t, 0, 65, 0, false, pack, draw, light);
            if (INSTANCED) {
                int k = inst.ledger.end();
                if (DIRECT) for (int q = 0; q < k; q++) {
                    Object pl = inst.ledger.payload(inst.ledger.doomed(q));
                    if (pl instanceof int[] m) inst.arena.free(m[0], m[1]);
                }
                inst.ledger.release();
                inst.frameBytes = 0;
            }
        }
        inst.waited = inst.cpuVerts = inst.sideVerts = 0;
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long[] whole = new long[frames], play = new long[frames], tier = new long[frames], pose = new long[frames], drw = new long[frames];
        long verts = 0, bytes = 0, drawn = 0, heroes = 0, mids = 0, fars = 0, skipped = 0, demoted = 0, planned = 0;
        // R4: CROWD_TURN=<deg a frame> turns the camera (S4 "inside the crowd, turning"); tier changes of bodies drawn
        // in two frames in a row are counted, and the most any one body changed within a second (20 ticks).
        float turn = System.getenv("CROWD_TURN") == null ? 0 : Float.parseFloat(System.getenv("CROWD_TURN"));
        byte[] lastTier = new byte[n + 1];
        int[] lastSeen = new int[n + 1];
        float[][] changeAt = new float[n + 1][4];
        int[] changes = new int[n + 1];
        long flips = 0, govFlips = 0, dissolves = 0;
        long directBytes = 0, directMax = 0, directOver = 0;
        long settledSteps = 0, stepBytes = 0, stepNs = 0, stepNsMax = 0;
        long poolSteps = 0, poolRewrite = 0, poolRewriteMax = 0, poolMax = 0, modelsMade = 0;
        java.util.Random churnRng = new java.util.Random(7);
        int churned = 0;
        double[] ratio = new double[frames];
        long[] fverts = new long[frames];
        double fullLine = 0, midLine = 0;
        int worstPerSecond = 0;
        java.util.Arrays.fill(lastSeen, -5);
        for (int i = 0; i < frames; i++) {
            frameNo = i;
            t += 1 / 3f;
            if ((long) t != tick) { tick = (long) t; feed(f, tick, n, ang, dist, head, speed); }
            if (turn != 0) {
                double a = Math.toRadians(turn * i);
                float sa = (float) Math.sin(a), ca = (float) Math.cos(a);
                float[] v = {-sa, 0, ca, 0, 0, 1, 0, 0, -ca, 0, -sa, 0}, nm = {-sa, 0, ca, 0, 1, 0, -ca, 0, -sa};
                f.frustum.set(clip(v));
                e.view(v, nm);
            }
            if (CHURN > 0 && i % Math.max(1, 120 / CHURN) == 0) {
                // Round 7: a body leaves and another arrives (a new seed where it stood): a new bake, new models.
                int s2 = churnRng.nextInt(f.bodies.n);
                f.bodies.seed[s2] = KINDS[s2 % KINDS.length].stamp(500_000 + churned++);
                f.bodies.body[s2] = null;
            }
            if (System.getenv("CROWD_PUMP") != null) cache.pump(direct);
            if (INSTANCED) inst.ledger.begin(i);
            long v0 = INSTANCED ? inst.verts : sink.verts;
            long a0 = mx.getCurrentThreadAllocatedBytes();
            long s0 = System.nanoTime();
            f.frame(tick, t, 0, 65, 0, false, pack, draw, light);
            whole[i] = System.nanoTime() - s0;
            if (INSTANCED) {
                com.jams.relicforge.core.crowd.gpu.ModelLedger l = inst.ledger;
                int k = l.end();
                if (DIRECT) for (int q = 0; q < k; q++) {
                    Object pl = l.payload(l.doomed(q));
                    if (pl instanceof int[] m) inst.arena.free(m[0], m[1]);
                }
                l.release();
                if (DIRECT) {
                    directBytes += inst.frameBytes;
                    directMax = Math.max(directMax, inst.frameBytes);
                    if (inst.frameBytes > 1 << 20) directOver++;
                    inst.frameBytes = 0;
                }
                if (l.made > 0 || l.dropped > 0) {
                    poolSteps++;
                    if (i >= 600) settledSteps++;
                    long t0 = System.nanoTime();
                    stepBytes += rewriteCost(l.rewritten);
                    stepNs += System.nanoTime() - t0;
                    stepNsMax = Math.max(stepNsMax, System.nanoTime() - t0);
                    poolRewrite += l.rewritten;
                    poolRewriteMax = Math.max(poolRewriteMax, l.rewritten);
                }
                poolMax = Math.max(poolMax, l.poolVerts);
                modelsMade += l.made;
            }
            bytes += mx.getCurrentThreadAllocatedBytes() - a0;
            play[i] = f.playNs; tier[i] = f.tierNs; pose[i] = f.poseNs; drw[i] = f.drawNs;
            verts += (INSTANCED ? inst.verts : sink.verts) - v0;
            drawn += f.drawn; heroes += f.heroes; mids += f.mids; fars += f.fars; skipped += f.skipped;
            demoted += f.governor.demoted; planned += f.planned;
            ratio[i] = f.planned / (double) Math.max(1, f.budget);
            fverts[i] = (INSTANCED ? inst.verts : sink.verts) - v0;
            govFlips += f.flips;
            float fl = 0, ml = 0;
            for (int s2 = 0; s2 < f.bodies.n; s2++) {
                if (DRAWN[f.bodies.id[s2]] != i) continue;
                float dd = (float) Math.sqrt(f.bodies.d2[s2]);
                if (f.bodies.tier[s2] == Governor.FULL) fl = Math.max(fl, dd);
                else if (f.bodies.tier[s2] == Governor.MID) ml = Math.max(ml, dd);
            }
            fullLine += fl;
            midLine += ml;
            dissolves += f.dissolving;
            reusedSum += f.reused;
            for (int s2 = 0; s2 < f.bodies.n; s2++) {
                int id = f.bodies.id[s2];
                byte tt = f.bodies.tier[s2];
                boolean seen = DRAWN[id] == i && tt != Governor.SKIP;
                if (!seen) continue;
                if (lastSeen[id] == i - 1 && lastTier[id] != tt) {
                    flips++;
                    float[] ca2 = changeAt[id];
                    ca2[changes[id] & 3] = t;
                    changes[id]++;
                    int within = 0;
                    for (float c : ca2) if (c > 0 && t - c < 20) within++;
                    worstPerSecond = Math.max(worstPerSecond, Math.min(within, changes[id]));
                }
                lastSeen[id] = i;
                lastTier[id] = tt;
            }
        }
        {
            // Planned drawn vertices against the budget, and what the slowest 1% of frames had.
            Integer[] idx = new Integer[frames];
            for (int i = 0; i < frames; i++) idx[i] = i;
            java.util.Arrays.sort(idx, (a, c) -> Long.compare(whole[c], whole[a]));
            double rs = 0, vs = 0, ns = 0;
            int top = Math.max(1, frames / 100);
            double sp = 0, st = 0, so = 0, sd = 0;
            for (int q = 0; q < top; q++) { sp += play[idx[q]]; st += tier[idx[q]]; so += pose[idx[q]]; sd += drw[idx[q]]; }
            System.out.printf("slowest 1%%: play %.2f tier %.2f pose %.2f draw %.2f ms%n", sp / top / 1e6, st / top / 1e6, so / top / 1e6, sd / top / 1e6);
            for (int q = 0; q < top; q++) { rs += ratio[idx[q]]; vs += fverts[idx[q]]; ns += whole[idx[q]] / (double) Math.max(1, fverts[idx[q]]); }
            double[] rr = ratio.clone();
            java.util.Arrays.sort(rr);
            double vAll = 0;
            for (long v : fverts) vAll += v;
            System.out.printf("planned/budget p50 %.2f p99 %.2f max %.2f; slowest 1%%: planned/budget %.2f, %.0f verts (mean %.0f), %.1f ns/vert%n",
                    rr[frames / 2], rr[frames * 99 / 100], rr[frames - 1], rs / top, vs / top, vAll / frames, ns / top);
        }
        System.out.printf("far bodies drawn from a kept pose: %.1f a frame%n", reusedSum / (double) frames);
        System.out.printf("lines: farthest drawn FULL body %.1f blocks, farthest MID %.1f (mean over frames)%n",
                fullLine / frames, midLine / frames);
        if (System.getenv("CROWD_DEBUG") != null) {
            int[][] h = new int[5][14];
            for (int s2 = 0; s2 < f.bodies.n; s2++) h[f.bodies.tier[s2]][Math.min(13, (int) Math.sqrt(f.bodies.d2[s2]) / 10)]++;
            for (int q = 0; q < 5; q++) System.out.println("tier " + q + " by 10 blocks: " + Arrays.toString(h[q]));
        }
        if (turn != 0 || System.getenv("CROWD_FLIPS") != null)
            System.out.printf("tier changes of bodies drawn two frames running: %.2f a frame, worst body %d within a second;"
                    + " count.crowd.tierflips %.2f, count.crowd.dissolve %.2f a frame%n",
                    flips / (double) frames, worstPerSecond, govFlips / (double) frames, dissolves / (double) frames);
        System.out.printf("bodies %d, frames %d, shader-pack budget %s, promotions %s, sink %s%n", n, frames, pack,
                f.governor.promote, INSTANCED ? "GPU path: 612-byte instances (vertices below are the GPU's)"
                        : NULL_SINK ? "none" : "36-byte entity vertices into a ByteBuffer");
        System.out.printf("drawn/frame %.1f (full %.1f, mid %.1f, far %.1f, skipped %.1f, demoted %.1f), vertices/frame %.0f (budgeted %.0f, budget %d)%n",
                drawn / (double) frames, heroes / (double) frames, mids / (double) frames, fars / (double) frames, skipped / (double) frames,
                demoted / (double) frames, verts / (double) frames, planned / (double) frames, f.budget);
        if (INSTANCED) System.out.printf("GPU path's CPU-drawn caps and decals: %.0f vertices a frame%n", inst.sideVerts / (double) frames);
        if (INSTANCED) {
            long sf = 0, sm = 0, sr = 0;
            for (int s2 = 0; s2 < f.bodies.n; s2++) {
                BakedBody bb = f.bodies.body[s2];
                if (bb == null) continue;
                sf += bb.full != null ? bb.vertsFull : bb.vertsMid;
                sm += bb.vertsMid;
                sr += bb.vertsFar;
            }
            com.jams.relicforge.core.crowd.gpu.ModelLedger l = inst.ledger;
            long now = 0, recent = 0, all = 0;
            int nNow = 0;
            for (int h = 0; h < l.top(); h++) {
                if (!l.exists(h)) continue;
                all += l.verts(h);
                if (l.lastUsed(h) == frames - 1) { now += l.verts(h); nNow++; }
                if (frames - 1 - l.lastUsed(h) < 120) recent += l.verts(h);
            }
            System.out.printf("pool at the end: %d verts, drawn last frame %d (%d models), drawn in the last second %d%n", all, now, nNow, recent);
            System.out.printf("mesh demand (all bodies): full %d, mid %d, far %d verts%n", sf, sm, sr);
        }
        if (DIRECT) System.out.printf("Direct uploads (churn %d/s): %.1f KB a frame mean, %.0f KB most in one frame, frames over 1 MB %d;"
                        + " buffer %d verts (%.1f MB), %d free ranges; bodies waiting on the CPU %.2f a frame%n",
                CHURN, directBytes / 1024.0 / frames, directMax / 1024.0, directOver, inst.arena.size(),
                inst.arena.size() * 28 / 1e6, inst.arena.freeRanges(), inst.waited / (double) frames);
        if (INSTANCED && !DIRECT) System.out.printf("mesh pool (churn %d/s): %d steps (%.2f a second at 120 fps), models made %d, rewrite mean %.0f / max %d verts, "
                        + "pool max %d verts; bodies waiting on the CPU %.2f a frame (%.0f verts)%n",
                CHURN, poolSteps, poolSteps * 120.0 / frames, modelsMade, poolSteps == 0 ? 0 : poolRewrite / (double) poolSteps,
                poolRewriteMax, poolMax, inst.waited / (double) frames, inst.cpuVerts / (double) frames);
        if (INSTANCED && !DIRECT) System.out.printf("  steps after the first 5 s: %d; per step %.1f MB copied (memcpy only: malloc page faults and the GL upload come on top in game),"
                        + " %.2f ms mean / %.2f max on this CPU (no GL upload)%n", settledSteps,
                poolSteps == 0 ? 0 : stepBytes / (double) poolSteps / 1e6, poolSteps == 0 ? 0 : stepNs / (double) poolSteps / 1e6, stepNsMax / 1e6);
        stat("frame", whole); stat("play", play); stat("tier", tier); stat("pose", pose); stat("draw", drw);
        double meanWhole = Arrays.stream(whole).average().orElse(0), meanDraw = Arrays.stream(drw).average().orElse(0);
        System.out.printf("ns/body drawn %.0f, ns/vertex (draw) %.2f, learned ns/budgeted vertex %.2f%n", meanWhole / (drawn / (double) frames),
                meanDraw / (verts / (double) frames), f.nsPerVertex(pack));
        System.out.printf("allocated: %d bytes over %d frames (%.1f per frame)%n", bytes, frames, bytes / (double) frames);
        // Unbudgeted: every visible body at its wanted tier (what the governor saves).
        System.out.println("sink checksum " + sink.b.position());
    }

    /** The GPU path's per-body CPU work, as client/crowd/flywheel/InstancedBackend and CrowdInstanceType's writer do it. */
    static final class InstanceSink implements CrowdFrame.Draw {
        final CrowdFrame f;
        final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<float[]> byId = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
        final ByteBuffer b = ByteBuffer.allocateDirect(4 << 20).order(ByteOrder.nativeOrder());
        long verts;

        final BodyEmitter e;
        final BufferSink side;
        long sideVerts;
        /** Round 7: the GPU path's model ledger, as InstancedBackend runs it; bodies without a model draw on the CPU. */
        final com.jams.relicforge.core.crowd.gpu.ModelLedger ledger = DIRECT ? com.jams.relicforge.core.crowd.gpu.ModelLedger.direct()
                : new com.jams.relicforge.core.crowd.gpu.ModelLedger();
        /** Round 7c, CROWD_DIRECT=1: the Direct path's buffer; bytes uploaded this frame. */
        final com.jams.relicforge.core.crowd.gpu.VertexArena arena = new com.jams.relicforge.core.crowd.gpu.VertexArena(1 << 20);
        long frameBytes;
        long waited, cpuVerts;

        InstanceSink(CrowdFrame f, BodyEmitter e, BufferSink side) {
            this.f = f;
            this.e = e;
            this.side = side;
        }

        @Override
        public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                         int overlay, float alpha, float mask, int lost) {
            int mt = com.jams.relicforge.core.crowd.gpu.ModelLedger.modelTier(body, tier);
            int h = ledger.use(f.drawingId, mt, BodyEmitter.meshes(body, mt), body,
                    com.jams.relicforge.core.crowd.gpu.GpuMesh.vertices(body, mt));
            if (h < 0) {
                waited++;
                cpuVerts += e.body(side, body, tier, world, x, y, z, yaw, light, overlay, alpha, lost, x * x + z * z > 36, true);
                return;
            }
            if (ledger.payload(h) == null) {
                if (DIRECT) {
                    int v = com.jams.relicforge.core.crowd.gpu.GpuMesh.vertices(body, mt);
                    int a = arena.alloc(v);
                    if (a < 0) { arena.grow(arena.size() * 2); a = arena.alloc(v); }
                    frameBytes += (long) v * com.jams.relicforge.core.crowd.gpu.DirectPack.VERTEX_BYTES;
                    ledger.payload(h, new int[]{a, v});
                } else ledger.payload(h, Boolean.TRUE);
            }
            float[] rows = byId.get(f.drawingId);
            if (rows == null) byId.put(f.drawingId, rows = new float[com.jams.relicforge.core.crowd.gpu.Palette.FLOATS]);
            com.jams.relicforge.core.crowd.gpu.Palette.compute(body, world, x + 100, y + 64, z - 50, yaw, rows);
            int hidden = com.jams.relicforge.core.crowd.gpu.Palette.hiddenMask(body, lost);
            int stumps = 0;   // (crowd wounds: caps and decals go through the CPU emitter, as InstancedBackend does)
            if (e.hasExtras(tier, lost)) sideVerts += e.extras(side, body, tier, world, x, y, z, yaw, light, overlay, alpha, lost);
            else e.decals(null, null, 0, 0);
            if (b.remaining() < 612) b.clear();
            int o = b.position();
            b.putInt(o, -1).putShort(o + 4, (short) overlay).putShort(o + 6, (short) (overlay >>> 16))
                    .putShort(o + 8, (short) light).putShort(o + 10, (short) (light >>> 16)).putInt(o + 12, hidden)
                    .putInt(o + 16, stumps).putFloat(o + 20, (float) x).putFloat(o + 24, (float) y).putFloat(o + 28, (float) z)
                    .putFloat(o + 32, 2);
            int p = o + 36;
            for (int i = 0, n = body.parts * 12; i < n; i++, p += 4) b.putFloat(p, rows[i]);
            b.position(o + 612);
            verts += com.jams.relicforge.core.crowd.gpu.GpuMesh.vertices(body, mt);
        }
    }

    /** What a pool rewrite of {@code verts} of ours costs on the CPU at least: a memcpy of each model's packed bytes
     *  (MeshPool's fresh malloc, its page faults and the GL upload come on top in game). */
    static long rewriteCost(int verts) {
        int bytes = verts * com.jams.relicforge.core.crowd.gpu.ModelLedger.VERTEX_BYTES;
        if (REWRITE_SRC == null || REWRITE_SRC.capacity() < bytes) REWRITE_SRC = ByteBuffer.allocateDirect(bytes + (1 << 20));
        if (REWRITE_DST == null || REWRITE_DST.capacity() < bytes) REWRITE_DST = ByteBuffer.allocateDirect(bytes + (1 << 20));
        ByteBuffer dst = REWRITE_DST;
        for (int o = 0; o < bytes; o += 24_000) {
            int n = Math.min(24_000, bytes - o);
            dst.put(o, REWRITE_SRC, o, n);
        }
        return bytes;
    }

    static ByteBuffer REWRITE_SRC, REWRITE_DST;
    static int[] DRAWN = new int[1];
    /** CROWD_R: the crowd's radius (blocks), 96 by default. */
    static long reusedSum;
    /** CROWD_CHURN=<bodies a second at 120 fps>: bodies leave and arrive (round 7, the GPU path's mesh pool). */
    static final int CHURN = System.getenv("CROWD_CHURN") == null ? 0 : Integer.parseInt(System.getenv("CROWD_CHURN"));
    static final double RADIUS = System.getenv("CROWD_R") == null ? 96 : Double.parseDouble(System.getenv("CROWD_R"));
    static int frameNo = -100;

    static void stat(String name, long[] ns) {
        long[] s = ns.clone();
        Arrays.sort(s);
        double mean = Arrays.stream(s).average().orElse(0);
        System.out.printf("  %-6s mean %.3f ms  p50 %.3f  p99 %.3f  max %.3f%n", name, mean / 1e6, s[s.length / 2] / 1e6,
                s[(int) (s.length * 0.99)] / 1e6, s[s.length - 1] / 1e6);
    }

    /** Server samples: near bodies every 4 ticks, far every 10, as the wire sends them. */
    static void feed(CrowdFrame f, long tick, int n, double[] ang, double[] dist, double[] head, double[] speed) {
        f.bodies.clock((int) tick, tick - 0.5);
        for (int i = 0; i < n; i++) {
            boolean near = dist[i] < 48;
            if (tick % (near ? 4 : 10) != i % (near ? 4 : 10)) continue;
            double x = Math.cos(ang[i]) * dist[i], z = Math.sin(ang[i]) * dist[i];
            double w = speed[i] * tick;
            // Pace back and forth along a heading (a 12-block beat), so bodies stay where they were put.
            double beat = w % 24, along = beat < 12 ? beat : 24 - beat;
            double dir = beat < 12 ? head[i] : head[i] + Math.PI;
            x += Math.cos(head[i]) * along;
            z += Math.sin(head[i]) * along;
            f.bodies.sample(i, (int) tick, (float) x, 64, (float) z, (float) dir);
            f.bodies.seenAt[i] = tick;
        }
    }

    /** Projection (70 deg vertical, 16:9, near 0.05, far 512) x view, column-major 4x4. */
    static float[] clip(float[] v34) {
        double fov = Math.toRadians(70), a = 16 / 9.0, zn = 0.05, zf = 512;
        double fy = 1 / Math.tan(fov / 2), fx = fy / a;
        double[][] p = {{fx, 0, 0, 0}, {0, fy, 0, 0}, {0, 0, (zf + zn) / (zn - zf), 2 * zf * zn / (zn - zf)}, {0, 0, -1, 0}};
        double[][] v = {{v34[0], v34[1], v34[2], v34[3]}, {v34[4], v34[5], v34[6], v34[7]}, {v34[8], v34[9], v34[10], v34[11]}, {0, 0, 0, 1}};
        float[] out = new float[16];
        for (int r = 0; r < 4; r++)
            for (int c = 0; c < 4; c++) {
                double s = 0;
                for (int k = 0; k < 4; k++) s += p[r][k] * v[k][c];
                out[c * 4 + r] = (float) s;
            }
        return out;
    }

    // ---------------------------------------------------------------------------------------------------- preview

    /** Records quads (4 vertices each) for the preview renderer. */
    static final class QuadSink implements BodyEmitter.VertexSink {
        final StringBuilder out;
        int k;
        boolean first = true;
        double ox, oy, oz;
        final float[] p = new float[12];
        float u0, v0, u1, v1, nx, ny, nz;
        int rgb;

        QuadSink(StringBuilder out) { this.out = out; }

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
            p[k * 3] = (float) ((x - ox) * 16); p[k * 3 + 1] = (float) ((y - oy) * 16); p[k * 3 + 2] = (float) ((z - oz) * 16);
            if (k == 0) { u0 = u; v0 = v; this.nx = nx; this.ny = ny; this.nz = nz;
                rgb = Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255); }
            if (k == 2) { u1 = u; v1 = v; }
            if (++k < 4) return;
            k = 0;
            out.append(first ? "" : ",").append("{\"p\":[");
            for (int i = 0; i < 12; i++) out.append(i > 0 ? "," : "").append(p[i]);
            out.append("],\"uv\":[").append(u0).append(',').append(v0).append(',').append(u1).append(',').append(v1)
                    .append("],\"rgb\":").append(rgb).append(",\"n\":[").append(this.nx).append(',').append(this.ny).append(',').append(this.nz).append("]}");
            first = false;
        }
    }

    /** Three kinds at the governor's three tiers (as drawn at 6, 18 and 40 blocks), mid-stride, plus a lost arm. */
    /**
     * Crowd wound continuity, before and after (Jams 2026-12-20): one body takes a fast weapon's run of cuts (most on two
     * spots of the chest, some elsewhere) and an arrow; panels after 6, 7 and 24 blows under the old record (4 kept,
     * looks rolled by slot) and the new one (8 kept, nearby cuts merge and deepen, looks fixed per blow).
     */
    static void woundSheet(String path) throws Exception {
        BodyPool pool = pool();
        float[] view = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, normal = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        BodyEmitter e = new BodyEmitter();
        e.view(view, normal);
        BakedBody b = BakeCache.bake(pool, KINDS[0].stamp(7), true);
        float[] w = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, w);
        int slash = com.jams.relicforge.core.gore.WoundStyle.SLASH.ordinal(), arrow = com.jams.relicforge.core.gore.WoundStyle.ARROW.ordinal();
        java.util.Random r = new java.util.Random(4);
        int[] blows = new int[24];
        for (int i = 0; i < 24; i++) {
            int spot = i < 6 ? i : r.nextInt(5) < 4 ? r.nextInt(2) : 2 + r.nextInt(4);
            int[][] at = {{-3, 20, 3}, {3, 15, 3}, {-1, 10, 3}, {5, 22, 3}, {-5, 13, 3}, {1, 24, 3}};
            int[] q = at[spot];
            boolean isArrow = i == 3;
            blows[i] = AgentEvents.hit(0, q[0] + r.nextInt(2), q[1] + r.nextInt(2), q[2], isArrow ? arrow : slash, 1, false);
        }
        StringBuilder out = new StringBuilder("[");
        int[] after = {6, 7, 24};
        int panel = 0;
        for (int rule = 0; rule < 2; rule++) {
            for (int upto : after) {
                CrowdBodies cb = new CrowdBodies();
                int s = cb.add(77, 0);
                int[] rec = new int[8];
                int n = 0;
                for (int i = 0; i < upto; i++) {
                    if (rule == 0) n = oldPush(rec, n, blows[i]);
                    else cb.hit(s, blows[i]);
                }
                if (rule == 0) cb.setHits(s, java.util.Arrays.copyOf(rec, n));
                new com.jams.relicforge.core.crowd.WoundDecals().place(cb, s, b);
                if (rule == 0) {
                    // The old look: rolled from the blow and its slot (k), so a shift re-rolled every one.
                    for (int k = 0; k < cb.decalN[s]; k++) {
                        int arg = cb.hits[k], h = mix(arg * 0x9E3779B1 + 77 * 31 + k);
                        cb.decalAux[k] = com.jams.relicforge.core.horde.WoundRecord.kind(arg) | (h & 1) << 4 | (h >> 1 & 7) << 5
                                | (h >> 4 & 15) << 8 | (h >> 8 & 15) << 12;
                    }
                }
                QuadSink q = new QuadSink(out);
                if (panel++ > 0) out.append(',');
                out.append("{\"title\":\"").append(rule == 0 ? "old" : "new").append(", hit ").append(upto)
                        .append(": ").append(cb.decalN[s]).append(" kept\",\"quads\":[");
                e.decals(cb.decalPos, cb.decalAux, 0, cb.decalN[s]);
                e.body(q, b, Governor.FULL, w, 0, 0, 0, (float) (Math.PI / 2), 0xF000F0, 0, 1, 0, false, true);
                out.append("]}");
            }
        }
        out.append("]");
        Files.writeString(Path.of(path), out);
    }

    /** The record before the continuity fix: 4 kept, full = the lightest (oldest of equals) goes. */
    static int oldPush(int[] a, int n, int arg) {
        if (n < 4) { a[n] = arg; return n + 1; }
        int drop = -1, dw = Integer.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            int wt = (AgentEvents.hitBroken(a[k]) ? 4 : 0) + (com.jams.relicforge.core.horde.WoundRecord.kind(a[k]) == 5 ? 2 : 0);
            if (wt < dw) { dw = wt; drop = k; }
        }
        System.arraycopy(a, drop + 1, a, drop, 3 - drop);
        a[3] = arg;
        return n;
    }

    static int mix(int h) {
        h ^= h >>> 16;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        return h ^ h >>> 16;
    }

    static void preview(String path) throws Exception {
        BodyPool pool = pool();
        float[] view = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, normal = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        BodyEmitter e = new BodyEmitter();
        e.view(view, normal);
        StringBuilder out = new StringBuilder("[");
        BloomKind[] kinds = {KINDS[2], KINDS[5], KINDS[7]};
        int panel = 0;
        for (BloomKind k : kinds) {
            BakedBody b = BakeCache.bake(pool, k.stamp(7), true);
            float[] w = new float[b.parts * 12];
            Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, w);
            String[] names = {"FULL (6 blocks)", "MID (18 blocks)", "FAR (40 blocks)", "FULL, left arm lost"};
            int[] tiers = {Governor.FULL, Governor.MID, Governor.FAR, Governor.FULL};
            for (int c = 0; c < 4; c++) {
                // Facing the viewer's left a little (crowd yaw: atan2(z, x)); the renderer's view looks at its front.
                float yaw = (float) (Math.PI / 2);
                QuadSink q = new QuadSink(out);
                if (panel++ > 0) out.append(',');
                out.append("{\"title\":\"").append(k.strain().name().toLowerCase()).append(k.stage()).append(" ").append(names[c])
                        .append(" ").append(BodyEmitter.vertices(b, tiers[c])).append("v\",\"quads\":[");
                q.first = true;
                int lost = c == 3 ? AgentEvents.LOST_ARM_L : 0;
                e.body(q, b, tiers[c], w, 0, 0, 0, yaw, 0xF000F0, 0, 1, lost, false, true);
                out.append("]}");
            }
        }
        out.append("]");
        Files.writeString(Path.of(path), out);
    }
}
