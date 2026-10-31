package com.jams.relicforge.client.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.secret.Echo;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.network.EchoPacket;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.properties.Property;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An Echo replayed (secrets step 9, {@link Echo}): pale figures wearing the openers' heads stand where they stood and do
 * it again: keys pressed (each glyph flaring faintly over the site as it goes in), the lever, knocks, the wheel hauled
 * round, then the seal giving, and they fade. Heard as it was. Never a word.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class EchoReplay {
    private EchoReplay() {}

    private static final class Playing {
        final EchoPacket echo;
        final List<Echo.Beat> beats;
        final long start;
        final int length;
        int next;

        Playing(EchoPacket echo, long start) {
            this.echo = echo;
            this.beats = Echo.beats(echo.acts(), echo.actors().size());
            this.start = start;
            this.length = Echo.length(echo.acts(), echo.actors().size());
        }
    }

    private static final List<Playing> PLAYING = new ArrayList<>();
    private static final Map<UUID, ResourceLocation> SKINS = new HashMap<>();
    private static PlayerModel<LivingEntity> model;

    public static void play(EchoPacket echo) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        PLAYING.removeIf(p -> p.echo.site().equals(echo.site()));
        PLAYING.add(new Playing(echo, mc.level.getGameTime()));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) PLAYING.clear();
    }

    /** The beats' sounds, as they come. */
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || mc.level == null || mc.isPaused() || PLAYING.isEmpty()) return;
        long now = mc.level.getGameTime();
        Iterator<Playing> it = PLAYING.iterator();
        while (it.hasNext()) {
            Playing p = it.next();
            long t = now - p.start;
            if (t > p.length) {
                it.remove();
                continue;
            }
            float vol = p.echo.last() ? 0.25f : 0.5f;
            BlockPos s = p.echo.site();
            while (p.next < p.beats.size() && p.beats.get(p.next).tick() <= t) {
                Echo.Beat b = p.beats.get(p.next++);
                SoundEvent sound = switch (b.move()) {
                    case KEY -> SoundEvents.STONE_BUTTON_CLICK_ON;
                    case LEVER -> SoundEvents.IRON_TRAPDOOR_CLOSE;
                    case KNOCK -> SoundEvents.IRON_DOOR_CLOSE;
                    case TURN -> b.actor() == 0 ? SoundEvents.GRINDSTONE_USE : null;
                    case OPEN -> SoundEvents.IRON_DOOR_OPEN;
                    default -> null;
                };
                float pitch = switch (b.move()) {
                    case KEY -> 0.8f + (b.value() % 8) * 0.05f;
                    case KNOCK -> 1.3f;
                    case TURN -> 0.4f + b.value() * 0.05f;
                    case OPEN -> 0.4f;
                    default -> 0.5f;
                };
                if (sound != null) mc.level.playLocalSound(s.getX() + 0.5, s.getY() + 1, s.getZ() + 0.5, sound, SoundSource.AMBIENT, vol, pitch, false);
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || PLAYING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (model == null) model = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        for (Playing p : PLAYING) {
            float t = now - p.start;
            float base = p.echo.last() ? Echo.LAST_SEASON_ALPHA : Echo.ALPHA;
            float fade = Math.min(1, Math.min(t / 20f, (p.length - t) / 20f));
            if (fade <= 0) continue;
            BlockPos s = p.echo.site();
            Vec3 c = Vec3.atBottomCenterOf(s);
            int light = LevelRenderer.getLightColor(mc.level, s.above());
            for (int a = 0; a < p.echo.actors().size(); a++) {
                EchoPacket.Actor actor = p.echo.actors().get(a);
                double x = c.x + actor.dx(), z = c.z + actor.dz();
                float yaw = (float) Math.toDegrees(Math.atan2(-actor.dx(), actor.dz())) + 180;   // facing the site
                figure(pose, buffers, skin(actor), x - cam.x, c.y - cam.y, z - cam.z, yaw, swing(p, a, t), base * fade, light);
            }
            glyphs(pose, buffers, p, t, c.subtract(cam), base * fade * 1.6f);
        }
        buffers.endBatch();
    }

    /** How far the figure's right arm is through a press, knock or haul at {@code t} (0 at rest, 1 fully out). */
    private static float swing(Playing p, int actor, float t) {
        float best = 0;
        for (Echo.Beat b : p.beats) {
            if (b.actor() != actor || b.tick() > t + 4) continue;
            if (b.move() != Echo.Move.KEY && b.move() != Echo.Move.KNOCK && b.move() != Echo.Move.TURN && b.move() != Echo.Move.LEVER) continue;
            float d = t - b.tick() + 4;
            if (d >= 0 && d < 8) best = Math.max(best, (float) Math.sin(d / 8f * Math.PI));
        }
        return best;
    }

    private static void figure(PoseStack pose, MultiBufferSource buffers, ResourceLocation skin, double x, double y, double z,
                               float yaw, float swing, float alpha, int light) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.501f, 0);
        model.setAllVisible(true);
        model.hat.visible = model.jacket.visible = model.leftSleeve.visible = model.rightSleeve.visible = false;
        model.leftPants.visible = model.rightPants.visible = false;
        model.young = false;
        model.head.setRotation(0.25f, 0, 0);
        model.body.setRotation(0, 0, 0);
        model.rightArm.setRotation(-0.3f - 1.1f * swing, 0, 0);
        model.leftArm.setRotation(-0.1f, 0, -0.05f);
        model.rightLeg.setRotation(0, 0, 0);
        model.leftLeg.setRotation(0, 0, 0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(skin));
        // Pale: the skin washed toward a cold white.
        model.renderToBuffer(pose, vc, light, OverlayTexture.NO_OVERLAY, 0.8f, 0.86f, 1f, alpha);
        pose.popPose();
    }

    /** The glyphs of the line being keyed, over the site, each flaring as it goes in and fading once the lever's pulled. */
    private static void glyphs(PoseStack pose, MultiBufferSource buffers, Playing p, float t, Vec3 at, float alpha) {
        List<Integer> shown = new ArrayList<>();
        float lastKey = -1;
        for (Echo.Beat b : p.beats) {
            if (b.tick() > t) break;
            if (b.move() == Echo.Move.KEY) {
                shown.add(b.value());
                lastKey = b.tick();
            } else if (b.move() == Echo.Move.LEVER || b.move() == Echo.Move.KNOCK) {
                if (t - b.tick() > 30) shown.clear();
            }
        }
        if (shown.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(at.x, at.y + 2.6, at.z);
        pose.mulPose(mc.gameRenderer.getMainCamera().rotation());
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(RelicRenderTypes.WHITE));
        float w = 0.28f, h = 0.36f, x0 = -shown.size() * w / 2;
        for (int i = 0; i < shown.size(); i++) {
            float flare = i == shown.size() - 1 ? Math.max(0, 1 - (t - lastKey) / 10f) : 0;
            float a = Math.min(1, alpha * (1 + flare));
            for (int[] s : HouseScript.strokes(shown.get(i))) {
                float gx = x0 + i * w + w * 0.2f, gy = -h / 2 + h * 0.14f, sw = w * 0.6f / 2, sh = h * 0.72f / 2, th = w * 0.06f;
                float ax = gx + s[0] * sw, ay = gy + (2 - s[1]) * sh, bx = gx + s[2] * sw, by = gy + (2 - s[3]) * sh;
                quad(vc, m, -Math.max(ax, bx) - th, Math.min(ay, by) - th, -Math.min(ax, bx) + th, Math.max(ay, by) + th, a);
            }
        }
        pose.popPose();
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float a) {
        int al = (int) (Math.max(0, Math.min(1, a)) * 255);
        int r = 0xCC, g = 0xE4, b = 0xFF, light = 0xF000F0;
        vc.vertex(m, x0, -y0, 0).color(r, g, b, al).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(m, x1, -y0, 0).color(r, g, b, al).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(m, x1, -y1, 0).color(r, g, b, al).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(m, x0, -y1, 0).color(r, g, b, al).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 0, 1).endVertex();
    }

    /** The skin a figure's head wears: theirs if it can be had (online, or from the profile the server sent), else their default. */
    private static ResourceLocation skin(EchoPacket.Actor a) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(a.id());
            if (info != null) return info.getSkinLocation();
        }
        ResourceLocation known = SKINS.get(a.id());
        if (known != null) return known;
        SKINS.put(a.id(), DefaultPlayerSkin.getDefaultSkin(a.id()));
        if (!a.skin().isEmpty()) {
            GameProfile profile = new GameProfile(a.id(), a.name());
            profile.getProperties().put("textures", a.signature().isEmpty() ? new Property("textures", a.skin())
                    : new Property("textures", a.skin(), a.signature()));
            mc.getSkinManager().registerSkins(profile, (type, loc, tex) -> {
                if (type == MinecraftProfileTexture.Type.SKIN) SKINS.put(a.id(), loc);
            }, false);
        }
        return SKINS.get(a.id());
    }
}
