package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dome.Dome;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.Random;

import static com.jams.relicforge.client.sky.IndoorSky.*;

/**
 * The vault's sky screens (rf170). The dome pretends to be the sky and gets it wrong enough to tell: it is tiled
 * with screens, each calibrated a little differently, with faint seams between them; the clouds repeat on a tile and
 * have slipped out of register on some screens; the sun and moon are drawn at the screens' coarse resolution, so
 * their edges step; the sunset comes in bands; the stars stand on a lattice at three brightnesses. Screens drift in
 * and out of sync on their own slow cycles ({@link #drift}): a few at a time go dark, show another hour, or slip their
 * clouds, flickering as they go and come back (rf171). Above the fog the wall is painted concrete (rf335, {@code dome/BandPaint}), not screens.
 *
 * <p>Now and then it slips further. A CRT roll bar rolls across the dome; a screen in front of you dies
 * and repairs itself (black, static, colour bars, wiped back to sky); and, rarely, the whole dome stutters to a test
 * pattern and then shows what it is drawn on, the grey vault of rf163, for a second and a half. {@code /skyscreen
 * glitch|repair|refresh} triggers them on demand.
 *
 * <p>The screens' picture is a small texture over (angle, radius) on the dome, redrawn as the hour moves; nearest
 * filtering is what steps the sun's edge. Clouds are a second, tiling texture laid on in planar coordinates.
 *
 * <p>In the Archivist's finale the screens are knocked, bowed and torn open ({@link TornSky}): while {@link #cut} is
 * set they are built each frame instead of from their baked buffers, sagging where it bows and with the hole left out.
 */
public final class SkyScreens {
    private SkyScreens() {}

    /** Screens: a ring every {@link #PANEL_STEP} out from the crown, {@link #SEGS} round. */
    static final float PANEL_STEP = 250 * S;
    static final int RINGS_P = (int) Math.ceil(WALL / PANEL_STEP), SEGS = 96;
    /** The picture: angle across, radius down. Coarse on purpose. */
    static final int TEX_W = 1024, TEX_H = 160;
    static final int CLOUD_SIZE = 256;
    static final float CLOUD_TILE = 1400 * S;
    /** World units a tick the clouds drift (rf173: Jams set it to 4x the original 0.5). */
    static final float CLOUD_SPEED = 2;

    static final ResourceLocation PICTURE = RelicForge.id("sky_screens");
    static final ResourceLocation CLOUDS = RelicForge.id("sky_clouds");
    private static DynamicTexture picture, clouds;
    private static long drawnAt;
    private static boolean drawn;
    private static float[] COS, SIN;
    private static float drawnDay = -1;
    /** Where the picture was last painted from, and how far you go before it is painted again. */
    private static float drawnX, drawnY, drawnZ;
    static final float REPAINT_MOVE = 160;

    // zenith and horizon for day, dusk and night
    static final int DAY_Z = 0x2F6FD6, DAY_H = 0xA8CDEE, DUSK_Z = 0x262A66, DUSK_H = 0xFF9A3C, NIGHT_Z = 0x02040C, NIGHT_H = 0x0B1124;
    static final int[] BARS = {0xC0C0C0, 0xC0C000, 0x00C0C0, 0x00C000, 0xC000C0, 0xC00000, 0x0000C0};

    // ---- the hour's colours ------------------------------------------------------------------------------------

    /** The screens' gradient for this frame. */
    static final class Palette {
        final float day, dusk, night, rain;
        final float[] zen = new float[3], hor = new float[3];

        Palette(Light l) {
            day = l.day;
            rain = l.rain;
            dusk = 4 * day * (1 - day);
            night = 1 - day;
            for (int i = 0; i < 3; i++) {
                float z = channel(NIGHT_Z, i) + (channel(DAY_Z, i) - channel(NIGHT_Z, i)) * day;
                float h = channel(NIGHT_H, i) + (channel(DAY_H, i) - channel(NIGHT_H, i)) * day;
                z += (channel(DUSK_Z, i) - z) * dusk * 0.85f;
                h += (channel(DUSK_H, i) - h) * dusk * 0.85f;
                // rain greys the picture
                float grey = 0.55f * (z + h) / 2;
                zen[i] = (z + (grey - z) * rain * 0.6f) * (1 - 0.25f * rain);
                hor[i] = (h + (grey - h) * rain * 0.6f) * (1 - 0.25f * rain);
            }
        }

        int bands() {
            return dusk > 0.35f ? 9 : 40;
        }

        /** The gradient at elevation e (radians), banded. */
        float[] at(float e) {
            float t = (float) Math.pow(clamp(1 - e / (float) (Math.PI / 2)), 2.2);
            int b = bands();
            t = (float) Math.floor(t * b) / b;
            float[] c = new float[3];
            float belt = (float) Math.exp(-Math.pow((t - 0.62f) / 0.12f, 2)) * 0.5f * dusk;
            for (int i = 0; i < 3; i++) c[i] = zen[i] + (hor[i] - zen[i]) * t + channel(0xC2507A, i) * belt;
            return c;
        }

        /** The fog bank and the land's fog take the horizon, warmed a little at dusk. */
        float[] horizon() {
            float[] c = new float[3];
            for (int i = 0; i < 3; i++) c[i] = clamp(hor[i] + (channel(0xC2507A, i) - hor[i]) * 0.25f * dusk);
            return c;
        }

        /** The same picture at another time of day (vanilla's 0..1 celestial angle), for screens out of sync. */
        static Palette at(Light l, float angle) {
            Light o = new Light(l);
            o.day = clamp((float) Math.cos(angle * Math.PI * 2) * 2 + 0.5f);
            return new Palette(o);
        }
    }

    /** The elevation of the dome at radius r, seen from its centre. */
    static float elevation(float r) {
        return (float) Math.atan2(vaultY(r), Math.max(r, 1));
    }

    /**
     * rf334: where the picture is painted from. On a dome fixed to the world the screens paint the sky as seen from
     * where you stand (horizon low round you, zenith overhead, the sun where it should be from here), repainted as you
     * travel; on one that travels with you, that is always the centre. World units from the dome's centre and floor.
     */
    static float viewX, viewY, viewZ;

    /** The elevation of the dome at radius r and angle th, seen from {@link #viewX}... */
    static float elevationSeen(float r, float th) {
        float sp = spread();
        double dx = r * sp * Math.cos(th) - viewX, dz = r * sp * Math.sin(th) - viewZ;
        return (float) Math.atan2(vaultY(r) - viewY, Math.max(Math.sqrt(dx * dx + dz * dz), 1));
    }

    // ---- textures ----------------------------------------------------------------------------------------------

    private static void ensureTextures() {
        Minecraft mc = Minecraft.getInstance();
        if (picture == null) {
            picture = new DynamicTexture(TEX_W, TEX_H, false);
            mc.getTextureManager().register(PICTURE, picture);
            picture.bind();
            GlStateManager._texParameter(3553, 10242, 10497); // wrap round the angle
            GlStateManager._texParameter(3553, 10243, 33071); // clamp along the radius
        }
        if (clouds == null) {
            clouds = new DynamicTexture(CLOUD_SIZE, CLOUD_SIZE, false);
            NativeImage img = clouds.getPixels();
            for (int y = 0; y < CLOUD_SIZE; y++) {
                for (int x = 0; x < CLOUD_SIZE; x++) {
                    float n = 0.55f * tileNoise(x, y, 8, 50) + 0.3f * tileNoise(x, y, 20, 51) + 0.15f * tileNoise(x, y, 52, 52);
                    float a = clamp((n - 0.5f) / 0.22f);
                    float lit = clamp(0.7f + 0.6f * tileNoise(x + 9, y + 9, 20, 53));
                    int v = Math.round(255 * lit);
                    img.setPixelRGBA(x, y, (Math.round(a * 0.9f * 255) << 24) | (v << 16) | (v << 8) | v);
                }
            }
            clouds.upload();
            mc.getTextureManager().register(CLOUDS, clouds);
            clouds.setFilter(true, false);
            clouds.bind();
            GlStateManager._texParameter(3553, 10242, 10497);
            GlStateManager._texParameter(3553, 10243, 10497);
        }
    }

    /** Smooth value noise on the cloud tile, wrapping every {@code cells} cells. */
    static float tileNoise(int px, int py, int cells, int seed) {
        float x = (float) px / CLOUD_SIZE * cells, y = (float) py / CLOUD_SIZE * cells;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = smooth(x - ix), fy = smooth(y - iy);
        float a = hash(Math.floorMod(ix, cells), Math.floorMod(iy, cells), seed);
        float b = hash(Math.floorMod(ix + 1, cells), Math.floorMod(iy, cells), seed);
        float c = hash(Math.floorMod(ix, cells), Math.floorMod(iy + 1, cells), seed);
        float d = hash(Math.floorMod(ix + 1, cells), Math.floorMod(iy + 1, cells), seed);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
    }

    /**
     * The picture is repainted as the hour moves, but never in one go: a repaint is a job that paints
     * {@link #ROWS_PER_FRAME} rows a frame into the image and uploads it when the last row is done, so the work
     * (~164k texels) is spread over several frames instead of landing as a dip. Only the very first paint, with
     * nothing on the screens yet, runs whole.
     */
    static final int ROWS_PER_FRAME = 12;
    private static PaintJob job;
    /** The paint on the screens now (the last finished): where its sun is, for anything laid over the painted sun. */
    static PaintJob onScreens;

    static final class PaintJob {
        final Palette p;
        final float sx, sy, sz, sunR, moonR, glowW, glowK, sunUp, moonUp, stars, moonGlowW;
        final float[] sunC, glowC;
        final float vx, vy, vz, sp;
        int row;

        PaintJob(ClientLevel level, Palette p) {
            this.p = p;
            vx = viewX;
            vy = viewY;
            vz = viewZ;
            sp = spread();
            double sa = Math.PI * 2 * level.getTimeOfDay(0);
            // vanilla's sun crosses from east (+x) over the top to west; the moon opposite
            float x = (float) -Math.sin(sa), y = (float) Math.cos(sa), z = 0.12f;
            float n = (float) Math.sqrt(x * x + y * y + z * z);
            sx = x / n;
            sy = y / n;
            sz = z / n;
            sunR = (float) Math.toRadians(2.6f + 1.4f * p.dusk);
            moonR = (float) Math.toRadians(2.0f);
            glowW = (float) Math.toRadians(9 + 5 * p.dusk);
            moonGlowW = (float) Math.toRadians(7);
            sunC = mix(rgb(0xFFFBE8), rgb(0xFFD27A), p.dusk);
            glowC = mix(rgb(0xFFF3C8), rgb(0xFF8A40), p.dusk);
            glowK = (0.6f + 0.2f * p.dusk) * (1 - 0.7f * p.rain);
            sunUp = clamp(sy * 8 + 0.3f) * (1 - 0.8f * p.rain);
            moonUp = clamp(-sy * 8 + 0.3f) * p.night * (1 - 0.8f * p.rain);
            stars = clamp(p.night * 1.4f - 0.4f) * (1 - p.rain);
        }

        /** Paints up to {@code rows} rows; true when the picture is finished and uploaded. */
        boolean step(int rows) {
            NativeImage img = picture.getPixels();
            int end = Math.min(TEX_H, row + rows);
            for (; row < end; row++) paintRow(img, row);
            if (row < TEX_H) return false;
            picture.upload();
            return true;
        }

        void paintRow(NativeImage img, int y) {
            float r = WALL * (y + 0.5f) / TEX_H;
            boolean centred = vx == 0 && vz == 0 && vy == 0;
            float e = elevation(r);
            float[] base = p.at(e);
            float ce = (float) Math.cos(e), se = (float) Math.sin(e);
            float h = vaultY(r) - vy;
            // glow is negligible past ~7 widths: skip its maths there
            float sunFar = (float) Math.cos(Math.min(Math.PI, glowW * 7)), moonFar = (float) Math.cos(Math.min(Math.PI, moonGlowW * 7));
            for (int x = 0; x < TEX_W; x++) {
                float dx = COS[x] * ce, dz = SIN[x] * ce;
                if (!centred) {
                    // the direction to this texel from where you stand, and the gradient at its elevation from here
                    float px = r * sp * COS[x] - vx, pz = r * sp * SIN[x] - vz;
                    float n = (float) Math.sqrt(px * px + h * h + pz * pz);
                    dx = px / n;
                    dz = pz / n;
                    se = h / n;
                    base = p.at(HALF_PI - acosFast(se));
                }
                float cr = base[0], cg = base[1], cb = base[2];
                float dot = dx * sx + se * sy + dz * sz;
                boolean onMoon = false;
                if (sunUp > 0 && dot > sunFar) {
                    float ang = acosFast(Math.min(1, dot));
                    float g = (float) Math.exp(-ang / glowW) * glowK * sunUp;
                    cr += glowC[0] * g; cg += glowC[1] * g; cb += glowC[2] * g;
                    if (ang < sunR) { cr = sunC[0]; cg = sunC[1]; cb = sunC[2]; }
                }
                // the moon: a flat disc, no phase shading
                if (moonUp > 0 && -dot > moonFar) {
                    float ma = acosFast(Math.min(1, -dot));
                    float g = (float) Math.exp(-ma / moonGlowW) * 0.4f * moonUp;
                    cr += 0.23f * g; cg += 0.29f * g; cb += 0.47f * g;
                    if (ma < moonR) { cr = 0.9f; cg = 0.91f; cb = 0.94f; onMoon = true; }
                }
                // stars on a lattice, at three brightnesses
                if (stars > 0 && !onMoon) {
                    float px = r * COS[x] / (46 * S), pz = r * SIN[x] / (46 * S);
                    int ix = (int) Math.floor(px), iz = (int) Math.floor(pz);
                    float fx = px - ix - 0.5f, fz = pz - iz - 0.5f;
                    if (Math.abs(fx) < 0.22f && Math.abs(fz) < 0.22f && hash(ix, iz, 61) < 0.55f) {
                        float lvl = (float) Math.floor(hash(ix, iz, 60) * 3) / 2;
                        float k = (0.5f + 0.9f * lvl) * stars;
                        cr = Math.max(cr, 0.87f * k); cg = Math.max(cg, 0.9f * k); cb = Math.max(cb, k);
                    }
                }
                img.setPixelRGBA(x, y, abgr(cr, cg, cb, 1));
            }
        }
    }

    private static final float HALF_PI = (float) (Math.PI / 2);

    /**
     * acos to within 0.00007 rad (Abramowitz and Stegun 4.4.45): the repaint asks once or twice a texel, and the exact
     * StrictMath calls were 5% of the render thread while it ran. The sun's disc is 0.045 rad across.
     */
    static float acosFast(float x) {
        float a = Math.abs(x);
        if (a >= 1) return x > 0 ? 0 : (float) Math.PI;
        float r = (float) Math.sqrt(1 - a) * (1.5707288f + a * (-0.2121144f + a * (0.0742610f - 0.0187293f * a)));
        return x >= 0 ? r : (float) Math.PI - r;
    }

    /** Advances the repaint, starting one when the hour has moved enough to show. */
    private static void paint(ClientLevel level, Light l, Palette p) {
        if (COS == null) {
            COS = new float[TEX_W];
            SIN = new float[TEX_W];
            for (int x = 0; x < TEX_W; x++) {
                double th = Math.PI * 2 * (x + 0.5) / TEX_W;
                COS[x] = (float) Math.cos(th);
                SIN[x] = (float) Math.sin(th);
            }
        }
        if (job != null) {
            if (job.step(ROWS_PER_FRAME)) {
                onScreens = job;
                job = null;
            }
            return;
        }
        long now = level.getGameTime();
        // (a repaint is due on the first frame, after travelling back in time, as the hour moves, and as you travel
        // far enough under a dome fixed to the world for the picture to look wrong from here)
        float moved = Math.max(Math.abs(viewX - drawnX), Math.max(Math.abs(viewZ - drawnZ), Math.abs(viewY - drawnY)));
        boolean travelled = moved > REPAINT_MOVE * spread();
        if (drawn && now >= drawnAt && now - drawnAt < 20) return;
        if (drawn && now >= drawnAt && Math.abs(l.day - drawnDay) < 0.01f && now - drawnAt < 60 && !travelled) return;
        drawnX = viewX;
        drawnY = viewY;
        drawnZ = viewZ;
        drawnAt = now;
        drawnDay = l.day;
        PaintJob next = new PaintJob(level, p);
        if (!drawn) {
            next.step(TEX_H);
            onScreens = next;
        } else job = next;
        drawn = true;
    }

    // ---- the finale's tear ---------------------------------------------------------------------------------------

    /** The tear the screens are cut by this frame (the finale), or null for whole screens. */
    static com.jams.relicforge.client.archivist.DomeTear.State cut;

    /** How far the screens sag here, dome units. */
    static float sag(float x, float z) {
        return cut == null ? 0 : com.jams.relicforge.client.archivist.DomeTear.bow(cut, x, z);
    }

    /** Whether there are no screens here (the hole). */
    static boolean holed(float x, float z) {
        return cut != null && com.jams.relicforge.client.archivist.DomeTear.hole(cut, x, z) > 0;
    }

    /**
     * The cut screens, worked out once a tick on the tick the torn pieces are built for: how finely each panel is cut,
     * which of its cells are gone and how far each corner sags. Asking the tear for every corner of every panel every
     * frame cost more than the rest of the sky together.
     */
    private static final class Cuts {
        double t = Double.NaN;
        float wound = Float.NaN, cx, cz, scale;
        boolean knock;
        int seed, version;
        /** Cells across each panel (1, 3 or 6), 0 for a panel wholly in the hole. */
        final byte[] n = new byte[RINGS_P * SEGS];
        /** Some of the panel is gone. */
        final boolean[] any = new boolean[RINGS_P * SEGS];
        /** Which cells are gone, bit (i * n + j): i across the angle, j down the radius. */
        final long[] gone = new long[RINGS_P * SEGS];
        /** Sag at each corner, index (j * (n + 1) + i). */
        final float[][] sag = new float[RINGS_P * SEGS][];

        boolean fits(com.jams.relicforge.client.archivist.DomeTear.State c, double tick) {
            return tick == t && c.wound == wound && c.cx == cx && c.cz == cz && c.scale == scale && c.knock == knock && c.seed == seed;
        }

        void make(com.jams.relicforge.client.archivist.DomeTear.State c, double tick) {
            t = tick;
            wound = c.wound;
            cx = c.cx;
            cz = c.cz;
            scale = c.scale;
            knock = c.knock;
            seed = c.seed;
            version++;
            double was = c.t;
            c.t = tick;
            try {
                float reach = com.jams.relicforge.client.archivist.DomeTear.reach(c) + PANEL_STEP * 1.5f;
                for (int ring = 0; ring < RINGS_P; ring++) {
                    for (int seg = 0; seg < SEGS; seg++) {
                        float rm = (ring + 0.5f) * PANEL_STEP, tm = th(seg, 0.5f);
                        if (Math.hypot(rm * Math.cos(tm) - c.cx, rm * Math.sin(tm) - c.cz) > reach) {
                            // nowhere near: whole and flat
                            int idx = ring * SEGS + seg;
                            n[idx] = 1;
                            any[idx] = false;
                            gone[idx] = 0;
                            sag[idx] = null;
                        } else panelCuts(ring, seg);
                    }
                }
            } finally {
                c.t = was;
            }
        }

        private void panelCuts(int ring, int seg) {
            int idx = ring * SEGS + seg;
            float r0 = ring * PANEL_STEP, r1 = Math.min(WALL, r0 + PANEL_STEP);
            float t0 = th(seg, 0), t1 = th(seg, 1);
            int holes = 0;
            boolean sags = false;
            for (int i = 0; i <= 2; i++) {
                for (int j = 0; j <= 2; j++) {
                    float r = r0 + (r1 - r0) * j / 2, t = t0 + (t1 - t0) * i / 2;
                    float x = r * (float) Math.cos(t), z = r * (float) Math.sin(t);
                    if (holed(x, z)) holes++;
                    if (sag(x, z) > 2) sags = true;
                }
            }
            any[idx] = holes > 0;
            gone[idx] = 0;
            if (holes == 9) {
                n[idx] = 0;
                sag[idx] = null;
                return;
            }
            int k = holes > 0 ? 6 : sags ? 3 : 1;
            n[idx] = (byte) k;
            float[] g = sag[idx] == null || sag[idx].length != (k + 1) * (k + 1) ? new float[(k + 1) * (k + 1)] : sag[idx];
            for (int j = 0; j <= k; j++) {
                float r = r0 + (r1 - r0) * j / k;
                for (int i = 0; i <= k; i++) {
                    float t = t0 + (t1 - t0) * i / k;
                    g[j * (k + 1) + i] = sag(r * (float) Math.cos(t), r * (float) Math.sin(t));
                }
            }
            sag[idx] = g;
            if (k > 1) {
                for (int i = 0; i < k; i++) {
                    for (int j = 0; j < k; j++) {
                        float rm = r0 + (r1 - r0) * (j + 0.5f) / k, tm = t0 + (t1 - t0) * (i + 0.5f) / k;
                        if (holed(rm * (float) Math.cos(tm), rm * (float) Math.sin(tm))) {
                            gone[idx] |= 1L << (i * k + j);
                            any[idx] = true;
                        }
                    }
                }
            }
        }
    }

    private static final Cuts CUTS = new Cuts();
    private static final CachedMesh PICTURE_CUT = new CachedMesh(), SEAMS_CUT = new CachedMesh();

    /** The tick the torn pieces drawn this frame were built for (the screens are cut on it), or NaN for the cut's own. */
    static double cutAt = Double.NaN;

    /** The cuts for this tick (call only while {@link #cut} is set). */
    private static Cuts cuts() {
        double tick = Double.isNaN(cutAt) ? Math.floor(cut.t) : cutAt;
        if (!CUTS.fits(cut, tick)) CUTS.make(cut, tick);
        return CUTS;
    }

    /** Whether any of this panel is in the hole. */
    static boolean holedPanel(int ring, int seg) {
        if (cut == null || ring < 0 || ring >= RINGS_P) return false;
        return cuts().any[ring * SEGS + Math.floorMod(seg, SEGS)];
    }

    // ---- drawing -----------------------------------------------------------------------------------------------

    static final Matrix4f IDENTITY = new Matrix4f();
    /** The parts that never change shape, built once round the dome's floor and drawn from GPU buffers. */
    private static VertexBuffer pictureVb, seamsVb, bankVb;

    private static VertexBuffer bake(VertexFormat format, java.util.function.Consumer<BufferBuilder> build) {
        BufferBuilder b = begin(format);
        build.accept(b);
        VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vb.bind();
        vb.upload(b.end());
        VertexBuffer.unbind();
        return vb;
    }

    private static void ensureBuffers() {
        if (pictureVb != null) return;
        pictureVb = bake(DefaultVertexFormat.POSITION_TEX_COLOR, b -> {
            for (int ring = 0; ring < RINGS_P; ring++) {
                for (int seg = 0; seg < SEGS; seg++) panel(b, IDENTITY, 0, ring, seg, calibration(ring, seg), 1, false, 0);
            }
        });
        seamsVb = bake(DefaultVertexFormat.POSITION_COLOR, b -> seams(b, IDENTITY, 0));
        // the wall and the fog are baked in white and tinted with the horizon as they are drawn
        bankVb = bake(DefaultVertexFormat.POSITION_COLOR, b -> IndoorSky.bankInto(b, IDENTITY, 0, new float[] {1, 1, 1}));
    }

    private static void drawVb(VertexBuffer vb, Matrix4f pose, net.minecraft.client.renderer.ShaderInstance shader) {
        vb.bind();
        vb.drawWithShader(pose, RenderSystem.getProjectionMatrix(), shader);
        VertexBuffer.unbind();
    }

    static void draw(ClientLevel level, float partial, Matrix4f view, Camera camera, Light l) {
        ensureTextures();
        ensureBuffers();
        Palette p = new Palette(l);
        boolean fixed = anchored();
        net.minecraft.world.phys.Vec3 eye = camera.getPosition();
        viewX = fixed ? (float) eye.x : 0;
        viewY = fixed ? (float) (eye.y - FLOOR_Y) : 0;
        viewZ = fixed ? (float) eye.z : 0;
        paint(level, l, p);
        // everything is built round the dome's floor: travelling with the camera, its height is a translation;
        // fixed to the world (rf333), it stands at 0,0
        Matrix4f pose = IndoorSky.pose(view, camera);
        boolean anchored = anchored();
        double now = level.getGameTime() + (double) partial;
        Events.Glitch glitch = Events.glitch;
        boolean pattern = glitch != null && glitch.pattern(now);
        TornSky.begin(level, partial);
        float shown = TornSky.screens();

        RenderSystem.depthMask(false);
        SkyShaders.depthOff();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // the finale: the dark outside and the far body, where the screens are torn or thinned
        TornSky.behind(pose, camera, level);

        // the wall above the build limit, painted (rf335), then the fog tinted the horizon's colour
        float[] hor = p.horizon();
        WallPaint.band(pose, camera.getPosition(), anchored, anchored ? level.getMaxBuildHeight() - FLOOR_Y : 0, l, hor);
        RenderSystem.setShaderColor(hor[0], hor[1], hor[2], 1);
        if (!anchored) drawVb(bankVb, pose, SkyShaders.color());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (anchored) {
            // rf333: the built wall's base where its blocks are out of sight, then the bank, thinning round you
            WallPaint.draw(level, pose, camera, l, p.horizon());
            IndoorSky.drawBankNear(pose, hor, camera.getPosition());
        }

        // the picture (torn, it is built each frame round the hole)
        RenderSystem.setShaderTexture(0, PICTURE);
        if (cut != null) {
            RenderSystem.setShaderColor(1, 1, 1, shown);
            PICTURE_CUT.draw(new int[] {cuts().version}, DefaultVertexFormat.POSITION_TEX_COLOR, pb -> {
                for (int ring = 0; ring < RINGS_P; ring++) {
                    for (int seg = 0; seg < SEGS; seg++) panel(pb, IDENTITY, 0, ring, seg, calibration(ring, seg), 1, false, 0);
                }
            }, pose, SkyShaders::tex);
            RenderSystem.setShaderColor(1, 1, 1, 1);
        } else {
            RenderSystem.setShaderColor(1, 1, 1, shown);
            drawVb(pictureVb, pose, SkyShaders.tex());
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }

        // the clouds, slipped on a few screens
        float cloudA = (1 - p.night * 0.9f) * (pattern ? 0 : 1);
        if (cloudA > 0.02f) {
            RenderSystem.setShader(SkyShaders::tex);
            RenderSystem.setShaderTexture(0, CLOUDS);
            BufferBuilder b = begin(DefaultVertexFormat.POSITION_TEX_COLOR);
            float[] tint = mix(mix(rgb(0xFFFFFF), rgb(0xFFB48A), p.dusk), rgb(0x8A8F98), p.rain * 0.8f);
            float drift = (float) ((now * CLOUD_SPEED / CLOUD_TILE) % 1.0);
            float a = Math.min(1, cloudA * (1 + 0.3f * p.rain)) * shown;
            float[] st = new float[2];
            for (int ring = 0; ring < RINGS_P; ring++) {
                for (int seg = 0; seg < SEGS; seg++) {
                    if (Events.covered(ring, seg, now)) continue;
                    int k = drift(ring, seg, now, st);
                    boolean on = st[0] > 0.5f;
                    if (k == DARK && on) continue;
                    float slip = 0;
                    if (k == SLIPPED && on) slip = 160 * S / CLOUD_TILE;
                    if (k == OTHER_HOUR && on) slip = (st[1] * 24000 * CLOUD_SPEED / CLOUD_TILE) % 1;
                    panel(b, pose, 0, ring, seg, tint, a, true, drift + slip);
                }
            }
            BufferUploader.drawWithShader(b.end());
        }

        // screens out of sync, seams, and whatever the screens are doing just now
        RenderSystem.setShader(SkyShaders::color);
        BufferBuilder b = begin(DefaultVertexFormat.POSITION_COLOR);
        float[] st = new float[2];
        float[] dark = rgb(0x0A0B0E);
        long dayTime = level.getDayTime();
        for (int ring = 0; ring < RINGS_P; ring++) {
            for (int seg = 0; seg < SEGS; seg++) {
                int k = drift(ring, seg, now, st);
                if (st[0] <= 0) continue;
                if (k == DARK) flat(b, pose, 0, ring, seg, 0, 1, 0, 1, dark, st[0]);
                else if (k == OTHER_HOUR) {
                    Palette other = Palette.at(l, level.dimensionType().timeOfDay(dayTime + (long) (st[1] * 24000)));
                    float r0 = ring * PANEL_STEP, r1 = Math.min(WALL, r0 + PANEL_STEP), mid = th(seg, 0.5f);
                    gradient(b, pose, 0, ring, seg, other.at(elevationSeen(r0, mid)), other.at(elevationSeen(r1, mid)), st[0]);
                }
            }
        }
        if (pattern) testPattern(b, pose, 0);
        Events.drawRefresh(b, pose, 0, now);
        Events.drawRepair(b, pose, 0, now, p);
        SkyBreach.draw(b, pose, 0, now);   // secrets step 7: the Hive cell failing, the tear
        if (SkyGlyphScreens.draw(b, pose, level, now)) com.jams.relicforge.client.secret.SkyGlyphRender.onScreens = level.getGameTime();   // rf666
        if (glitch != null && glitch.latticeOn(now)) SkyStrain.drawLattice(b, pose, 0, now - glitch.at, level);
        if (glitch != null && glitch.black(now)) blackout(b, pose, 0);
        BufferUploader.drawWithShader(b.end());
        if (cut != null) {
            SEAMS_CUT.draw(new int[] {cuts().version}, DefaultVertexFormat.POSITION_COLOR, sb -> seams(sb, IDENTITY, 0), pose, SkyShaders::color);
        } else drawVb(seamsVb, pose, SkyShaders.color());

        // the finale in front: cracks, strips, glass, what has come through, the prelude's tells
        TornSky.front(pose, camera, level, l);
        TornSky.end();

        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    static BufferBuilder begin(VertexFormat format) {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, format);
        return b;
    }

    static final int IN_SYNC = 0, DARK = 1, OTHER_HOUR = 2, SLIPPED = 3;
    /** Ticks of flicker as a screen slips out of sync, and again as it comes back. */
    static final float FLICKER = 24;

    /**
     * What a screen is doing just now. Every screen drifts on its own slow cycle (80 to 200 seconds), and in each
     * spell a few fall out of sync with the rest: gone dark, showing another hour, or their clouds slipped out of
     * register. They flicker as they slip out and again as they come back. {@code out[0]} is how much it shows
     * (0 or 1 while flickering), {@code out[1]} the other hour's offset in days.
     */
    static int drift(int ring, int seg, double now, float[] out) {
        float period = 1600 + 2400 * hash(ring, seg, 70);
        double t = now + hash(ring, seg, 71) * period;
        long epoch = (long) Math.floor(t / period);
        float f = (float) (t - epoch * period);
        int e = (int) epoch;
        float h = hash(ring * 131 + e, seg + 97 * (e >> 12), 72);
        int kind = h < 0.004f ? DARK : h < 0.012f ? OTHER_HOUR : h < 0.022f ? SLIPPED : IN_SYNC;
        out[0] = 0;
        out[1] = 0;
        if (kind == IN_SYNC) return kind;
        float edge = Math.min(f, period - f);
        out[0] = edge >= FLICKER ? 1 : ((int) (edge / 3)) % 2 == 0 ? 0 : 1;
        float lag = 0.15f + 0.35f * hash(ring + e, seg, 73);
        out[1] = hash(ring, seg + e, 74) < 0.5f ? lag : -lag;
        return kind;
    }

    /** Each screen's colour is calibrated a little differently. */
    static float[] calibration(int ring, int seg) {
        float h1 = hash(ring, seg, 41), h2 = hash(ring, seg, 42), h3 = hash(ring, seg, 43), h4 = hash(ring, seg, 44);
        float k = 0.92f + 0.06f * h4;
        return new float[] {clamp((1 + 0.04f * (h1 - 0.5f)) * k), clamp((1 + 0.03f * (h2 - 0.5f)) * k), clamp((1 + 0.05f * (h3 - 0.5f)) * k)};
    }

    static float[] point(float r, float th, float floor) {
        float x = r * (float) Math.cos(th), z = r * (float) Math.sin(th);
        return new float[] {x, floor + vaultY(r) - sag(x, z), z};
    }

    static float th(int seg, float f) {
        return (float) (Math.PI * 2 * (seg + f) / SEGS);
    }

    /** A textured screen: the picture by (angle, radius), or the clouds by planar position. */
    static void panel(BufferBuilder b, Matrix4f pose, float floor, int ring, int seg, float[] c, float a, boolean planar, float shift) {
        float r0 = ring * PANEL_STEP, r1 = Math.min(WALL, r0 + PANEL_STEP);
        float t0 = th(seg, 0), t1 = th(seg, 1);
        int n = 1;
        float[] sagG = null;
        long gone = 0;
        if (cut != null) {
            // torn: left out where the hole is, cut finer along its edge and where it sags (worked out once a tick)
            Cuts cs = cuts();
            int idx = ring * SEGS + seg;
            n = cs.n[idx];
            if (n == 0) return;
            sagG = cs.sag[idx];
            gone = cs.gone[idx];
        }
        for (int i = 0; i < n; i++) {
            float ta = t0 + (t1 - t0) * i / n, tb = t0 + (t1 - t0) * (i + 1) / n;
            for (int j = 0; j < n; j++) {
                if ((gone >> (i * n + j) & 1) != 0) continue;
                float ra = r0 + (r1 - r0) * j / n, rb = r0 + (r1 - r0) * (j + 1) / n;
                float s00 = 0, s10 = 0, s11 = 0, s01 = 0;
                if (sagG != null) {
                    s00 = sagG[j * (n + 1) + i];
                    s10 = sagG[(j + 1) * (n + 1) + i];
                    s11 = sagG[(j + 1) * (n + 1) + i + 1];
                    s01 = sagG[j * (n + 1) + i + 1];
                }
                float c0 = (float) Math.cos(ta), s0 = (float) Math.sin(ta), c1 = (float) Math.cos(tb), s1 = (float) Math.sin(tb);
                corner(b, pose, ra * c0, floor + vaultY(ra) - s00, ra * s0, ra, ta, c, a, planar, shift);
                corner(b, pose, rb * c0, floor + vaultY(rb) - s10, rb * s0, rb, ta, c, a, planar, shift);
                corner(b, pose, rb * c1, floor + vaultY(rb) - s11, rb * s1, rb, tb, c, a, planar, shift);
                corner(b, pose, ra * c1, floor + vaultY(ra) - s01, ra * s1, ra, tb, c, a, planar, shift);
            }
        }
    }

    private static void corner(BufferBuilder b, Matrix4f pose, float x, float y, float z, float r, float t, float[] c, float a, boolean planar, float shift) {
        float u = planar ? x / CLOUD_TILE + shift : (float) (t / (Math.PI * 2));
        float v = planar ? z / CLOUD_TILE : r / WALL;
        b.vertex(pose, x * K, y * K, z * K).uv(u, v).color(c[0], c[1], c[2], a).endVertex();
    }

    /** A flat-coloured part of a screen: f0..f1 across its angle, g0..g1 down its radius. */
    static void flat(BufferBuilder b, Matrix4f pose, float floor, int ring, int seg, float f0, float f1, float g0, float g1, float[] c, float a) {
        float rA = ring * PANEL_STEP, rB = Math.min(WALL, rA + PANEL_STEP);
        float r0 = rA + (rB - rA) * g0, r1 = rA + (rB - rA) * g1;
        float t0 = th(seg, f0), t1 = th(seg, f1);
        if (holedPanel(ring, seg)) return;
        put(b, pose, point(r0, t0, floor), c, a);
        put(b, pose, point(r1, t0, floor), c, a);
        put(b, pose, point(r1, t1, floor), c, a);
        put(b, pose, point(r0, t1, floor), c, a);
    }

    static void gradient(BufferBuilder b, Matrix4f pose, float floor, int ring, int seg, float[] c0, float[] c1, float a) {
        float r0 = ring * PANEL_STEP, r1 = Math.min(WALL, r0 + PANEL_STEP);
        float t0 = th(seg, 0), t1 = th(seg, 1);
        if (holedPanel(ring, seg)) return;
        put(b, pose, point(r0, t0, floor), c0, a);
        put(b, pose, point(r1, t0, floor), c1, a);
        put(b, pose, point(r1, t1, floor), c1, a);
        put(b, pose, point(r0, t1, floor), c0, a);
    }

    static void put(BufferBuilder b, Matrix4f pose, float[] q, float[] c, float a) {
        b.vertex(pose, q[0] * K, q[1] * K, q[2] * K).color(clamp(c[0]), clamp(c[1]), clamp(c[2]), a).endVertex();
    }

    /** Faint seams: a rib every second screen round, and a joint at every ring. */
    static void seams(BufferBuilder b, Matrix4f pose, float floor) {
        float[] dark = {0, 0, 0};
        for (int seg = 0; seg < SEGS; seg += 2) {
            float th = th(seg, 0);
            for (int ring = 0; ring < RINGS_P; ring++) {
                float r0 = Math.max(ring * PANEL_STEP, 1), r1 = Math.min(WALL, r0 + PANEL_STEP);
                float w0 = Math.min(0.01f, 3.5f * S / r0), w1 = Math.min(0.01f, 3.5f * S / r1);
                if (holedPanel(ring, seg) || holedPanel(ring, seg - 1)) continue;
                put(b, pose, point(r0, th - w0, floor), dark, 0.2f);
                put(b, pose, point(r1, th - w1, floor), dark, 0.2f);
                put(b, pose, point(r1, th + w1, floor), dark, 0.2f);
                put(b, pose, point(r0, th + w0, floor), dark, 0.2f);
            }
        }
        for (int ring = 1; ring < RINGS_P; ring++) {
            float r = ring * PANEL_STEP;
            for (int seg = 0; seg < SEGS; seg++) {
                float t0 = th(seg, 0), t1 = th(seg, 1);
                if (holedPanel(ring, seg) || holedPanel(ring - 1, seg)) continue;
                put(b, pose, point(r - 2 * S, t0, floor), dark, 0.2f);
                put(b, pose, point(r + 2 * S, t0, floor), dark, 0.2f);
                put(b, pose, point(r + 2 * S, t1, floor), dark, 0.2f);
                put(b, pose, point(r - 2 * S, t1, floor), dark, 0.2f);
            }
        }
    }

    /** Colour bars across every screen, a grey ring at every fourth joint. */
    static void testPattern(BufferBuilder b, Matrix4f pose, float floor) {
        for (int ring = 0; ring < RINGS_P; ring++) {
            for (int seg = 0; seg < SEGS; seg++) {
                for (int i = 0; i < BARS.length; i++) {
                    flat(b, pose, floor, ring, seg, (float) i / BARS.length, (float) (i + 1) / BARS.length, 0, ring % 4 == 3 ? 0.8f : 1, rgb(BARS[i]), 1);
                }
                if (ring % 4 == 3) flat(b, pose, floor, ring, seg, 0, 1, 0.8f, 1, rgb(0x202020), 1);
            }
        }
    }

    static void blackout(BufferBuilder b, Matrix4f pose, float floor) {
        float[] c = rgb(0x050506);
        for (int ring = 0; ring < RINGS_P; ring++) {
            for (int seg = 0; seg < SEGS; seg++) flat(b, pose, floor, ring, seg, 0, 1, 0, 1, c, 1);
        }
    }

    // ---- small maths -------------------------------------------------------------------------------------------

    static float[] mix(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    static int abgr(float r, float g, float b, float a) {
        int ri = Math.round(clamp(r) * 255), gi = Math.round(clamp(g) * 255), bi = Math.round(clamp(b) * 255), ai = Math.round(clamp(a) * 255);
        return (ai << 24) | (bi << 16) | (gi << 8) | ri;
    }

    // ---- events ------------------------------------------------------------------------------------------------

    /** The screens' slips: a refresh line, a screen repairing itself, and the rare glitch to the bare vault. */
    static final class Events {
        private Events() {}

        static final Random RANDOM = new Random();
        static final float REFRESH_TICKS = 90, REPAIR_TICKS = 200;
        /** Chances per tick: a refresh line every ~3 minutes, a repair every ~2, the glitch about once a day and a half. */
        static final float REFRESH_CHANCE = 1 / 3600f, REPAIR_CHANCE = 1 / 2400f, GLITCH_CHANCE = 1 / 36000f;
        /** How long the Lattice shows: one of the Blight's beats. */
        static final int LATTICE_TICKS = com.jams.relicforge.core.blight.Rot.BEAT;

        static double refreshAt = -1e9;
        static float refreshDir;
        static int repairRing, repairSeg;
        static double repairAt = -1e9;
        static Glitch glitch;

        /**
         * Dead to the world for a moment: flicker, test pattern, the vault underneath, flicker, back. Or, under a
         * Convergence, flicker, the Lattice for one of the Blight's beats, flicker, back.
         */
        static final class Glitch {
            final double at;
            final boolean lattice;

            Glitch(double at, boolean lattice) {
                this.at = at;
                this.lattice = lattice;
            }

            float t(double now) {
                return (float) (now - at);
            }

            boolean black(double now) {
                float t = t(now);
                if (lattice) return (t < 4 && ((int) t) % 2 == 0) || (t >= 4 + LATTICE_TICKS && t < 50 && ((int) t) % 2 == 1);
                return (t < 4 && ((int) t) % 2 == 0) || (t >= 46 && t < 50 && ((int) t) % 2 == 1);
            }

            boolean pattern(double now) {
                float t = t(now);
                return !lattice && t >= 4 && t < 16;
            }

            boolean bare(double now) {
                float t = t(now);
                return !lattice && t >= 16 && t < 46;
            }

            /** Whether the screens show the Lattice just now (one beat). */
            boolean latticeOn(double now) {
                float t = t(now);
                return lattice && t >= 4 && t < 4 + LATTICE_TICKS;
            }

            boolean over(double now) {
                return t(now) >= 50;
            }
        }

        /**
         * E3 (mid-game plan): the slips come oftener the more Blight strain there is round the place ({@link SkyStrain}),
         * and they are rolled from the level's clock and where you stand, not from this client's dice, so everyone in
         * the same place sees the same slip at the same moment (P1a: a place beat). Under a Convergence the screens
         * now and then show the Lattice for a beat.
         */
        static void tick(ClientLevel level, Camera camera) {
            long now = level.getGameTime();
            if (glitch != null && glitch.over(now)) glitch = null;
            if (TornSky.busy()) return; // the finale has the sky
            net.minecraft.world.phys.Vec3 eye = camera.getPosition();
            long place = SkyStrain.place(eye.x, eye.z);
            float strained = SkyStrain.rate(level) * SkyBreach.rate(), small = (float) Math.sqrt(strained);
            if (SkyStrain.roll(now, place, 1) < REFRESH_CHANCE * small) refresh(now, SkyStrain.roll(now, place, 2));
            if (now - repairAt > REPAIR_TICKS && SkyStrain.roll(now, place, 3) < REPAIR_CHANCE * small) repair(now, camera);
            if (glitch == null && SkyStrain.roll(now, place, 4) < GLITCH_CHANCE * strained) glitch(now, false);
            if (glitch == null && SkyStrain.lattice(level) && SkyStrain.roll(now, place, 5) < SkyStrain.LATTICE_CHANCE) glitch(now, true);
        }

        static void refresh(double now) {
            refresh(now, RANDOM.nextFloat());
        }

        static void refresh(double now, double dir) {
            refreshAt = now;
            refreshDir = (float) (dir * Math.PI * 2);
        }

        /** Picks a screen in front of the camera, between low and high in the sky, and kills it. */
        static void repair(double now, Camera camera) {
            double yaw = Math.toRadians(camera.getYRot());
            double th = Math.atan2(Math.cos(yaw), -Math.sin(yaw));
            int seg = (int) Math.floor((th < 0 ? th + Math.PI * 2 : th) / (Math.PI * 2) * SEGS) + RANDOM.nextInt(5) - 2;
            repairSeg = Math.floorMod(seg, SEGS);
            repairRing = Math.max(1, Math.min(RINGS_P - 2, (int) (RINGS_P * 0.35f) + RANDOM.nextInt(Math.max(1, RINGS_P / 3))));
            repairAt = now;
        }

        static void glitch(double now, boolean lattice) {
            glitch = new Glitch(now, lattice);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(lattice ? SoundEvents.SCULK_SHRIEKER_SHRIEK : SoundEvents.BEACON_DEACTIVATE,
                    lattice ? 0.35f : 0.5f, lattice ? 0.5f : 0.6f));
        }

        /** Whether the repairing screen hides its clouds just now. */
        static boolean covered(int ring, int seg, double now) {
            return ring == repairRing && seg == repairSeg && now - repairAt < 150;
        }

        /**
         * A CRT's roll: a dark bar rolls straight across the dome, thick with scanlines, led by a bright edge with
         * red and cyan fringes either side and a faint glow of fresh phosphor ahead of it.
         */
        static void drawRefresh(BufferBuilder b, Matrix4f pose, float floor, double now) {
            float t = (float) ((now - refreshAt) / REFRESH_TICKS);
            if (t < 0 || t > 1) return;
            float dir = refreshDir;
            float u = -WALL + 2 * WALL * t;
            float bar = 900 * S;
            float[] black = {0, 0, 0}, white = {1, 1, 1}, red = {1, 0.15f, 0.1f}, cyan = {0.1f, 0.9f, 1};
            // the roll bar, darkening toward the edge, cut by scanlines
            int lines = 16;
            for (int i = 0; i < lines; i++) {
                float u0 = u - bar + bar * i / lines, u1 = u - bar + bar * (i + 1) / lines;
                float a0 = 0.28f * i / lines, a1 = 0.28f * (i + 1) / lines;
                stripe(b, pose, floor, dir, u0, u1, black, a0, a1);
                float mid = (u0 + u1) / 2;
                stripe(b, pose, floor, dir, mid, mid + bar / lines * 0.35f, black, 0.2f, 0.2f);
            }
            stripe(b, pose, floor, dir, u - 22 * S, u - 12 * S, cyan, 0.25f, 0.25f);
            stripe(b, pose, floor, dir, u - 12 * S, u, white, 0.45f, 0.45f);
            stripe(b, pose, floor, dir, u, u + 8 * S, red, 0.3f, 0.3f);
            stripe(b, pose, floor, dir, u + 8 * S, u + 160 * S, white, 0.12f, 0);
        }

        /** A straight band across the dome between u0 and u1 along {@code dir}, following its curve. */
        static void stripe(BufferBuilder b, Matrix4f pose, float floor, float dir, float u0, float u1, float[] c, float a0, float a1) {
            float lo = Math.max(-WALL + 1, Math.min(u0, u1)), hi = Math.min(WALL - 1, Math.max(u0, u1));
            if (hi <= lo) return;
            float cu = (float) Math.cos(dir), su = (float) Math.sin(dir);
            int steps = 40;
            float w0max = (float) Math.sqrt(WALL * WALL - lo * lo), w1max = (float) Math.sqrt(WALL * WALL - hi * hi);
            for (int i = 0; i < steps; i++) {
                float f0 = -1 + 2f * i / steps, f1 = -1 + 2f * (i + 1) / steps;
                stripePoint(b, pose, floor, cu, su, lo, f0 * w0max, c, a0);
                stripePoint(b, pose, floor, cu, su, hi, f0 * w1max, c, a1);
                stripePoint(b, pose, floor, cu, su, hi, f1 * w1max, c, a1);
                stripePoint(b, pose, floor, cu, su, lo, f1 * w0max, c, a0);
            }
        }

        static void stripePoint(BufferBuilder b, Matrix4f pose, float floor, float cu, float su, float u, float w, float[] c, float a) {
            float x = u * cu - w * su, z = u * su + w * cu;
            float r = (float) Math.sqrt(x * x + z * z);
            put(b, pose, new float[] {x, floor + vaultY(r), z}, c, a);
        }

        /** Black, then static, then colour bars, then the sky wiped back on across the screen. */
        static void drawRepair(BufferBuilder b, Matrix4f pose, float floor, double now, Palette p) {
            float t = (float) (now - repairAt);
            if (t < 0 || t > REPAIR_TICKS) return;
            int ring = repairRing, seg = repairSeg;
            if (t < 25) {
                flat(b, pose, floor, ring, seg, 0, 1, 0, 1, rgb(0x08090B), 1);
            } else if (t < 85) {
                int n = 8, frame = (int) now;
                for (int i = 0; i < n; i++) {
                    for (int j = 0; j < n; j++) {
                        float v = 0.15f + 0.7f * hash(i * 31 + frame, j * 17 + frame * 3, 77);
                        flat(b, pose, floor, ring, seg, (float) i / n, (float) (i + 1) / n, (float) j / n, (float) (j + 1) / n, new float[] {v, v, v}, 1);
                    }
                }
            } else if (t < 135) {
                bars(b, pose, floor, ring, seg, 0, 1);
            } else {
                // the wipe: bars shrink away behind a bright edge
                float f = clamp((t - 135) / 50);
                if (f < 1) {
                    bars(b, pose, floor, ring, seg, f, 1);
                    float e = Math.min(1, f + 0.02f);
                    flat(b, pose, floor, ring, seg, f, e, 0, 1, new float[] {1, 1, 1}, 0.9f);
                }
            }
        }

        static void bars(BufferBuilder b, Matrix4f pose, float floor, int ring, int seg, float from, float to) {
            for (int i = 0; i < BARS.length; i++) {
                float f0 = Math.max(from, (float) i / BARS.length), f1 = Math.min(to, (float) (i + 1) / BARS.length);
                if (f1 <= f0) continue;
                flat(b, pose, floor, ring, seg, f0, f1, 0, 1, rgb(BARS[i]), 1);
            }
        }
    }

    // ---- hooks -------------------------------------------------------------------------------------------------

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {}

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.isPaused() || !active(mc.level)) return;
            Events.tick(mc.level, mc.gameRenderer.getMainCamera());
        }

        /** {@code /skyscreen glitch|lattice|repair|refresh|failing|tear}: show the screens' slips on demand (ops only, rf313). */
        @SubscribeEvent
        public static void commands(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(Commands.literal("skyscreen").requires(s -> s.hasPermission(2))
                    .then(Commands.literal("glitch").executes(ctx -> run("glitch")))
                    .then(Commands.literal("lattice").executes(ctx -> run("lattice")))
                    .then(Commands.literal("repair").executes(ctx -> run("repair")))
                    .then(Commands.literal("refresh").executes(ctx -> run("refresh")))
                    .then(Commands.literal("failing").executes(ctx -> run("failing")))
                    .then(Commands.literal("tear").executes(ctx -> run("tear"))));
        }

        private static int run(String what) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return 0;
            double now = mc.level.getGameTime();
            switch (what) {
                case "glitch" -> Events.glitch(now, false);
                case "lattice" -> Events.glitch(now, true);
                case "repair" -> Events.repair(now, mc.gameRenderer.getMainCamera());
                case "failing" -> SkyBreach.preview((long) now, false);
                case "tear" -> SkyBreach.preview((long) now, true);
                default -> Events.refresh(now);
            }
            if (mc.player != null) mc.player.displayClientMessage(Component.translatable("message.relicforge.skyscreen." + what), true);
            return 1;
        }
    }
}
