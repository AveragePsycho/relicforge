package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The stylized gunfire Jams picked from the mockups (2026-12-10, "A cross star + 2 streak", assemblies/mockups/fx): glowing
 * blocky boxes laid in the world along the bore or a hit face, rather than soft round particles. Each is a box in its own
 * frame (x along the bore or out of the face), drawn additively so its alpha sets how bright it is, held for a moment and
 * faded, and optionally drifting and growing. A tracer is a streak: a hot square head running out along the shot with a
 * thin tail behind it that is pulled in after the head lands.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
final class GunShapes {
    private GunShapes() {}

    private static final List<Box> BOXES = new ArrayList<>();
    private static final List<Streak> STREAKS = new ArrayList<>();
    private static final int CAP = 600;

    /** A frame: x along {@code dir}, y up (or as near it as the dir allows), turned {@code spin} radians about x. */
    static Vector3f[] frame(Vec3 dir, double spin) {
        Vector3f x = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z).normalize();
        Vector3f up = Math.abs(x.y) > 0.95f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f z = new Vector3f(x).cross(up).normalize();
        Vector3f y = new Vector3f(z).cross(x).normalize();
        float c = (float) Math.cos(spin), s = (float) Math.sin(spin);
        Vector3f y2 = new Vector3f(y).mul(c).add(new Vector3f(z).mul(s));
        Vector3f z2 = new Vector3f(z).mul(c).sub(new Vector3f(y).mul(s));
        return new Vector3f[]{x, y2, z2};
    }

    static final class Box {
        final Vec3 at;
        final Vector3f[] f;
        final float x0, y0, z0, x1, y1, z1;
        final int rgb;
        final float alpha;
        final long born = System.nanoTime();
        float hold = 0.03f, life = 0.09f, grow = 1;
        Vec3 drift = Vec3.ZERO;

        Box(Vec3 at, Vector3f[] f, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, float alpha) {
            this.at = at;
            this.f = f;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.x1 = x1;
            this.y1 = y1;
            this.z1 = z1;
            this.rgb = rgb;
            this.alpha = alpha;
        }

        Box time(float hold, float life) {
            this.hold = hold;
            this.life = life;
            return this;
        }

        Box grow(float g) {
            this.grow = g;
            return this;
        }

        Box drift(Vec3 v) {
            this.drift = v;
            return this;
        }
    }

    /** A box in frame {@code f} at {@code at}, sized in blocks along the frame's axes. */
    static Box box(Vec3 at, Vector3f[] f, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, float alpha) {
        Box b = new Box(at, f, x0, y0, z0, x1, y1, z1, rgb, alpha);
        if (BOXES.size() < CAP) BOXES.add(b);
        return b;
    }

    static final class Streak {
        final Vec3 from, dir;
        final double len, speed, tail;
        final float width;
        final int head, core, edge;
        final long born = System.nanoTime();

        Streak(Vec3 from, Vec3 dir, double len, double speed, double tail, float width, int head, int core, int edge) {
            this.from = from;
            this.dir = dir;
            this.len = len;
            this.speed = speed;
            this.tail = tail;
            this.width = width;
            this.head = head;
            this.core = core;
            this.edge = edge;
        }
    }

    /** A tracer from {@code from} along {@code dir} for {@code len} blocks at {@code speed} blocks a second. */
    static void streak(Vec3 from, Vec3 dir, double len, double speed, double tail, float width, int head, int core, int edge) {
        if (STREAKS.size() < CAP / 4) STREAKS.add(new Streak(from, dir, len, speed, tail, width, head, core, edge));
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BOXES.isEmpty() && STREAKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            BOXES.clear();
            STREAKS.clear();
            return;
        }
        long now = System.nanoTime();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        Matrix4f m = pose.last().pose();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
        for (Iterator<Box> it = BOXES.iterator(); it.hasNext(); ) {
            Box b = it.next();
            float t = (now - b.born) / 1e9f;
            if (t > b.life) {
                it.remove();
                continue;
            }
            float fade = t < b.hold ? 1 : 1 - (t - b.hold) / Math.max(1e-3f, b.life - b.hold);
            float k = 1 + (b.grow - 1) * (t / b.life);
            Vec3 at = b.at.add(b.drift.scale(t));
            // down a scope the shooter's own flash a step ahead of the eye would fill the lens: left to the main view
            if (ScopeView.drawing && at.distanceToSqr(cam) < 9) continue;
            draw(vc, m, cam, at, b.f, b.x0 * k, b.y0 * k, b.z0 * k, b.x1 * k, b.y1 * k, b.z1 * k, b.rgb, b.alpha * fade);
        }
        for (Iterator<Streak> it = STREAKS.iterator(); it.hasNext(); ) {
            Streak s = it.next();
            double t = (now - s.born) / 1e9;
            double head = Math.min(s.len, s.speed * t);
            // once the head lands, the tail keeps coming and is pulled in behind it
            double back = s.speed * t - s.tail;
            double tailAt = Math.max(0, Math.min(s.len, back));
            if (tailAt >= s.len - 1e-3) {
                it.remove();
                continue;
            }
            Vec3 h = s.from.add(s.dir.scale(head));
            Vector3f[] f = frame(s.dir, 0);
            float L = (float) (head - tailAt);
            float w = s.width;
            draw(vc, m, cam, h, f, -L, -w * 0.55f, -w * 0.55f, 0, w * 0.55f, w * 0.55f, s.edge, 0.5f);
            draw(vc, m, cam, h, f, -L * 0.45f, -w, -w, 0, w, w, s.core, 0.8f);
            if (head < s.len) draw(vc, m, cam, h, f, -w * 5, -w * 1.6f, -w * 1.6f, w, w * 1.6f, w * 1.6f, s.head, 1f);
        }
        buffers.endBatch(RenderType.lightning());
    }

    /** One box's six faces, both windings (the lightning type culls), its colour scaled by alpha. */
    private static void draw(VertexConsumer vc, Matrix4f m, Vec3 cam, Vec3 at, Vector3f[] f, float x0, float y0, float z0,
                             float x1, float y1, float z1, int rgb, float alpha) {
        if (alpha <= 0.01f) return;
        float ox = (float) (at.x - cam.x), oy = (float) (at.y - cam.y), oz = (float) (at.z - cam.z);
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            float lx = (i & 1) == 0 ? x0 : x1, ly = (i & 2) == 0 ? y0 : y1, lz = (i & 4) == 0 ? z0 : z1;
            p[i] = new Vector3f(ox, oy, oz).add(new Vector3f(f[0]).mul(lx)).add(new Vector3f(f[1]).mul(ly)).add(new Vector3f(f[2]).mul(lz));
        }
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        for (int[] q : faces) {
            for (int k = 0; k < 4; k++) vc.vertex(m, p[q[k]].x, p[q[k]].y, p[q[k]].z).color(r, g, b, alpha).endVertex();
            for (int k = 3; k >= 0; k--) vc.vertex(m, p[q[k]].x, p[q[k]].y, p[q[k]].z).color(r, g, b, alpha).endVertex();
        }
    }
}
