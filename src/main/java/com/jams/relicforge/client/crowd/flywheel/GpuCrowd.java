package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.client.crowd.BatchedBackend;
import com.jams.relicforge.client.crowd.CrowdRenderer;
import com.jams.relicforge.core.crowd.gpu.ModelLedger;
import com.jams.relicforge.core.perf.BenchSections;
import com.jams.relicforge.core.perf.PerfProbe;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

/**
 * The GPU crowd's frame (horde rework W3), the only class that names Flywheel's visualization types; reached through
 * {@link InstancedCrowd} only when Flywheel is loaded.
 *
 * <p>Runs on the render thread once the camera is set and before the level draws (ViewportEvent.ComputeCameraAngles):
 * Flywheel's frame (which sends changed instances to the GPU and draws them after the entities) starts inside
 * LevelRenderer.renderLevel, so instances written here are drawn this same frame, and nothing of Flywheel's runs on
 * its worker threads while they are written.
 */
final class GpuCrowd {
    private GpuCrowd() {}

    static final InstancedBackend BACKEND = new InstancedBackend(CrowdRenderer.FRAME);

    static final int GPU = PerfProbe.section("horde.render.gpu");
    static final int COUNT_INSTANCES = PerfProbe.counter("count.crowd.gpu.instances");
    static final int COUNT_UPLOAD = PerfProbe.counter("count.crowd.gpu.upload");
    static final int COUNT_DEFERRED = PerfProbe.counter("count.crowd.gpu.deferred");
    /** Instancers made this frame, and the time it took (R4: the suspect in the first-frame spike). */
    static final int COUNT_CREATED = PerfProbe.counter("count.crowd.gpu.created");
    static final int CREATE = PerfProbe.section("horde.render.gpu.create");
    /**
     * Round 7, Flywheel's mesh pool: our vertices in it, frames that changed it (each makes Flywheel rewrite and
     * re-upload the whole pool), the vertices such a frame rewrites, and bodies drawn on the CPU waiting for a model.
     */
    static final int COUNT_POOL = PerfProbe.counter("count.crowd.gpu.pool");
    static final int COUNT_STEPS = PerfProbe.counter("count.crowd.gpu.poolsteps");
    static final int COUNT_REWRITE = PerfProbe.counter("count.crowd.gpu.rewritten");
    static final int COUNT_WAITING = PerfProbe.counter("count.crowd.gpu.waiting");
    /** Round 7b: models evicted for room; Flywheel's own flush time and bytes registered with ours (before a bench). */
    static final int COUNT_EVICTED = PerfProbe.counter("count.crowd.gpu.evicted");
    static final int FLUSH = PoolFlushTime.FLUSH;
    /** Round 7 fix: instances deleted for a Flywheel origin move, and instances showing unwritten (must stay 0). */
    static final int COUNT_ORPHANS = PerfProbe.counter("count.crowd.gpu.orphans");
    static final int COUNT_STALE = PerfProbe.counter("count.crowd.gpu.stale");

    private static CrowdEffect effect;
    /** The manager the effect was added to (Flywheel makes a new one on a backend change or a renderer reload). */
    private static VisualizationManager effectIn;
    private static final Matrix4f CLIP = new Matrix4f();
    private static final float[] CLIP16 = new float[16];

    /** This frame's crowd on the GPU path ({@link InstancedCrowd#GPU}), else why the batched path draws it. */
    static int frame(ViewportEvent.ComputeCameraAngles e, ClientLevel level, boolean forced) {
        if (!VisualizationManager.supportsVisualization(level)) {
            // Flywheel is off (no backend, or a shader pack without Colorwheel): its instances went with it.
            BACKEND.forget();
            effect = null;
            effectIn = null;
            return InstancedCrowd.FLYWHEEL_OFF;
        }
        boolean pack = ShadersModHelper.isShaderPackInUse();
        if (pack && !forced) {
            release();
            return InstancedCrowd.SHADER_PACK;
        }
        VisualizationManager vm = VisualizationManager.get(level);
        if (vm == null) return InstancedCrowd.NO_MANAGER;
        if (effect == null || effect.level != level || effectIn != vm) {
            BACKEND.forget();
            effect = new CrowdEffect(level);
            effectIn = vm;
            vm.effects().queueAdd(effect);
        }
        VisualizationContext ctx = effect.context();
        if (ctx == null) return InstancedCrowd.NOT_VISUALIZED;   // not visualized yet (normally the next frame is)

        PerfProbe probe = PerfProbe.CLIENT;
        boolean on = probe.enabled();
        long alloc0 = on ? CrowdRenderer.allocatedNow() : 0;
        probe.begin(BenchSections.RENDER_CROWD);
        probe.begin(GPU);
        try {
            Camera cam = e.getCamera();
            Vec3 cp = cam.getPosition();
            // The view LevelRenderer will use: projection (already set, bobbing included) x roll x pitch x (yaw + 180).
            CLIP.set(RenderSystem.getProjectionMatrix())
                    .rotateZ((float) Math.toRadians(e.getRoll()))
                    .rotateX((float) Math.toRadians(e.getPitch()))
                    .rotateY((float) Math.toRadians(e.getYaw() + 180));
            CLIP.get(CLIP16);
            CrowdRenderer.zoom(RenderSystem.getProjectionMatrix().m11());
            BACKEND.begin(ctx, effect.generation(), cp.x, cp.y, cp.z);
            CrowdRenderer.frame(level, cp.x, cp.y, cp.z, (float) e.getPartialTick(), CLIP16, false, pack, BACKEND);
            long e0 = System.nanoTime();
            BACKEND.end();
            if (on) {
                CrowdRenderer.counters(System.nanoTime() - e0, BACKEND.gpuVertices, alloc0);
                probe.add(COUNT_INSTANCES, BACKEND.instancesShown);
                probe.add(COUNT_UPLOAD, BACKEND.uploadedVertices);
                probe.add(COUNT_DEFERRED, BACKEND.deferredCount);
                probe.add(COUNT_CREATED, BACKEND.created);
                probe.add(CREATE, BACKEND.createNs);
                ModelLedger l = BACKEND.ledger;
                probe.add(COUNT_POOL, l.poolVerts);
                probe.add(COUNT_STEPS, l.made > 0 || l.dropped > 0 ? 1 : 0);
                probe.add(COUNT_REWRITE, l.made > 0 || l.dropped > 0 ? l.rewritten : 0);
                probe.add(COUNT_WAITING, l.waiting());
                probe.add(COUNT_EVICTED, l.evicted);
                probe.add(COUNT_ORPHANS, BACKEND.orphans);
                probe.add(COUNT_STALE, BACKEND.stale);
            }
        } finally {
            probe.end(GPU);
            probe.end(BenchSections.RENDER_CROWD);
        }
        return InstancedCrowd.GPU;
    }

    /** Back to the batched path with Flywheel still on: take the instances down. */
    static void release() {
        if (BACKEND.live() > 0) BACKEND.release();
    }

    static void drawDeferred(RenderLevelStageEvent event, BatchedBackend batched) {
        BACKEND.drawDeferred(event, batched);
    }

    static void unload() {
        BACKEND.forget();
        effect = null;
        effectIn = null;
    }
}
