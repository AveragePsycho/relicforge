package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.core.blight.hegemon.HegemonSpawn;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.network.SpinePacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The spine's sky (mid-game, A1' and E5). A Crew's thread: a lit filament in hive colour that lances up from where their
 * Mutant fell and arcs over the horizon to a Hive, a pulse running down it toward the Heart; drawn whole for the Crew,
 * dim for bystanders and mates already past it. And over every Hive near, a crown of spines on the Heart's beat, one
 * spine per strain band, so its strength can be read from a distance. Far parts are pulled in to just inside the fog,
 * keeping their direction, so the thread reads across the whole sky.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SpineSky {
    private SpineSky() {}

    private static final int FULL = 0xF000F0;
    /** How dim an echo is. */
    private static final float ECHO = 0.32f;
    /** Ticks a thread takes to fade when it goes. */
    private static final float FADE = 40;

    private static List<SpinePacket.Line> lines = List.of();
    private static List<SpinePacket.Crown> crowns = List.of();
    /** Threads that just went out, fading (by id): the line and when it went. */
    private static final Map<Integer, SpinePacket.Line> GOING = new HashMap<>();
    private static final Map<Integer, Long> GONE_AT = new HashMap<>();

    public static void set(SpinePacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        long now = level == null ? 0 : level.getGameTime();
        for (SpinePacket.Line old : lines) {
            boolean kept = msg.lines().stream().anyMatch(l -> l.id() == old.id());
            if (!kept) {
                GOING.put(old.id(), old);
                GONE_AT.put(old.id(), now);
            }
        }
        lines = List.copyOf(msg.lines());
        crowns = List.copyOf(msg.crowns());
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        lines = List.of();
        crowns = List.of();
        GOING.clear();
        GONE_AT.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (lines.isEmpty() && crowns.isEmpty() && GOING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float now = level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        double near = Math.max(48, mc.options.getEffectiveRenderDistance() * 16 * 0.7);
        for (SpinePacket.Line l : lines) thread(pose, vc, l, now, 1f, cam, near);
        var it = GOING.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            float k = 1 - (now - GONE_AT.getOrDefault(e.getKey(), 0L)) / FADE;
            if (k <= 0) {
                GONE_AT.remove(e.getKey());
                it.remove();
                continue;
            }
            thread(pose, vc, e.getValue(), now, k, cam, near);
        }
        for (SpinePacket.Crown c : crowns) crown(pose, vc, c, now, cam);
        buffers.endBatch(RenderType.eyes(RelicRenderTypes.WHITE));
    }

    // --- the thread -----------------------------------------------------------------------------------------------

    private static void thread(PoseStack pose, VertexConsumer vc, SpinePacket.Line l, float now, float fade, Vec3 cam, double near) {
        float age = now - l.start();
        float shown = Math.max(0, Math.min(1, age / SpineRules.LANCE_TICKS));
        if (shown <= 0) return;
        float[] c = rgb(l.colour(), (l.echo() ? ECHO : 1f) * fade);
        V3 a = new V3(l.fx(), l.fy(), l.fz()), b = new V3(l.tx(), l.ty(), l.tz());
        double across = Math.hypot(b.x() - a.x(), b.z() - a.z());
        int n = Math.max(32, (int) (across / 12));
        float width = l.echo() ? 0.12f : 0.22f;
        Vector3f prev = null;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            if (t > shown) break;
            Vector3f p = pulled(HegemonSpawn.arc(a, b, t), cam, near);
            if (prev != null) BlightDraw.thread(pose, vc, prev, p, width * scale(p, near), c[0], c[1], c[2], FULL, OverlayTexture.NO_OVERLAY);
            prev = p;
        }
        if (shown < 1) {
            // the lance's head, bright
            Vector3f head = pulled(HegemonSpawn.arc(a, b, shown), cam, near);
            gem(pose, vc, head, 0.6f * scale(head, near), now * 0.2f, Math.min(1, c[0] + 0.4f), Math.min(1, c[1] + 0.4f), Math.min(1, c[2] + 0.4f));
            return;
        }
        // Pulses run down it toward the Heart, and flakes drift up off its foot.
        for (int k = 0; k < 3; k++) {
            double t = ((now / 160.0) + k / 3.0) % 1.0;
            Vector3f p = pulled(HegemonSpawn.arc(a, b, t), cam, near);
            gem(pose, vc, p, 0.45f * scale(p, near), now * 0.1f + k, Math.min(1, c[0] + 0.3f), Math.min(1, c[1] + 0.3f), Math.min(1, c[2] + 0.3f));
        }
        for (int k = 0; k < 4; k++) {
            float rise = ((now / 50f) + k * 0.25f) % 1f;
            double ang = k * 1.7 + now * 0.01;
            Vec3 f = new Vec3(l.fx() + Math.cos(ang) * 0.8, l.fy() + rise * 6, l.fz() + Math.sin(ang) * 0.8);
            Vector3f p = new Vector3f((float) (f.x - cam.x), (float) (f.y - cam.y), (float) (f.z - cam.z));
            gem(pose, vc, p, 0.12f * (1 - rise), now * 0.3f + k, c[0] * (1 - rise), c[1] * (1 - rise), c[2] * (1 - rise));
        }
    }

    /** A point relative to the camera, pulled in to {@code near} if it's further (its direction kept). */
    private static Vector3f pulled(V3 p, Vec3 cam, double near) {
        Vector3f v = new Vector3f((float) (p.x() - cam.x), (float) (p.y() - cam.y), (float) (p.z() - cam.z));
        float d = v.length();
        if (d > near) v.mul((float) (near / d));
        return v;
    }

    /** Pulled-in parts keep their width on screen: thinner the closer the pull put them. */
    private static float scale(Vector3f p, double near) {
        return (float) Math.max(0.35, Math.min(2.5, p.length() / 24.0));
    }

    // --- crowns ---------------------------------------------------------------------------------------------------

    /** A ring of {@code band + 1} spines, splayed up and out, turning slowly, brightening on the Heart's beat. */
    private static void crown(PoseStack pose, VertexConsumer vc, SpinePacket.Crown cr, float now, Vec3 cam) {
        double dx = cr.x() + 0.5 - cam.x, dy = cr.y() + 0.5 - cam.y, dz = cr.z() + 0.5 - cam.z;
        float beat = 0.7f + 0.3f * (float) Math.pow(Math.max(0, Math.sin(now * 0.12)), 6);
        float[] c = rgb(cr.colour(), beat);
        int spines = cr.band() + 1;
        float len = 2.4f + cr.band() * 0.7f;
        float turn = now * 0.004f;
        Vector3f mid = new Vector3f((float) dx, (float) dy, (float) dz);
        // the hub: a hex ring of light
        for (int i = 0; i < 6; i++) {
            double a0 = turn + i * Math.PI / 3, a1 = turn + (i + 1) * Math.PI / 3;
            Vector3f p0 = new Vector3f(mid).add((float) Math.cos(a0) * 1.2f, 0, (float) Math.sin(a0) * 1.2f);
            Vector3f p1 = new Vector3f(mid).add((float) Math.cos(a1) * 1.2f, 0, (float) Math.sin(a1) * 1.2f);
            BlightDraw.thread(pose, vc, p0, p1, 0.12f, c[0], c[1], c[2], FULL, OverlayTexture.NO_OVERLAY);
        }
        for (int i = 0; i < spines; i++) {
            double a = turn + i * Math.PI * 2 / spines;
            Vector3f foot = new Vector3f(mid).add((float) Math.cos(a) * 1.2f, 0, (float) Math.sin(a) * 1.2f);
            Vector3f tip = new Vector3f(mid).add((float) Math.cos(a) * (1.2f + len * 0.55f), len, (float) Math.sin(a) * (1.2f + len * 0.55f));
            BlightDraw.thread(pose, vc, foot, tip, 0.22f, c[0], c[1], c[2], FULL, OverlayTexture.NO_OVERLAY);
            gem(pose, vc, tip, 0.3f, now * 0.05f + i, Math.min(1, c[0] + 0.3f), Math.min(1, c[1] + 0.3f), Math.min(1, c[2] + 0.3f));
        }
    }

    // --- bits -----------------------------------------------------------------------------------------------------

    private static void gem(PoseStack pose, VertexConsumer vc, Vector3f at, float size, float spin, float r, float g, float b) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(new Quaternionf().rotationXYZ(spin * 0.7f, spin, spin * 1.3f));
        pose.scale(size, size, size);
        BlightDraw.cube(pose, vc, r, g, b, 1, FULL, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    private static float[] rgb(int c, float k) {
        return new float[]{((c >> 16) & 255) / 255f * k, ((c >> 8) & 255) / 255f * k, (c & 255) / 255f * k};
    }
}
