package com.jams.relicforge.client.barrier;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.barrier.BarrierPacket;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Barrier Arts' boxes of force on the client (barrier.BarrierService): faint walls of the relic's colour with bright
 * edges and a slow shimmer, a second box inside a nested one, and a crushing box flushing red as it closes. Each box
 * glides from where the last update put it to where this one does, so a closing box moves smoothly.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientBarriers {
    private ClientBarriers() {}

    private static final class Shown {
        float[] from, to;
        long at;
        int rgb, flags;
        final long born;

        Shown(float[] box, int rgb, int flags, long now) {
            this.from = box;
            this.to = box;
            this.rgb = rgb;
            this.flags = flags;
            this.at = now;
            this.born = now;
        }
    }

    private static final Map<Integer, Shown> SHOWN = new HashMap<>();
    /** Ticks a box takes to glide to its next place (about the server's update gap). */
    private static final float GLIDE = 4;

    public static void set(List<BarrierPacket.Entry> boxes) {
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        Map<Integer, Shown> next = new HashMap<>();
        for (BarrierPacket.Entry e : boxes) {
            float[] box = {e.x0(), e.y0(), e.z0(), e.x1(), e.y1(), e.z1()};
            Shown s = SHOWN.get(e.id());
            if (s == null) {
                s = new Shown(box, e.rgb(), e.flags(), now);
            } else {
                s.from = current(s, now);
                s.to = box;
                s.at = now;
                s.rgb = e.rgb();
                s.flags = e.flags();
            }
            next.put(e.id(), s);
        }
        SHOWN.clear();
        SHOWN.putAll(next);
    }

    private static float[] current(Shown s, float now) {
        float t = Math.max(0, Math.min(1, (now - s.at) / GLIDE));
        float[] out = new float[6];
        for (int i = 0; i < 6; i++) out[i] = s.from[i] + (s.to[i] - s.from[i]) * t;
        return out;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) SHOWN.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SHOWN.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.FOG_WALL;
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f pose = event.getPoseStack().last().pose();
        for (Shown s : SHOWN.values()) {
            float[] b = current(s, now);
            boolean crushing = (s.flags & 1) != 0, nested = (s.flags & 2) != 0, small = (s.flags & 4) != 0;
            // It snaps up over its first few ticks, then shimmers.
            float rise = Math.min(1, (now - s.born) / 5f);
            float shimmer = 0.85f + 0.15f * (float) Math.sin(now * 0.25 + s.born);
            float wall = (small ? 0.12f : 0.16f) * rise * shimmer * (crushing ? 1.4f : 1);
            float x0 = (float) (b[0] - cam.x), y0 = (float) (b[1] - cam.y), z0 = (float) (b[2] - cam.z);
            float x1 = (float) (b[3] - cam.x), y1 = (float) (b[4] - cam.y), z1 = (float) (b[5] - cam.z);
            faces(vc, pose, x0, y0, z0, x1, y1, z1, s.rgb, wall);
            edges(vc, pose, x0, y0, z0, x1, y1, z1, mix(s.rgb, 0xFFFFFF, 0.5f), 0.75f * rise, 0.035f);
            if (nested) {
                float k = 0.12f * Math.min(x1 - x0, Math.min(y1 - y0, z1 - z0));
                faces(vc, pose, x0 + k, y0 + k, z0 + k, x1 - k, y1 - k, z1 - k, s.rgb, wall * 0.8f);
                edges(vc, pose, x0 + k, y0 + k, z0 + k, x1 - k, y1 - k, z1 - k, s.rgb, 0.6f * rise, 0.025f);
            }
        }
        buffers.endBatch(type);
    }

    private static void faces(VertexConsumer vc, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, float a) {
        quad(vc, m, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, rgb, a);
        quad(vc, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, rgb, a);
        quad(vc, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, rgb, a);
        quad(vc, m, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, rgb, a);
        quad(vc, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, rgb, a * 0.6f);
        quad(vc, m, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, rgb, a);
    }

    /** The twelve edges, each a thin bar (two crossed quads) so it reads from any side. */
    private static void edges(VertexConsumer vc, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, float a, float w) {
        float[] xs = {x0, x1}, ys = {y0, y1}, zs = {z0, z1};
        for (float y : ys) for (float z : zs) bar(vc, m, x0, y, z, x1, y, z, 0, rgb, a, w);
        for (float x : xs) for (float z : zs) bar(vc, m, x, y0, z, x, y1, z, 1, rgb, a, w);
        for (float x : xs) for (float y : ys) bar(vc, m, x, y, z0, x, y, z1, 2, rgb, a, w);
    }

    private static void bar(VertexConsumer vc, Matrix4f m, float ax, float ay, float az, float bx, float by, float bz, int axis, int rgb, float a, float w) {
        switch (axis) {
            case 0 -> {
                quad(vc, m, ax, ay - w, az, bx, by - w, bz, bx, by + w, bz, ax, ay + w, az, rgb, a);
                quad(vc, m, ax, ay, az - w, bx, by, bz - w, bx, by, bz + w, ax, ay, az + w, rgb, a);
            }
            case 1 -> {
                quad(vc, m, ax - w, ay, az, bx - w, by, bz, bx + w, by, bz, ax + w, ay, az, rgb, a);
                quad(vc, m, ax, ay, az - w, bx, by, bz - w, bx, by, bz + w, ax, ay, az + w, rgb, a);
            }
            default -> {
                quad(vc, m, ax - w, ay, az, bx - w, by, bz, bx + w, by, bz, ax + w, ay, az, rgb, a);
                quad(vc, m, ax, ay - w, az, bx, by - w, bz, bx, by + w, bz, ax, ay + w, az, rgb, a);
            }
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f pose, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, int rgb, float a) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, al = Math.max(0, Math.min(255, (int) (a * 255)));
        vc.vertex(pose, ax, ay, az).color(r, g, b, al).endVertex();
        vc.vertex(pose, bx, by, bz).color(r, g, b, al).endVertex();
        vc.vertex(pose, cx, cy, cz).color(r, g, b, al).endVertex();
        vc.vertex(pose, dx, dy, dz).color(r, g, b, al).endVertex();
    }

    private static int mix(int a, int b, float t) {
        int r = (int) ((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int) ((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
}
