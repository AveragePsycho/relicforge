package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.PuppetStringsPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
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
import java.util.Map;

/**
 * The strings of a puppeteer's troupe (cornerstone puppetry): thin glowing threads from each finger to its puppet's
 * head and shoulders, in the relic's colour. They hang slack while a puppet guards and draw tight as it strikes,
 * sway a little as the hand moves, and fade if the server stops sending them (puppet.PuppetService every 5 ticks).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PuppetStrings {
    private PuppetStrings() {}

    /** Strings nobody has heard of for this long are cut. */
    private static final int TIMEOUT = 20;
    private static final int SEGMENTS = 10;
    private static final float WIDTH = 0.018f;

    private static final class Troupe {
        int rgb;
        int[] puppets = new int[0];
        byte[] fingers = new byte[0], taut = new byte[0];
        long heard;
        /** Per puppet entity: how slack its string hangs, eased towards its state. */
        final Map<Integer, Float> slack = new HashMap<>();
    }

    private static final Map<Integer, Troupe> TROUPES = new HashMap<>();

    public static void receive(PuppetStringsPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (msg.puppets().length == 0) {
            TROUPES.remove(msg.owner());
            return;
        }
        Troupe t = TROUPES.computeIfAbsent(msg.owner(), k -> new Troupe());
        t.rgb = msg.rgb();
        t.puppets = msg.puppets();
        t.fingers = msg.fingers();
        t.taut = msg.taut();
        t.heard = mc.level.getGameTime();
        // Puppets folded away and dropped again come back as new entities: forget the old ones' slack.
        java.util.Set<Integer> now = new java.util.HashSet<>();
        for (int id : t.puppets) now.add(id);
        t.slack.keySet().retainAll(now);
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || TROUPES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer buf = buffers.getBuffer(RenderType.lightning());
        Matrix4f m = pose.last().pose();
        boolean drew = false;
        for (Iterator<Map.Entry<Integer, Troupe>> it = TROUPES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Troupe> e = it.next();
            Troupe t = e.getValue();
            long age = now - t.heard;
            if (age > TIMEOUT || age < -TIMEOUT) {
                it.remove();
                continue;
            }
            if (!(mc.level.getEntity(e.getKey()) instanceof LivingEntity owner)) continue;
            float fade = age > TIMEOUT - 5 ? (TIMEOUT - age) / 5f : 1f;
            float r = ((t.rgb >> 16) & 255) / 255f, g = ((t.rgb >> 8) & 255) / 255f, b = (t.rgb & 255) / 255f;
            // Mostly pale thread, tinted by the relic.
            r = 0.55f + 0.45f * r;
            g = 0.55f + 0.45f * g;
            b = 0.55f + 0.45f * b;
            for (int i = 0; i < t.puppets.length; i++) {
                Entity p = mc.level.getEntity(t.puppets[i]);
                if (p == null || !p.isAlive()) continue;
                int finger = t.fingers[i];
                float want = t.taut[i] != 0 ? 0.03f : 0.16f;
                float slack = t.slack.getOrDefault(t.puppets[i], want);
                slack += (want - slack) * 0.08f;
                t.slack.put(t.puppets[i], slack);
                Vec3 from = finger(mc, owner, finger, partial);
                Vec3 at = p.getPosition(partial);
                double h = p.getBbHeight(), w = p.getBbWidth();
                float yaw = (float) Math.toRadians(p instanceof LivingEntity le ? Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot) : p.getYRot());
                Vec3 side = new Vec3(Math.cos(yaw), 0, Math.sin(yaw)).scale(Math.max(0.25, w * 0.45));
                Vec3 head = at.add(0, h * 1.02, 0), shoulder = at.add(0, h * 0.78, 0);
                double sway = Math.sin((now + partial) * 0.11 + finger * 1.7) * 0.06;
                thread(buf, m, cam, from, head, slack, sway, r, g, b, 0.75f * fade, WIDTH);
                thread(buf, m, cam, from, shoulder.add(side), slack * 1.2f, sway, r, g, b, 0.45f * fade, WIDTH * 0.7f);
                thread(buf, m, cam, from, shoulder.subtract(side), slack * 1.2f, -sway, r, g, b, 0.45f * fade, WIDTH * 0.7f);
                drew = true;
            }
        }
        if (drew) buffers.endBatch(RenderType.lightning());
    }

    /**
     * Where finger {@code finger} (0-4 the right hand, 5-9 the left) is: for your own first-person view, low at the
     * edge of the screen as your arm is; otherwise at the hand, a little apart from the next finger.
     */
    private static Vec3 finger(Minecraft mc, LivingEntity owner, int finger, float partial) {
        boolean right = finger < 5;
        int k = finger % 5;
        float yaw = (float) Math.toRadians(Mth.rotLerp(partial, owner.yBodyRotO, owner.yBodyRot));
        Vec3 rightDir = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        double hand = right ? 1 : -1;
        if (owner == mc.player && mc.options.getCameraType().isFirstPerson()) {
            Vec3 eye = owner.getEyePosition(partial);
            Vec3 look = owner.getViewVector(partial);
            Vec3 lr = look.cross(new Vec3(0, 1, 0));
            lr = lr.lengthSqr() < 1e-6 ? rightDir : lr.normalize();
            return eye.add(look.scale(0.7)).add(lr.scale(hand * (0.42 + 0.035 * k))).add(0, -0.42, 0);
        }
        Vec3 at = owner.getPosition(partial);
        return at.add(rightDir.scale(hand * (0.42 + 0.03 * k))).add(forward.scale(0.25)).add(0, owner.getBbHeight() * 0.62, 0);
    }

    /** One thread from {@code a} to {@code b}, sagging by {@code slack} of its length, as a camera-facing ribbon. */
    private static void thread(VertexConsumer buf, Matrix4f m, Vec3 cam, Vec3 a, Vec3 b, float slack, double sway,
                               float r, float g, float bl, float alpha, float width) {
        double len = a.distanceTo(b);
        if (len < 0.05) return;
        Vec3 dir = b.subtract(a).normalize();
        Vec3 across = dir.cross(new Vec3(0, 1, 0));
        across = across.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : across.normalize();
        Vec3 mid = a.add(b).scale(0.5).add(0, -slack * len, 0).add(across.scale(sway * len * 0.2));
        Vec3 prev = a;
        for (int s = 1; s <= SEGMENTS; s++) {
            double u = s / (double) SEGMENTS;
            Vec3 p = a.scale((1 - u) * (1 - u)).add(mid.scale(2 * u * (1 - u))).add(b.scale(u * u));
            Vec3 seg = p.subtract(prev);
            Vec3 view = prev.add(p).scale(0.5).subtract(cam);
            Vec3 n = seg.cross(view);
            if (n.lengthSqr() > 1e-9) {
                n = n.normalize().scale(width);
                quad(buf, m, prev.subtract(cam), p.subtract(cam), n, r, g, bl, alpha);
            }
            prev = p;
        }
    }

    private static void quad(VertexConsumer buf, Matrix4f m, Vec3 a, Vec3 b, Vec3 n, float r, float g, float bl, float alpha) {
        buf.vertex(m, (float) (a.x - n.x), (float) (a.y - n.y), (float) (a.z - n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (b.x - n.x), (float) (b.y - n.y), (float) (b.z - n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (b.x + n.x), (float) (b.y + n.y), (float) (b.z + n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (a.x + n.x), (float) (a.y + n.y), (float) (a.z + n.z)).color(r, g, bl, alpha).endVertex();
        // and the back face, so a thread seen edge-on from either side still shows
        buf.vertex(m, (float) (a.x + n.x), (float) (a.y + n.y), (float) (a.z + n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (b.x + n.x), (float) (b.y + n.y), (float) (b.z + n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (b.x - n.x), (float) (b.y - n.y), (float) (b.z - n.z)).color(r, g, bl, alpha).endVertex();
        buf.vertex(m, (float) (a.x - n.x), (float) (a.y - n.y), (float) (a.z - n.z)).color(r, g, bl, alpha).endVertex();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        TROUPES.clear();
    }
}
