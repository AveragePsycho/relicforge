package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.client.crowd.BatchedBackend;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.horde.WoundRecord;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.crowd.gpu.GpuMesh;
import com.jams.relicforge.core.crowd.gpu.ModelLedger;
import com.jams.relicforge.core.crowd.gpu.OriginGuard;
import com.jams.relicforge.core.crowd.gpu.Palette;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.core.Vec3i;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/**
 * The GPU crowd backend (horde rework W3): each body is one Flywheel instance of a model made of its own meshes
 * ({@link BodyModel}, uploaded once), and a frame writes only its matrix palette ({@link Palette}), masks and light.
 * The vertex work moves to the GPU.
 *
 * <p>Models are kept by {@link ModelLedger}: per agent one of its own mesh (FULL and MID both draw it) and one FAR, made
 * and dropped only on its step frames, which come only when bodies wait for a model: Flywheel rewrites its whole mesh
 * pool whenever a mesh comes or goes (round 7). A body whose model isn't there yet, a hero's carved copy (a new
 * mesh a hit) and a body with more parts than the palette holds are drawn by the batched path for the frame
 * ({@link #drawDeferred}). Each model holds an instance per tier it is drawn at (two while it cross-dissolves, R4:
 * each carries its dither mask in the colour's alpha, {@link CrowdFrame#maskAlpha}). An instance not drawn this frame
 * is hidden in place (all parts folded, sphere out of view), never taken out of its instancer: an empty instancer is
 * deleted by Flywheel, and its mesh with it.
 *
 * <p>No allocation in steady state: a model (and its record) is made only on a step, the deferred list only grows.
 */
final class InstancedBackend implements CrowdFrame.Draw {
    private final CrowdFrame frame;
    final ModelLedger ledger = new ModelLedger();
    /** Round 7 fix: our instances must not outlive a render-origin move (see {@link OriginGuard}). */
    final OriginGuard origin = new OriginGuard();
    private VisualizationContext ctx;
    private int generation = Integer.MIN_VALUE;
    private double ox, oy, oz, cx, cy, cz;
    private int frameNo;

    // Bodies for the batched path this frame.
    private Deferred[] deferred = new Deferred[16];
    private int nDeferred;

    // Last frame's counts.
    int instancesShown, uploadedVertices, deferredCount, created, deleted, gpuVertices;
    /** Instances deleted because Flywheel moved its origin under them (or was about to), and the held instances left
     *  showing that weren't written this frame (must be 0: bench counter count.crowd.gpu.stale). */
    int orphans, stale;
    /** Time spent making models and instances this frame (ns). */
    long createNs;

    InstancedBackend(CrowdFrame frame) {
        this.frame = frame;
    }

    /** A model on the GPU and its instances, one per tier (Governor.FULL / MID / FAR) it is drawn at. */
    private static final class Held {
        final BodyModel model;
        final CrowdInstance[] inst = new CrowdInstance[3];
        final int[] used = new int[3];
        final boolean[] visible = new boolean[3];

        Held(BodyModel model) {
            this.model = model;
        }
    }

    private static final class Deferred {
        BakedBody body;
        /** Only its caps and decals (the GPU draws its meshes). */
        boolean extrasOnly;
        final int[] pos = new int[WoundRecord.KEEP], aux = new int[WoundRecord.KEEP];
        int nDecals;
        int tier, light, overlay, lost;
        float[] world = new float[Palette.FLOATS];
        double x, y, z;
        float yaw, alpha;
    }

    // The next body's wound decals (CrowdFrame.Draw.wounds).
    private int[] wPos, wAux;
    private int wOff, wN;

    @Override
    public void wounds(int[] pos, int[] aux, int off, int n) {
        wPos = pos;
        wAux = aux;
        wOff = off;
        wN = pos == null ? 0 : n;
    }

    int live() {
        return ledger.poolVerts > 0 ? 1 : 0;
    }

    /**
     * Start of a frame: the context to make instances in (its generation changes when Flywheel rebuilt its visuals,
     * and then every old instance is gone), and the camera.
     */
    void begin(VisualizationContext context, int gen, double camX, double camY, double camZ) {
        orphans = 0;
        if (context != ctx) {
            // Another engine: the old one went with its instancers.
            forget();
            ctx = context;
            generation = gen;
            origin.moved();
        } else if (gen != generation) {
            // Same engine, visuals recreated: Flywheel moved its render origin and cleared its instancers. The indirect
            // backend's clear neither counts our instances out nor rewrites the GPU's page table, so unless we delete
            // them they draw on from old-origin data, displaced, for good (OriginGuard). Delete them all.
            orphans += deleteAll();
            origin.late += orphans;
            generation = gen;
            origin.moved();
        }
        Vec3i o = context.renderOrigin();
        ox = o.getX();
        oy = o.getY();
        oz = o.getZ();
        // The move coming next frame: let go of everything now, so the move finds nothing of ours (bodies draw on the
        // processor until their models are back, at most a quarter second).
        if (ledger.top() > 0 && origin.moveComing(ox, oy, oz, camX, camY, camZ)) orphans += deleteAll();
        cx = camX;
        cy = camY;
        cz = camZ;
        frameNo++;
        ledger.begin(frameNo);
        nDeferred = 0;
        instancesShown = uploadedVertices = created = deleted = gpuVertices = deferredCount = 0;
        createNs = 0;
    }

    @Override
    public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                     int overlay, float alpha, float mask, int lost) {
        // A hero's carved copy is a new mesh with every hit: on the CPU, not a model a hit.
        if (body.parts > Palette.MAX_PARTS || body != frame.drawingBase) {
            wN = Math.min(wN, WoundRecord.KEEP);
            defer(body, tier, world, x, y, z, yaw, light, overlay, alpha, lost, false);
            wN = 0;
            return;
        }
        int mt = ModelLedger.modelTier(body, tier);
        int v = GpuMesh.vertices(body, mt);
        int id = frame.drawingId;
        int h = ledger.use(id, mt, BodyEmitter.meshes(body, mt), body, v);
        if (ledger.superseded >= 0) hideAll((Held) ledger.payload(ledger.superseded));
        if (h < 0) {
            // No model yet (made on the next step): drawn on the CPU this frame, nothing pops.
            defer(body, tier, world, x, y, z, yaw, light, overlay, alpha, lost, false);
            wN = 0;
            return;
        }
        Held m = (Held) ledger.payload(h);
        CrowdInstance in;
        if (m == null || m.inst[tier] == null) {
            long c0 = System.nanoTime();
            if (m == null) {
                m = new Held(new BodyModel(body, mt));
                ledger.payload(h, m);
                uploadedVertices += v;
                created++;
            }
            // A second tier of a model with an instance already: same instancer, nothing uploaded.
            m.inst[tier] = ctx.instancerProvider().instancer(CrowdInstanceType.TYPE, m.model).createInstance();
            createNs += System.nanoTime() - c0;
        }
        in = m.inst[tier];
        m.used[tier] = frameNo;
        m.visible[tier] = true;
        // Camera-relative in, drawing-origin-relative out.
        double wx = x + cx - ox, wy = y + cy - oy, wz = z + cz - oz;
        Palette.compute(body, world, wx, wy, wz, yaw, in.rows);
        in.parts = body.parts;
        int hidden = Palette.hiddenMask(body, lost);
        in.hidden = hidden;
        // Caps (one flat quad where a part was cut) and wound decals go through the CPU emitter (crowd wounds): no stump
        // boxes on the GPU, and the instance layout stays as it was.
        in.stumps = 0;
        if ((lost & ~BodyEmitter.NO_STUMP) != 0 || wN > 0 && tier == Governor.FULL) {
            float a = Math.min(alpha, mask >= 0 ? mask : alpha);
            if (a > 0.02f) defer(body, tier, world, x, y, z, yaw, light, overlay, a, lost, true);
        }
        wN = 0;
        in.light = light;
        in.overlay = overlay;
        in.argb = CrowdFrame.maskAlpha(mask) << 24 | 0xFFFFFF;
        in.sx = (float) wx;
        in.sy = (float) (wy + body.height * 0.5);
        in.sz = (float) wz;
        in.sr = Palette.radius(body);
        double my = y + body.height * 0.5;
        in.lift = com.jams.relicforge.core.bake.BodyBaker.liftScale(Math.sqrt(x * x + my * my + z * z));
        in.setChanged();
        instancesShown++;
        gpuVertices += v;
    }

    private static void hideAll(Held m) {
        if (m == null) return;
        for (int t = 0; t < 3; t++) {
            if (m.inst[t] != null && m.visible[t]) {
                m.inst[t].hide();
                m.visible[t] = false;
            }
        }
    }

    /** End of a frame: hide what wasn't drawn; on a step, delete the models the ledger drops (with their instances). */
    void end() {
        for (int h = 0, n = ledger.top(); h < n; h++) {
            if (!ledger.exists(h)) continue;
            Held m = (Held) ledger.payload(h);
            if (m == null) continue;
            for (int t = 0; t < 3; t++) {
                CrowdInstance in = m.inst[t];
                if (in != null && m.visible[t] && m.used[t] != frameNo) {
                    in.hide();
                    m.visible[t] = false;
                }
            }
        }
        int k = ledger.end();
        for (int i = 0; i < k; i++) drop((Held) ledger.payload(ledger.doomed(i)));
        ledger.release();
        // Every instance still showing must have been written this frame.
        stale = 0;
        for (int h = 0, n = ledger.top(); h < n; h++) {
            if (!ledger.exists(h)) continue;
            Held m = (Held) ledger.payload(h);
            if (m == null) continue;
            for (int t = 0; t < 3; t++) if (m.inst[t] != null && m.visible[t] && m.used[t] != frameNo) stale++;
        }
    }

    private void drop(Held m) {
        if (m == null) return;
        for (int t = 0; t < 3; t++) {
            if (m.inst[t] != null) {
                m.inst[t].delete();
                m.inst[t] = null;
                deleted++;
            }
        }
    }

    /** Deletes every instance (the crowd went back to the batched path while Flywheel is still on). */
    void release() {
        deleteAll();
        nDeferred = 0;
    }

    /** Deletes every instance we hold and forgets the models; returns how many instances. */
    private int deleteAll() {
        int before = deleted;
        for (int h = 0, n = ledger.top(); h < n; h++) if (ledger.exists(h)) drop((Held) ledger.payload(h));
        ledger.clear();
        return deleted - before;
    }

    /** Drops every instance without touching it: Flywheel already took them down with the old context. */
    void forget() {
        ledger.clear();
        ctx = null;
    }

    /** The bodies this frame left to the batched path, drawn with it (main pass, AFTER_ENTITIES). */
    void drawDeferred(RenderLevelStageEvent event, BatchedBackend batched) {
        if (nDeferred == 0) return;
        batched.begin(event, false);
        // Opaque ones first, then faint ones (the batched backend's order).
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < nDeferred; i++) {
                Deferred d = deferred[i];
                if (pass == 0 ? d.alpha < 1 : d.alpha >= 1) continue;
                batched.wounds(d.pos, d.aux, 0, d.nDecals);
                if (d.extrasOnly) batched.extras(d.body, d.tier, d.world, d.x, d.y, d.z, d.yaw, d.light, d.overlay, d.alpha, d.lost);
                else batched.body(d.body, d.tier, d.world, d.x, d.y, d.z, d.yaw, d.light, d.overlay, d.alpha, 1, d.lost);
            }
        }
        for (int i = 0; i < nDeferred; i++) deferred[i].body = null;
        batched.end();
        nDeferred = 0;
    }

    private void defer(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                       int overlay, float alpha, int lost, boolean extrasOnly) {
        if (nDeferred == deferred.length) deferred = java.util.Arrays.copyOf(deferred, nDeferred * 2);
        Deferred d = deferred[nDeferred];
        if (d == null) deferred[nDeferred] = d = new Deferred();
        int n = body.parts * 12;
        if (d.world.length < n) d.world = new float[n];
        System.arraycopy(world, 0, d.world, 0, n);
        d.body = body;
        d.tier = tier;
        d.x = x;
        d.y = y;
        d.z = z;
        d.yaw = yaw;
        d.light = light;
        d.overlay = overlay;
        d.alpha = alpha;
        d.lost = lost;
        d.extrasOnly = extrasOnly;
        d.nDecals = tier == Governor.FULL ? Math.min(wN, WoundRecord.KEEP) : 0;
        if (d.nDecals > 0) {
            System.arraycopy(wPos, wOff, d.pos, 0, d.nDecals);
            System.arraycopy(wAux, wOff, d.aux, 0, d.nDecals);
        }
        nDeferred++;
        if (!extrasOnly) deferredCount++;
    }
}
