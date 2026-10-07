package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ColorMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Second Sky on the client (rf126, rank.SecondSky). Under it the sky itself turns: a wash of the element's
 * colour is painted over the real sky (darker toward the top, so it reads as a ceiling) and the fog follows,
 * fading in over a couple of seconds and out again at the end or toward its edge. Its weather falls round you:
 * embers and ash under a burning sky, shards under ice, rain under water, a lightning sky that flickers, and
 * an unlit void sky that eats the light and pulls the fog in close.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SecondSkyFx {
    private SecondSkyFx() {}

    /** Ticks it takes to turn, and the band at its edge over which it fades. */
    static final float FADE_TICKS = 40, EDGE = 12;

    static final class Sky {
        final Fx f;
        final Vec3 centre;
        final float radius;
        final long born;
        long until;
        boolean ending;

        Sky(Fx f, Vec3 centre, float radius, long born, long until) {
            this.f = f;
            this.centre = centre;
            this.radius = radius;
            this.born = born;
            this.until = until;
        }
    }

    private static final Map<Integer, Sky> SKIES = new HashMap<>();

    static void state(Fx f, Vec3 centre, Vec3 info, float radius, int ticksLeft) {
        int caster = (int) Math.round(info.x);
        long now = f.level.getGameTime();
        Sky s = SKIES.get(caster);
        if (ticksLeft <= 0) {
            if (s != null) {
                s.ending = true;
                s.until = now + (long) FADE_TICKS;
            }
            return;
        }
        if (s == null || s.ending) {
            SKIES.put(caster, new Sky(f, centre, radius, now, now + ticksLeft + 10));
            ScreenFx.flash(tint(f), 0.35f, 12);
            f.sound(() -> SoundEvents.LIGHTNING_BOLT_THUNDER, centre, 1.5f, 0.5f);
        } else {
            s.until = now + ticksLeft + 10;
        }
    }

    /** The colour the sky turns. */
    static int tint(Fx f) {
        if (f.is("void")) return 0x07040C;
        if (f.is("fire")) return ColorMath.mix(f.primary(), 0xC03008, 0.5f);
        if (f.is("ice")) return ColorMath.mix(f.primary(), 0xBFE6FF, 0.5f);
        if (f.is("lightning")) return ColorMath.mix(f.primary(), 0x2A2440, 0.6f);
        if (f.is("water")) return ColorMath.mix(f.primary(), 0x30465A, 0.5f);
        return ColorMath.mix(f.primary(), 0x000000, 0.3f);
    }

    /** How much of the sky over the camera is turned, 0 to 1, and which sky does it. */
    private static Sky over(Vec3 cam, float now, float[] amount) {
        Sky best = null;
        float most = 0;
        for (Sky s : SKIES.values()) {
            double d = Math.hypot(cam.x - s.centre.x, cam.z - s.centre.z);
            float edge = (float) Math.max(0, Math.min(1, (s.radius - d) / EDGE));
            float in = Math.min(1, (now - s.born) / FADE_TICKS);
            float out = s.ending ? Math.max(0, (s.until - now) / FADE_TICKS) : 1;
            float a = edge * in * out;
            if (a > most) {
                most = a;
                best = s;
            }
        }
        amount[0] = most;
        return best;
    }

    @SubscribeEvent
    public static void renderSky(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || SKIES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        float[] amount = new float[1];
        Sky s = over(event.getCamera().getPosition(), now, amount);
        if (s == null || amount[0] <= 0.01f) return;
        int top = tint(s.f), low = ColorMath.mix(top, s.f.highlight(), s.f.is("void") ? 0.05f : 0.35f);
        float alpha = amount[0] * (s.f.is("void") ? 0.95f : 0.8f);
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.SKY_WASH);
        dome(vc, stack.last().pose(), 16f, top, low, alpha);
        buffers.endBatch(RelicRenderTypes.SKY_WASH);
    }

    /** A sphere round the camera, {@code top} overhead fading to {@code low} at and below the horizon. */
    private static void dome(VertexConsumer vc, Matrix4f pose, float r, int top, int low, float alpha) {
        int rings = 12, segs = 24;
        for (int i = 0; i < rings; i++) {
            double t0 = Math.PI * i / rings, t1 = Math.PI * (i + 1) / rings;
            for (int j = 0; j < segs; j++) {
                double p0 = 2 * Math.PI * j / segs, p1 = 2 * Math.PI * (j + 1) / segs;
                vertex(vc, pose, r, t0, p0, top, low, alpha);
                vertex(vc, pose, r, t1, p0, top, low, alpha);
                vertex(vc, pose, r, t1, p1, top, low, alpha);
                vertex(vc, pose, r, t0, p1, top, low, alpha);
            }
        }
    }

    private static void vertex(VertexConsumer vc, Matrix4f pose, float r, double theta, double phi, int top, int low, float alpha) {
        float y = (float) Math.cos(theta);
        float k = Math.max(0, y);
        int c = ColorMath.mix(low, top, k);
        vc.vertex(pose, (float) (Math.sin(theta) * Math.cos(phi)) * r, y * r, (float) (Math.sin(theta) * Math.sin(phi)) * r)
                .color((c >> 16) & 255, (c >> 8) & 255, c & 255, Math.round(alpha * 255 * (0.7f + 0.3f * k))).endVertex();
    }

    @SubscribeEvent
    public static void fogColour(ViewportEvent.ComputeFogColor event) {
        if (SKIES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float[] amount = new float[1];
        Sky s = over(event.getCamera().getPosition(), mc.level.getGameTime() + (float) event.getPartialTick(), amount);
        if (s == null || amount[0] <= 0.01f) return;
        int c = ColorMath.mix(tint(s.f), s.f.highlight(), s.f.is("void") ? 0.0f : 0.25f);
        float k = amount[0] * 0.75f;
        event.setRed(event.getRed() * (1 - k) + ((c >> 16) & 255) / 255f * k);
        event.setGreen(event.getGreen() * (1 - k) + ((c >> 8) & 255) / 255f * k);
        event.setBlue(event.getBlue() * (1 - k) + (c & 255) / 255f * k);
    }

    @SubscribeEvent
    public static void fogDistance(ViewportEvent.RenderFog event) {
        if (SKIES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float[] amount = new float[1];
        Sky s = over(event.getCamera().getPosition(), mc.level.getGameTime() + (float) event.getPartialTick(), amount);
        if (s == null || amount[0] <= 0.01f) return;
        // An unlit sky pulls the dark in close; the others thicken the air a little.
        float far = s.f.is("void") ? 40 : 96;
        float to = event.getFarPlaneDistance() + (Math.min(event.getFarPlaneDistance(), far) - event.getFarPlaneDistance()) * amount[0];
        event.setFarPlaneDistance(to);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), to * 0.25f));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SKIES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            SKIES.clear();
            return;
        }
        long now = level.getGameTime();
        SKIES.values().removeIf(s -> now > s.until);
        if (mc.isPaused()) return;
        float[] amount = new float[1];
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        Sky s = over(cam, now, amount);
        if (s == null || amount[0] <= 0.05f) return;
        weather(s, cam, amount[0], now);
    }

    /** The sky's weather, falling round the camera. */
    private static void weather(Sky s, Vec3 cam, float amount, long now) {
        Fx f = s.f;
        ClientLevel level = f.level;
        int n = f.count(12 * amount);
        for (int i = 0; i < n; i++) {
            double x = cam.x + jitter(24), z = cam.z + jitter(24), y = cam.y + 10 + RANDOM.nextDouble() * 8;
            if (f.is("fire")) {
                f.glow(0.3f, 50 + RANDOM.nextInt(30)).setColorData(Fx.color(0xFFC060, 0xC03010)).setMotion(jitter(0.03), -0.12, jitter(0.03))
                        .spawn(level, x, y, z);
                if (i % 3 == 0) f.smoke(0x3A3030, 0.6f, 0.4f, 60).setMotion(jitter(0.02), -0.06, jitter(0.02)).spawn(level, x, y, z);
            } else if (f.is("ice")) {
                f.streak(0.8f, 0.35f, 30).setColorData(Fx.color(0xFFFFFF, 0xBFE6FF)).setMotion(jitter(0.05), -0.7, jitter(0.05)).spawn(level, x, y, z);
                if (i == 0 && RANDOM.nextFloat() < 0.2f) Rubble.throwShard(new Vec3(x, cam.y + 6, z), new Vec3(0, -0.5, 0), 0.12f, 0xCFEFFF);
            } else if (f.is("water")) {
                f.streak(1.2f, 0.3f, 20).setColorData(Fx.color(0xCFE8FF, f.primary())).setMotion(0, -1.1, 0).spawn(level, x, y, z);
            } else if (f.is("void")) {
                f.smoke(0x05030A, 0.9f, 0.5f, 50).setMotion(jitter(0.02), 0.02, jitter(0.02)).spawn(level, x, cam.y + jitter(4), z);
            } else {
                f.body(f.look(), 0.5f, 60).setMotion(jitter(0.03), -0.1, jitter(0.03)).spawn(level, x, y, z);
            }
        }
        if (f.is("lightning") && RANDOM.nextFloat() < 0.04f * amount) {
            ScreenFx.flash(0xE8E8FF, 0.25f * amount, 4);
            Vec3 far = cam.add(jitter(60), 30, jitter(60));
            WorldFx.beam(far, far.add(jitter(6), -30, jitter(6)), 0.6f, 0xFFFFFF, f.highlight(), 4, true);
            f.sound(() -> SoundEvents.LIGHTNING_BOLT_THUNDER, far, 0.8f, 0.8f);
        }
        if (now % 100 == 0) f.sound(() -> s.f.is("fire") ? SoundEvents.FIRE_AMBIENT : SoundEvents.WEATHER_RAIN_ABOVE, cam, 0.6f, 0.6f);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) SKIES.clear();
    }
}
