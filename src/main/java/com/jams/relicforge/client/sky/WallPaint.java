package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dome.BandPaint;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.dome.Leak;
import com.jams.relicforge.dome.Pillar;
import com.jams.relicforge.dome.WallFace;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.jams.relicforge.client.sky.IndoorSky.*;

/**
 * The built wall's base, painted (rf333). Below the build limit the dome's wall is real blocks, but blocks are only
 * drawn within render distance; past that the sky paints the same face, block for block, so the wall reads as one
 * thing from any distance. Each block of {@link WallFace}'s pattern, which repeats every {@link WallFace#REPEAT}
 * blocks along the wall, is its block texture boxed down to {@link #GRAIN} texels a side, darkened in the bays'
 * corners as the set-back blocks are (rf347); a second texture holds what glows (the lamps), laid on additively so
 * it stays lit at night as the blocks do. The haze is worked out per vertex from where you stand, in the colour the
 * land's fog takes. The stair pillars (rf334) stand out of it as plain boxes. rf348 lays the weathering
 * ({@link WallFace#wear}, repeating every {@link WallFace#WEAR} blocks) over the face as its own layer, shades each
 * stretch by how far it is turned from the sun, and paints the fins' shadows across the bays when the sun rakes along.
 */
final class WallPaint {
    private WallPaint() {}

    static final ResourceLocation FACE = RelicForge.id("dome_wall_face");
    static final ResourceLocation GLOW = RelicForge.id("dome_wall_glow");
    static final ResourceLocation WEAR = RelicForge.id("dome_wall_wear");
    /** Rows of the pattern on a vanilla-height overworld: the apron at y64 to the build limit at y320. */
    static final int ROWS = 256;
    /** Strips round the circle; the bottom of the wall below the apron, in world units under the floor. */
    static final int AROUND = 1440;
    static final float FOOT = -2000;
    /** Pillars nearer than this are left to their blocks. */
    static final float NEAR_PILLAR = 600;

    private static DynamicTexture face, glow, wear;
    /** The face texture's average colour (rf361). */
    private static float[] faceTone = {0.6f, 0.6f, 0.6f};

    /**
     * rf361 (Jams: every crack showed from 15000 blocks out): the paint gives up its detail with distance, so the wall
     * reads as a flat painted thing until you come close. The weathering fades out between WEAR_NEAR and WEAR_FAR
     * blocks from you; the face's pattern (fins, bays, lamps, pipes) fades to its own average tone between FACE_NEAR
     * and FACE_FAR, keeping a faint FACE_FLOOR of it. The real blocks take over within render distance.
     */
    static final float WEAR_NEAR = 600, WEAR_FAR = 2500, FACE_NEAR = 1500, FACE_FAR = 6000, FACE_FLOOR = 0.15f;

    /** How much detail the paint at angle {@code t} keeps, seen from {@code at}: 1 within near, 0 past far. */
    static float detail(Vec3 at, float t, float radius, float near, float far) {
        if (!lod) return 1;
        double dx = radius * Math.cos(t) - at.x, dz = radius * Math.sin(t) - at.z;
        float k = clamp((float) ((Math.sqrt(dx * dx + dz * dz) - near) / (far - near)));
        return 1 - k * k * (3 - 2 * k);
    }

    static float faceDetail(Vec3 at, float t, float radius) {
        return FACE_FLOOR + (1 - FACE_FLOOR) * detail(at, t, radius, FACE_NEAR, FACE_FAR);
    }
    /** How far the side of the wall turned from the sun darkens, and how dark a fin's shadow falls across a bay (rf348). */
    static final float SUN_SHADE = 0.3f, FIN_SHADOW = 0.3f;

    /** Texels a block across in the face texture: enough for the blocks' own grain and the bays' corner shadow (rf347). */
    static final int GRAIN = 4;

    private static void ensureTextures() {
        if (face != null) return;
        face = new DynamicTexture(WallFace.REPEAT * GRAIN, ROWS * GRAIN, false);
        glow = new DynamicTexture(WallFace.REPEAT, ROWS, false);
        NativeImage f = face.getPixels(), g = glow.getPixels();
        java.util.Map<String, int[]> looks = new java.util.HashMap<>();
        for (int row = 0; row < ROWS; row++) {
            int v = ROWS - 1 - row;
            for (int u = 0; u < WallFace.REPEAT; u++) {
                WallFace.Part part = WallFace.face(u, v, ROWS);
                int[] look = looks.computeIfAbsent(texture(part, u, v), name -> look(name, part.colour));
                float shade = shade(u, v);
                for (int y = 0; y < GRAIN; y++) {
                    for (int x = 0; x < GRAIN; x++) {
                        f.setPixelRGBA(u * GRAIN + x, row * GRAIN + y, abgr(scaleRgb(look[y * GRAIN + x], shade), 1));
                    }
                }
                g.setPixelRGBA(u, row, part.glow == 0 ? 0 : abgr(part.glow, 1));
            }
        }
        // the weathering, its own layer at a block a texel: it repeats every WallFace.WEAR blocks, not every REPEAT
        wear = new DynamicTexture(WallFace.WEAR, ROWS, false);
        NativeImage w = wear.getPixels();
        for (int row = 0; row < ROWS; row++) {
            int v = ROWS - 1 - row;
            for (int u = 0; u < WallFace.WEAR; u++) {
                WallFace.Part at = WallFace.at(u, v, ROWS), worn = at == WallFace.face(u, v, ROWS) ? null : at;
                if (worn == null) {
                    // clear, but concrete-coloured, so the mipmaps don't darken the marks' edges
                    w.setPixelRGBA(u, row, abgr(WallFace.Part.CONCRETE.colour, 0));
                } else {
                    int[] look = looks.computeIfAbsent(texture(worn, u, v), name -> look(name, worn.colour));
                    w.setPixelRGBA(u, row, abgr(scaleRgb(average(look), shade(u, v)), 1));
                }
            }
        }
        // the face's colour from far off, where its pattern has faded into one tone (rf361)
        long sr = 0, sg = 0, sb = 0;
        int n = f.getWidth() * f.getHeight();
        for (int y = 0; y < f.getHeight(); y++) {
            for (int x = 0; x < f.getWidth(); x++) {
                int px = f.getPixelRGBA(x, y); // ABGR
                sr += px & 255;
                sg += (px >> 8) & 255;
                sb += (px >> 16) & 255;
            }
        }
        faceTone = new float[] {sr / (255f * n), sg / (255f * n), sb / (255f * n)};
        face.upload();
        glow.upload();
        wear.upload();
        Minecraft mc = Minecraft.getInstance();
        mc.getTextureManager().register(FACE, face);
        mc.getTextureManager().register(GLOW, glow);
        mc.getTextureManager().register(WEAR, wear);
        for (DynamicTexture t : new DynamicTexture[] {face, glow, wear}) {
            t.setFilter(false, false);
            t.bind();
            GlStateManager._texParameter(3553, 10242, 10497); // repeat along the wall
            GlStateManager._texParameter(3553, 10243, 33071); // clamp up it
        }
        // the face's grain would sparkle from 15000 blocks off without mipmaps
        for (DynamicTexture t : new DynamicTexture[] {face, wear}) {
            t.bind();
            GlStateManager._texParameter(3553, 33085, 12); // GL_TEXTURE_MAX_LEVEL
            GlStateManager._texParameter(3553, 10241, 9987); // GL_LINEAR_MIPMAP_LINEAR
            org.lwjgl.opengl.GL30.glGenerateMipmap(3553);
        }
    }

    private static int average(int[] look) {
        int r = 0, g = 0, b = 0;
        for (int c : look) {
            r += (c >> 16) & 255;
            g += (c >> 8) & 255;
            b += c & 255;
        }
        return (r / look.length) << 16 | (g / look.length) << 8 | b / look.length;
    }

    /** The block texture a part shows at {@code u}, {@code v}; plain concrete takes one of its three boards. */
    private static String texture(WallFace.Part part, int u, int v) {
        String name = "premises_wall_" + part.getSerializedName();
        if (part != WallFace.Part.CONCRETE) return name;
        int pick = (int) (IndoorSky.hash(u, v, 47) * 3);
        return pick == 0 ? name : name + "_" + Math.min(pick, 2);
    }

    /** The block texture boxed down to {@link #GRAIN} texels a side, as RGB; flat {@code fallback} if it won't load. */
    private static int[] look(String name, int fallback) {
        int[] out = new int[GRAIN * GRAIN];
        java.util.Arrays.fill(out, fallback);
        var res = Minecraft.getInstance().getResourceManager().getResource(RelicForge.id("textures/block/" + name + ".png"));
        if (res.isEmpty()) return out;
        try (var in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            int cw = img.getWidth() / GRAIN, ch = img.getHeight() / GRAIN;
            if (cw < 1 || ch < 1) return out;
            for (int gy = 0; gy < GRAIN; gy++) {
                for (int gx = 0; gx < GRAIN; gx++) {
                    long r = 0, gr = 0, b = 0;
                    for (int y = 0; y < ch; y++) {
                        for (int x = 0; x < cw; x++) {
                            int p = img.getPixelRGBA(gx * cw + x, gy * ch + y); // ABGR
                            r += p & 255;
                            gr += (p >> 8) & 255;
                            b += (p >> 16) & 255;
                        }
                    }
                    int n = cw * ch;
                    out[gy * GRAIN + gx] = (int) (r / n) << 16 | (int) (gr / n) << 8 | (int) (b / n);
                }
            }
        } catch (java.io.IOException | RuntimeException e) {
            RelicForge.LOGGER.warn("Relicforge: couldn't read {} for the painted wall; using its flat colour", name, e);
        }
        return out;
    }

    /**
     * The shadow in a set-back bay's inside corners, as the blocks get from smooth lighting: the column beside each fin,
     * and the rows under the lamp band and over the plinth.
     */
    static float shade(int u, int v) {
        if (!WallFace.recessed(u, v, ROWS)) return 1;
        float s = 1;
        if (WallFace.fin(u - 1) || WallFace.fin(u + 1)) s *= 0.72f;
        if (v == ROWS - 7 || v == WallFace.PLINTH) s *= 0.8f;
        return s;
    }

    private static int scaleRgb(int rgb, float k) {
        if (k >= 1) return rgb;
        int r = Math.round(((rgb >> 16) & 255) * k), g = Math.round(((rgb >> 8) & 255) * k), b = Math.round((rgb & 255) * k);
        return r << 16 | g << 8 | b;
    }

    static int abgr(int rgb, float a) {
        int r = (rgb >> 16) & 255, gr = (rgb >> 8) & 255, b = rgb & 255;
        return (Math.round(a * 255) << 24) | (b << 16) | (gr << 8) | r;
    }

    /** The base's parts, each kept on the GPU and rebuilt only when what it reads changes (rf358). */
    private static final CachedMesh FACE_MESH = new CachedMesh(), WEAR_MESH = new CachedMesh(), FIN_MESH = new CachedMesh(),
            GLOW_MESH = new CachedMesh(), BASE_MESH = new CachedMesh(), FLAT_MESH = new CachedMesh();
    private static final CachedMesh BAND_MESH = new CachedMesh(), BAND_HAZE_MESH = new CachedMesh(), FLOOD_MESH = new CachedMesh();
    /** Key steps: light and colour in 1/256ths. */
    private static final double LIGHT_STEP = 1 / 256.0;
    /**
     * rf360: the haze only changes smoothly round the circle, so the parts that hold it (and are rebuilt as you move)
     * are cut into a quarter as many strips as the textured face, whose blocks need the finer ones.
     */
    static final int HAZE_AROUND = AROUND / 4;
    /** The client config's {@code wallLod} (rf362), read once a frame: off, full detail everywhere and finer haze. */
    private static boolean lod = true;

    static int hazeAround() {
        return lod ? HAZE_AROUND : AROUND;
    }

    static float hazeTh(int j) {
        return (float) (-Math.PI + Math.PI * 2 * j / hazeAround());
    }

    /**
     * How far you move before the haze is rebuilt (rf360): 8 blocks near the wall, where it changes quickly, 32 out
     * in the world, thousands of blocks away, where a step that size moves it by a fraction of a percent.
     */
    static double camStep(Vec3 cam, float radius) {
        return radius - Dome.r(cam.x, cam.z) < 1500 ? 8 : 32;
    }

    /** Where you stand, snapped to {@code step}, and the key for it. */
    private static Vec3 snap(Vec3 cam, double step) {
        return new Vec3(Math.round(cam.x / step) * step, Math.round(cam.y / step) * step, Math.round(cam.z / step) * step);
    }

    private static int[] placeKey(Vec3 at, double step) {
        return new int[] {(int) step, (int) Math.round(at.x / step), (int) Math.round(at.y / step), (int) Math.round(at.z / step)};
    }

    /** What {@link #hidden} reads, for a mesh key. */
    private static int[] cullKey() {
        return new int[] {lod ? 1 : 0, behind ? 1 : 0, behind ? CachedMesh.q(camTh, 1 / 512.0) : 0, CachedMesh.q(hideTh, 1 / 4096.0)};
    }

    private static final Matrix4f IDENTITY = new Matrix4f();

    private static int[] with(int[] k, int... more) {
        int[] out = java.util.Arrays.copyOf(k, k.length + more.length);
        System.arraycopy(more, 0, out, k.length, more.length);
        return out;
    }

    private static int[] key(int[] cull, double... values) {
        int[] k = java.util.Arrays.copyOf(cull, cull.length + values.length);
        for (int i = 0; i < values.length; i++) k[cull.length + i] = CachedMesh.q(values[i], LIGHT_STEP);
        return k;
    }

    /** Draws the base in the dome's pose; {@code fog} is the colour the land's fog has just now. */
    static void draw(ClientLevel level, Matrix4f pose, Camera camera, Light l, float[] fog) {
        ensureTextures();
        lod = com.jams.relicforge.client.ClientConfig.wallLod();
        float spread = spread(), radius = Dome.clientRadius();
        float apron = Dome.APRON_Y - FLOOR_Y, top = level.getMaxBuildHeight() - FLOOR_Y;
        Vec3 cam = camera.getPosition();
        // inside a stair pillar you stand behind the wall's line: its near stretch would hang between you and the doorway
        cull(cam, radius, true);
        // the face is lit like the blocks: by day nearly full, by night dim
        float lit = (0.18f + 0.72f * l.day) * (1 - 0.25f * l.rain);
        float[] base = rgb(WallFace.Part.CONCRETE.colour);
        int[] cull = cullKey();
        // the strips' shape only changes with the radius and build height
        int[] shape = key(cull, radius / 64.0, apron / 64.0, top / 64.0);
        // where you stand, for the haze, rounded so walking rebuilds it every few blocks, not every frame
        double step = camStep(cam, radius);
        Vec3 snapped = snap(cam, step), at = new Vec3(snapped.x, cam.y, snapped.z);

        // rf361: the detail fades with distance, so these follow you too (in the same steps as the haze)
        int[] place = placeKey(new Vec3(snapped.x, 0, snapped.z), step);
        java.util.function.DoubleUnaryOperator faceFade = t -> faceDetail(at, (float) t, radius);
        java.util.function.DoubleUnaryOperator wearFade = t -> detail(at, (float) t, radius, WEAR_NEAR, WEAR_FAR);
        int[] lightKey = with(key(shape, lit, l.sunX, l.day), place);

        RenderSystem.setShaderTexture(0, FACE);
        FACE_MESH.draw(key(shape, lit, l.sunX, l.day), DefaultVertexFormat.POSITION_TEX_COLOR,
                b -> strips(b, IDENTITY, radius, apron, top, lit, 1, WallFace.REPEAT, l, null), pose, SkyShaders::tex);

        // far off, the pattern gives way to the face's own tone laid over it
        FLAT_MESH.draw(lightKey, DefaultVertexFormat.POSITION_COLOR, b -> {
            for (int j = 0; j < AROUND; j++) {
                float t0 = th(j), t1 = th(j + 1);
                if (hidden(t0, t1)) continue;
                float a0 = 1 - faceDetail(at, t0, radius), a1 = 1 - faceDetail(at, t1, radius);
                if (a0 < 0.004f && a1 < 0.004f) continue;
                float c0 = lit * sunShade(t0, l), c1 = lit * sunShade(t1, l);
                float x0 = WALL * (float) Math.cos(t0), z0 = WALL * (float) Math.sin(t0);
                float x1 = WALL * (float) Math.cos(t1), z1 = WALL * (float) Math.sin(t1);
                b.vertex(x0 * K, apron * K, z0 * K).color(faceTone[0] * c0, faceTone[1] * c0, faceTone[2] * c0, a0).endVertex();
                b.vertex(x0 * K, top * K, z0 * K).color(faceTone[0] * c0, faceTone[1] * c0, faceTone[2] * c0, a0).endVertex();
                b.vertex(x1 * K, top * K, z1 * K).color(faceTone[0] * c1, faceTone[1] * c1, faceTone[2] * c1, a1).endVertex();
                b.vertex(x1 * K, apron * K, z1 * K).color(faceTone[0] * c1, faceTone[1] * c1, faceTone[2] * c1, a1).endVertex();
            }
        }, pose, SkyShaders::color);

        // the weathering over it (rf348), only up close
        RenderSystem.setShaderTexture(0, WEAR);
        WEAR_MESH.draw(lightKey, DefaultVertexFormat.POSITION_TEX_COLOR,
                b -> strips(b, IDENTITY, radius, apron, top, lit, 1, WallFace.WEAR, l, wearFade), pose, SkyShaders::tex);

        // the fins' shadows across the bays, when the sun rakes along the wall
        boolean sunUp = l.day > 0.05f && l.sunY >= 0;
        FIN_MESH.draw(with(key(shape, sunUp ? 1 : 0, sunUp ? l.sunX : 0, sunUp ? l.day : 0), place), DefaultVertexFormat.POSITION_COLOR,
                b -> finShadows(b, IDENTITY, radius, apron, top, l, faceFade), pose, SkyShaders::color);

        // what glows, added on: the lamps stay a faint line far off
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShaderTexture(0, GLOW);
        GLOW_MESH.draw(with(shape, place), DefaultVertexFormat.POSITION_TEX_COLOR,
                b -> strips(b, IDENTITY, radius, apron, top, 1, 0.9f, WallFace.REPEAT, null,
                        t -> 0.35 + 0.65 * faceFade.applyAsDouble(t)), pose, SkyShaders::tex);
        RenderSystem.defaultBlendFunc();

        // the foundations under the apron, then the haze over all of it
        float hazeLen = l.hazeLen * spread;
        int[] baseKey = with(key(shape, lit, fog[0], fog[1], fog[2], hazeLen / 16.0), place);
        BASE_MESH.draw(baseKey, DefaultVertexFormat.POSITION_COLOR, b -> {
            for (int j = 0; j < hazeAround(); j++) {
                float t0 = hazeTh(j), t1 = hazeTh(j + 1);
                if (hidden(t0, t1)) continue;
                quad(b, IDENTITY, t0, t1, FOOT, apron, scale(base, lit), 1, 1);
            }
            for (int j = 0; j < hazeAround(); j++) {
                float t0 = hazeTh(j), t1 = hazeTh(j + 1);
                if (hidden(t0, t1)) continue;
                float a0 = haze(at, t0, radius, hazeLen), a1 = haze(at, t1, radius, hazeLen);
                quad(b, IDENTITY, t0, t1, FOOT, top, fog, a0, a1);
            }
            pillars(b, IDENTITY, at, radius, spread, top, lit, fog, hazeLen);
            leaks(b, IDENTITY, at, radius, apron, lit, fog, hazeLen);
        }, pose, SkyShaders::color);
        cracks(level, pose, cam, radius, apron, top, lit, fog, hazeLen);
        RenderSystem.setShader(SkyShaders::tex);
    }

    /** The Annex blue the cracks' light is (WitnessMesh.HIVE). */
    static final int RIFT_BLUE = 0x2E9BFF;

    /**
     * rf439 (Jams: couldn't find the split, nor see it on the wall): every split crack in the wall, painted as the
     * jagged black split it is, a blue light round its edges and a thin blue streak of it running up the wall and the
     * band above to the rim, so it can be found from anywhere in the dish. Far off it is drawn bigger than it is (up to
     * six times), or it would be a pixel; up close it is its real size, and the real blocks are in front of it anyway.
     */
    private static void cracks(ClientLevel level, Matrix4f pose, Vec3 cam, float radius, float apron, float top, float lit, float[] fog, float hazeLen) {
        java.util.List<com.jams.relicforge.client.archivist.fight.FightClient.Crack> list = com.jams.relicforge.client.archivist.fight.FightClient.cracks();
        if (list.isEmpty()) return;
        float[] dark = rgb(0x05040A), blue = rgb(RIFT_BLUE);
        float pulse = 0.8f + 0.2f * (float) Math.sin(level.getGameTime() * 0.08);
        BufferBuilder b = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(SkyShaders::color);
        // the split itself
        b.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (var c : list) {
            if (!c.split()) continue;
            CrackPaint p = new CrackPaint(c.shape(), cam, radius, apron, top);
            float a = haze(cam, p.th, radius, hazeLen) * 0.6f;
            float[] k = {dark[0] + (fog[0] - dark[0]) * a, dark[1] + (fog[1] - dark[1]) * a, dark[2] + (fog[2] - dark[2]) * a};
            for (int i = 0; i < p.steps; i++) {
                p.strip(b, pose, i, -1, 1, k, 1, 1);
            }
        }
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.end());
        // and its light, added on
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        b.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (var c : list) {
            if (!c.split()) continue;
            CrackPaint p = new CrackPaint(c.shape(), cam, radius, apron, top);
            float glow = (1 - 0.5f * haze(cam, p.th, radius, hazeLen)) * pulse;
            for (int i = 0; i < p.steps; i++) {
                // a rim of light either side, fading out from the edge
                p.strip(b, pose, i, -3.5f, -1, blue, 0, 0.55f * glow);
                p.strip(b, pose, i, 1, 3.5f, blue, 0.55f * glow, 0);
            }
            // the streak up the wall and the band, fading as it climbs
            float w = Math.max(1.5f, p.dist * 0.0009f) / radius;
            float y0 = apron + p.top, y1 = RIM;
            float t0 = p.th - w, t1 = p.th + w;
            int n = 8;
            for (int i = 0; i < n; i++) {
                float ya = y0 + (y1 - y0) * i / n, yb = y0 + (y1 - y0) * (i + 1) / n;
                float aa = 0.45f * glow * (1 - (float) i / n), ab = 0.45f * glow * (1 - (float) (i + 1) / n);
                float[] a0 = point(t0, ya), a1 = point(t1, ya), b0 = point(t0, yb), b1 = point(t1, yb);
                b.vertex(pose, a0[0] * K, a0[1] * K, a0[2] * K).color(blue[0], blue[1], blue[2], aa).endVertex();
                b.vertex(pose, b0[0] * K, b0[1] * K, b0[2] * K).color(blue[0], blue[1], blue[2], ab).endVertex();
                b.vertex(pose, b1[0] * K, b1[1] * K, b1[2] * K).color(blue[0], blue[1], blue[2], ab).endVertex();
                b.vertex(pose, a1[0] * K, a1[1] * K, a1[2] * K).color(blue[0], blue[1], blue[2], aa).endVertex();
            }
        }
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.end());
        RenderSystem.defaultBlendFunc();
    }

    /** A crack laid out on the painted wall: its middle and half-width up it, grown with distance. */
    private static final class CrackPaint {
        final com.jams.relicforge.core.archivist.fight.CrackShape s;
        final float th, dist, grow, top, radius, apron;
        final int steps;

        CrackPaint(com.jams.relicforge.core.archivist.fight.CrackShape s, Vec3 cam, float radius, float apron, float wallTop) {
            this.s = s;
            this.radius = radius;
            this.apron = apron;
            th = (s.u() + 0.5f) / radius;
            dist = (float) Math.hypot(radius * Math.cos(th) - cam.x, radius * Math.sin(th) - cam.z);
            grow = Math.max(1, Math.min(6, dist / 2500));
            top = Math.min(s.height() * grow, wallTop - apron);
            steps = Math.max(8, Math.min(60, s.height() / 3));
        }

        /** Across strip {@code i} up it, from {@code f0} to {@code f1} half-widths off its middle, alphas at each side. */
        void strip(BufferBuilder b, Matrix4f pose, int i, float f0, float f1, float[] c, float a0, float a1) {
            float va = top * i / steps, vb = top * (i + 1) / steps;
            float[] lo = at(va), hi = at(vb);
            float[] p00 = point((lo[0] + f0 * lo[1]) / radius, apron + va), p01 = point((lo[0] + f1 * lo[1]) / radius, apron + va);
            float[] p11 = point((hi[0] + f1 * hi[1]) / radius, apron + vb), p10 = point((hi[0] + f0 * hi[1]) / radius, apron + vb);
            b.vertex(pose, p00[0] * K, p00[1] * K, p00[2] * K).color(c[0], c[1], c[2], a0).endVertex();
            b.vertex(pose, p01[0] * K, p01[1] * K, p01[2] * K).color(c[0], c[1], c[2], a1).endVertex();
            b.vertex(pose, p11[0] * K, p11[1] * K, p11[2] * K).color(c[0], c[1], c[2], a1).endVertex();
            b.vertex(pose, p10[0] * K, p10[1] * K, p10[2] * K).color(c[0], c[1], c[2], a0).endVertex();
        }

        /** {middle, half-width} along the wall in blocks, {@code v} up the painted crack. */
        float[] at(float v) {
            int sv = (int) Math.floor(v / grow);
            float mid = (float) (s.u() + (s.middle(sv) - s.u()) * grow);
            float half = (float) Math.max(0.5, s.half(Math.min(sv, s.height() - 1))) * grow;
            return new float[] {mid, half};
        }
    }

    /** rf334: the stair pillars, as plain boxes standing out of the painted wall, hazed like it. */
    private static void pillars(BufferBuilder b, Matrix4f pose, Vec3 cam, float radius, float spread, float top, float lit, float[] fog, float hazeLen) {
        float[] c = scale(rgb(WallFace.Part.PILASTER.colour), lit);
        int half = (int) Math.floor(Math.PI * radius);
        float front = WALL * (radius - Pillar.OUT) / radius;
        for (int slot = Math.floorDiv(-half, Pillar.EVERY); slot <= Math.floorDiv(half, Pillar.EVERY); slot++) {
            int s = Pillar.start(slot, (int) radius);
            if (s == Integer.MIN_VALUE) continue;
            float t0 = s / radius, t1 = (s + Pillar.WIDE) / radius;
            // near enough, the real one is there in blocks (and you may be inside it)
            float mid = (t0 + t1) / 2;
            if (Math.hypot(radius * Math.cos(mid) - cam.x, radius * Math.sin(mid) - cam.z) < NEAR_PILLAR) continue;
            float a = haze(cam, (t0 + t1) / 2, radius - Pillar.OUT, hazeLen);
            float[] k = new float[] {c[0] + (fog[0] - c[0]) * a, c[1] + (fog[1] - c[1]) * a, c[2] + (fog[2] - c[2]) * a};
            float[] side = scale(k, 0.85f);
            box(b, pose, front, WALL, t0, t1, top, k, side);
        }
    }

    /** rf335: the Backrooms leaks, as ragged patches of their level's colour on the painted wall. */
    private static void leaks(BufferBuilder b, Matrix4f pose, Vec3 cam, float radius, float apron, float lit, float[] fog, float hazeLen) {
        int half = (int) Math.floor(Math.PI * radius);
        int sides = 14;
        for (int slot = Math.floorDiv(-half, Leak.EVERY); slot <= Math.floorDiv(half, Leak.EVERY); slot++) {
            Leak.Site s = Leak.site(slot, (int) radius);
            if (s == null) continue;
            float mid = s.u() / radius;
            if (hidden(mid, mid)) continue;
            float a = haze(cam, mid, radius, hazeLen);
            float[] c = scale(rgb(Leak.colour(s.level())), lit);
            float[] k = new float[] {c[0] + (fog[0] - c[0]) * a, c[1] + (fog[1] - c[1]) * a, c[2] + (fog[2] - c[2]) * a};
            float cy = apron + s.v();
            for (int i = 0; i < sides; i++) {
                float[] p0 = rim(s, i, sides, radius, apron, cy), p1 = rim(s, i + 1, sides, radius, apron, cy);
                float[] o = point(mid, cy);
                vert(b, pose, o[0], o[1], o[2], k);
                vert(b, pose, p0[0], p0[1], p0[2], k);
                vert(b, pose, p1[0], p1[1], p1[2], k);
                vert(b, pose, p1[0], p1[1], p1[2], k);
            }
        }
    }

    /** A point on a leak's ragged edge, kept above the apron. */
    private static float[] rim(Leak.Site s, int i, int sides, float radius, float apron, float cy) {
        double ang = Math.PI * 2 * i / sides;
        float wob = 0.8f + 0.35f * IndoorSky.hash(s.seed(), i % sides, 91);
        float du = (float) Math.cos(ang) * s.size() * wob, dv = (float) Math.sin(ang) * s.size() * 0.8f * wob;
        return point((s.u() + du) / radius, Math.max(apron, cy + dv));
    }

    private static float[] point(float th, float y) {
        float r = WALL - 0.5f;
        return new float[] {r * (float) Math.cos(th), y, r * (float) Math.sin(th)};
    }

    // ---- rf335: the painted band above the build limit ----------------------------------------------------------

    static final ResourceLocation BAND = RelicForge.id("dome_band");
    private static DynamicTexture band;
    private static java.util.concurrent.CompletableFuture<int[]> bandPixels;
    /** Rows of the band, for haze that changes up it. */
    static final int BAND_ROWS = 6;

    /** Whether the band's picture is painted and uploaded; starts painting it off the render thread if not. */
    private static boolean bandReady() {
        if (band != null) return true;
        if (bandPixels == null) {
            bandPixels = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                int[] px = new int[BandPaint.W * BandPaint.H];
                for (int y = 0; y < BandPaint.H; y++) {
                    for (int x = 0; x < BandPaint.W; x++) px[y * BandPaint.W + x] = BandPaint.texel(x, y);
                }
                return px;
            });
        }
        if (!bandPixels.isDone()) return false;
        int[] px = bandPixels.join();
        band = new DynamicTexture(BandPaint.W, BandPaint.H, false);
        NativeImage img = band.getPixels();
        for (int y = 0; y < BandPaint.H; y++) {
            for (int x = 0; x < BandPaint.W; x++) img.setPixelRGBA(x, y, abgr(px[y * BandPaint.W + x], 1));
        }
        band.upload();
        Minecraft.getInstance().getTextureManager().register(BAND, band);
        band.setFilter(false, false);
        band.bind();
        GlStateManager._texParameter(3553, 10242, 10497); // repeat along the wall
        GlStateManager._texParameter(3553, 10243, 33071); // clamp up it
        return true;
    }

    /**
     * rf335: the band of wall from {@code y0} (the build limit, or the floor on a dome that travels with you) up to the
     * rim, painted concrete lit by the room and hazed like any other surface, with floodlights washing it after dark.
     * Drawn whatever the screens are doing: paint doesn't glitch.
     */
    static void band(Matrix4f pose, Vec3 cam, boolean anchored, float y0, Light l, float[] fog) {
        if (!bandReady()) return;
        lod = com.jams.relicforge.client.ClientConfig.wallLod();
        float radius = anchored ? Dome.clientRadius() : WALL, spread = anchored ? spread() : 1;
        Vec3 eye = anchored ? cam : new Vec3(0, cam.y, 0);
        cull(eye, radius, anchored);
        float lit = (0.18f + 0.72f * l.day) * (1 - 0.25f * l.rain), y1 = RIM;
        float hazeLen = l.hazeLen * spread;
        // rf358: kept on the GPU, rebuilt only when the light, the fog or where you stand (in steps) changes
        double step = camStep(eye, radius);
        Vec3 at = snap(eye, step);
        float eyeY = (float) (at.y - FLOOR_Y);
        int[] shape = key(cullKey(), radius / 64.0, y0 / 64.0);
        int[] place = with(key(shape, fog[0], fog[1], fog[2], hazeLen / 16.0), placeKey(at, step));

        RenderSystem.setShaderTexture(0, BAND);
        BAND_MESH.draw(key(shape, lit), DefaultVertexFormat.POSITION_TEX_COLOR, b -> {
            for (int j = 0; j < AROUND; j++) {
                float t0 = th(j), t1 = th(j + 1);
                if (hidden(t0, t1)) continue;
                float u0 = t0 * radius / BandPaint.PERIOD, u1 = t1 * radius / BandPaint.PERIOD;
                float x0 = WALL * (float) Math.cos(t0), z0 = WALL * (float) Math.sin(t0);
                float x1 = WALL * (float) Math.cos(t1), z1 = WALL * (float) Math.sin(t1);
                b.vertex(x0 * K, y0 * K, z0 * K).uv(u0, 1).color(lit, lit, lit, 1).endVertex();
                b.vertex(x0 * K, y1 * K, z0 * K).uv(u0, 0).color(lit, lit, lit, 1).endVertex();
                b.vertex(x1 * K, y1 * K, z1 * K).uv(u1, 0).color(lit, lit, lit, 1).endVertex();
                b.vertex(x1 * K, y0 * K, z1 * K).uv(u1, 1).color(lit, lit, lit, 1).endVertex();
            }
        }, pose, SkyShaders::tex);

        // the haze over it, thicker with distance (up it as well as out to it)
        BAND_HAZE_MESH.draw(place, DefaultVertexFormat.POSITION_COLOR, b -> {
            for (int j = 0; j < hazeAround(); j++) {
                float t0 = hazeTh(j), t1 = hazeTh(j + 1);
                if (hidden(t0, t1)) continue;
                for (int k = 0; k < BAND_ROWS; k++) {
                    float ya = y0 + (y1 - y0) * k / BAND_ROWS, yb = y0 + (y1 - y0) * (k + 1) / BAND_ROWS;
                    float a00 = haze(at, t0, radius, ya - eyeY, hazeLen), a01 = haze(at, t0, radius, yb - eyeY, hazeLen);
                    float a10 = haze(at, t1, radius, ya - eyeY, hazeLen), a11 = haze(at, t1, radius, yb - eyeY, hazeLen);
                    float x0 = WALL * (float) Math.cos(t0), z0 = WALL * (float) Math.sin(t0);
                    float x1 = WALL * (float) Math.cos(t1), z1 = WALL * (float) Math.sin(t1);
                    b.vertex(x0 * K, ya * K, z0 * K).color(fog[0], fog[1], fog[2], a00).endVertex();
                    b.vertex(x0 * K, yb * K, z0 * K).color(fog[0], fog[1], fog[2], a01).endVertex();
                    b.vertex(x1 * K, yb * K, z1 * K).color(fog[0], fog[1], fog[2], a11).endVertex();
                    b.vertex(x1 * K, ya * K, z1 * K).color(fog[0], fog[1], fog[2], a10).endVertex();
                }
            }
        }, pose, SkyShaders::color);

        // floodlights on the gantry, throwing scallops of warm light up the paint after dark
        float night = clamp(1 - l.day * 1.3f);
        if (night > 0.03f) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            FLOOD_MESH.draw(with(key(place, night), 0), DefaultVertexFormat.POSITION_COLOR, b -> {
                int floods = (int) Math.floor(Math.PI * 2 * radius / BandPaint.FLOOD_EVERY);
                float[] warm = rgb(0xFFE2B0);
                // rf378: the beam used to stop dead at 1000 blocks up, still a third as bright as at its foot, so every
                // scallop ended in a hard horizontal edge; now it runs on in finer steps and fades out to nothing
                float[] rise = {0, 100, 220, 360, 520, 700, 900, 1100, 1300};
                for (int i = 0; i < floods; i++) {
                    float th = (float) (-Math.PI + (i + 0.5) * BandPaint.FLOOD_EVERY / radius);
                    if (hidden(th, th)) continue;
                    float dim = night * 0.35f * (1 - haze(at, th, radius, y0 + 200 - eyeY, hazeLen));
                    for (int k = 0; k + 1 < rise.length; k++) {
                        float ya = y0 + rise[k], yb = y0 + rise[k + 1];
                        float wa = (14 + 0.42f * rise[k]) / radius, wb = (14 + 0.42f * rise[k + 1]) / radius;
                        float ia = dim * floodFall(rise[k], rise[rise.length - 1]), ib = dim * floodFall(rise[k + 1], rise[rise.length - 1]);
                        for (int side = -1; side <= 1; side += 2) {
                            flood(b, IDENTITY, th, ya, 0, ia, warm);
                            flood(b, IDENTITY, th, yb, 0, ib, warm);
                            flood(b, IDENTITY, th + side * wb, yb, 0, 0, warm);
                            flood(b, IDENTITY, th + side * wa, ya, 0, 0, warm);
                        }
                    }
                }
            }, pose, SkyShaders::color);
            RenderSystem.defaultBlendFunc();
        }
    }

    /** A floodlight's wash {@code r} blocks up from its foot: falling off with height, and gone by {@code top}. */
    static float floodFall(float r, float top) {
        float f = 1 - r / top;
        return 1.6f / (1 + r / 260) * f * f * (3 - 2 * f);
    }

    private static void flood(BufferBuilder b, Matrix4f pose, float th, float y, float inset, float a, float[] c) {
        float r = WALL - 0.3f - inset;
        b.vertex(pose, r * (float) Math.cos(th) * K, y * K, r * (float) Math.sin(th) * K).color(c[0], c[1], c[2], clamp(a)).endVertex();
    }

    /** The haze between you and the wall at angle t, {@code dy} above your eye. */
    private static float haze(Vec3 cam, float t, float radius, float dy, float hazeLen) {
        double dx = radius * Math.cos(t) - cam.x, dz = radius * Math.sin(t) - cam.z;
        return clamp(1 - (float) Math.exp(-Math.sqrt(dx * dx + dz * dz + dy * dy) / hazeLen));
    }

    /** Sets up {@link #hidden}: standing behind the wall's line (in a stair pillar), its near stretch is left out. */
    static void cull(Vec3 cam, float radius, boolean anchored) {
        behind = anchored && Dome.r(cam.x, cam.z) >= radius - 1;
        camTh = (float) Math.atan2(cam.z, cam.x);
        hideTh = 2000 / radius;
    }

    /** A box's front face at radius r0 and its two sides back to r1, between angles t0 and t1. */
    private static void box(BufferBuilder b, Matrix4f pose, float r0, float r1, float t0, float t1, float top, float[] face, float[] side) {
        float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
        vert(b, pose, r0 * c0, FOOT, r0 * s0, face);
        vert(b, pose, r0 * c0, top, r0 * s0, face);
        vert(b, pose, r0 * c1, top, r0 * s1, face);
        vert(b, pose, r0 * c1, FOOT, r0 * s1, face);
        for (float[] cs : new float[][] {{c0, s0}, {c1, s1}}) {
            vert(b, pose, r0 * cs[0], FOOT, r0 * cs[1], side);
            vert(b, pose, r0 * cs[0], top, r0 * cs[1], side);
            vert(b, pose, r1 * cs[0], top, r1 * cs[1], side);
            vert(b, pose, r1 * cs[0], FOOT, r1 * cs[1], side);
        }
    }

    private static void vert(BufferBuilder b, Matrix4f pose, float x, float y, float z, float[] c) {
        b.vertex(pose, x * K, y * K, z * K).color(clamp(c[0]), clamp(c[1]), clamp(c[2]), 1).endVertex();
    }

    private static boolean behind;
    private static float camTh, hideTh;

    /** Whether the strip between t0 and t1 is the near stretch hidden while you stand behind the wall's line. */
    static boolean hidden(float t0, float t1) {
        if (!behind) return false;
        float d = (float) Math.abs(Math.IEEEremainder((t0 + t1) / 2 - camTh, Math.PI * 2));
        return d < hideTh;
    }

    static float th(int j) {
        return (float) (-Math.PI + Math.PI * 2 * j / AROUND);
    }

    /**
     * The textured face from the apron to the build limit, strip by strip; u counts blocks along the wall as the
     * worldgen does, in texture repeats of {@code period} blocks. With {@code sun}, each strip is shaded by how far it
     * is turned from the sun (rf348).
     */
    private static void strips(BufferBuilder b, Matrix4f pose, float radius, float apron, float top, float c, float a, int period, Light sun,
                               java.util.function.DoubleUnaryOperator fade) {
        for (int j = 0; j < AROUND; j++) {
            float t0 = th(j), t1 = th(j + 1);
            if (hidden(t0, t1)) continue;
            float a0 = fade == null ? a : a * (float) fade.applyAsDouble(t0), a1 = fade == null ? a : a * (float) fade.applyAsDouble(t1);
            if (a0 < 0.004f && a1 < 0.004f) continue;
            float u0 = t0 * radius / period, u1 = t1 * radius / period;
            float c0 = sun == null ? c : c * sunShade(t0, sun), c1 = sun == null ? c : c * sunShade(t1, sun);
            float x0 = WALL * (float) Math.cos(t0), z0 = WALL * (float) Math.sin(t0);
            float x1 = WALL * (float) Math.cos(t1), z1 = WALL * (float) Math.sin(t1);
            b.vertex(pose, x0 * K, apron * K, z0 * K).uv(u0, 1).color(c0, c0, c0, a0).endVertex();
            b.vertex(pose, x0 * K, top * K, z0 * K).uv(u0, 0).color(c0, c0, c0, a0).endVertex();
            b.vertex(pose, x1 * K, top * K, z1 * K).uv(u1, 0).color(c1, c1, c1, a1).endVertex();
            b.vertex(pose, x1 * K, apron * K, z1 * K).uv(u1, 1).color(c1, c1, c1, a1).endVertex();
        }
    }

    /** How much of the light reaches the face at angle {@code t}: full facing the sun, darker turned from it, by day. */
    static float sunShade(float t, Light l) {
        float facing = -l.sunX * (float) Math.cos(t); // the sun against the face's inward normal
        return 1 - SUN_SHADE * l.day * Math.max(0, -facing);
    }

    /**
     * Each fin stands a block proud of the bays beside it, so with the sun raking along the face it throws a shadow
     * across the bay on the side the light leaves by: longer the more the sun runs along the wall than into it, up to
     * five blocks. Painted as dark quads over the face; the real blocks only get this under a shader pack.
     */
    private static void finShadows(BufferBuilder b, Matrix4f pose, float radius, float apron, float top, Light l,
                                   java.util.function.DoubleUnaryOperator fade) {
        if (l.day <= 0.05f || l.sunY < 0) return;
        float bottom = apron + WallFace.PLINTH, high = top - 6;
        float[] black = {0, 0, 0};
        for (int j = 0; j < AROUND; j++) {
            float t0 = th(j), t1 = th(j + 1);
            if (hidden(t0, t1)) continue;
            float tm = (t0 + t1) / 2, facing = -l.sunX * (float) Math.cos(tm), along = -l.sunX * (float) Math.sin(tm);
            if (facing < 0.05f) continue;
            float reach = Math.min(5, Math.abs(along) / facing);
            if (reach < 0.25f) continue;
            float alpha = FIN_SHADOW * l.day * Math.min(1, facing * 4) * (float) fade.applyAsDouble(tm);
            if (alpha < 0.004f) continue;
            int first = Math.floorDiv((int) Math.floor(t0 * radius), 32) * 32, last = (int) Math.ceil(t1 * radius);
            for (int fin = first; fin <= last; fin += 32) {
                // the fin covers fin..fin+2; light travelling toward +u (along < 0) leaves its shadow past fin+3
                float s0 = along < 0 ? fin + 3 : fin - reach, s1 = along < 0 ? fin + 3 + reach : fin;
                quad(b, pose, s0 / radius, s1 / radius, bottom, high, black, alpha, alpha);
            }
        }
    }

    private static void quad(BufferBuilder b, Matrix4f pose, float t0, float t1, float y0, float y1, float[] c, float a0, float a1) {
        float x0 = WALL * (float) Math.cos(t0), z0 = WALL * (float) Math.sin(t0);
        float x1 = WALL * (float) Math.cos(t1), z1 = WALL * (float) Math.sin(t1);
        b.vertex(pose, x0 * K, y0 * K, z0 * K).color(c[0], c[1], c[2], a0).endVertex();
        b.vertex(pose, x0 * K, y1 * K, z0 * K).color(c[0], c[1], c[2], a0).endVertex();
        b.vertex(pose, x1 * K, y1 * K, z1 * K).color(c[0], c[1], c[2], a1).endVertex();
        b.vertex(pose, x1 * K, y0 * K, z1 * K).color(c[0], c[1], c[2], a1).endVertex();
    }

    /** The haze between you and the wall at angle t: the same distance haze the rest of the dome takes. */
    private static float haze(Vec3 cam, float t, float radius, float hazeLen) {
        double dx = radius * Math.cos(t) - cam.x, dz = radius * Math.sin(t) - cam.z;
        return clamp(1 - (float) Math.exp(-Math.sqrt(dx * dx + dz * dz) / hazeLen));
    }
}
