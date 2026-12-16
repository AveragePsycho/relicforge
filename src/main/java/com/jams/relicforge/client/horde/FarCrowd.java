package com.jams.relicforge.client.horde;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.FastVertex;
import com.jams.relicforge.client.ShaderPacks;
import com.jams.relicforge.core.horde.CityField;
import com.jams.relicforge.core.horde.FarCrowdSetting;
import com.jams.relicforge.core.horde.IdleLife;
import com.jams.relicforge.network.FarCrowdPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * The Bloom's far crowd (L1-L5, L7): past the walking crowd's reach, out to 256 blocks (or the render distance), every
 * body a city cell counts is drawn as a tiny figure (legs, body, head in its own clothes and skin colours) standing on
 * the cell's streets. Nothing about them is simulated: the server sends counts per cell ({@link FarCrowdPacket}), and
 * each cell's figures are one mesh kept on the GPU, rebuilt only now and then (a count changed, out of view first; a
 * slow mill at night). Groups on the march stream across as moving figures. By day a tenth stand out on the streets
 * (the rest are indoors); the Effects setting draws all, a quarter or none.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class FarCrowd {
    private FarCrowd() {}

    /** Figures start where the walking crowd ends (its flow radius), and reach at most this far. */
    static final double INNER = 112, OUTER = 256;
    /** Most figures one cell shows, and mesh builds a frame. */
    static final int CELL_CAP = 40, BUILDS_PER_FRAME = 4;
    /** A count change in view waits this long for the cell to leave view before it shows anyway. */
    static final int VIEW_WAIT = 200;
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");

    private static final Long2IntOpenHashMap COUNTS = new Long2IntOpenHashMap();
    private static final Long2ObjectOpenHashMap<Cell> CELLS = new Long2ObjectOpenHashMap<>();
    private static final Int2ObjectOpenHashMap<Group> MARCHES = new Int2ObjectOpenHashMap<>();
    private static boolean night;
    private static long heardAt = Long.MIN_VALUE;
    private static int[][] palettes;
    private static BufferBuilder builder;

    private static final class Cell {
        /** Street spots: x, y, z, light for each. */
        int[] spots;
        long spotsAt = -1_000_000;
        boolean spotsWhole;
        VertexBuffer vb;
        /** The same vertices for drawing under a shader pack: x, y, z, colour, light (5 a vertex). */
        float[] verts = new float[0];
        int vertCount, shown = -1;
        long builtAt = -1_000_000, wantSince;
        double bx, bz;
        int minY, maxY;
    }

    private static final class Group {
        double px, pz, x, z;
        float heading;
        int count;
        long t0, seenAt;
    }

    public static void receive(FarCrowdPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        if (msg.full()) COUNTS.clear();
        int[] c = msg.cells();
        for (int i = 0; i + 2 < c.length; i += 3) COUNTS.put(CityField.key(c[i], c[i + 1]), c[i + 2]);
        night = msg.night();
        heardAt = now;
        float pt = Minecraft.getInstance().getFrameTime();
        int[] m = msg.marches();
        it.unimi.dsi.fastutil.ints.IntOpenHashSet live = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
        for (int i = 0; i + 4 < m.length; i += 5) {
            int id = m[i];
            live.add(id);
            Group g = MARCHES.get(id);
            if (g == null) {
                g = new Group();
                g.px = g.x = m[i + 1] + 0.5;
                g.pz = g.z = m[i + 2] + 0.5;
                MARCHES.put(id, g);
            } else {
                double f = Math.min(1, (now + pt - g.t0) / 10.0);
                g.px += (g.x - g.px) * f;
                g.pz += (g.z - g.pz) * f;
                g.x = m[i + 1] + 0.5;
                g.z = m[i + 2] + 0.5;
            }
            g.count = m[i + 3];
            g.heading = m[i + 4] / 1000f;
            g.t0 = now;
            g.seenAt = now;
        }
        MARCHES.keySet().removeIf(id -> !live.contains(id));
    }

    public static int cellsShown() {
        return CELLS.size();
    }

    private static void clear() {
        for (Cell c : CELLS.values()) if (c.vb != null) c.vb.close();
        CELLS.clear();
        COUNTS.clear();
        MARCHES.clear();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) clear();
    }

    /** How many of a cell's count to draw: capped, a quarter on Some, a tenth by day. */
    static int shown(int count, FarCrowdSetting s, boolean night) {
        int n = Math.min(count, CELL_CAP);
        if (s == FarCrowdSetting.SOME) n = (n + 3) / 4;
        if (!night) n = (n + 9) / 10;
        return s == FarCrowdSetting.OFF ? 0 : n;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || COUNTS.isEmpty() && MARCHES.isEmpty() && CELLS.isEmpty()) return;
        if (ShaderPacks.inShadowPass()) return;
        long now = level.getGameTime();
        FarCrowdSetting setting = ClientConfig.farBloomCrowds();
        if (setting == FarCrowdSetting.OFF || now - heardAt > 200) { clear(); return; }
        Vec3 cam = event.getCamera().getPosition();
        double outer = Math.min(OUTER, mc.options.getEffectiveRenderDistance() * 16 - 8);
        Frustum frustum = event.getFrustum();
        // Cells: build what changed (out of view first), forget what left the ring.
        int builds = 0;
        CELLS.keySet().removeIf(k -> {
            if (COUNTS.containsKey(k)) return false;
            Cell c = CELLS.get(k);
            if (c.vb != null) c.vb.close();
            return true;
        });
        java.util.ArrayList<long[]> draw = new java.util.ArrayList<>();
        for (var e : COUNTS.long2IntEntrySet()) {
            long k = e.getLongKey();
            double cx = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0, cz = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0;
            double d = Math.hypot(cx - cam.x, cz - cam.z);
            Cell c = CELLS.get(k);
            if (d - 23 > outer || d + 23 < INNER) {
                if (c != null) { if (c.vb != null) c.vb.close(); CELLS.remove(k); }
                continue;
            }
            if (c == null) CELLS.put(k, c = new Cell());
            int want = shown(e.getIntValue(), setting, night);
            boolean inView = c.vb != null && frustum.isVisible(new AABB(cx - 16, c.minY, cz - 16, cx + 16, c.maxY + 2, cz + 16));
            boolean rebuild = c.shown < 0;
            if (want != c.shown && c.shown >= 0) {
                if (c.wantSince == 0) c.wantSince = now;
                if (!inView || now - c.wantSince > VIEW_WAIT) rebuild = true;
            }
            boolean edge = d - 23 < INNER + 4 || d + 23 > outer - 4;
            if (edge && Math.hypot(cam.x - c.bx, cam.z - c.bz) > 4) rebuild = true;
            if (night && now - c.builtAt > 40) rebuild = true;
            if (!c.spotsWhole && now - c.spotsAt > 100) rebuild = true;
            if (c.vb == null && c.vertCount > 0 && !ShaderPacks.inUse()) rebuild = true;
            if (rebuild && builds < BUILDS_PER_FRAME) {
                build(level, k, c, want, cam, outer, now);
                builds++;
            }
            if (c.vertCount > 0 && frustum.isVisible(new AABB(cx - 16, c.minY, cz - 16, cx + 16, c.maxY + 2, cz + 16)))
                draw.add(new long[]{k});
        }
        PoseStack pose = event.getPoseStack();
        if (!draw.isEmpty()) {
            if (ShaderPacks.inUse()) replay(draw, pose, cam);
            else {
                RenderType rt = RenderType.leash();   // flat colour, lightmap and fog: nothing else
                rt.setupRenderState();
                ShaderInstance shader = RenderSystem.getShader();
                if (shader != null) {
                    for (long[] d : draw) {
                        long k = d[0];
                        Cell c = CELLS.get(k);
                        if (c == null || c.vb == null) continue;
                        Matrix4f mv = new Matrix4f(pose.last().pose());
                        mv.translate((float) (CityField.cellX(k) * CityField.CELL - cam.x), (float) -cam.y,
                                (float) (CityField.cellZ(k) * CityField.CELL - cam.z));
                        c.vb.bind();
                        c.vb.drawWithShader(mv, event.getProjectionMatrix(), shader);
                    }
                    VertexBuffer.unbind();
                }
                rt.clearRenderState();
            }
        }
        if (!MARCHES.isEmpty()) marches(level, pose, cam, outer, now + event.getPartialTick(), setting);
    }

    // ------------------------------------------------------------------ building

    /** Clothes, trousers, skin for 64 bodies (BloomLod's own colours, so a far body dresses like the near ones). */
    private static int[] palette(long h) {
        if (palettes == null) {
            palettes = new int[64][];
            for (int i = 0; i < 64; i++) {
                long seed = IdleLife.mix(0x5EED_F00DL + i) & 0x0000_FFFF_FFFF_FFFFL;
                float[][] b = com.jams.relicforge.core.infected.BloomLod.of(seed).boxes();
                palettes[i] = new int[]{(int) b[0][7], (int) b[5][7], (int) b[2][7]};
            }
        }
        return palettes[(int) (h & 63)];
    }

    /** The cell's street spots: hashed points whose ground is near the lowest found (not roofs). */
    private static void spots(ClientLevel level, long k, Cell c, long now) {
        int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
        int[] xs = new int[64], zs = new int[64], hs = new int[64];
        int n = 0;
        boolean whole = true;
        for (int i = 0; i < 64; i++) {
            long h = IdleLife.mix(k * 31 + i);
            int x = x0 + (int) (h & 31), z = z0 + (int) (h >>> 5 & 31);
            if (!level.hasChunk(x >> 4, z >> 4)) { whole = false; continue; }
            xs[n] = x; zs[n] = z; hs[n] = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            n++;
        }
        c.spotsAt = now;
        c.spotsWhole = whole;
        if (n == 0) { c.spots = new int[0]; return; }
        int[] sorted = java.util.Arrays.copyOf(hs, n);
        java.util.Arrays.sort(sorted);
        int street = sorted[n / 4] + 1;
        int[] out = new int[n * 4];
        int m = 0;
        BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
        for (int i = 0; i < n; i++) {
            if (hs[i] > street) continue;
            out[m * 4] = xs[i]; out[m * 4 + 1] = hs[i]; out[m * 4 + 2] = zs[i];
            out[m * 4 + 3] = LevelRenderer.getLightColor(level, bp.set(xs[i], hs[i] + 1, zs[i]));
            m++;
        }
        c.spots = java.util.Arrays.copyOf(out, m * 4);
    }

    private static float[] scratch = new float[4096];
    private static int sn;

    private static void build(ClientLevel level, long k, Cell c, int want, Vec3 cam, double outer, long now) {
        if (!c.spotsWhole && now - c.spotsAt > 100 || c.spots == null) spots(level, k, c, now);
        c.shown = want;
        c.wantSince = 0;
        c.builtAt = now;
        c.bx = cam.x;
        c.bz = cam.z;
        int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
        int ns = c.spots.length / 4;
        sn = 0;
        c.minY = Integer.MAX_VALUE;
        c.maxY = Integer.MIN_VALUE;
        for (int i = 0; i < want && ns > 0; i++) {
            long h = IdleLife.mix(k * 977 + i * 0x9E3779B97F4A7C15L);
            int s = (int) ((h >>> 16) % ns) * 4;
            double x = c.spots[s] + 0.5 + ((h & 15) / 15.0 - 0.5) * 1.4, z = c.spots[s + 2] + 0.5 + ((h >>> 4 & 15) / 15.0 - 0.5) * 1.4;
            float yaw = (float) ((h >>> 8 & 255) / 256.0 * Math.PI * 2);
            if (night) {
                // A slow mill round the spot, facing the way it goes.
                double w = 0.0035 + (h >>> 40 & 15) * 0.0002, a = now * w + (h >>> 32 & 255) / 40.0, r = 0.8 + (h >>> 48 & 7) * 0.25;
                x += Math.cos(a) * r;
                z += Math.sin(a) * r;
                yaw = (float) (a + Math.PI / 2);
            }
            double d = Math.hypot(x - cam.x, z - cam.z);
            if (d < INNER || d > outer) continue;
            int y = c.spots[s + 1];
            c.minY = Math.min(c.minY, y);
            c.maxY = Math.max(c.maxY, y + 2);
            figure((float) (x - x0), y, (float) (z - z0), yaw, palette(h >>> 24), c.spots[s + 3], (int) (h >>> 56 & 3));
        }
        c.vertCount = sn / 5;
        c.verts = java.util.Arrays.copyOf(scratch, sn);
        if (c.vertCount == 0) {
            if (c.vb != null) { c.vb.close(); c.vb = null; }
            return;
        }
        if (ShaderPacks.inUse()) return;   // drawn from verts
        if (builder == null) builder = new BufferBuilder(1 << 16);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
        for (int v = 0; v < sn; v += 5) {
            int col = Float.floatToRawIntBits(scratch[v + 3]), light = Float.floatToRawIntBits(scratch[v + 4]);
            builder.vertex(scratch[v], scratch[v + 1], scratch[v + 2]).color(col >> 16 & 255, col >> 8 & 255, col & 255, 255)
                    .uv2(light).endVertex();
        }
        BufferBuilder.RenderedBuffer rb = builder.end();
        if (c.vb == null) c.vb = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        c.vb.bind();
        c.vb.upload(rb);
        VertexBuffer.unbind();
    }

    /** One far body at (x, y, z) facing yaw (radians, atan2 convention): legs, body, head, a slight stoop by stage. */
    private static void figure(float x, float y, float z, float yaw, int[] pal, int light, int stoop) {
        float fx = (float) Math.cos(yaw), fz = (float) Math.sin(yaw);
        box(x, y, z, fx, fz, 0, 0.25f, 0.125f, 0, 0.75f, pal[1], light, false);
        box(x, y, z, fx, fz, 0, 0.25f, 0.125f, 0.75f, 1.5f, pal[0], light, true);
        box(x, y, z, fx, fz, 0.06f * (stoop + 1), 0.25f, 0.25f, 1.5f, 2f, pal[2], light, true);
    }

    /** A box round (x, z) turned to (fx, fz): half width w across, half depth dp along, forward offset f, y0..y1. */
    private static void box(float x, float y, float z, float fx, float fz, float f, float w, float dp, float y0, float y1,
                            int rgb, int light, boolean top) {
        float cx = x + fx * f, cz = z + fz * f;
        // Corners: front-left, front-right, back-right, back-left (side = (-fz, fx)).
        float sx = -fz * w, sz = fx * w, ax = fx * dp, az = fz * dp;
        float[] px = {cx + ax - sx, cx + ax + sx, cx - ax + sx, cx - ax - sx};
        float[] pz = {cz + az - sz, cz + az + sz, cz - az + sz, cz - az - sz};
        float ya = y + y0, yb = y + y1;
        for (int e = 0; e < 4; e++) {
            int a = e, b = (e + 1) & 3;
            int col = shade(rgb, e % 2 == 0 ? 0.9f : 0.75f);
            vert(px[a], ya, pz[a], col, light);
            vert(px[b], ya, pz[b], col, light);
            vert(px[b], yb, pz[b], col, light);
            vert(px[a], yb, pz[a], col, light);
        }
        if (top) {
            int col = shade(rgb, 1f);
            for (int e = 3; e >= 0; e--) vert(px[e], yb, pz[e], col, light);
        }
    }

    private static int shade(int rgb, float s) {
        return (int) ((rgb >> 16 & 255) * s) << 16 | (int) ((rgb >> 8 & 255) * s) << 8 | (int) ((rgb & 255) * s);
    }

    private static void vert(float x, float y, float z, int col, int light) {
        if (sn + 5 > scratch.length) scratch = java.util.Arrays.copyOf(scratch, scratch.length * 2);
        scratch[sn++] = x; scratch[sn++] = y; scratch[sn++] = z;
        scratch[sn++] = Float.intBitsToFloat(col);
        scratch[sn++] = Float.intBitsToFloat(light);
    }

    // ------------------------------------------------------------------ drawing without our own meshes

    private static final RenderType FLAT = RenderType.entityCutoutNoCull(WHITE);

    /** Under a shader pack: the same vertices through the pack's own entity pass. */
    private static void replay(java.util.List<long[]> draw, PoseStack pose, Vec3 cam) {
        MultiBufferSource.BufferSource buffers = ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(FLAT);
        for (long[] d : draw) {
            long k = d[0];
            Cell c = CELLS.get(k);
            if (c == null) continue;
            pose.pushPose();
            pose.translate(CityField.cellX(k) * CityField.CELL - cam.x, -cam.y, CityField.cellZ(k) * CityField.CELL - cam.z);
            put(vc, pose, c.verts, c.verts.length);
            pose.popPose();
        }
        buffers.endBatch(FLAT);
    }

    private static void put(VertexConsumer vc, PoseStack pose, float[] v, int len) {
        Matrix4f m = pose.last().pose();
        FastVertex.normal(pose.last().normal(), 0, 1, 0);
        float nx = FastVertex.nx(), ny = FastVertex.ny(), nz = FastVertex.nz();
        for (int i = 0; i < len; i += 5) {
            int col = Float.floatToRawIntBits(v[i + 3]);
            FastVertex.put(vc, m, v[i], v[i + 1], v[i + 2], (col >> 16 & 255) / 255f, (col >> 8 & 255) / 255f, (col & 255) / 255f, 1f,
                    0.5f, 0.5f, OverlayTexture.NO_OVERLAY, Float.floatToRawIntBits(v[i + 4]), nx, ny, nz);
        }
    }

    // ------------------------------------------------------------------ marches

    /** Groups on the march: a loose column behind the point the server moves, legs going, eased between updates. */
    private static void marches(ClientLevel level, PoseStack pose, Vec3 cam, double outer, float t, FarCrowdSetting setting) {
        MultiBufferSource.BufferSource buffers = ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(FLAT);
        BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
        sn = 0;
        for (var e : MARCHES.int2ObjectEntrySet()) {
            Group g = e.getValue();
            double f = Math.min(1, (t - g.t0) / 10.0);
            double gx = g.px + (g.x - g.px) * f, gz = g.pz + (g.z - g.pz) * f;
            int n = Math.min(g.count, 80);
            if (setting == FarCrowdSetting.SOME) n = (n + 3) / 4;
            float hx = (float) Math.cos(g.heading), hz = (float) Math.sin(g.heading);
            for (int j = 0; j < n; j++) {
                long h = IdleLife.mix(e.getIntKey() * 7919L + j);
                int row = j / 5, col = j % 5;
                double back = row * 1.4 + (h & 15) / 15.0 * 0.8, side = (col - 2) * 1.1 + (h >>> 4 & 15) / 15.0 * 0.6 - 0.3;
                double x = gx - hx * back - hz * side, z = gz - hz * back + hx * side;
                double d = Math.hypot(x - cam.x, z - cam.z);
                if (d < INNER - 12 || d > outer) continue;
                int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
                if (!level.hasChunk(bx >> 4, bz >> 4)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                float bob = (float) Math.abs(Math.sin(t * 0.35 + (h >>> 8 & 63))) * 0.08f;
                int light = LevelRenderer.getLightColor(level, bp.set(bx, y + 1, bz));
                figure((float) (x - cam.x), (float) (y + bob - cam.y), (float) (z - cam.z), g.heading, palette(h >>> 24), light, (int) (h >>> 56 & 3));
            }
        }
        if (sn > 0) {
            pose.pushPose();
            put(vc, pose, scratch, sn);
            pose.popPose();
            buffers.endBatch(FLAT);
        }
        sn = 0;
    }
}
