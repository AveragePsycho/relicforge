package com.jams.relicforge.client.crowd.direct;

import com.jams.relicforge.client.crowd.BatchedBackend;
import com.jams.relicforge.client.crowd.CrowdBackend;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.crowd.gpu.DirectPack;
import com.jams.relicforge.core.crowd.gpu.GpuMesh;
import com.jams.relicforge.core.crowd.gpu.ModelLedger;
import com.jams.relicforge.core.crowd.gpu.Palette;
import com.jams.relicforge.core.crowd.gpu.VertexArena;
import com.jams.relicforge.core.horde.WoundRecord;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * The crowd's Direct path (round 7c): every body model in our own vertex buffer, uploaded once when it is first drawn
 * ({@link DirectGl}), and per frame only a row per drawn body (its matrix palette, masks, light) and one multi-draw for
 * all of them ({@link DirectCrowd#draw}). Models are kept by a {@link ModelLedger#direct()} ledger in a {@link VertexArena}:
 * made the frame after a body asks (at most {@link ModelLedger#DIRECT_FRAME_VERTS} vertices a frame, so under 1 MB of
 * upload), freed at once when superseded or unused for 10 s, at no GPU cost. Bodies waiting for a model, a hero's
 * carved copy, and caps and wound decals go to the batched path in the same frame, as on the Flywheel path.
 *
 * <p>No allocation in steady state: buffers grow only.
 */
public final class DirectBackend implements CrowdBackend {
    private final CrowdFrame frame;
    private final BatchedBackend batched;
    final ModelLedger ledger = ModelLedger.direct();
    VertexArena arena = new VertexArena(START_VERTS);
    final DirectGl gl = new DirectGl();
    /** Vertices the model buffer starts with (grows by doubling; 28 bytes each). */
    static final int START_VERTS = 1 << 20;

    private int frameNo;
    private float[] palette = new float[Palette.FLOATS];
    private FloatBuffer rows = MemoryUtil.memAllocFloat(1024 * DirectPack.ROW_FLOATS);
    private IntBuffer cmds = MemoryUtil.memAllocInt(1024 * 5);
    private ByteBuffer staging = ByteBuffer.allocateDirect(8192 * DirectPack.VERTEX_BYTES).order(ByteOrder.nativeOrder());
    int nRows;

    // The frame's counts.
    int gpuVertices, cpuBodies, made, freed, verts;
    long uploadBytes, uploadNs;

    /** A model's range in the buffer. */
    private static final class Model {
        final int at, verts;

        Model(int at, int verts) {
            this.at = at;
            this.verts = verts;
        }
    }

    DirectBackend(CrowdFrame frame, BatchedBackend batched) {
        this.frame = frame;
        this.batched = batched;
    }

    @Override
    public void begin(RenderLevelStageEvent event, boolean shadowPass) {
        batched.begin(event, shadowPass);
        frameNo++;
        ledger.begin(frameNo);
        nRows = 0;
        gpuVertices = cpuBodies = made = freed = verts = 0;
        uploadBytes = uploadNs = 0;
    }

    private int[] wPos, wAux;
    private int wOff, wN;

    @Override
    public void wounds(int[] pos, int[] aux, int off, int n) {
        wPos = pos;
        wAux = aux;
        wOff = off;
        wN = pos == null ? 0 : n;
    }

    @Override
    public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                     int overlay, float alpha, float mask, int lost) {
        // A hero's carved copy is a new mesh with every hit: on the CPU, not a model a hit.
        if (body.parts > Palette.MAX_PARTS || body != frame.drawingBase || !gl.created()) {
            cpu(body, tier, world, x, y, z, yaw, light, overlay, alpha, mask, lost);
            return;
        }
        int mt = ModelLedger.modelTier(body, tier);
        int v = GpuMesh.vertices(body, mt);
        int h = ledger.use(frame.drawingId, mt, BodyEmitter.meshes(body, mt), body, v);
        Model m = h < 0 ? null : (Model) ledger.payload(h);
        if (h >= 0 && m == null) {
            m = make(body, mt, v);
            if (m == null) {
                // No room even after growing (cap): the ledger forgets it, the CPU draws it.
                ledger.payload(h, null);
            } else {
                ledger.payload(h, m);
            }
        }
        if (m == null) {
            cpu(body, tier, world, x, y, z, yaw, light, overlay, alpha, mask, lost);
            return;
        }
        // The row.
        if ((nRows + 1) * DirectPack.ROW_FLOATS > rows.capacity()) {
            rows = MemoryUtil.memRealloc(rows, rows.capacity() * 2);
            cmds = MemoryUtil.memRealloc(cmds, cmds.capacity() * 2);
        }
        Palette.compute(body, world, x, y, z, yaw, palette);
        int hidden = Palette.hiddenMask(body, lost);
        double my = y + body.height * 0.5;
        float lift = BodyBaker.liftScale(Math.sqrt(x * x + my * my + z * z));
        DirectPack.writeRow(rows, nRows, palette, body.parts, (float) x, (float) my, (float) z, lift, hidden, 0,
                CrowdFrame.maskAlpha(mask) / 255f, light, overlay);
        int c = nRows * 5;
        cmds.put(c, m.verts / 4 * 6).put(c + 1, 1).put(c + 2, 0).put(c + 3, m.at).put(c + 4, nRows);
        nRows++;
        gpuVertices += m.verts;
        // Caps (one flat quad where a part was cut) and wound decals go through the CPU emitter (crowd wounds).
        if ((lost & ~BodyEmitter.NO_STUMP) != 0 || wN > 0 && tier == Governor.FULL) {
            float a = Math.min(alpha, mask >= 0 ? mask : alpha);
            if (a > 0.02f) {
                batched.wounds(wPos, wAux, wOff, tier == Governor.FULL ? Math.min(wN, WoundRecord.KEEP) : 0);
                batched.extras(body, tier, world, x, y, z, yaw, light, overlay, a, lost);
            }
        }
        wN = 0;
    }

    private void cpu(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                     int overlay, float alpha, float mask, int lost) {
        batched.wounds(wPos, wAux, wOff, Math.min(wN, WoundRecord.KEEP));
        wN = 0;
        batched.body(body, tier, world, x, y, z, yaw, light, overlay, alpha, mask, lost);
        cpuBodies++;
    }

    /** Puts a model in the buffer (growing it if it must, up to the ledger's cap); null when it can't. */
    private Model make(BakedBody body, int mt, int v) {
        int at = arena.alloc(v);
        if (at < 0) {
            int size = arena.size();
            if (size >= ModelLedger.DIRECT_CAP) return null;
            arena.grow(size * 2);
            gl.grow(size * 2);
            at = arena.alloc(v);
            if (at < 0) return null;
        }
        int bytes = v * DirectPack.VERTEX_BYTES;
        if (staging.capacity() < bytes)
            staging = ByteBuffer.allocateDirect(Math.max(bytes, staging.capacity() * 2)).order(ByteOrder.nativeOrder());
        staging.clear();
        int n = DirectPack.writeModel(body, mt, staging);
        staging.flip();
        long t0 = System.nanoTime();
        gl.upload(at, staging, n / 4);
        uploadNs += System.nanoTime() - t0;
        uploadBytes += bytes;
        made++;
        return new Model(at, v);
    }

    @Override
    public void end() {
        int k = ledger.end();
        for (int i = 0; i < k; i++) {
            Model m = (Model) ledger.payload(ledger.doomed(i));
            if (m != null) {
                arena.free(m.at, m.verts);
                freed++;
            }
        }
        ledger.release();
        batched.end();
        verts = gpuVertices + batched.vertices();
    }

    /** The frame's draw (after {@link #end}): rows and commands, the shader set up by {@link DirectCrowd}. */
    void draw(int unit) {
        gl.draw(rows, cmds, nRows, unit);
    }

    @Override
    public int vertices() {
        return verts;
    }

    /** Forgets every model (a new level). */
    void clear() {
        ledger.clear();
        arena.clear();
    }

    /** Forgets every model and the buffer's size (the GL objects were made again, at {@link #START_VERTS}). */
    void fresh() {
        ledger.clear();
        arena = new VertexArena(START_VERTS);
    }
}
