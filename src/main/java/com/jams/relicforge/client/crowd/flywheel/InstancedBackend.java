package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.client.crowd.BatchedBackend;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.horde.WoundRecord;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.crowd.gpu.GpuMesh;
import com.jams.relicforge.core.crowd.gpu.Palette;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.Vec3i;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/**
 * The GPU crowd backend (horde rework W3): each body is one Flywheel instance of a model made of its own meshes
 * ({@link BodyModel}, uploaded once), and a frame writes only its matrix palette ({@link Palette}), masks and light.
 * The vertex work moves to the GPU.
 *
 * <p>Instances live per agent and per tier; two tiers of one body show at once while it cross-dissolves (R4): each
 * carries its dither mask in the colour's alpha ({@link CrowdFrame#maskAlpha}), read by the material's cutout shader
 * (assets/relicforge/flywheel/cutout/crowd_dither.glsl), so fades need no blending. A tier that isn't drawn this frame
 * is hidden at once and deleted after {@link #GRACE} frames (its mesh stays uploaded meanwhile, so turning back or a
 * tier change costs no upload). New meshes are uploaded at most {@link #UPLOAD_VERTICES} vertices and
 * {@link #CREATE_PER_FRAME} instancers a frame; bodies past that and bodies with more parts than the palette holds are
 * handed to the batched path for the frame ({@link #drawDeferred}).
 *
 * <p>No allocation in steady state: records are pooled, the id map and the deferred list only grow; an instance (and a
 * model) is made only when a body first shows at a tier.
 */
final class InstancedBackend implements CrowdFrame.Draw {
    /** Frames a body (or a tier it left) keeps its instance, hidden, before it is deleted (about 1-2 s). */
    static final int GRACE = 120;
    /** New mesh vertices sent to Flywheel a frame (uploads run in Flywheel's draw; about 0.3 ms at ~20 ns a vertex). */
    static final int UPLOAD_VERTICES = 12000;
    /**
     * New instancers (a model per body and tier) a frame: making one is Flywheel bookkeeping on the render thread, and
     * a crowd seen for the first time asks for hundreds at once (the suspect in the 6.6 ms first-frame spike).
     */
    static final int CREATE_PER_FRAME = 24;

    private final CrowdFrame frame;
    private VisualizationContext ctx;
    private int generation = Integer.MIN_VALUE;
    private double ox, oy, oz, cx, cy, cz;
    private int frameNo;
    private int uploadLeft, createLeft;

    private final Int2ObjectOpenHashMap<Rec> byId = new Int2ObjectOpenHashMap<>();
    private Rec[] live = new Rec[64];
    private int nLive;
    private Rec[] spare = new Rec[64];
    private int nSpare;

    // Bodies for the batched path this frame.
    private Deferred[] deferred = new Deferred[16];
    private int nDeferred;

    // Last frame's counts.
    int instancesShown, uploadedVertices, deferredCount, created, deleted, gpuVertices;
    /** Time spent making instancers and instances this frame (ns). */
    long createNs;

    InstancedBackend(CrowdFrame frame) {
        this.frame = frame;
    }

    /**
     * One agent's instances, one slot per tier (Governor.FULL / MID / FAR), each with the body it was made from (a
     * hero's carved copy at FULL, the bake at the others).
     */
    private static final class Rec {
        int id, slot;
        final BakedBody[] body = new BakedBody[3];
        final CrowdInstance[] inst = new CrowdInstance[3];
        final int[] used = new int[3];
        final boolean[] visible = new boolean[3];
        int lastDrawn;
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
        return nLive;
    }

    /**
     * Start of a frame: the context to make instances in (its generation changes when Flywheel rebuilt its visuals,
     * and then every old instance is gone), and the camera.
     */
    void begin(VisualizationContext context, int gen, double camX, double camY, double camZ) {
        if (context != ctx || gen != generation) {
            forget();
            ctx = context;
            generation = gen;
        }
        Vec3i o = context.renderOrigin();
        ox = o.getX();
        oy = o.getY();
        oz = o.getZ();
        cx = camX;
        cy = camY;
        cz = camZ;
        frameNo++;
        uploadLeft = UPLOAD_VERTICES;
        createLeft = CREATE_PER_FRAME;
        nDeferred = 0;
        instancesShown = uploadedVertices = created = deleted = gpuVertices = deferredCount = 0;
        createNs = 0;
    }

    @Override
    public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                     int overlay, float alpha, float mask, int lost) {
        if (body.parts > Palette.MAX_PARTS) {
            defer(body, tier, world, x, y, z, yaw, light, overlay, alpha, lost, false);
            return;
        }
        // FULL draws the mid meshes until the full bake is in (as BodyEmitter.meshes does): one model, one slot.
        int t = tier == Governor.FULL && body.full == null ? Governor.MID : tier;
        int id = frame.drawingId;
        Rec r = byId.get(id);
        if (r == null) r = add(id);
        if (r.body[t] != body && r.inst[t] != null) {
            // A new bake or carving at this tier: its model is another one.
            r.inst[t].delete();
            r.inst[t] = null;
            r.visible[t] = false;
            deleted++;
        }
        CrowdInstance in = r.inst[t];
        if (in == null) {
            int v = GpuMesh.vertices(body, t);
            if (v > uploadLeft || createLeft <= 0) {
                // No upload left this frame: keep drawing a tier it already has (not one drawn already this frame),
                // else the batched path draws it.
                int alt = -1;
                for (int q : FALLBACK) {
                    if (r.inst[q] != null && r.used[q] != frameNo && r.body[q] == body) { alt = q; break; }
                }
                if (alt < 0) {
                    defer(body, tier, world, x, y, z, yaw, light, overlay, alpha, lost, false);
                    return;
                }
                t = alt;
                in = r.inst[t];
            } else {
                long c0 = System.nanoTime();
                uploadLeft -= v;
                createLeft--;
                uploadedVertices += v;
                in = ctx.instancerProvider().instancer(CrowdInstanceType.TYPE, new BodyModel(body, t)).createInstance();
                r.inst[t] = in;
                r.body[t] = body;
                created++;
                createNs += System.nanoTime() - c0;
            }
        }
        r.used[t] = frameNo;
        r.visible[t] = true;
        r.lastDrawn = frameNo;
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
        gpuVertices += GpuMesh.vertices(body, t);
    }

    /** Tiers tried, in order, when a body's own tier has no instance and none can be made this frame. */
    private static final int[] FALLBACK = {Governor.MID, Governor.FAR, Governor.FULL};

    /** End of a frame: hide what wasn't drawn, delete what has been unused for {@link #GRACE} frames. */
    void end() {
        for (int k = nLive - 1; k >= 0; k--) {
            Rec r = live[k];
            if (frameNo - r.lastDrawn > GRACE) {
                remove(r);
                continue;
            }
            for (int t = 0; t < 3; t++) {
                CrowdInstance in = r.inst[t];
                if (in == null || r.used[t] == frameNo) continue;
                if (r.visible[t]) {
                    in.hide();
                    r.visible[t] = false;
                }
                if (frameNo - r.used[t] > GRACE) {
                    in.delete();
                    r.inst[t] = null;
                    r.body[t] = null;
                    deleted++;
                }
            }
        }
    }

    /** Deletes every instance (the crowd went back to the batched path while Flywheel is still on). */
    void release() {
        for (int k = nLive - 1; k >= 0; k--) remove(live[k]);
        nDeferred = 0;
    }

    /** Drops every instance without touching it: Flywheel already took them down with the old context. */
    void forget() {
        for (int k = nLive - 1; k >= 0; k--) {
            Rec r = live[k];
            for (int t = 0; t < 3; t++) r.inst[t] = null;
            remove(r);
        }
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

    private Rec add(int id) {
        Rec r = nSpare > 0 ? spare[--nSpare] : new Rec();
        r.id = id;
        for (int t = 0; t < 3; t++) {
            r.body[t] = null;
            r.used[t] = Integer.MIN_VALUE / 2;
            r.visible[t] = false;
        }
        r.lastDrawn = frameNo;
        if (nLive == live.length) live = java.util.Arrays.copyOf(live, nLive * 2);
        r.slot = nLive;
        live[nLive++] = r;
        byId.put(id, r);
        return r;
    }

    private void drop(Rec r) {
        for (int t = 0; t < 3; t++) {
            if (r.inst[t] != null) {
                r.inst[t].delete();
                r.inst[t] = null;
                deleted++;
            }
            r.body[t] = null;
            r.visible[t] = false;
        }
    }

    private void remove(Rec r) {
        drop(r);
        byId.remove(r.id);
        int s = r.slot;
        Rec last = live[--nLive];
        live[s] = last;
        last.slot = s;
        live[nLive] = null;
        if (nSpare == spare.length) spare = java.util.Arrays.copyOf(spare, nSpare * 2);
        spare[nSpare++] = r;
    }
}
