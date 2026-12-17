package com.jams.relicforge.client.crowd;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.client.ShaderPacks;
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
    /** The backend in use (W3 swaps in an instanced one). */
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
    private static final Matrix4f CLIP = new Matrix4f();
    private static final float[] CLIP16 = new float[16];
    private static final java.lang.management.ThreadMXBean THREADS = java.lang.management.ManagementFactory.getThreadMXBean();

    /** The bake worker (the hero layer, W6, carves wounds on it too). */
    public static Executor baker() {
        return BAKER;
    }

    /** Testbench swap view: crowd figures drawn flat blue. */
    public static void tint(boolean on) {
        BATCHED.emitter.tint = on;
    }

    /** The drawn position of an agent this frame, false if unknown (W4's proxies snap to it). */
    public static boolean position(int agentId, double[] out3) {
        return FRAME.position(agentId, out3);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || FRAME.bodies.n == 0) return;
        // The horde benchmark (W0) times the whole as horde.render.crowd, as it timed the old figures.
        PerfProbe.CLIENT.begin(BenchSections.RENDER_CROWD);
        try {
            draw(event);
        } finally {
            PerfProbe.CLIENT.end(BenchSections.RENDER_CROWD);
        }
    }

    private static void draw(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        boolean probe = PerfProbe.CLIENT.enabled();
        long alloc0 = probe ? allocated() : 0;
        boolean shadow = ShaderPacks.inShadowPass();
        boolean pack = shadow || ShaderPacks.inUse();
        BodyPool pool = RelicContent.bodies();
        if (pool != cacheFrom) {
            // New body data (first use or a resource reload): bakes start over.
            cacheFrom = pool;
            cache = pool == null ? null : new BakeCache(512, pool, 2);
            FRAME.cache(cache);
            FRAME.bodies.clearBodies();
        }
        if (cache != null && !shadow) cache.pump(BAKER);
        lightLevel = level;
        Vec3 cam = event.getCamera().getPosition();
        if (shadow) {
            FRAME.frustum.all();
        } else {
            CLIP.set(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
            CLIP.get(CLIP16);
            FRAME.frustum.set(CLIP16);
        }
        FRAME.noOverlay = OverlayTexture.NO_OVERLAY;
        FRAME.hurtOverlay = OverlayTexture.pack(0, true);
        // FarCrowd draws the city's counts, not agents: nothing takes over an agent past 64 blocks, so agents keep
        // today's 128-block line (the governor drops the farthest first when the budget is short).
        FRAME.farCells = false;
        FRAME.timing = probe;
        long gameTime = level.getGameTime();
        float t = gameTime + event.getPartialTick();
        CrowdBackend be = backend;
        be.begin(event, shadow);
        FRAME.frame(gameTime, t, cam.x, cam.y, cam.z, shadow, pack, be, LIGHT);
        long e0 = System.nanoTime();
        be.end();
        long endNs = System.nanoTime() - e0;
        if (probe) {
            PerfProbe p = PerfProbe.CLIENT;
            p.add(PLAY, FRAME.playNs);
            p.add(TIER, FRAME.tierNs);
            p.add(POSE, FRAME.poseNs);
            p.add(DRAW, FRAME.drawNs + endNs);
            p.add(BenchSections.COUNT_CROWD, FRAME.drawn);
            p.add(COUNT_VERTS, be.vertices());
            p.add(COUNT_HERO, FRAME.heroes);
            p.add(COUNT_NEAR, FRAME.mids);
            p.add(COUNT_FAR, FRAME.fars);
            p.add(COUNT_DEMOTED, FRAME.governor.demoted);
            p.add(COUNT_ALLOC, Math.max(0, allocated() - alloc0));
        }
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
