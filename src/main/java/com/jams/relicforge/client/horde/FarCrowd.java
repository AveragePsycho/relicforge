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

    /**
     * Figures are drawn from where new walking bodies may appear (nearer, a cell's count has already stepped out as
     * agents, each on its figure's own spot: core.horde.FarFigures) out to at most OUTER.
     */
    static final double INNER = 24, OUTER = 256;
    /**
     * Cells whose middle is within this draw each figure from its body's own far mesh (R3 farBoxes: the look of the
     * walking body it turns into); further out, the three-box figure (a far mesh is ~5x the vertices, unseen past here).
     */
    static final double MESH_RADIUS = 96;
    /** Mesh builds a frame. */
    static final int BUILDS_PER_FRAME = 6;
    /** Cell builds a frame stop once they have taken this long (but for counts that went down). */
    static final long BUILD_BUDGET_NS = 500_000;
    /** Floats a vertex: x, y, z, colour (unshaded), packed light, packed normal. */
    static final int VS = 6;
    /** By day a cell rebuilds (and so reads its light again) at least this often (night: every 40 ticks). */
    static final int DAY_RELIGHT = 200;
    /** A count change in view waits this long for the cell to leave view before it shows anyway. */
    static final int VIEW_WAIT = 200;
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");

    private static final Long2IntOpenHashMap COUNTS = new Long2IntOpenHashMap();
    /** Per cell, the stamp its figures are drawn as (FarCrowdPacket: strain, stage, biome and site bits). */
    private static final Long2IntOpenHashMap STAMPS = new Long2IntOpenHashMap();
    private static final Long2ObjectOpenHashMap<Cell> CELLS = new Long2ObjectOpenHashMap<>();
    private static final Int2ObjectOpenHashMap<Group> MARCHES = new Int2ObjectOpenHashMap<>();
    private static boolean night;
    private static long heardAt = Long.MIN_VALUE;
    /** The horde the counts are from (FarCrowdPacket.epoch), and its nav band (street heights are read within it). */
    private static int epoch, bandMin, bandMax;
    private static boolean haveEpoch;
    private static int[][] palettes;
    private static BufferBuilder builder;

    private static final class Cell {
        /** Street spots: x, y, z for each. */
        int[] spots;
        /**
         * The packed light each figure was last built with (read at its own position, chest height, on every build),
         * -1 = not drawn: its section's light had not come in yet (lightWait: build again soon). For the probe.
         */
        final int[] figLight = new int[com.jams.relicforge.core.horde.FarFigures.CELL_CAP];
        boolean lightWait;
        long spotsAt = -1_000_000;
        boolean spotsWhole;
        VertexBuffer vb;
        /**
         * The same vertices for drawing under a shader pack: x, y, z, colour (unshaded), light, normal (packed bytes),
         * 6 a vertex (VS).
         */
        float[] verts = new float[0];
        int vertCount, shown = -1;
        /** Built with far meshes (within MESH_RADIUS), and whether a mesh was still baking then (rebuild when in). */
        boolean meshTier, meshMissing;
        int meshSeen, stamp;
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
        if (!haveEpoch || msg.epoch() != epoch) {
            // Another horde (a city's starting again, the test yard): none of the old cells is its.
            clear();
            epoch = msg.epoch();
            haveEpoch = true;
        }
        if (msg.bandMin() != bandMin || msg.bandMax() != bandMax) {
            bandMin = msg.bandMin();
            bandMax = msg.bandMax();
            for (Cell c : CELLS.values()) { c.spots = null; c.shown = -1; }
        }
        if (msg.full()) { COUNTS.clear(); STAMPS.clear(); }
        int[] c = msg.cells();
        for (int i = 0; i + 3 < c.length; i += 4) {
            long k = CityField.key(c[i], c[i + 1]);
            COUNTS.put(k, c[i + 2]);
            STAMPS.put(k, c[i + 3]);
        }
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

    /**
     * HordeClient heard a horde other than these counts' (its epoch): drop them. The far crowd's own first packet
     * from that horde may already be here (then nothing goes).
     */
    public static void horde(int hordeEpoch) {
        if (haveEpoch && hordeEpoch != epoch) {
            clear();
            haveEpoch = false;
        }
    }

    private static void clear() {
        for (Cell c : CELLS.values()) if (c.vb != null) c.vb.close();
        CELLS.clear();
        COUNTS.clear();
        STAMPS.clear();
        MARCHES.clear();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) clear();
    }

    /** How many of a cell's count to draw (Some draws every fourth of these). */
    static int shown(int count, FarCrowdSetting s, boolean night) {
        return s == FarCrowdSetting.OFF ? 0 : com.jams.relicforge.core.horde.FarFigures.shown(count, night);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        // The horde benchmark (W0) times this as horde.render.far.
        com.jams.relicforge.core.perf.PerfProbe.CLIENT.begin(com.jams.relicforge.core.perf.BenchSections.RENDER_FAR);
        try {
            renderFar(event);
        } finally {
            com.jams.relicforge.core.perf.PerfProbe.CLIENT.end(com.jams.relicforge.core.perf.BenchSections.RENDER_FAR);
        }
    }

    private static void renderFar(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || COUNTS.isEmpty() && MARCHES.isEmpty() && CELLS.isEmpty()) return;
        if (ShaderPacks.inShadowPass()) return;
        long now = level.getGameTime();
        takeBaked();
        FarCrowdSetting setting = ClientConfig.farBloomCrowds();
        if (setting == FarCrowdSetting.OFF || now - heardAt > 200) { clear(); return; }
        Vec3 cam = event.getCamera().getPosition();
        double outer = Math.min(OUTER, mc.options.getEffectiveRenderDistance() * 16 - 8);
        Frustum frustum = event.getFrustum();
        // Cells: build what changed (out of view first), forget what left the ring.
        int builds = 0;
        long spent = 0;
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
            if (want < c.shown) rebuild = true;   // stepped out as walking bodies on their own spots: at once
            else if (want != c.shown && c.shown >= 0) {
                if (c.wantSince == 0) c.wantSince = now;
                if (!inView || now - c.wantSince > VIEW_WAIT) rebuild = true;
            }
            boolean edge = d - 23 < INNER + 4 || d + 23 > outer - 4;
            if (edge && Math.hypot(cam.x - c.bx, cam.z - c.bz) > 4) rebuild = true;
            if (night && now - c.builtAt > 40) rebuild = true;
            // Light is read on every build (R7): by day too now and then (a lamp, a flare, a torch put down or taken),
            // and soon after a build that met a section whose light was not in yet.
            if (!night && now - c.builtAt > DAY_RELIGHT) rebuild = true;
            if (c.lightWait && now - c.builtAt > 10) rebuild = true;
            boolean meshTier = d < MESH_RADIUS;
            if (c.shown >= 0 && (meshTier != c.meshTier || c.meshMissing && c.meshSeen != meshesIn || STAMPS.get(k) != c.stamp))
                rebuild = true;
            if (!c.spotsWhole && now - c.spotsAt > 20) rebuild = true;
            if (c.vb == null && c.vertCount > 0 && !ShaderPacks.inUse()) rebuild = true;
            // A count that went down builds at once (its figure became a walking body); the rest wait for room in the
            // frame's budget (a far-mesh cell is ~10k vertices: the night mill must not rebuild several in one frame).
            if (rebuild && (want < c.shown || builds < BUILDS_PER_FRAME && spent < BUILD_BUDGET_NS)) {
                long b0 = System.nanoTime();
                build(level, k, c, want, cam, outer, now, setting);
                spent += System.nanoTime() - b0;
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

    /**
     * Clothes, trousers, skin for a figure: BloomLod's colours for the same body seed the server gives the walking body
     * it becomes (FarFigures.rawSeed), 256 of them made as needed.
     */
    private static int[] palette(long h) {
        if (palettes == null) palettes = new int[256][];
        int i = (int) (h >>> 24 & 255);
        if (palettes[i] == null) {
            float[][] b = com.jams.relicforge.core.infected.BloomLod.of(com.jams.relicforge.core.horde.FarFigures.rawSeed(h)).boxes();
            palettes[i] = new int[]{(int) b[0][7], (int) b[5][7], (int) b[2][7]};
        }
        return palettes[i];
    }

    /** The cell's street spots (FarFigures, as the server reads them). */
    private static void spots(ClientLevel level, long k, Cell c, long now) {
        boolean[] whole = {true};
        c.spots = com.jams.relicforge.core.horde.FarFigures.spots(k,
                (x, z, top) -> com.jams.relicforge.horde.StreetHeight.at(level, x, z, bandMin, bandMax, top), whole);
        c.spotsAt = now;
        c.spotsWhole = whole[0];
    }

    /**
     * The probe's client half (FarProbePacket): the light figure j of cell k was last built with, beside what this
     * level says at the figure now, so a stale or wrong light shows as two different numbers.
     */
    public static void probe(long k, int j) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        Cell c = CELLS.get(k);
        String out;
        if (c == null || c.spots == null || c.shown < 0) out = "Client: that cell is not drawn here (count " + COUNTS.getOrDefault(k, -1) + ")";
        else {
            long now = level.getGameTime();
            double[] f = com.jams.relicforge.core.horde.FarFigures.place(k, j, c.spots, night, now);
            int drawn = j < c.figLight.length ? c.figLight[j] : -1;
            StringBuilder b = new StringBuilder("Client: figure ").append(j).append(j < c.shown ? "" : " (not drawn: past shown " + c.shown + ")")
                    .append(", built ").append(now - c.builtAt).append(" ticks ago, ")
                    .append(c.meshTier ? "far mesh" : "three-box").append(ShaderPacks.inUse() ? ", shader-pack path" : ", leash VBO")
                    .append("; drawn with ").append(drawn < 0 ? "nothing (light not in)" : lightText(drawn));
            if (f != null) {
                int x = (int) Math.floor(f[0]), y = (int) f[1] + 1, z = (int) Math.floor(f[2]);
                BlockPos at = new BlockPos(x, y, z);
                boolean in = level.getLightEngine().lightOnInSection(net.minecraft.core.SectionPos.of(at));
                b.append("\n  level now at ").append(x).append(' ').append(y).append(' ').append(z).append(": ")
                        .append(lightText(LevelRenderer.getLightColor(level, at))).append(in ? "" : ", section light NOT in")
                        .append(", sky darken ").append(level.getSkyDarken()).append(", block there ")
                        .append(net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(level.getBlockState(at).getBlock()));
            }
            out = b.toString();
        }
        for (String l : out.split("\n")) mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(l), false);
    }

    private static String lightText(int packed) {
        return packed == net.minecraft.client.renderer.LightTexture.FULL_BRIGHT ? "FULL BRIGHT (emissive)"
                : "block " + net.minecraft.client.renderer.LightTexture.block(packed) + " sky " + net.minecraft.client.renderer.LightTexture.sky(packed)
                + String.format(" (0x%06X)", packed);
    }

    /** Sections whose light the client has (lightOnInSection), so a build asks the light engine only once for each. */
    private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet LIT = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private static final BlockPos.MutableBlockPos LIGHT_AT = new BlockPos.MutableBlockPos();

    /**
     * Packed light for a figure whose chest is in block (x, y, z), as the crowd bodies read theirs (CrowdFrame.light:
     * chest height), or -1 while that section's light has not come in from the server: never trust it then (before R7
     * the light was read once with the spots and kept for good; a read taken under a flare, a lamp since broken, or
     * before the chunk's light arrived stayed on the figure).
     */
    static int figureLight(ClientLevel level, int x, int y, int z) {
        long sec = net.minecraft.core.SectionPos.asLong(x >> 4, y >> 4, z >> 4);
        if (!LIT.contains(sec)) {
            if (!level.getLightEngine().lightOnInSection(net.minecraft.core.SectionPos.of(sec))) return -1;
            if (LIT.size() > 8192) LIT.clear();
            LIT.add(sec);
        }
        return LevelRenderer.getLightColor(level, LIGHT_AT.set(x, y, z));
    }

    /** A chunk the client let go: its sections' light must be asked for again when it comes back. */
    @SubscribeEvent
    public static void chunkUnload(net.minecraftforge.event.level.ChunkEvent.Unload e) {
        if (!e.getLevel().isClientSide() || LIT.isEmpty()) return;
        var pos = e.getChunk().getPos();
        int lo = e.getLevel().getMinSection() - 1, hi = e.getLevel().getMaxSection() + 1;
        for (int sy = lo; sy <= hi; sy++) LIT.remove(net.minecraft.core.SectionPos.asLong(pos.x, sy, pos.z));
    }

    private static float[] scratch = new float[4096];
    private static int sn;

    private static void build(ClientLevel level, long k, Cell c, int want, Vec3 cam, double outer, long now, FarCrowdSetting setting) {
        if (!c.spotsWhole && now - c.spotsAt > 20 || c.spots == null) spots(level, k, c, now);
        double cd = Math.hypot(CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0 - cam.x,
                CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0 - cam.z);
        c.meshTier = cd < MESH_RADIUS;
        c.meshMissing = false;
        c.meshSeen = meshesIn;
        c.stamp = STAMPS.get(k);
        c.shown = want;
        c.wantSince = 0;
        c.builtAt = now;
        c.bx = cam.x;
        c.bz = cam.z;
        c.lightWait = false;
        java.util.Arrays.fill(c.figLight, -1);
        int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
        sn = 0;
        c.minY = Integer.MAX_VALUE;
        c.maxY = Integer.MIN_VALUE;
        for (int i = 0; i < want; i++) {
            if (setting == FarCrowdSetting.SOME && i % 4 != 0) continue;
            double[] f = com.jams.relicforge.core.horde.FarFigures.place(k, i, c.spots, night, now);
            if (f == null) break;
            double d = Math.hypot(f[0] - cam.x, f[2] - cam.z);
            if (d < INNER || d > outer) continue;
            long h = com.jams.relicforge.core.horde.FarFigures.hash(k, i);
            int y = (int) f[1];
            // The figure's own light, read now (its spot's was read once and kept), at chest height like the bodies.
            int light = figureLight(level, (int) Math.floor(f[0]), y + 1, (int) Math.floor(f[2]));
            if (light < 0) { c.lightWait = true; continue; }
            if (i < c.figLight.length) c.figLight[i] = light;
            c.minY = Math.min(c.minY, y);
            c.maxY = Math.max(c.maxY, y + 2);
            float[] m = c.meshTier ? farMesh(c.stamp, h) : null;
            if (m != null) mesh(m, (float) (f[0] - x0), y, (float) (f[2] - z0), (float) f[3], light);
            else {
                if (c.meshTier) c.meshMissing = true;
                figure((float) (f[0] - x0), y, (float) (f[2] - z0), (float) f[3], palette(h), light, (int) (h >>> 56 & 3));
            }
        }
        c.vertCount = sn / VS;
        c.verts = java.util.Arrays.copyOf(scratch, sn);
        if (c.vertCount == 0) {
            if (c.vb != null) { c.vb.close(); c.vb = null; }
            return;
        }
        if (ShaderPacks.inUse()) return;   // drawn from verts
        if (builder == null) builder = new BufferBuilder(1 << 16);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
        int lastN = 0x7FFFFFFF;
        float lit = 1;
        for (int v = 0; v < sn; v += VS) {
            // The leash shader has no diffuse: shade here by the same light directions the entity shader uses.
            int n = Float.floatToRawIntBits(scratch[v + 5]);
            if (n != lastN) { lastN = n; lit = diffuse(n); }
            int col = shade(Float.floatToRawIntBits(scratch[v + 3]), lit);
            int light = Float.floatToRawIntBits(scratch[v + 4]);
            builder.vertex(scratch[v], scratch[v + 1], scratch[v + 2]).color(col >> 16 & 255, col >> 8 & 255, col & 255, 255)
                    .uv2(light).endVertex();
        }
        BufferBuilder.RenderedBuffer rb = builder.end();
        if (c.vb == null) c.vb = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        c.vb.bind();
        c.vb.upload(rb);
        VertexBuffer.unbind();
    }

    // ------------------------------------------------------------------ far meshes (R3 farBoxes)

    /**
     * Far meshes by (cell stamp, dress seed): the body a figure turns into (FarFigures.rawSeed dress bits under its
     * cell's stamp), baked on the crowd's bake worker the first time a figure wants it (0.9-4 ms a seed: never on the
     * render thread), as quads of 13 floats: the shaded colour, then four corners x, y, z in blocks (feet at 0, front -Z).
     * Bottom faces are left out (never seen from the street). At most MESH_CACHE kept, least recently used dropped. Until
     * a mesh is in, its figures draw as the three-box figure. Render thread only, but for the baked queue.
     */
    static final int MESH_CACHE = 512;
    private static final java.util.LinkedHashMap<Integer, float[]> MESHES = new java.util.LinkedHashMap<>(MESH_CACHE * 2, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<Integer, float[]> e) {
            return size() > MESH_CACHE;
        }
    };
    private static final it.unimi.dsi.fastutil.ints.IntOpenHashSet BAKING = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
    private static final java.util.concurrent.ConcurrentLinkedQueue<Object[]> BAKED = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static final float[] NO_MESH = new float[0];
    /** Meshes baked so far (cells built while one was missing rebuild when this moves). */
    private static int meshesIn;
    private static volatile boolean warned;

    /** Takes in what the bake worker finished (start of a frame). */
    private static void takeBaked() {
        Object[] b;
        while ((b = BAKED.poll()) != null) {
            int key = (Integer) b[0];
            BAKING.remove(key);
            MESHES.put(key, (float[]) b[1]);
            meshesIn++;
        }
    }

    private static float[] farMesh(int stamp, long h) {
        int key = (stamp & 0xFFFF) << 8 | (int) (h >>> 24 & 255);
        float[] m = MESHES.get(key);
        if (m != null) return m == NO_MESH ? null : m;
        if (BAKING.add(key)) {
            long seed = com.jams.relicforge.core.horde.FarFigures.rawSeed(h) | (long) (stamp & 0xFFFF) << 48;
            com.jams.relicforge.client.crowd.CrowdRenderer.baker().execute(() -> {
                float[] out = NO_MESH;
                try {
                    var pool = com.jams.relicforge.RelicContent.bodies();
                    if (pool != null) out = pack(com.jams.relicforge.core.bake.BakedBody.farBoxes(pool, seed));
                } catch (Throwable t) {
                    if (!warned) { warned = true; RelicForge.LOGGER.warn("Bloom far figure mesh failed; three-box figures stay", t); }
                }
                BAKED.add(new Object[]{key, out.length == 0 ? NO_MESH : out});
            });
        }
        return null;
    }

    /** A far mesh as 14-float quads (colour, packed body-space normal, corners), bottoms dropped. */
    static float[] pack(com.jams.relicforge.core.bake.BakedMesh m) {
        int st = com.jams.relicforge.core.bake.BakedMesh.STRIDE;
        float[] out = new float[m.quads * 14];
        int n = 0;
        for (int qd = 0; qd < m.quads; qd++) {
            int o = qd * st;
            float nx = m.q[o], ny = m.q[o + 1], nz = m.q[o + 2];
            if (ny < -0.5f) continue;
            // Unshaded: the face is shaded where it is drawn, by its turned normal (diffuse), as the bodies are.
            out[n++] = Float.intBitsToFloat(m.rgb(qd));
            out[n++] = Float.intBitsToFloat(packNormal(nx, ny, nz));
            for (int k = 0; k < 4; k++) {
                int c = o + 3 + k * 5;
                out[n++] = m.q[c];
                out[n++] = m.q[c + 1];
                out[n++] = m.q[c + 2];
            }
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /** A far mesh at (x, y, z) facing yaw (radians, atan2 convention): its front (-Z) turned to (cos, sin). */
    private static void mesh(float[] m, float x, float y, float z, float yaw, int light) {
        float fx = (float) Math.cos(yaw), fz = (float) Math.sin(yaw);
        for (int o = 0; o < m.length; o += 14) {
            int col = Float.floatToRawIntBits(m[o]);
            int bn = Float.floatToRawIntBits(m[o + 1]);
            float nx = (byte) bn / 127f, ny = (byte) (bn >> 8) / 127f, nz = (byte) (bn >> 16) / 127f;
            int normal = packNormal(-nx * fz - nz * fx, ny, nx * fx - nz * fz);
            for (int k = 0; k < 4; k++) {
                float lx = m[o + 2 + k * 3], ly = m[o + 3 + k * 3], lz = m[o + 4 + k * 3];
                // Body right (+X) goes to (-fz, fx), body front (-Z) to (fx, fz).
                vert(x - lx * fz - lz * fx, y + ly, z + lx * fx - lz * fz, col, light, normal);
            }
        }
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
            // Faces: front (fx, fz), right (-fz, fx), back, left.
            int normal = switch (e) {
                case 0 -> packNormal(fx, 0, fz);
                case 1 -> packNormal(-fz, 0, fx);
                case 2 -> packNormal(-fx, 0, -fz);
                default -> packNormal(fz, 0, -fx);
            };
            vert(px[a], ya, pz[a], rgb, light, normal);
            vert(px[b], ya, pz[b], rgb, light, normal);
            vert(px[b], yb, pz[b], rgb, light, normal);
            vert(px[a], yb, pz[a], rgb, light, normal);
        }
        if (top) {
            for (int e = 3; e >= 0; e--) vert(px[e], yb, pz[e], rgb, light, UP);
        }
    }

    private static int shade(int rgb, float s) {
        return (int) ((rgb >> 16 & 255) * s) << 16 | (int) ((rgb >> 8 & 255) * s) << 8 | (int) ((rgb & 255) * s);
    }

    private static void vert(float x, float y, float z, int col, int light, int normal) {
        if (sn + VS > scratch.length) scratch = java.util.Arrays.copyOf(scratch, scratch.length * 2);
        scratch[sn++] = x; scratch[sn++] = y; scratch[sn++] = z;
        scratch[sn++] = Float.intBitsToFloat(col);
        scratch[sn++] = Float.intBitsToFloat(light);
        scratch[sn++] = Float.intBitsToFloat(normal);
    }

    static int packNormal(float nx, float ny, float nz) {
        return (Math.round(nx * 127) & 255) | (Math.round(ny * 127) & 255) << 8 | (Math.round(nz * 127) & 255) << 16;
    }

    private static final int UP = packNormal(0, 1, 0);
    // Lighting.DIFFUSE_LIGHT_0 / _1, the world-space directions the level's entity pass lights by (Lighting.setupLevel).
    private static final float L0X, L0Y, L0Z, L1X, L1Y, L1Z;
    static {
        float a = (float) Math.sqrt(0.2 * 0.2 + 1 + 0.7 * 0.7);
        L0X = 0.2f / a; L0Y = 1 / a; L0Z = -0.7f / a;
        L1X = -0.2f / a; L1Y = 1 / a; L1Z = 0.7f / a;
    }

    /**
     * The entity shader's diffuse for a world-space normal (minecraft_mix_light: 0.4 ambient + 0.6 per light, at most
     * 1), so a figure's faces are as bright as the same faces of the crowd body it becomes (entityCutoutNoCull, which
     * the leash pass the figures draw in leaves out). Top 1.0, north/south faces 0.74, east/west 0.50.
     */
    static float diffuse(int n) {
        float nx = (byte) n / 127f, ny = (byte) (n >> 8) / 127f, nz = (byte) (n >> 16) / 127f;
        float l = 0.4f + 0.6f * (Math.max(0, nx * L0X + ny * L0Y + nz * L0Z) + Math.max(0, nx * L1X + ny * L1Y + nz * L1Z));
        return Math.min(1f, l);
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

    /** Vertices through an entity render type: unshaded colours and real normals (the entity shader does the diffuse). */
    private static void put(VertexConsumer vc, PoseStack pose, float[] v, int len) {
        Matrix4f m = pose.last().pose();
        org.joml.Matrix3f nm = pose.last().normal();
        int last = 0x7FFFFFFF;
        float nx = 0, ny = 1, nz = 0;
        for (int i = 0; i < len; i += VS) {
            int n = Float.floatToRawIntBits(v[i + 5]);
            if (n != last) {
                last = n;
                FastVertex.normal(nm, (byte) n / 127f, (byte) (n >> 8) / 127f, (byte) (n >> 16) / 127f);
                nx = FastVertex.nx(); ny = FastVertex.ny(); nz = FastVertex.nz();
            }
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
        sn = 0;
        for (var e : MARCHES.int2ObjectEntrySet()) {
            Group g = e.getValue();
            double f = Math.min(1, (t - g.t0) / 10.0);
            double gx = g.px + (g.x - g.px) * f, gz = g.pz + (g.z - g.pz) * f;
            int n = Math.min(g.count, com.jams.relicforge.core.horde.FarFigures.MARCH_CAP);
            for (int j = 0; j < n; j++) {
                if (setting == FarCrowdSetting.SOME && j % 4 != 0) continue;
                long h = com.jams.relicforge.core.horde.FarFigures.marchHash(e.getIntKey(), j);
                double[] p = com.jams.relicforge.core.horde.FarFigures.marchPlace(e.getIntKey(), j, gx, gz, g.heading);
                double x = p[0], z = p[1];
                double d = Math.hypot(x - cam.x, z - cam.z);
                if (d < INNER || d > outer) continue;
                int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
                int y = com.jams.relicforge.horde.StreetHeight.at(level, bx, bz, bandMin, bandMax);
                if (y == com.jams.relicforge.core.horde.FarFigures.UNLOADED || y == com.jams.relicforge.core.horde.FarFigures.NO_STAND) continue;
                float bob = (float) Math.abs(Math.sin(t * 0.35 + (h >>> 8 & 63))) * 0.08f;
                int light = figureLight(level, bx, y + 1, bz);
                if (light < 0) continue;
                figure((float) (x - cam.x), (float) (y + bob - cam.y), (float) (z - cam.z), g.heading, palette(h), light, (int) (h >>> 56 & 3));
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
