package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.client.crowd.BatchedBackend;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.BodyEmitter;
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
 * <p>Instances live per agent and per tier. A body that isn't drawn this frame is hidden at once and deleted after
 * {@link #GRACE} frames (its mesh stays uploaded meanwhile, so turning back or a tier flip costs no upload). New meshes
 * are uploaded at most {@link #UPLOAD_VERTICES} vertices a frame; bodies past that, faint (fading) bodies and bodies
 * with more parts than the palette holds are handed to the batched path for the frame ({@link #drawDeferred}).
 *
 * <p>No allocation in steady state: records are pooled, the id map and the deferred list only grow; an instance (and a
 * model) is made only when a body first shows at a tier.
 */
final class InstancedBackend implements CrowdFrame.Draw {
    /** Frames a body (or a tier it left) keeps its instance, hidden, before it is deleted (about 1-2 s). */
    static final int GRACE = 120;
    /** New mesh vertices sent to Flywheel a frame (uploads run in Flywheel's draw; about 0.3 ms at ~20 ns a vertex). */
    static final int UPLOAD_VERTICES = 12000;

    private final CrowdFrame frame;
    private VisualizationContext ctx;
    private int generation = Integer.MIN_VALUE;
    private double ox, oy, oz, cx, cy, cz;
    boolean tint;
    private int frameNo;
    private int uploadLeft;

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

    InstancedBackend(CrowdFrame frame) {
        this.frame = frame;
    }

    /** One agent's instances, one slot per tier (Governor.FULL / MID / FAR). */
    private static final class Rec {
        int id, slot;
        BakedBody body;
        final CrowdInstance[] inst = new CrowdInstance[3];
        final int[] used = new int[3];
        int shown = -1;
        int lastDrawn;
    }

    private static final class Deferred {
        BakedBody body;
        int tier, light, overlay, lost;
        float[] world = new float[Palette.FLOATS];
        double x, y, z;
        float yaw, alpha;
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
        nDeferred = 0;
        instancesShown = uploadedVertices = created = deleted = gpuVertices = deferredCount = 0;
    }

    @Override
    public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                     int overlay, float alpha, int lost) {
        if (alpha < 1 || body.parts > Palette.MAX_PARTS) {
            defer(body, tier, world, x, y, z, yaw, light, overlay, alpha, lost);
            return;
        }
        // FULL draws the mid meshes until the full bake is in (as BodyEmitter.meshes does): one model, one slot.
        int t = tier == Governor.FULL && body.full == null ? Governor.MID : tier;
        int id = frame.drawingId;
        Rec r = byId.get(id);
        if (r == null) r = add(id);
        if (r.body != body) {
            drop(r);
            r.body = body;
        }
        CrowdInstance in = r.inst[t];
        if (in == null) {
            int v = GpuMesh.vertices(body, t);
            if (v > uploadLeft) {
                // No upload left this frame: keep drawing a tier it already has, else the batched path draws it.
                int alt = r.shown >= 0 && r.inst[r.shown] != null ? r.shown : r.inst[Governor.MID] != null ? Governor.MID
                        : r.inst[Governor.FAR] != null ? Governor.FAR : r.inst[Governor.FULL] != null ? Governor.FULL : -1;
                if (alt < 0) {
                    defer(body, tier, world, x, y, z, yaw, light, overlay, alpha, lost);
                    return;
                }
                t = alt;
                in = r.inst[t];
            } else {
                uploadLeft -= v;
                uploadedVertices += v;
                in = ctx.instancerProvider().instancer(CrowdInstanceType.TYPE, new BodyModel(body, t)).createInstance();
                r.inst[t] = in;
                created++;
            }
        }
        if (r.shown != t) {
            if (r.shown >= 0 && r.inst[r.shown] != null) r.inst[r.shown].hide();
            r.shown = t;
        }
        r.used[t] = frameNo;
        r.lastDrawn = frameNo;
        // Camera-relative in, drawing-origin-relative out.
        double wx = x + cx - ox, wy = y + cy - oy, wz = z + cz - oz;
        Palette.compute(body, world, wx, wy, wz, yaw, in.rows);
        in.parts = body.parts;
        int hidden = Palette.hiddenMask(body, lost);
        in.hidden = hidden;
        // (A hero whose socket is carved (W6, BodyEmitter.NO_STUMP) shows no stump box.)
        in.stumps = (lost & BodyEmitter.NO_STUMP) != 0 ? 0 : Palette.stumpMask(body, hidden);
        in.light = light;
        in.overlay = overlay;
        in.argb = tint ? 0xFF4D80FF : 0xFFFFFFFF;
        in.sx = (float) wx;
        in.sy = (float) (wy + body.height * 0.5);
        in.sz = (float) wz;
        in.sr = Palette.radius(body);
        in.setChanged();
        instancesShown++;
        gpuVertices += GpuMesh.vertices(body, t);
    }

    /** End of a frame: hide what wasn't drawn, delete what has been unused for {@link #GRACE} frames. */
    void end() {
        for (int k = nLive - 1; k >= 0; k--) {
            Rec r = live[k];
            if (r.lastDrawn != frameNo) {
                if (r.shown >= 0) {
                    if (r.inst[r.shown] != null) r.inst[r.shown].hide();
                    r.shown = -1;
                }
                if (frameNo - r.lastDrawn > GRACE) remove(r);
                continue;
            }
            for (int t = 0; t < 3; t++) {
                CrowdInstance in = r.inst[t];
                if (in != null && t != r.shown && frameNo - r.used[t] > GRACE) {
                    in.delete();
                    r.inst[t] = null;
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
        boolean was = batched.emitter.tint;
        batched.emitter.tint = tint;
        for (int i = 0; i < nDeferred; i++) {
            Deferred d = deferred[i];
            batched.body(d.body, d.tier, d.world, d.x, d.y, d.z, d.yaw, d.light, d.overlay, d.alpha, d.lost);
            d.body = null;
        }
        batched.end();
        batched.emitter.tint = was;
        nDeferred = 0;
    }

    private void defer(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                       int overlay, float alpha, int lost) {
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
        nDeferred++;
        deferredCount = nDeferred;
    }

    private Rec add(int id) {
        Rec r = nSpare > 0 ? spare[--nSpare] : new Rec();
        r.id = id;
        r.body = null;
        r.shown = -1;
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
        }
        r.shown = -1;
    }

    private void remove(Rec r) {
        drop(r);
        r.body = null;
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
