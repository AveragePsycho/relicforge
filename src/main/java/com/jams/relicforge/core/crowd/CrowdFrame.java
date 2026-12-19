package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.Horde;

/**
 * One frame of the crowd (horde rework W2), everything but the Minecraft glue: playback and culling, the governor's
 * tiers, clips and pose, and the draw calls, in that order. The client's CrowdRenderer feeds it the camera, a frustum
 * matrix, light and a backend; the offline bench (tools/crowd_bench) feeds it fakes and times the very same code.
 *
 * <p>No allocation in steady state: every array is owned here and grows only when the crowd outgrows it; stand-ins
 * (at most {@link #STAND_INS_PER_FRAME} a frame) and bakes are the only objects made, and only for new seeds.
 */
public final class CrowdFrame implements AgentEvents.Sink {
    /** Draws one posed body (the backend). Opaque bodies all come before faint ones (alpha below 1) in a frame. */
    public interface Draw {
        void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int packedLight,
                  int overlay, float alpha, int lostMask);
    }

    /**
     * The hero layer (horde rework W6, client/crowd/hero): the nearest few bodies at full detail get planted feet,
     * clearance, reach and carved wounds. Called between pose and draw; null for none (the bench, tests).
     */
    public interface Hero {
        /** Start of a frame (not the shadow pass). */
        void begin(float t);

        /**
         * After Pose, for a FULL body: may turn parts in {@code world} (body pixels) and returns the body to draw (a
         * carved copy of it, or the same one). {@code clip}: the clip leading its pose (ClipSet).
         */
        BakedBody adjust(CrowdBodies bodies, int slot, BakedBody body, float[] world, int clip, float t);

        /** The lost mask a body is drawn with (may add BodyEmitter.NO_STUMP where it shows a carved stump). */
        int lost(int agentId, BakedBody drawn, int lost);

        /** Every event drained, before the frame's own handling. */
        void event(int agentId, byte type, int arg);
    }

    /**
     * Crowd gore (R5, client/gore/CrowdGore): sprays, stains and flying limbs for any drawn body. Every event drained
     * reaches it with the body's slot (its drawn position and facing are in {@link #bodies}); null for none.
     */
    public interface Gore {
        void event(CrowdBodies bodies, int slot, int agentId, byte type, int arg, float t);
    }

    /** Packed light at a block. */
    public interface Light {
        int at(int x, int y, int z);
    }

    public static final int STAND_INS_PER_FRAME = 4;
    /**
     * Bakes asked for but not in yet, at most: new seeds wait their turn (on stand-ins). Keeps BakeCache's queue far
     * below its capacity, so queued seeds are never the least recently used ones evicted under a crowd bigger than the
     * cache, and its queue ring never fills (a seed queued into a full ring would never bake).
     */
    public static final int MAX_PENDING = 24;
    /** A body the server has stopped talking about for this long (ticks) goes. */
    public static final long STALE_TICKS = 60;
    /** Fades: a body that went fades over this many ticks where it was last drawn; a dead one after its fall. */
    public static final float FADE_OUT = 8;
    /** The shadow pass draws far meshes only, this near. */
    public static final float SHADOW_R = 32;
    /** Heads turn to the viewer for hunting and alert bodies this near. */
    public static final float LOOK_R = 24;
    /** The full mesh is asked for this near, so it is in before the body is a hero. */
    public static final float WANT_FULL_R = 16;
    /** Draw budgets (ns) for the vertex work; the rest of the horde's share is playback, pose and FarCrowd. */
    public static final double BUDGET_NS_PLAIN = 2.0e6, BUDGET_NS_PACK = 2.6e6;
    /** Starting cost per budgeted vertex (ns), learned from then on. */
    public static final double NS_START_PLAIN = 15, NS_START_PACK = 50;

    public final CrowdBodies bodies = new CrowdBodies();
    public final Governor governor = new Governor();
    public final CrowdFrustum frustum = new CrowdFrustum();
    /** The hero layer, or null. */
    public Hero hero;
    /** Crowd gore, or null. */
    public Gore gore;

    /**
     * Corpses (R5): a body that died stays lying where it fell for {@link #CORPSE_TICKS} within {@link #CORPSE_R}
     * blocks, at most {@code corpseCap} at once (0: they fade after the fall, as before; the client sets it from the
     * gore setting). A lying body's pose is worked out once and kept: a corpse costs its draw only.
     */
    public int corpseCap = 64;
    public static final float CORPSE_TICKS = 600, CORPSE_R = 32;
    private final int[] stillId = new int[128];
    private final float[][] stillWorld = new float[128][];
    private int stillN;
    private final ClipPick pick = new ClipPick();
    private BakeCache cache;
    private float[] world = new float[16 * 12];
    /** Visible bodies: slot, and alpha. */
    private int[] vis = new int[64];
    private float[] visAlpha = new float[64];

    /** The agent whose body is being drawn (valid inside {@link Draw#body}; the GPU backend keys its instances by it). */
    public int drawingId;

    /** Overlay values (OverlayTexture.NO_OVERLAY and the red hurt flash), set by the client. */
    public int noOverlay, hurtOverlay;
    /** FarCrowd cells take over past 64 blocks (the farBloomCrowds setting); else bodies draw to 128. */
    public boolean farCells;

    /** Learned ns per budgeted vertex (EMA over ~120 frames), by whether a shader pack is on. */
    private double nsPlain = NS_START_PLAIN, nsPack = NS_START_PACK;

    // ---- last frame's results (counters and timings for PerfProbe and the bench)
    public int drawn, heroes, mids, fars, skipped, standIns, budget, planned;
    public long playNs, tierNs, poseNs, drawNs;
    /** Time each stage (nanoTime around pose and draw per body). Draw time is always measured: the governor learns it. */
    public boolean timing;

    private int frameNo;
    private float now;
    /** Cache lookups for unbaked seeds left this frame. */
    private int asks;

    public void cache(BakeCache c) {
        cache = c;
    }

    public BakeCache cache() {
        return cache;
    }

    public double nsPerVertex(boolean pack) {
        return pack ? nsPack : nsPlain;
    }

    // ------------------------------------------------------------------------------------------------- events

    @Override
    public void event(int agentId, byte type, int arg, int tick) {
        if (hero != null) hero.event(agentId, type, arg);
        int s = bodies.slot(agentId);
        if (s < 0) return;
        if (gore != null) gore.event(bodies, s, agentId, type, arg, now);
        switch (type) {
            case AgentEvents.LUNGE -> ClipPick.shot(bodies, s, ClipSet.LUNGE, now);
            case AgentEvents.GRAB -> ClipPick.shot(bodies, s, ClipSet.GRAB, now);
            case AgentEvents.HIT -> {
                ClipPick.shot(bodies, s, ClipSet.HIT, now);
                bodies.hurtUntil[s] = now + 6;
            }
            case AgentEvents.DIED -> {
                if (Float.isNaN(bodies.dieAt[s])) bodies.dieAt[s] = now;
            }
            case AgentEvents.LOST -> bodies.lost[s] = arg;
            default -> { }
        }
    }

    /** The server said these went: they fade where they are (a dying one keeps its fall). */
    public void gone(int agentId, float t) {
        int s = bodies.slot(agentId);
        if (s >= 0 && Float.isNaN(bodies.goneAt[s])) bodies.goneAt[s] = t;
    }

    // ------------------------------------------------------------------------------------------------- frame

    /**
     * One frame. {@code gameTime} whole ticks and {@code t} = gameTime + partial tick; {@code cx, cy, cz} the camera;
     * {@link #frustum} already set (or all() for the shadow pass). Returns the bodies drawn.
     */
    public int frame(long gameTime, float t, double cx, double cy, double cz, boolean shadow, boolean pack, Draw draw,
                     Light light) {
        now = t;
        frameNo++;
        CrowdBodies b = bodies;
        if (!shadow) {
            if (hero != null) hero.begin(t);
            AgentEvents.CLIENT.drain(this);
            // Drop what's done: stale, faded out, fallen and faded (or a corpse past its time).
            int corpses = 0;
            for (int i = b.n - 1; i >= 0; i--) {
                float gone = b.goneAt[i], die = b.dieAt[i];
                boolean corpse = !Float.isNaN(die) && t - die > ClipPick.FALL_TICKS && corpseKept(i, t, corpses);
                if (corpse) corpses++;
                boolean done = gameTime - b.seenAt[i] > STALE_TICKS && Float.isNaN(die) && Float.isNaN(gone)
                        || !Float.isNaN(die) && (t - die > (corpse ? CORPSE_TICKS : ClipPick.FALL_TICKS + FADE_OUT) || t < die - 1)
                        || Float.isNaN(die) && !Float.isNaN(gone) && (t - gone > FADE_OUT || t < gone - 1);
                if (done) {
                    forgetStill(b.id[i]);
                    b.remove(i);
                }
            }
        }
        drawn = heroes = mids = fars = skipped = standIns = 0;
        asks = cache == null || shadow ? 0 : Math.max(0, MAX_PENDING - cache.pending());
        playNs = tierNs = poseNs = drawNs = 0;
        long t0 = System.nanoTime();

        // 1. Playback and culling.
        float far = farCells ? Governor.FAR_R : Governor.FAR_R_NO_CELLS;
        float cut = shadow ? SHADOW_R : far * (1 + Governor.HYST);
        float cut2 = cut * cut, full2 = WANT_FULL_R * WANT_FULL_R;
        int nv = 0;
        if (vis.length < b.n) { vis = new int[b.n * 2]; visAlpha = new float[b.n * 2]; }
        governor.ensure(b.n);
        for (int i = 0; i < b.n; i++) {
            if (b.hn[i] == 0) continue;
            float die = b.dieAt[i], gone = b.goneAt[i];
            float at = !Float.isNaN(die) ? die : !Float.isNaN(gone) ? gone : t;
            if (!shadow) {
                b.play(i, at);
                b.smooth(i, at);
            }
            double dx = b.px[i] - cx, dy = b.py[i] - cy, dz = b.pz[i] - cz;
            float d2 = (float) (dx * dx + dz * dz);
            b.d2[i] = d2;
            if (d2 > cut2) { b.tier[i] = Governor.NONE; continue; }
            float alpha = 1;
            if (!Float.isNaN(die)) {
                float end = corpseKept(i, t, 0) ? CORPSE_TICKS - FADE_OUT : ClipPick.FALL_TICKS;
                alpha = Math.max(0, Math.min(1, 1 - (t - die - end) / FADE_OUT));
            }
            else if (!Float.isNaN(gone)) alpha = Math.max(0, Math.min(1, 1 - (t - gone) / FADE_OUT));
            if (alpha <= 0 || shadow && alpha < 1) continue;
            BakedBody body = body(i, d2 < full2);
            if (body == null) continue;
            float hw = body.width * 0.5f + 0.2f, h = body.height + 0.3f;
            if (!frustum.box((float) dx - hw, (float) dy - 0.3f, (float) dz - hw, (float) dx + hw, (float) dy + h, (float) dz + hw)) {
                b.tier[i] = Governor.NONE;
                continue;
            }
            vis[nv] = i;
            visAlpha[nv] = alpha;
            governor.dist[nv] = (float) Math.sqrt(d2);
            governor.vFull[nv] = body.full != null ? body.vertsFull : body.vertsMid;
            governor.vMid[nv] = body.vertsMid;
            governor.vFar[nv] = body.vertsFar;
            governor.hasFull[nv] = body.full != null;
            governor.prev[nv] = b.tier[i];
            nv++;
        }
        long t1 = System.nanoTime();
        playNs = t1 - t0;

        // 2. Tiers.
        double ns = pack ? nsPack : nsPlain;
        if (shadow) {
            for (int k = 0; k < nv; k++) governor.tier[k] = Governor.FAR;
            // Near to far order is not needed for the shadow pass.
            for (int k = 0; k < nv; k++) governor.order[k] = k;
            budget = planned = 0;
        } else {
            governor.farLine = far;
            budget = (int) ((pack ? BUDGET_NS_PACK : BUDGET_NS_PLAIN) / ns);
            planned = governor.run(nv, budget);
        }
        long t2 = System.nanoTime();
        tierNs = t2 - t1;

        // 3 + 4. Clips, pose, draw: opaque bodies near to far, then faint ones.
        long drawSum = 0, poseSum = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int j = 0; j < nv; j++) {
                int k = governor.order[j];
                int i = vis[k];
                byte tier = governor.tier[k];
                if (!shadow) b.tier[i] = tier;
                if (tier == Governor.SKIP) { if (pass == 0) skipped++; continue; }
                float alpha = visAlpha[k];
                if (pass == 0 ? alpha < 1 : alpha >= 1) continue;
                BakedBody body = b.body[i];
                long p0 = timing ? System.nanoTime() : 0;
                if (world.length < body.parts * 12) world = new float[body.parts * 24];
                pick.pick(b, i, t, body.scale);
                float headYaw = 0, headPitch = 0;
                byte st = b.state[i];
                if ((st == Horde.CHASE || st == Horde.ALERT) && b.d2[i] < LOOK_R * LOOK_R && Float.isNaN(b.dieAt[i])) {
                    double dx = cx - b.px[i], dz = cz - b.pz[i];
                    double toward = Math.toDegrees(Math.atan2(dz, dx));
                    headYaw = CrowdBodies.wrapDegrees(toward - Math.toDegrees(b.pyaw[i]));
                    double eyeY = b.py[i] + body.height * 0.9;
                    headPitch = (float) -Math.toDegrees(Math.atan2(cy - eyeY, Math.sqrt(dx * dx + dz * dz)));
                }
                boolean lying = !Float.isNaN(b.dieAt[i]) && t - b.dieAt[i] > ClipPick.FALL_TICKS + 1 && corpseCap > 0;
                float[] still = lying ? still(b.id[i], body.parts * 12) : null;
                if (still != null && stillReady(b.id[i], body)) {
                    System.arraycopy(still, 0, world, 0, body.parts * 12);
                } else {
                    Pose.compute(body, body.clips, pick.a, pick.pa, pick.b, pick.pb, pick.blend, pick.c, pick.pc, pick.wc,
                            headYaw, headPitch, world);
                    if (still != null) { System.arraycopy(world, 0, still, 0, body.parts * 12); markStill(b.id[i], body); }
                }
                int lostMask = shadow ? 0 : b.lost[i];
                if (hero != null && !shadow && tier == Governor.FULL) {
                    body = hero.adjust(b, i, body, world, pick.blend < 0.5f ? pick.a : pick.b, t);
                    lostMask = hero.lost(b.id[i], body, lostMask);
                }
                int lt = light(i, body, light);
                int overlay = b.hurtUntil[i] > t ? hurtOverlay : noOverlay;
                long p1 = System.nanoTime();
                if (timing) poseSum += p1 - p0;
                drawingId = b.id[i];
                draw.body(body, tier, world, b.px[i] - cx, b.py[i] - cy, b.pz[i] - cz, b.pyaw[i], lt, overlay, alpha,
                        lostMask);
                drawSum += System.nanoTime() - p1;
                drawn++;
                if (tier == Governor.FULL) heroes++;
                else if (tier == Governor.MID) mids++;
                else fars++;
            }
        }
        poseNs = poseSum;
        drawNs = drawSum;
        // Learn the cost of a budgeted vertex (only from frames with enough work to time).
        if (!shadow && planned > 2000) {
            double sample = drawSum / (double) planned;
            double next = ns + (sample - ns) / 120;
            next = Math.max(5, Math.min(120, next));
            if (pack) nsPack = next; else nsPlain = next;
        }
        return drawn;
    }

    /** Whether a dead body at slot i is kept as a corpse: gore on, near enough, under the cap, within its time. */
    private boolean corpseKept(int i, float t, int counted) {
        CrowdBodies b = bodies;
        return corpseCap > 0 && counted < corpseCap && b.d2[i] <= CORPSE_R * CORPSE_R && t - b.dieAt[i] < CORPSE_TICKS;
    }

    // Kept poses of lying bodies: agent id -> parts x 12 floats; a pool of arrays reused (no allocation once warm).
    private final boolean[] stillDone = new boolean[128];
    private final BakedBody[] stillBody = new BakedBody[128];

    private float[] still(int id, int len) {
        for (int k = 0; k < stillN; k++) if (stillId[k] == id) return stillWorld[k].length >= len ? stillWorld[k] : null;
        if (stillN == stillId.length) return null;
        float[] w = stillWorld[stillN];
        if (w == null || w.length < len) stillWorld[stillN] = w = new float[Math.max(len, 32 * 12)];
        stillId[stillN] = id;
        stillDone[stillN] = false;
        stillN++;
        return w;
    }

    /** Its kept pose is in, and was made for this very body (a bake swapped in while it lies poses it again). */
    private boolean stillReady(int id, BakedBody body) {
        for (int k = 0; k < stillN; k++) if (stillId[k] == id) return stillDone[k] && stillBody[k] == body;
        return false;
    }

    private void markStill(int id, BakedBody body) {
        for (int k = 0; k < stillN; k++) if (stillId[k] == id) { stillDone[k] = true; stillBody[k] = body; }
    }

    private void forgetStill(int id) {
        for (int k = 0; k < stillN; k++) {
            if (stillId[k] != id) continue;
            int last = --stillN;
            float[] w = stillWorld[k];
            stillId[k] = stillId[last];
            stillWorld[k] = stillWorld[last];
            stillDone[k] = stillDone[last];
            stillBody[k] = stillBody[last];
            stillBody[last] = null;
            stillWorld[last] = w;   // (kept for reuse)
            return;
        }
    }

    /** The body a slot draws with: its bake, a stand-in while that runs, or null (no stand-in budget left this frame). */
    private BakedBody body(int i, boolean wantFull) {
        CrowdBodies b = bodies;
        BakedBody cur = b.body[i];
        long seed = b.seed[i];
        boolean unbaked = cur == null || cur.standIn;
        if (cache != null && (unbaked ? asks > 0 : wantFull && cur.full == null)) {
            if (unbaked) asks--;
            else cache.needFull(seed);
            BakedBody got = cache.getOrQueue(seed);
            if (got != null && got != cur) {
                if (cur == null || cur.standIn) b.gait[i] = ClipPick.limps(seed) ? ClipPick.LIMPS : 0;
                b.body[i] = got;
                b.main[i] = -1;   // its own clips now: start them clean
                cur = got;
                if (wantFull && got.full == null) cache.needFull(seed);
            }
        }
        if (cur == null && standIns < STAND_INS_PER_FRAME) {
            cur = BakedBody.farOnly(seed);
            b.body[i] = cur;
            b.gait[i] = ClipPick.limps(seed) ? ClipPick.LIMPS : 0;
            standIns++;
        }
        return cur;
    }

    /** Light at chest height: sampled again every 10 frames (staggered by slot) or when the body enters a new block. */
    private int light(int i, BakedBody body, Light light) {
        CrowdBodies b = bodies;
        int x = floor(b.px[i]), y = floor(b.py[i] + body.height * 0.6), z = floor(b.pz[i]);
        if ((frameNo + i) % 10 == 0 || x != b.lightX[i] || y != b.lightY[i] || z != b.lightZ[i]) {
            b.light[i] = light.at(x, y, z);
            b.lightX[i] = x;
            b.lightY[i] = y;
            b.lightZ[i] = z;
        }
        return b.light[i];
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    /** The drawn position of an agent this frame (false if unknown). */
    public boolean position(int agentId, double[] out3) {
        int s = bodies.slot(agentId);
        if (s < 0 || bodies.hn[s] == 0) return false;
        out3[0] = bodies.px[s];
        out3[1] = bodies.py[s];
        out3[2] = bodies.pz[s];
        return true;
    }

    public void clear() {
        for (int k = 0; k < stillN; k++) stillBody[k] = null;
        stillN = 0;
        bodies.clear();
        AgentEvents.CLIENT.clear();
    }
}
