package com.jams.relicforge.client.crowd;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.client.ShaderPacks;
import com.jams.relicforge.client.crowd.flywheel.InstancedCrowd;
import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.perf.BenchSections;
import com.jams.relicforge.core.perf.PerfProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Draws every Bloomed crowd agent (horde rework W2) from its baked body, posed by baked clips, at the detail the frame
 * governor picks: one drawing path at every distance in place of the old box figures. The work is
 * {@link CrowdFrame} (core); this is the Minecraft glue: the stage, camera and frustum matrices, light, the bake worker
 * and the backend.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class CrowdRenderer {
    private CrowdRenderer() {}

    public static final CrowdFrame FRAME = new CrowdFrame();
    private static final BatchedBackend BATCHED = new BatchedBackend();
    /** The batched path's backend. The GPU path (W3, {@link InstancedCrowd}) runs its own frame before the level draws. */
    public static CrowdBackend backend = BATCHED;

    public static final int PLAY = PerfProbe.section("horde.render.play");
    public static final int TIER = PerfProbe.section("horde.render.tier");
    public static final int POSE = PerfProbe.section("horde.render.pose");
    public static final int DRAW = PerfProbe.section("horde.render.draw");
    public static final int COUNT_VERTS = PerfProbe.counter("count.crowd.verts");
    public static final int COUNT_HERO = PerfProbe.counter("count.crowd.hero");
    public static final int COUNT_NEAR = PerfProbe.counter("count.crowd.near");
    public static final int COUNT_FAR = PerfProbe.counter("count.crowd.far");
    public static final int COUNT_DEMOTED = PerfProbe.counter("count.crowd.demoted");
    /** Bytes the render thread allocated during the crowd's draw (debug: should stay 0 in steady state). */
    public static final int COUNT_ALLOC = PerfProbe.counter("count.crowd.alloc");
    /** Tier changes a frame (R4), and bodies drawn twice while cross-dissolving. */
    public static final int COUNT_FLIPS = PerfProbe.counter("count.crowd.tierflips");
    /** Sample pairs too far apart to be walked (CrowdBodies.JUMP_SPEED): cut, not slid across. */
    public static final int COUNT_JUMPS = PerfProbe.counter("count.crowd.jumps");
    public static final int COUNT_DISSOLVE = PerfProbe.counter("count.crowd.dissolve");
    /** Bakes asked for and not in yet (bodies wait unseen meanwhile). */
    public static final int COUNT_PENDING = PerfProbe.counter("count.crowd.bakes.pending");
    /** Time and bytes of the bake upkeep on the render thread (results taken in, jobs handed to the worker). */
    public static final int PUMP = PerfProbe.section("horde.render.pump");
    public static final int COUNT_PUMP_ALLOC = PerfProbe.counter("count.crowd.pump.alloc");
    /** Round 7c: the Direct path's sections, registered with the rest (before any bench starts). */
    private static final int DIRECT_SECTIONS = com.jams.relicforge.client.crowd.direct.DirectCrowd.DRAW;

    private static BakeCache cache;
    private static BodyPool cacheFrom;
    private static final Executor BAKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "relicforge-bake");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static ClientLevel lightLevel;
    private static final BlockPos.MutableBlockPos LIGHT_POS = new BlockPos.MutableBlockPos();
    private static final CrowdFrame.Light LIGHT = (x, y, z) -> LevelRenderer.getLightColor(lightLevel, LIGHT_POS.set(x, y, z));
    private static final BlockPos.MutableBlockPos GROUND_POS = new BlockPos.MutableBlockPos();
    /** Corpse fits (crowd wounds): the top of what stands under a point, y + 1.5 down to y - 2, NaN for none. */
    private static final com.jams.relicforge.core.crowd.CorpseFit.Ground GROUND = (x, y, z) -> {
        ClientLevel level = lightLevel;
        if (level == null) return Float.NaN;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), top = (int) Math.floor(y + 1.5);
        for (int by = top; by >= top - 4; by--) {
            GROUND_POS.set(bx, by, bz);
            var st = level.getBlockState(GROUND_POS);
            if (st.isAir()) continue;
            var shape = st.getCollisionShape(level, GROUND_POS);
            if (shape.isEmpty()) continue;
            double h = by + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (h <= y + 1.5) return (float) h;
        }
        return Float.NaN;
    };
    private static final Matrix4f CLIP = new Matrix4f();
    private static final float[] CLIP16 = new float[16];
    private static final java.lang.management.ThreadMXBean THREADS = java.lang.management.ManagementFactory.getThreadMXBean();

    /** The bake worker (the hero layer, W6, carves wounds on it too). */
    public static Executor baker() {
        return BAKER;
    }

    /** The drawn position of an agent this frame, false if unknown (W4's proxies snap to it). */
    public static boolean position(int agentId, double[] out3) {
        return FRAME.position(agentId, out3);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        // The GPU path (W3) ran this frame's crowd before the level drew: only its faint bodies are left, drawn here.
        // Its shadows come from the instances themselves (Colorwheel), so the shadow pass draws nothing more.
        if (InstancedCrowd.ranThisFrame()) {
            if (!ShaderPacks.inShadowPass()) {
                PerfProbe.CLIENT.begin(BenchSections.RENDER_CROWD);
                try {
                    InstancedCrowd.drawDeferred(event, BATCHED);
                } finally {
                    PerfProbe.CLIENT.end(BenchSections.RENDER_CROWD);
                }
            }
            return;
        }
        if (FRAME.bodies.n == 0) return;
        // The horde benchmark (W0) times the whole as horde.render.crowd, as it timed the old figures.
        PerfProbe.CLIENT.begin(BenchSections.RENDER_CROWD);
        try {
            draw(event);
        } finally {
            PerfProbe.CLIENT.end(BenchSections.RENDER_CROWD);
        }
    }

    /**
     * The view's zoom for the tier lines (R4), from the projection's m11 = 1 / tan(fov / 2) and the window height:
     * bodies count by their size on screen, so a spyglass, a narrow fov or a big window doesn't show coarse meshes.
     */
    public static void zoom(float m11) {
        float z = m11 > 0.05f && m11 < 100 ? 1 / m11 / CrowdFrame.TAN_35 : 1;
        // By pixels on screen: a taller window shows a body bigger, so its lines move out.
        int h = Minecraft.getInstance().getWindow().getHeight();
        if (h >= 240) z *= CrowdFrame.REF_HEIGHT / h;
        FRAME.zoom = z;
    }

    /** The batched backend (the GPU path hands it the bodies it can't draw yet). */
    public static BatchedBackend batched() {
        return BATCHED;
    }

    private static void draw(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        boolean probe = PerfProbe.CLIENT.enabled();
        long alloc0 = probe ? allocated() : 0;
        boolean shadow = ShaderPacks.inShadowPass();
        boolean pack = shadow || ShaderPacks.inUse();
        float[] clip = null;
        if (!shadow) {
            zoom(event.getProjectionMatrix().m11());
            CLIP.set(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
            CLIP.get(CLIP16);
            clip = CLIP16;
        }
        Vec3 cam = event.getCamera().getPosition();
        CrowdBackend be = backend;
        // Round 7c: Crowd drawing = Direct (our own buffer and one draw); its CPU leftovers go through the batched one.
        boolean direct = !shadow && InstancedCrowd.directThisFrame();
        if (direct) be = com.jams.relicforge.client.crowd.direct.DirectCrowd.backend(FRAME, BATCHED);
        be.begin(event, shadow);
        frame(level, cam.x, cam.y, cam.z, event.getPartialTick(), clip, shadow, pack, be);
        long e0 = System.nanoTime();
        be.end();
        if (be != BATCHED) com.jams.relicforge.client.crowd.direct.DirectCrowd.draw(event);
        if (probe) counters(System.nanoTime() - e0, be.vertices(), alloc0);
    }

    /**
     * One crowd frame into {@code draw}: bake upkeep, frustum ({@code clip16}: projection x view, column-major, for
     * camera-relative boxes; null = no culling, as in the shadow pass), light, then {@link CrowdFrame#frame}. The batched
     * path calls it at AFTER_ENTITIES, the GPU path (W3) before the level draws.
     */
    public static void frame(ClientLevel level, double cx, double cy, double cz, float partialTick, float[] clip16,
                             boolean shadow, boolean pack, CrowdFrame.Draw draw) {
        FRAME.gpu = !(draw instanceof BatchedBackend);
        BodyPool pool = RelicContent.bodies();
        if (pool != cacheFrom) {
            // New body data (first use or a resource reload): bakes start over.
            cacheFrom = pool;
            cache = pool == null ? null : new BakeCache(512, pool, 2);
            FRAME.cache(cache);
            FRAME.bodies.clearBodies();
        }
        if (cache != null && !shadow) {
            PerfProbe p = PerfProbe.CLIENT;
            boolean on = p.enabled();
            long a0 = on ? allocated() : 0;
            p.begin(PUMP);
            cache.pump(BAKER);
            p.end(PUMP);
            if (on) {
                p.add(COUNT_PUMP_ALLOC, Math.max(0, allocated() - a0));
                p.add(COUNT_PENDING, cache.pending());
            }
        }
        lightLevel = level;
        FRAME.ground = GROUND;
        if (clip16 == null) FRAME.frustum.all();
        else FRAME.frustum.set(clip16);
        FRAME.noOverlay = OverlayTexture.NO_OVERLAY;
        FRAME.hurtOverlay = OverlayTexture.pack(0, true);
        // FarCrowd draws the city's counts, not agents: nothing takes over an agent past 64 blocks, so agents keep
        // today's 128-block line (the governor drops the farthest first when the budget is short).
        FRAME.farCells = false;
        FRAME.timing = PerfProbe.CLIENT.enabled();
        long gameTime = level.getGameTime();
        float t = gameTime + partialTick;
        FRAME.frame(gameTime, t, cx, cy, cz, shadow, pack, draw, LIGHT);
    }

    /** The frame's PerfProbe counters ({@code endNs}: the backend's own finishing time; {@code alloc0}: from {@link #allocatedNow}). */
    public static void counters(long endNs, int vertices, long alloc0) {
        PerfProbe p = PerfProbe.CLIENT;
        p.add(PLAY, FRAME.playNs);
        p.add(TIER, FRAME.tierNs);
        p.add(POSE, FRAME.poseNs);
        p.add(DRAW, FRAME.drawNs + endNs);
        p.add(BenchSections.COUNT_CROWD, FRAME.drawn);
        p.add(COUNT_VERTS, vertices);
        p.add(COUNT_HERO, FRAME.heroes);
        p.add(COUNT_NEAR, FRAME.mids);
        p.add(COUNT_FAR, FRAME.fars);
        p.add(COUNT_DEMOTED, FRAME.governor.demoted);
        p.add(COUNT_FLIPS, FRAME.flips);
        p.add(COUNT_JUMPS, com.jams.relicforge.core.crowd.CrowdBodies.takeJumps());
        p.add(COUNT_DISSOLVE, FRAME.dissolving);
        p.add(COUNT_ALLOC, Math.max(0, allocated() - alloc0));
    }

    /** Bytes this thread has allocated so far (for the alloc counter). */
    public static long allocatedNow() {
        return allocated();
    }

    private static long allocated() {
        if (THREADS instanceof com.sun.management.ThreadMXBean t) return t.getCurrentThreadAllocatedBytes();
        return 0;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (!e.getLevel().isClientSide()) return;
        FRAME.clear();
        // Bodies baked for this world's seeds aren't wanted in the next one.
        if (cacheFrom != null) {
            cache = new BakeCache(512, cacheFrom, 2);
            FRAME.cache(cache);
        }
    }
}
