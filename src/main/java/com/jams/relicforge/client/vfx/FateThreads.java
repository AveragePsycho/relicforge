package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.fate.FatePacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * A Fateweaver's threads (the Fateweaver cornerstone): fine glowing lines, mostly gold with a touch of the relic's
 * colour, between two tied creatures (taut, with a slow shimmer running along them), from a creature to the block it
 * can't stray from (slack), or into a hazard (red-hot, trembling as it drags). A loose end runs from the weaver's hand to
 * the first creature picked. They fade if the server stops sending them (fate.FateService every half second).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class FateThreads {
    private FateThreads() {}

    private static final int TIMEOUT = 25;
    private static final int SEGMENTS = 12;
    private static final float WIDTH = 0.02f;

    private static final class Weave {
        int rgb;
        List<FatePacket.Line> lines = List.of();
        long heard;
    }

    private static final Map<Integer, Weave> WEAVES = new HashMap<>();

    public static void receive(FatePacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (msg.lines().isEmpty()) {
            WEAVES.remove(msg.owner());
            return;
        }
        Weave w = WEAVES.computeIfAbsent(msg.owner(), k -> new Weave());
        w.rgb = msg.rgb();
        w.lines = msg.lines();
        w.heard = mc.level.getGameTime();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || WEAVES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        float partial = event.getPartialTick();
        float time = now + partial;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer buf = buffers.getBuffer(RenderType.lightning());
        Matrix4f m = pose.last().pose();
        boolean drew = false;
        for (Iterator<Map.Entry<Integer, Weave>> it = WEAVES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Weave> e = it.next();
            Weave w = e.getValue();
            long age = now - w.heard;
            if (age > TIMEOUT || age < -TIMEOUT) {
                it.remove();
                continue;
            }
            float fade = age > TIMEOUT - 6 ? (TIMEOUT - age) / 6f : 1f;
            float tr = ((w.rgb >> 16) & 255) / 255f, tg = ((w.rgb >> 8) & 255) / 255f, tb = (w.rgb & 255) / 255f;
            for (int i = 0; i < w.lines.size(); i++) {
                FatePacket.Line l = w.lines.get(i);
                Entity a = mc.level.getEntity(l.a());
                if (!(a instanceof LivingEntity la) || !la.isAlive()) continue;
                Vec3 from = a.getPosition(partial).add(0, a.getBbHeight() * 0.62, 0);
                Vec3 to;
                if (l.kind() == FatePacket.LOOSE) {
                    Entity owner = mc.level.getEntity(l.b());
                    if (!(owner instanceof LivingEntity lo)) continue;
                    to = hand(mc, lo, partial);
                } else if (l.b() >= 0) {
                    Entity b = mc.level.getEntity(l.b());
                    if (b == null || !b.isAlive()) continue;
                    to = b.getPosition(partial).add(0, b.getBbHeight() * 0.62, 0);
                } else {
                    to = new Vec3(l.x(), l.y(), l.z());
                }
                float r, g, b, slack, alpha;
                double tremble = 0;
                switch (l.kind()) {
                    case FatePacket.HAZARD -> {
                        r = 1f;
                        g = 0.42f;
                        b = 0.2f;
                        slack = 0.02f;
                        alpha = 0.85f;
                        tremble = 0.05;
                    }
                    case FatePacket.ANCHOR -> {
                        r = 0.9f;
                        g = 0.8f;
                        b = 0.55f;
                        slack = 0.12f;
                        alpha = 0.6f;
                    }
                    case FatePacket.LOOSE -> {
                        r = 0.95f;
                        g = 0.88f;
                        b = 0.6f;
                        slack = 0.18f;
                        alpha = 0.45f + 0.15f * (float) Math.sin(time * 0.3);
                    }
                    default -> {
                        r = 0.75f + 0.25f * tr;
                        g = 0.62f + 0.2f * tg;
                        b = 0.25f + 0.3f * tb;
                        slack = 0.05f;
                        alpha = 0.75f;
                    }
                }
                double sway = Math.sin(time * 0.09 + i * 1.3) * 0.04 + (tremble > 0 ? Math.sin(time * 1.7 + i) * tremble : 0);
                thread(buf, m, cam, from, to, slack, sway, r, g, b, alpha * fade, WIDTH, time, i, l.kind() == FatePacket.SHARED);
                drew = true;
            }
        }
        if (drew) buffers.endBatch(RenderType.lightning());
    }

    /** The hand a loose end leaves from: low at the screen's edge in first person, at the right hand otherwise. */
    private static Vec3 hand(Minecraft mc, LivingEntity owner, float partial) {
        Vec3 eye = owner.getEyePosition(partial);
        Vec3 look = owner.getViewVector(partial);
        Vec3 side = look.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        if (owner == mc.player && mc.options.getCameraType().isFirstPerson()) return eye.add(look.scale(0.7)).add(side.scale(0.4)).add(0, -0.4, 0);
        return eye.add(look.scale(0.3)).add(side.scale(0.35)).add(0, -0.55, 0);
    }

    /**
     * One thread from {@code a} to {@code b}, sagging by {@code slack} of its length, as a camera-facing ribbon. A shared
     * thread carries a brighter bead of light running end to end, so you can see fate flowing both ways.
     */
    private static void thread(VertexConsumer buf, Matrix4f m, Vec3 cam, Vec3 a, Vec3 b, float slack, double sway, float r, float g, float bl,
                               float alpha, float width, float time, int index, boolean beads) {
        double len = a.distanceTo(b);
        if (len < 0.05) return;
        Vec3 dir = b.subtract(a).normalize();
        Vec3 across = dir.cross(new Vec3(0, 1, 0));
        across = across.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : across.normalize();
        Vec3 mid = a.add(b).scale(0.5).add(0, -slack * len, 0).add(across.scale(sway * len * 0.2));
        double bead = ((time * 0.04 + index * 0.37) % 1.0);
        Vec3 prev = a;
        for (int s = 1; s <= SEGMENTS; s++) {
            double u = s / (double) SEGMENTS;
            Vec3 p = a.scale((1 - u) * (1 - u)).add(mid.scale(2 * u * (1 - u))).add(b.scale(u * u));
            Vec3 seg = p.subtract(prev);
            Vec3 view = prev.add(p).scale(0.5).subtract(cam);
            Vec3 n = seg.cross(view);
            if (n.lengthSqr() > 1e-9) {
                double near = beads ? Math.max(0, 1 - Math.abs(u - bead) * SEGMENTS * 0.6) : 0;
                float w = width * (float) (1 + near * 1.5);
                float glow = (float) near * 0.25f;
                n = n.normalize().scale(w);
                quad(buf, m, prev.subtract(cam), p.subtract(cam), n, Math.min(1, r + glow), Math.min(1, g + glow), Math.min(1, bl + glow), alpha);
            }
            prev = p;
        }
    }

    private static void quad(VertexConsumer buf, Matrix4f m, Vec3 a, Vec3 b, Vec3 n, float r, float g, float bl, float alpha) {
        buf.vertex(m, (float) (a.x - n.x), (float) (a.y - n.y), (float) (a.z - n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (b.x - n.x), (float) (b.y - n.y), (float) (b.z - n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (b.x + n.x), (float) (b.y + n.y), (float) (b.z + n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (a.x + n.x), (float) (a.y + n.y), (float) (a.z + n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (a.x + n.x), (float) (a.y + n.y), (float) (a.z + n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (b.x + n.x), (float) (b.y + n.y), (float) (b.z + n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (b.x - n.x), (float) (b.y - n.y), (float) (b.z - n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (a.x - n.x), (float) (a.y - n.y), (float) (a.z - n.z)).color(r, g, bl, alpha).endVertex();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        WEAVES.clear();
    }
}
