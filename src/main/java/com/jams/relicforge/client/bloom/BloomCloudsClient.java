package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.network.BloomCloudPacket;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * The Bloom's spore clouds on the client (bloom.moves.BloomClouds): blocky translucent puffs in the city's colours that
 * roll out, drift and thin away (overgrown: moss and cream; ashen: ash with an ember tinge), a slick on the floor for a
 * Retch, a tall plume for a Smokestack. Nothing glows. Standing inside a spore cloud or haze cuts your sight to a few
 * blocks of fog in its colour. Puffs are capped for every player, however many clouds hang.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BloomCloudsClient {
    private BloomCloudsClient() {}

    static final int SPORE = 0, PUDDLE = 1, PLUME = 2, HAZE = 3;
    /** The most puffs drawn at once, all clouds together. */
    static final int MAX_PUFFS = 700;
    static final int[][] COLOURS = {
            // overgrown: spore, puddle, plume, haze
            {0xC9C58E, 0x5E5A2E, 0x8E8A62, 0xA9A88A},
            // ashen
            {0xBDB6AE, 0x4E4844, 0x6C6560, 0x9E9893}};

    static final class Shown {
        final int kind;
        final double x, y, z;
        final float radius, height;
        final long born, end;
        final boolean ashen;

        Shown(BloomCloudPacket m, long born, long end) {
            kind = m.kind();
            x = m.x();
            y = m.y();
            z = m.z();
            radius = m.radius();
            height = m.height();
            this.born = born;
            this.end = end;
            ashen = m.ashen();
        }

        BloomCloudPacket packet() {
            return new BloomCloudPacket(true, 0, (byte) kind, x, y, z, radius, height, 0, ashen);
        }
    }

    private static final Map<Integer, Shown> SHOWN = new HashMap<>();

    public static void receive(BloomCloudPacket m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!m.add()) {
            Shown s = SHOWN.get(m.id());
            // Gone early (fire, a cap): it thins out over a second rather than blinking off.
            if (s != null) SHOWN.put(m.id(), copyEnding(s, mc.level.getGameTime() + 20));
            return;
        }
        Shown old = SHOWN.get(m.id());
        long now = mc.level.getGameTime();
        SHOWN.put(m.id(), new Shown(m, old != null ? old.born : now, now + m.ticks()));
    }

    private static Shown copyEnding(Shown s, long end) {
        return new Shown(s.packet(), s.born, Math.min(s.end, end));
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) SHOWN.clear();
    }

    // --- drawing -------------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SHOWN.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        SHOWN.values().removeIf(s -> s.end + 30 < now);
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.FOG_WALL;
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f pose = event.getPoseStack().last().pose();
        int budget = MAX_PUFFS;
        for (Map.Entry<Integer, Shown> en : SHOWN.entrySet()) {
            Shown s = en.getValue();
            if (budget <= 0) break;
            double dx = s.x - cam.x, dz = s.z - cam.z;
            if (dx * dx + dz * dz > 96 * 96) continue;
            budget -= draw(vc, pose, cam, s, en.getKey(), now, budget);
        }
        buffers.endBatch(type);
    }

    /** One cloud's puffs; returns how many it drew. */
    private static int draw(VertexConsumer vc, Matrix4f pose, Vec3 cam, Shown s, int id, float now, int budget) {
        float age = now - s.born, left = s.end - now;
        // Rolls out over its first half second, thins over its last two.
        float grow = Mth.clamp(age / 10f, 0.15f, 1f);
        float fade = Mth.clamp(left / 40f, 0, 1) * Mth.clamp(age / 4f, 0, 1);
        if (fade <= 0) return 0;
        int rgb = COLOURS[s.ashen ? 1 : 0][Mth.clamp(s.kind, 0, 3)];
        int puffs = switch (s.kind) {
            case PUDDLE -> 5;
            case PLUME -> (int) Mth.clamp(s.height * 3, 8, 40);
            default -> (int) Mth.clamp(s.radius * s.radius * Math.max(1, s.height) * 0.9f, 8, 64);
        };
        puffs = Math.min(puffs, budget);
        for (int i = 0; i < puffs; i++) {
            long h = mix(id * 7919L + i * 104729L);
            float u = unit(h), v = unit(h >>> 13), w = unit(h >>> 27), q = unit(h >>> 41);
            double px, py, pz;
            float size;
            float a = 0.22f;
            switch (s.kind) {
                case PUDDLE -> {
                    float ang = u * Mth.TWO_PI, r = (float) Math.sqrt(v) * s.radius * grow;
                    px = s.x + Mth.cos(ang) * r * 0.7;
                    pz = s.z + Mth.sin(ang) * r * 0.7;
                    py = s.y + 0.02 + i * 0.004;
                    size = s.radius * (0.35f + 0.3f * w);
                    drawSlab(vc, pose, (float) (px - cam.x), (float) (py - cam.y), (float) (pz - cam.z), size, rgb, 0.55f * fade);
                    continue;
                }
                case PLUME -> {
                    float t = (float) i / puffs;
                    float rise = (age * 0.08f + t * s.height) % Math.max(1f, s.height);
                    float spread = 0.4f + rise / Math.max(1f, s.height) * 1.8f;
                    px = s.x + (u - 0.5) * spread + Mth.sin(now * 0.03f + i) * 0.2f + rise * 0.12;
                    pz = s.z + (v - 0.5) * spread;
                    py = s.y + rise;
                    size = 0.35f + spread * 0.35f;
                    a = 0.32f * (1 - rise / Math.max(1f, s.height) * 0.6f);
                }
                default -> {
                    float ang = u * Mth.TWO_PI + now * 0.004f * (q - 0.5f);
                    float r = (float) Math.sqrt(v) * s.radius * grow;
                    // Spore clouds hug the floor and roll; puffs bob.
                    px = s.x + Mth.cos(ang) * r;
                    pz = s.z + Mth.sin(ang) * r;
                    py = s.y + 0.2 + w * s.height * (s.kind == HAZE ? 1 : 0.8f) + Mth.sin(now * 0.05f + i * 1.7f) * 0.12f;
                    size = 0.45f + q * 0.7f;
                    a = s.kind == HAZE ? 0.16f : 0.22f;
                }
            }
            drawPuff(vc, pose, (float) (px - cam.x), (float) (py - cam.y), (float) (pz - cam.z), size * (0.7f + 0.3f * grow), rgb, a * fade,
                    now * 0.01f * (q - 0.5f) + u * 6);
        }
        return puffs;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }

    private static float unit(long h) {
        return (h & 0xFFFF) / 65535f;
    }

    /** A puff: a cube turned about Y, its faces shaded so the cloud reads as blocks. */
    private static void drawPuff(VertexConsumer vc, Matrix4f m, float x, float y, float z, float half, int rgb, float a, float turn) {
        float c = Mth.cos(turn) * half, s = Mth.sin(turn) * half;
        // Corners of the turned square.
        float ax = x + c - s, az = z + s + c, bx = x - c - s, bz = z - s + c, cx = x - c + s, cz = z - s - c, dx = x + c + s, dz = z + s - c;
        float y0 = y - half, y1 = y + half;
        quad(vc, m, ax, y1, az, bx, y1, bz, cx, y1, cz, dx, y1, dz, rgb, a, 1f);
        quad(vc, m, ax, y0, az, dx, y0, dz, cx, y0, cz, bx, y0, bz, rgb, a, 0.6f);
        quad(vc, m, ax, y0, az, bx, y0, bz, bx, y1, bz, ax, y1, az, rgb, a, 0.85f);
        quad(vc, m, bx, y0, bz, cx, y0, cz, cx, y1, cz, bx, y1, bz, rgb, a, 0.75f);
        quad(vc, m, cx, y0, cz, dx, y0, dz, dx, y1, dz, cx, y1, cz, rgb, a, 0.85f);
        quad(vc, m, dx, y0, dz, ax, y0, az, ax, y1, az, dx, y1, dz, rgb, a, 0.75f);
    }

    private static void drawSlab(VertexConsumer vc, Matrix4f m, float x, float y, float z, float half, int rgb, float a) {
        quad(vc, m, x - half, y, z - half, x - half, y, z + half, x + half, y, z + half, x + half, y, z - half, rgb, a, 1f);
    }

    private static void quad(VertexConsumer vc, Matrix4f pose, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, int rgb, float a, float shade) {
        int r = (int) ((rgb >> 16 & 255) * shade), g = (int) ((rgb >> 8 & 255) * shade), b = (int) ((rgb & 255) * shade);
        int al = Math.max(0, Math.min(255, (int) (a * 255)));
        vc.vertex(pose, ax, ay, az).color(r, g, b, al).endVertex();
        vc.vertex(pose, bx, by, bz).color(r, g, b, al).endVertex();
        vc.vertex(pose, cx, cy, cz).color(r, g, b, al).endVertex();
        vc.vertex(pose, dx, dy, dz).color(r, g, b, al).endVertex();
    }

    // --- standing inside ----------------------------------------------------------------------------------------------

    /** How deep in a sight-thinning cloud the camera is (0 outside, 1 well in), and that cloud's colour into {@code rgb}. */
    private static float inside(Vec3 cam, float now, int[] rgb) {
        float best = 0;
        for (Shown s : SHOWN.values()) {
            if (s.kind != SPORE && s.kind != HAZE) continue;
            double dx = cam.x - s.x, dz = cam.z - s.z;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > s.radius || cam.y < s.y - 0.5 || cam.y > s.y + s.height + 0.5) continue;
            float fade = Mth.clamp((s.end - now) / 40f, 0, 1) * Mth.clamp((now - s.born) / 10f, 0, 1);
            float k = (float) Mth.clamp((s.radius - d) / 1.5, 0, 1) * fade;
            if (k > best) {
                best = k;
                rgb[0] = COLOURS[s.ashen ? 1 : 0][s.kind];
            }
        }
        return best;
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || SHOWN.isEmpty()) return;
        int[] rgb = new int[1];
        float k = inside(event.getCamera().getPosition(), mc.level.getGameTime() + (float) event.getPartialTick(), rgb);
        if (k <= 0) return;
        float far = Mth.lerp(k, event.getFarPlaneDistance(), (float) com.jams.relicforge.core.bloom.BloomMoveRules.CAP_SIGHT);
        event.setFarPlaneDistance(Math.min(event.getFarPlaneDistance(), far));
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), far * 0.05f));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void fogColour(ViewportEvent.ComputeFogColor event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || SHOWN.isEmpty()) return;
        int[] rgb = new int[1];
        float k = inside(event.getCamera().getPosition(), mc.level.getGameTime() + (float) event.getPartialTick(), rgb);
        if (k <= 0) return;
        float dim = 0.55f;   // the cloud's own colour, in the dark of a room
        event.setRed(Mth.lerp(k, event.getRed(), (rgb[0] >> 16 & 255) / 255f * dim));
        event.setGreen(Mth.lerp(k, event.getGreen(), (rgb[0] >> 8 & 255) / 255f * dim));
        event.setBlue(Mth.lerp(k, event.getBlue(), (rgb[0] & 255) / 255f * dim));
    }
}
