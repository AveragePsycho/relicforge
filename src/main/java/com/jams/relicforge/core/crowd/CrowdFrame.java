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
 * <p>No allocation in steady state: every array is owned here and grows only when the crowd outgrows it; bakes (on the
 * bake worker) are the only objects made, and only for new seeds. A body shows once its bake is in.
 *
 * <p>R4: a body keeps its tier while out of view; the governor changes it only for a lasting reason; a change it shows
 * is a cross-dissolve ({@link #DISSOLVE_TICKS}), bodies new past {@link #FADE_IN_FROM} fade in.
 */
public final class CrowdFrame implements AgentEvents.Sink {
    /**
     * Draws one posed body (the backend). Opaque bodies (alpha 1) all come before faint ones (alpha below 1) in a frame.
     * A body changing tier (R4) is drawn twice for a few ticks, the new tier and the old one.
     *
     * <p>{@code alpha} is for a backend that blends (the batched path: the new tier opaque at once, the old one fading
     * 1 to 0 through the translucent pass, a body fading in or out faint). {@code mask} is for one that dithers (the GPU
     * path): in [0, 1], the share of pixels kept by the "in" mask (1 = all); below 0, the "out" mask with threshold
     * {@code -mask} (pixels the "in" mask of the same threshold drops), so the two tiers of a dissolve together cover
     * every pixel once. See {@link #maskAlpha}.
     */
    public interface Draw {
        void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int packedLight,
                  int overlay, float alpha, float mask, int lostMask);

        /**
         * The next body's wound decals (WoundDecals packing, {@code n} = 0 for none), told just before every
         * {@link #body} call; a backend draws them on a FULL body only.
         */
        default void wounds(int[] pos, int[] aux, int off, int n) { }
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

    /** Stand-ins a frame, only without a bake cache (tests, tools): in game a body shows once its bake is in. */
    public static final int STAND_INS_PER_FRAME = 4;
    /** After a tier change a body holds its tier this long (ticks), unless it crosses a whole band. */
    public static final float LOCK_TICKS = 20;
    /** A tier change cross-dissolves over this many ticks; a body new to the crowd past {@link #FADE_IN_FROM} fades in. */
    public static final float DISSOLVE_TICKS = 6, FADE_IN_TICKS = 10, FADE_IN_FROM = 32;
    /** Bodies drawn twice (cross-dissolving) at once, at most; past that a change is a cut (the farthest ones). */
    public static final int MAX_DISSOLVE = 48;
    /** Frustum margin (blocks) round each body's box, so a limb or shadow at the screen edge isn't cut. */
    public static final float CULL_MARGIN = 1;
    /** tan(35 deg): tier lines are by apparent size, distance x tan(fov/2) / this (70 deg fov = plain distance). */
    public static final float TAN_35 = 0.70020753f;
    /** The window height (pixels) the lines are set for. */
    public static final float REF_HEIGHT = 1080;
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
    /** The full mesh is asked for this near (apparent blocks), so it is in before the body crosses the FULL line. */
    public static final float WANT_FULL_R = Governor.FULL_R * (1 + Governor.HYST) + 6;
    /** Draw budgets (ns) for the vertex work; the rest of the horde's share is playback, pose and FarCrowd. */
    /**
     * The batched governor may plan up to 110% of this while bodies turn into view (Governor.BAND_OVER), so these sit
     * ~12% under the draw's share of the 2.5 / 3.3 ms crowd budgets (round 3, Jams's S4: 3.6 ms p99 turning).
     */
    public static final double BUDGET_NS_PLAIN = 1.75e6, BUDGET_NS_PACK = 2.45e6;
    /**
     * The GPU path's ceiling in budgeted vertices: its CPU side costs per body, not per vertex, and the vertex work is
     * the GPU's frame time, so the lines are held to this instead of a learned CPU cost (the lead's rule, 2026-12-19,
     * until Jams's in-game bench says otherwise).
     */
    public static final int GPU_VERTS = 600_000;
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
    /**
     * Corpses' own detail ceiling (R5 review): the nearest {@link #CORPSE_FULL_N} within {@link #CORPSE_FULL_R} blocks
     * may be FULL (the ones just made, carved wounds and all), the next {@link #CORPSE_MID_N} within
     * {@link #CORPSE_MID_R} at most MID, every other FAR; and they are the first the governor steps down under pressure.
     * About 30k vertices for 64 corpses at worst.
     */
    public static final int CORPSE_FULL_N = 4, CORPSE_MID_N = 12;
    public static final float CORPSE_FULL_R = 8, CORPSE_MID_R = 16;
    private final int[] corpseK = new int[128];
    private int nCorpse;
    private final int[] stillId = new int[128];
    private final float[][] stillWorld = new float[128][];
    private int stillN;
    private final ClipPick pick = new ClipPick();
    private BakeCache cache;
    private float[] world = new float[16 * 12];
    /** Bodies in range: slot, and alpha. */
    private int[] vis = new int[64];
    private float[] visAlpha = new float[64];
    /** Unbaked bodies in range (slot, squared distance): the nearest get the bake asks. */
    private int[] want = new int[64];
    private float[] wantD2 = new float[64];
    private int nWant;
    // Faint draws, after every opaque one: the body's state copied (its pose into a pooled array).
    private int nFaint;
    // (Sized up front for every dissolve plus the fades of a crowd: growing mid-play is an allocation spike.)
    private static final int FAINT_START = 256;
    private BakedBody[] fBody = new BakedBody[FAINT_START];
    private int[] fTier = new int[FAINT_START], fLight = new int[FAINT_START], fOverlay = new int[FAINT_START],
            fLost = new int[FAINT_START], fSlot = new int[FAINT_START];
    private float[] fAlpha = new float[FAINT_START], fMask = new float[FAINT_START];
    private float[] fWorld = new float[FAINT_START * 24 * 12];
    private int fStride = 24 * 12;

    /** The agent whose body is being drawn (valid inside {@link Draw#body}; the GPU backend keys its instances by it). */
    public int drawingId;
    /**
     * The drawn body's own bake (valid inside {@link Draw#body}): a body handed in that isn't this one is a hero's
     * carved copy, which changes with every hit (the GPU path draws those on the CPU rather than make a model a hit).
     */
    public BakedBody drawingBase;
    /** Places crowd bodies' kept blows as decals (crowd wounds). */
    private final WoundDecals decals = new WoundDecals();
    /** Hangs crowd bodies' Broken arms after Pose (crowd wounds). */
    private final HangingArms hanging = new HangingArms();
    /** The ground under corpses (CorpseFit; null: corpses lie as they fell). */
    public CorpseFit.Ground ground;
    // Corpses waiting for their fit (agent ids, a ring), and the tick fits last ran.
    private final int[] fitQ = new int[256];
    private int fitHead, fitN;
    private long fitTick = Long.MIN_VALUE;
    private final float[] fitOut = new float[3];
    /** Corpse fits done (counter). */
    public int fitsDone;

    /** Overlay values (OverlayTexture.NO_OVERLAY and the red hurt flash), set by the client. */
    public int noOverlay, hurtOverlay;
    /** FarCrowd cells take over past 64 blocks (the farBloomCrowds setting); else bodies draw to 128. */
    public boolean farCells;
    /**
     * Real blocks to apparent blocks (the governor's lines): tan(fov/2) / tan(35 deg) x {@link #REF_HEIGHT} / window
     * height, set by the client each frame. Below 1 (spyglass, narrow fov, a tall window) bodies count as nearer, so a
     * body gets the detail its size on screen needs. Eased.
     */
    public float zoom = 1;
    private float zoomEased = 1;
    /** This frame draws through the GPU path (W3): budget {@link #GPU_VERTS}, FULL floor kept; else batched. */
    public boolean gpu;

    /** Learned ns per budgeted vertex (EMA over ~120 frames), by whether a shader pack is on. */
    private double nsPlain = NS_START_PLAIN, nsPack = NS_START_PACK;

    // ---- last frame's results (counters and timings for PerfProbe and the bench)
    public int drawn, heroes, mids, fars, skipped, standIns, budget, planned;
    /** Tier changes this frame, and bodies drawn twice (cross-dissolving). */
    public int flips, dissolving;
    /**
     * FAR bodies past this (apparent blocks) pose every second frame: a body there is under ~100 pixels tall at 1080p
     * and already on its coarsest mesh; its limbs moving at half the frame rate (60 Hz at 120 fps, still twice the
     * tick rate) don't show. Where it moves on screen is still worked out every frame.
     */
    public static final float HALF_POSE_R = 16;
    /** Far bodies drawn from their kept pose this frame (posed the frame before). */
    public int reused;
    /** Vertices of the old tiers of this frame's dissolves (batched: taken off the budget). */
    public int dissolveVerts;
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
                bodies.hit(s, arg);
                if (AgentEvents.hitBroken(arg)) {
                    int limb = AgentEvents.hitLimb(arg) & ~AgentEvents.LOST_HEAD;
                    bodies.broken[s] |= (byte) limb;
                }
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
        if (!shadow) runFits(gameTime);
        CrowdBodies b = bodies;
        if (shadow) return shadow(t, cx, cy, cz, draw, light);
        frameNo++;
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
        drawn = heroes = mids = fars = skipped = standIns = flips = dissolving = reused = 0;
        asks = cache == null ? 0 : Math.max(0, MAX_PENDING - cache.pending());
        playNs = tierNs = poseNs = drawNs = 0;
        zoomEased += (Math.max(0.05f, zoom) - zoomEased) * 0.15f;
        long t0 = System.nanoTime();

        // 1. Playback, range and view. Every body in range goes to the governor, culled ones too: a body keeps its
        //    tier while it is out of view, so turning round brings it back as it was.
        float far = farCells ? Governor.FAR_R : Governor.FAR_R_NO_CELLS;
        float cut = far * (1 + Governor.HYST);
        float cut2 = cut * cut, fullR = WANT_FULL_R / zoomEased, full2 = fullR * fullR;
        int nv = 0;
        nWant = 0;
        if (vis.length < b.n) {
            vis = new int[b.n * 2];
            visAlpha = new float[b.n * 2];
            want = new int[b.n * 2];
            wantD2 = new float[b.n * 2];
        }
        governor.ensure(b.n);
        nCorpse = 0;
        for (int i = 0; i < b.n; i++) {
            if (b.hn[i] == 0) continue;
            float die = b.dieAt[i], gone = b.goneAt[i];
            float at = !Float.isNaN(die) ? die : !Float.isNaN(gone) ? gone : t;
            b.play(i, at);
            b.smooth(i, at);
            double dx = b.px[i] - cx, dy = b.py[i] - cy, dz = b.pz[i] - cz;
            float d2 = (float) (dx * dx + dz * dz);
            b.d2[i] = d2;
            if (d2 > cut2) {
                // Out of range: back in, it starts over (and fades in).
                b.tier[i] = Governor.NONE;
                b.from[i] = Governor.NONE;
                continue;
            }
            float alpha = 1;
            if (!Float.isNaN(die)) {
                float end = corpseKept(i, t, 0) ? CORPSE_TICKS - FADE_OUT : ClipPick.FALL_TICKS;
                alpha = Math.max(0, Math.min(1, 1 - (t - die - end) / FADE_OUT));
            }
            else if (!Float.isNaN(gone)) alpha = Math.max(0, Math.min(1, 1 - (t - gone) / FADE_OUT));
            if (alpha <= 0) continue;
            BakedBody body = body(i, d2 < full2, d2);
            if (body == null) continue;
            float hw = body.width * 0.5f + 0.2f + CULL_MARGIN, h = body.height + 0.3f + CULL_MARGIN;
            boolean inView = frustum.box((float) dx - hw, (float) dy - 0.3f - CULL_MARGIN, (float) dz - hw,
                    (float) dx + hw, (float) dy + h, (float) dz + hw);
            vis[nv] = i;
            visAlpha[nv] = alpha;
            governor.dist[nv] = (float) Math.sqrt(d2) * zoomEased;
            boolean lyingNow = !Float.isNaN(die) && t - die > ClipPick.FALL_TICKS + 1;
            governor.ceiling[nv] = Governor.FULL;
            governor.yields[nv] = lyingNow;
            if (lyingNow && nCorpse < corpseK.length) corpseK[nCorpse++] = nv;
            else if (lyingNow) governor.ceiling[nv] = Governor.FAR;
            governor.vFull[nv] = BodyEmitter.vertices(body, Governor.FULL);
            governor.vMid[nv] = BodyEmitter.vertices(body, Governor.MID);
            governor.vFar[nv] = body.vertsFar;
            governor.hasFull[nv] = body.full != null;
            governor.prev[nv] = b.tier[i];
            governor.held[nv] = b.tier[i] != Governor.NONE && t - b.tierAt[i] < LOCK_TICKS;
            governor.culled[nv] = !inView;
            governor.fresh[nv] = inView && b.tier[i] != Governor.NONE && b.drawnFrame[i] < frameNo - 1;
            governor.off[nv] = inView ? frustum.offCentre((float) dx, (float) dy + body.height * 0.5f, (float) dz) : 1;
            nv++;
        }
        corpseCeilings();
        askBakes();
        long t1 = System.nanoTime();
        playNs = t1 - t0;

        // 2. Tiers, then each change: a cross-dissolve where it shows (nearest first, MAX_DISSOLVE at once), a fade in
        //    for a body new past FADE_IN_FROM or back from SKIP, a fade out into SKIP; a cut where nobody sees it.
        double ns = pack ? nsPack : nsPlain;
        governor.farLine = far;
        budget = gpu ? GPU_VERTS : (int) ((pack ? BUDGET_NS_PACK : BUDGET_NS_PLAIN) / ns);
        governor.fullFloor = gpu ? Governor.FULL_FLOOR_R : 0;
        governor.deadBand = !gpu;
        // The old tiers of dissolves under way are drawn too: counted for learning the cost of a vertex (taking them
        // off the budget as well made tiers hunt: dissolves cut the budget, which made more dissolves).
        int extra = 0;
        if (!gpu) {
            for (int k = 0; k < nv; k++) {
                int i = vis[k];
                byte fr = b.from[i];
                if (fr == Governor.NONE || fr == Governor.SKIP || governor.culled[k] || b.body[i] == null) continue;
                if (t - b.fromAt[i] >= b.fromLen[i]) continue;
                extra += BodyEmitter.vertices(b.body[i], fr);
            }
        }
        dissolveVerts = extra;
        governor.run(nv, budget);
        planned = governor.drawnUsed;
        int active = 0;
        for (int k = 0; k < nv; k++) {
            int i = vis[k];
            byte fr = b.from[i];
            if (fr == Governor.NONE) continue;
            if (t - b.fromAt[i] >= b.fromLen[i] || t < b.fromAt[i] - 1) b.from[i] = Governor.NONE;
            else if (fr != Governor.SKIP && b.tier[i] != Governor.SKIP) active++;
        }
        for (int j = 0; j < nv; j++) {
            int k = governor.order[j];
            int i = vis[k];
            byte nt = governor.tier[k], old = b.tier[i];
            if (nt == old) continue;
            flips++;
            b.tierAt[i] = t;
            b.tier[i] = nt;
            byte fr = Governor.NONE;
            float len = DISSOLVE_TICKS;
            boolean seen = !governor.culled[k] && b.drawnFrame[i] >= frameNo - 1;
            if (governor.culled[k]) {
                fr = Governor.NONE;
            } else if (old == Governor.NONE) {
                if (nt != Governor.SKIP && b.d2[i] > FADE_IN_FROM * FADE_IN_FROM) { fr = Governor.SKIP; len = FADE_IN_TICKS; }
            } else if (old == Governor.SKIP) {
                fr = Governor.SKIP;
            } else if (!gpu && nt < Governor.SKIP && b.body[i] != null
                    && BodyEmitter.drawTier(b.body[i], nt) == BodyEmitter.drawTier(b.body[i], old)) {
                fr = Governor.NONE;   // the same mesh either way (a body with no mid): nothing to dissolve
            } else if (seen) {
                boolean wasActive = b.from[i] != Governor.NONE && b.from[i] != Governor.SKIP;
                if (nt == Governor.SKIP) fr = old;
                else if (wasActive || active < MAX_DISSOLVE) {
                    fr = old;
                    if (!wasActive) active++;
                }
            }
            b.from[i] = fr;
            b.fromAt[i] = t;
            b.fromLen[i] = len;
        }
        long t2 = System.nanoTime();
        tierNs = t2 - t1;

        // 3 + 4. Clips, pose, draw, near to far: opaque draws at once, faint ones (fades, the old tier of a dissolve
        //    on a blending backend) kept and drawn after.
        long drawSum = 0, poseSum = 0;
        nFaint = 0;
        for (int j = 0; j < nv; j++) {
            int k = governor.order[j];
            if (governor.culled[k]) continue;
            int i = vis[k];
            byte tier = b.tier[i], fr = b.from[i];
            float p = 1;
            if (fr != Governor.NONE) {
                p = (t - b.fromAt[i]) / b.fromLen[i];
                if (p >= 1) { b.from[i] = fr = Governor.NONE; p = 1; }
                else if (p < 0) p = 0;
            }
            boolean showNew = tier != Governor.SKIP && tier != Governor.NONE;
            boolean showOld = fr != Governor.NONE && fr != Governor.SKIP;
            if (!showNew && !showOld) { skipped++; continue; }
            float alpha = visAlpha[k];
            BakedBody body = b.body[i];
            long p0 = timing ? System.nanoTime() : 0;
            if (world.length < body.parts * 12) world = new float[body.parts * 24];
            // FAR past the FAR line, nothing else drawn of it: pose every second frame (alternate halves by slot) and
            // keep it between (the lead's rule 2026-12-19: at that size half-rate motion doesn't show).
            int pl = body.parts * 12;
            boolean keep = showNew && tier == Governor.FAR && (fr == Governor.NONE || fr == Governor.SKIP)
                    && governor.dist[k] > HALF_POSE_R && pl <= CrowdBodies.POSE_KEEP && Float.isNaN(b.dieAt[i]);
            if (keep && ((i + frameNo) & 1) != 0 && b.keptBody[i] == body && b.keptFrame[i] == frameNo - 1) {
                System.arraycopy(b.keptPose, i * CrowdBodies.POSE_KEEP, world, 0, pl);
                b.keptFrame[i] = frameNo;
                reused++;
            } else {
                pose(i, body, t, cx, cy, cz);
                if (keep) {
                    System.arraycopy(world, 0, b.keptPose, i * CrowdBodies.POSE_KEEP, pl);
                    b.keptFrame[i] = frameNo;
                    b.keptBody[i] = body;
                }
            }
            int lostMask = b.lost[i];
            BakedBody heroBody = body;
            int heroLost = lostMask;
            if (hero != null && (showNew && tier == Governor.FULL || showOld && fr == Governor.FULL)) {
                heroBody = hero.adjust(b, i, body, world, pick.blend < 0.5f ? pick.a : pick.b, t);
                heroLost = hero.lost(b.id[i], heroBody, lostMask);
            }
            int lt = light(i, body, light);
            int overlay = b.hurtUntil[i] > t ? hurtOverlay : noOverlay;
            long p1 = System.nanoTime();
            if (timing) poseSum += p1 - p0;
            drawingId = b.id[i];
            drawingBase = b.body[i];
            double x = b.px[i] - cx, y = b.py[i] - cy, z = b.pz[i] - cz;
            float yaw = b.pyaw[i];
            if (showNew) {
                // Fading in from nothing: faint; else opaque at once (only the dither backend sees the "in" mask).
                float a = fr == Governor.SKIP ? p * alpha : alpha;
                float mask = fr == Governor.NONE ? alpha : p * alpha;
                BakedBody nb = tier == Governor.FULL ? heroBody : body;
                int nl = tier == Governor.FULL ? heroLost : lostMask;
                if (a >= 1) {
                    wounds(draw, i, tier, nb);
                    draw.body(nb, tier, world, x, y, z, yaw, lt, overlay, 1, mask >= 1 ? 1 : mask, nl);
                }
                else faint(i, nb, tier, lt, overlay, a, mask, nl);
            }
            if (showOld) {
                // (Below 1 even on the first frame: it goes through the faint pass, after the new tier.)
                float th = 1 - (1 - p) * alpha;
                float a = Math.min(0.99f, (1 - p) * alpha);
                BakedBody ob = fr == Governor.FULL ? heroBody : body;
                int ol = fr == Governor.FULL ? heroLost : lostMask;
                if (a > 0) faint(i, ob, fr, lt, overlay, a, th <= 0 ? 1 : -th, ol);
                if (showNew) dissolving++;
            }
            drawSum += System.nanoTime() - p1;
            b.drawnFrame[i] = frameNo;
            drawn++;
            byte counted = showNew ? tier : fr;
            if (counted == Governor.FULL) heroes++;
            else if (counted == Governor.MID) mids++;
            else fars++;
        }
        long f0 = System.nanoTime();
        // Far to near: the faint batch isn't sorted on upload (BatchedBackend), so its bodies go in painter's order.
        for (int q = nFaint - 1; q >= 0; q--) {
            int i = fSlot[q];
            drawingId = b.id[i];
            drawingBase = b.body[i];
            System.arraycopy(fWorld, q * fStride, world, 0, fBody[q].parts * 12);
            wounds(draw, i, fTier[q], fBody[q]);
            draw.body(fBody[q], fTier[q], world, b.px[i] - cx, b.py[i] - cy, b.pz[i] - cz, b.pyaw[i], fLight[q],
                    fOverlay[q], fAlpha[q], fMask[q], fLost[q]);
            fBody[q] = null;
        }
        drawSum += System.nanoTime() - f0;
        poseNs = poseSum;
        drawNs = drawSum;
        // Learn the cost of a budgeted vertex (only from frames with enough work to time).
        if (planned > 2000 && !gpu) {
            double sample = drawSum / (double) (planned + dissolveVerts);
            double next = ns + (sample - ns) / 120;
            next = Math.max(5, Math.min(120, next));
            if (pack) nsPack = next; else nsPlain = next;
        }
        return drawn;
    }

    /** The shadow pass (shader packs): far meshes of the bodies the main pass draws, this near, opaque ones only. */
    private int shadow(float t, double cx, double cy, double cz, Draw draw, Light light) {
        CrowdBodies b = bodies;
        drawn = 0;
        float r2 = SHADOW_R * SHADOW_R;
        for (int i = 0; i < b.n; i++) {
            byte tier = b.tier[i];
            if (b.hn[i] == 0 || tier == Governor.NONE || tier == Governor.SKIP || b.d2[i] > r2) continue;
            if (!Float.isNaN(b.dieAt[i]) || !Float.isNaN(b.goneAt[i])) continue;
            BakedBody body = b.body[i];
            if (body == null) continue;
            if (world.length < body.parts * 12) world = new float[body.parts * 24];
            pick.pick(b, i, t, body.scale);
            Pose.compute(body, body.clips, pick.a, pick.pa, pick.b, pick.pb, pick.blend, pick.c, pick.pc, pick.wc, 0, 0, pick.sway, pick.legA(), pick.legB(), world);
            pick.shiftPile(body, world);
            drawingId = b.id[i];
            drawingBase = b.body[i];
            draw.wounds(null, null, 0, 0);
            draw.body(body, Governor.FAR, world, b.px[i] - cx, b.py[i] - cy, b.pz[i] - cz, b.pyaw[i], light(i, body, light),
                    noOverlay, 1, 1, 0);
            drawn++;
        }
        return drawn;
    }

    /**
     * Tells the backend slot i's wound decals before it draws {@code drawn} at {@code tier}: FULL only, and only on the
     * crowd's own bake (a hero's carved copy shows the same blows cut in). Places them first if the record or the bake
     * changed since.
     */
    private void wounds(Draw draw, int i, int tier, BakedBody drawn) {
        CrowdBodies b = bodies;
        if (tier != Governor.FULL || b.nHits[i] == 0 || drawn != b.body[i]) {
            draw.wounds(null, null, 0, 0);
            return;
        }
        if (b.decalFor[i] != drawn) decals.place(b, i, drawn);
        draw.wounds(b.decalPos, b.decalAux, i * com.jams.relicforge.core.horde.WoundRecord.KEEP, b.decalN[i]);
    }

    /**
     * Slot s's body as it stands now (its clips at the frame's time, Broken arms hanging) into {@code out}, body px:
     * where gibs leave from (crowd wounds). False when it has no body yet or out is too short.
     */
    public boolean poseNow(int s, float[] out) {
        CrowdBodies b = bodies;
        if (s < 0 || s >= b.n) return false;
        BakedBody body = b.body[s];
        if (body == null || out.length < body.parts * 12 || b.hn[s] == 0) return false;
        pick.pick(b, s, now, body.scale);
        Pose.compute(body, body.clips, pick.a, pick.pa, pick.b, pick.pb, pick.blend, pick.c, pick.pc, pick.wc, 0, 0, pick.sway, pick.legA(), pick.legB(), out);
        pick.shiftPile(body, out);
        if (b.broken[s] != 0) hanging.apply(body, out, b.broken[s] & ~b.lost[s], b.pstride[s], b.pspeed[s], now, b.seed[s]);
        return true;
    }

    /** Clips and pose for slot i into {@link #world}: heads turn to the viewer for hunting and alert bodies near. */
    private void pose(int i, BakedBody body, float t, double cx, double cy, double cz) {
        CrowdBodies b = bodies;
        pick.pick(b, i, t, body.scale);
        byte st = b.state[i];
        // Each turns its head to the viewer in its own time (some alert ones not at all), and otherwise leads its turns
        // with it: never a crowd snapping round as one.
        boolean wants = (st == Horde.CHASE || st == Horde.ALERT) && b.d2[i] < LOOK_R * LOOK_R && Float.isNaN(b.dieAt[i]);
        float lw = b.look(i, t, wants, st == Horde.ALERT);
        float headYaw = b.turnLead(i) * (1 - lw), headPitch = 0;
        if (lw > 0.001f) {
            double dx = cx - b.px[i], dz = cz - b.pz[i];
            double toward = Math.toDegrees(Math.atan2(dz, dx));
            headYaw += lw * CrowdBodies.wrapDegrees(toward - Math.toDegrees(b.pyaw[i]));
            double eyeY = b.py[i] + body.height * 0.9;
            headPitch = lw * (float) -Math.toDegrees(Math.atan2(cy - eyeY, Math.sqrt(dx * dx + dz * dz)));
        }
        boolean lying = !Float.isNaN(b.dieAt[i]) && t - b.dieAt[i] > ClipPick.FALL_TICKS + 1 && corpseCap > 0;
        float[] still = lying ? still(b.id[i], body.parts * 12) : null;
        if (still != null && stillReady(b.id[i], body)) {
            System.arraycopy(still, 0, world, 0, body.parts * 12);
            return;
        }
        if (still != null) {
            Pose.compute(body, body.clips, pick.a, pick.pa, pick.b, pick.pb, pick.blend, pick.c, pick.pc, pick.wc, 0, 0, pick.sway, pick.legA(), pick.legB(), world);
            if (b.fit[i] == 2) CorpseFit.apply(body, world, b.fitPitch[i], b.fitRoll[i], b.fitDrop[i]);
            else if (b.fit[i] == 0 && fitN < fitQ.length) {
                b.fit[i] = 1;
                fitQ[(fitHead + fitN++) % fitQ.length] = b.id[i];
            }
            System.arraycopy(world, 0, still, 0, body.parts * 12);
            markStill(b.id[i], body);
            return;
        }
        Pose.compute(body, body.clips, pick.a, pick.pa, pick.b, pick.pb, pick.blend, pick.c, pick.pc, pick.wc,
                headYaw, headPitch, pick.sway, pick.legA(), pick.legB(), world);
        pick.shiftPile(body, world);
        if (b.broken[i] != 0 && Float.isNaN(b.dieAt[i])) {
            hanging.apply(body, world, b.broken[i] & ~b.lost[i], b.pstride[i], b.pspeed[i], t, b.seed[i]);
        }
        if (still != null) { System.arraycopy(world, 0, still, 0, body.parts * 12); markStill(b.id[i], body); }
    }

    /**
     * Fits waiting corpses to the ground, at most {@link CorpseFit#PER_TICK} a tick (once a tick, whatever the frame
     * rate): a mass kill queues instead of spiking. Each fit tilts the corpse's kept pose once.
     */
    private void runFits(long tick) {
        if (tick == fitTick) return;
        fitTick = tick;
        CrowdBodies b = bodies;
        for (int done = 0; done < CorpseFit.PER_TICK && fitN > 0; ) {
            int id = fitQ[fitHead];
            fitHead = (fitHead + 1) % fitQ.length;
            fitN--;
            int s = b.slot(id);
            if (s < 0 || b.fit[s] != 1 || b.body[s] == null) continue;
            done++;
            b.fit[s] = 2;
            float[] still = null;
            for (int k = 0; k < stillN; k++) if (stillId[k] == id && stillDone[k]) still = stillWorld[k];
            if (still == null || ground == null) { b.fitPitch[s] = b.fitRoll[s] = b.fitDrop[s] = 0; continue; }
            BakedBody body = b.body[s];
            CorpseFit.fit(body, still, b.px[s], b.py[s], b.pz[s], b.pyaw[s], ground, fitOut);
            b.fitPitch[s] = fitOut[0];
            b.fitRoll[s] = fitOut[1];
            b.fitDrop[s] = fitOut[2];
            CorpseFit.apply(body, still, fitOut[0], fitOut[1], fitOut[2]);
            fitsDone++;
        }
    }

    /** Each lying corpse's ceiling by its rank among them, nearest first (at most 128 ranked: O(n^2), no sort, no allocation). */
    private void corpseCeilings() {
        for (int a = 0; a < nCorpse; a++) {
            int k = corpseK[a];
            float d2 = bodies.d2[vis[k]];
            int rank = 0;
            for (int c = 0; c < nCorpse; c++) {
                if (c == a) continue;
                float o = bodies.d2[vis[corpseK[c]]];
                if (o < d2 || o == d2 && c < a) rank++;
            }
            governor.ceiling[k] = rank < CORPSE_FULL_N && d2 < CORPSE_FULL_R * CORPSE_FULL_R ? Governor.FULL
                    : rank < CORPSE_FULL_N + CORPSE_MID_N && d2 < CORPSE_MID_R * CORPSE_MID_R ? Governor.MID : Governor.FAR;
        }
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

    /** Keeps a faint draw (and the pose in {@link #world}) for after the opaque ones. */
    private void faint(int slot, BakedBody body, int tier, int light, int overlay, float alpha, float mask, int lost) {
        int need = body.parts * 12;
        if (need > fStride) {
            // Wider bodies than seen so far: restride (rare; only as the crowd's data grows).
            float[] w = new float[Math.max(fBody.length, nFaint + 1) * need];
            for (int q = 0; q < nFaint; q++) System.arraycopy(fWorld, q * fStride, w, q * need, fStride);
            fWorld = w;
            fStride = need;
        }
        if (nFaint == fBody.length) {
            int c = nFaint * 2;
            fBody = java.util.Arrays.copyOf(fBody, c);
            fTier = java.util.Arrays.copyOf(fTier, c);
            fLight = java.util.Arrays.copyOf(fLight, c);
            fOverlay = java.util.Arrays.copyOf(fOverlay, c);
            fLost = java.util.Arrays.copyOf(fLost, c);
            fSlot = java.util.Arrays.copyOf(fSlot, c);
            fAlpha = java.util.Arrays.copyOf(fAlpha, c);
            fMask = java.util.Arrays.copyOf(fMask, c);
        }
        if (fWorld.length < (nFaint + 1) * fStride) fWorld = java.util.Arrays.copyOf(fWorld, fBody.length * fStride);
        System.arraycopy(world, 0, fWorld, nFaint * fStride, need);
        fBody[nFaint] = body;
        fTier[nFaint] = tier;
        fLight[nFaint] = light;
        fOverlay[nFaint] = overlay;
        fLost[nFaint] = lost;
        fSlot[nFaint] = slot;
        fAlpha[nFaint] = alpha;
        fMask[nFaint] = mask;
        nFaint++;
    }

    /**
     * A dither mask as the GPU path carries it in the instance colour's alpha (the cutout shader
     * assets/relicforge/flywheel/cutout/crowd_dither.glsl reads it back; texels are fully opaque or fully clear):
     * 1 = drawn whole; [0.5, 0.95] = "in" mask keeping (a - 0.5) / 0.45 of the pixels; [0.06, 0.46] = "out" mask with
     * threshold (a - 0.06) / 0.4. Returns the alpha byte.
     */
    public static int maskAlpha(float mask) {
        if (mask >= 0.999f) return 255;
        float a;
        if (mask >= 0) a = 0.5f + 0.45f * mask;
        else a = 0.06f + 0.4f * Math.min(1, -mask);
        return Math.round(a * 255);
    }

    /** The share of pixels a mask keeps at 4x4 Bayer cell {@code d} in [0, 16), as the shader decides (for tests). */
    public static boolean maskKeeps(int alphaByte, int cell) {
        float a = alphaByte / 255f;
        if (a < 0.04f) return false;
        if (a > 0.97f) return true;
        float d = (BAYER[cell] + 0.5f) / 16f;
        if (a >= 0.48f) return d < (a - 0.5f) / 0.45f;
        return d >= (a - 0.06f) / 0.4f;
    }

    /** The 4x4 Bayer matrix, row by row (the shader has the same). */
    public static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    /** The body a slot draws with: its bake, or null while that runs (asked for nearest first, {@link #askBakes}). */
    private BakedBody body(int i, boolean wantFull, float d2) {
        CrowdBodies b = bodies;
        BakedBody cur = b.body[i];
        long seed = b.seed[i];
        boolean unbaked = cur == null || cur.standIn;
        if (cache != null) {
            if (unbaked) {
                if (asks > 0) {
                    want[nWant] = i;
                    wantD2[nWant] = d2;
                    nWant++;
                }
            } else if (wantFull && cur.full == null) {
                cache.needFull(seed);
                BakedBody got = cache.getOrQueue(seed);
                if (got != null && got != cur) {
                    b.body[i] = got;
                    b.main[i] = -1;   // its own clips now: start them clean
                    cur = got;
                }
            }
        } else if (cur == null && standIns < STAND_INS_PER_FRAME) {
            // No cache (tests, tools): the stand-in figure. In game nothing is built on the render thread.
            cur = BakedBody.farOnly(seed);
            b.body[i] = cur;
            b.gait[i] = ClipPick.limps(seed) ? ClipPick.LIMPS : 0;
            standIns++;
        }
        return cur;
    }

    /** The nearest unbaked bodies ask for their bakes (as many as the queue takes); they show from the next frame. */
    private void askBakes() {
        CrowdBodies b = bodies;
        while (asks > 0 && nWant > 0) {
            int best = 0;
            for (int q = 1; q < nWant; q++) if (wantD2[q] < wantD2[best]) best = q;
            int i = want[best];
            want[best] = want[--nWant];
            wantD2[best] = wantD2[nWant];
            asks--;
            long seed = b.seed[i];
            BakedBody got = cache.getOrQueue(seed);
            if (got != null && got != b.body[i]) {
                b.gait[i] = ClipPick.limps(seed) ? ClipPick.LIMPS : 0;
                b.body[i] = got;
                b.main[i] = -1;
                if (Math.sqrt(b.d2[i]) * zoomEased < WANT_FULL_R && got.full == null) cache.needFull(seed);
            }
        }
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
