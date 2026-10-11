package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.compose.IllusionRules;
import com.jams.relicforge.network.ImagesPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import team.lodestar.lodestone.registry.common.particle.LodestoneParticleRegistry;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.color.ColorParticleData;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * Mirror images (rf225, effect.Illusions): each is the player drawn again, a step or two away, circling them and
 * doing all they do, name and all, so an onlooker can't tell which is real. Where each stands comes from
 * core.compose.IllusionRules#imageOffset, the same sums the server uses to say which one a blow broke. The player
 * sees their own images too, in first person as well. Truesight sees only the one that's there.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientImages {
    private ClientImages() {}

    /** How many images a player has, and the relic's colours for their shimmer (rf252). */
    private record Images(int count, int color, int highlight) {}

    private static final Map<Integer, Images> COUNTS = new HashMap<>();

    public static void apply(ImagesPacket msg) {
        if (msg.count() <= 0) COUNTS.remove(msg.entityId());
        else COUNTS.put(msg.entityId(), new Images(msg.count(), msg.color(), msg.highlight()));
    }

    /**
     * rf252: a faint shimmer of the relic's light plays over every figure, the real one too, so the shimmer gives
     * nothing away: motes drifting up off the body and now and then a glint.
     */
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || COUNTS.isEmpty() || mc.level == null || mc.isPaused()) return;
        if (mc.level.getGameTime() % 3 != 0) return;
        var rng = mc.level.random;
        for (var en : COUNTS.entrySet()) {
            if (!(mc.level.getEntity(en.getKey()) instanceof Player p) || !p.isAlive() || p.isSpectator() || ClientTruesight.sees(p)) continue;
            Images im = en.getValue();
            for (int i = -1; i < im.count(); i++) {
                double[] o = i < 0 ? new double[]{0, 0} : IllusionRules.imageOffset(i, im.count(), mc.level.getGameTime());
                double x = p.getX() + o[0] + (rng.nextDouble() - 0.5) * 0.6, y = p.getY() + rng.nextDouble() * p.getBbHeight(),
                        z = p.getZ() + o[1] + (rng.nextDouble() - 0.5) * 0.6;
                boolean glint = rng.nextFloat() < 0.15f;
                int from = glint ? im.highlight() : im.color();
                WorldParticleBuilder.create(LodestoneParticleRegistry.WISP_PARTICLE)
                        .setColorData(ColorParticleData.create(red(from), green(from), blue(from), red(im.highlight()), green(im.highlight()), blue(im.highlight())).build())
                        .setScaleData(GenericParticleData.create(glint ? 0.18f : 0.1f, 0f).build())
                        .setTransparencyData(GenericParticleData.create(0f, glint ? 0.7f : 0.35f, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                        .setLifetime(glint ? 10 : 18)
                        .setMotion(0, 0.012, 0)
                        .enableNoClip()
                        .spawn(mc.level, x, y, z);
            }
        }
    }

    private static float red(int rgb) { return ((rgb >> 16) & 0xFF) / 255f; }
    private static float green(int rgb) { return ((rgb >> 8) & 0xFF) / 255f; }
    private static float blue(int rgb) { return (rgb & 0xFF) / 255f; }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || COUNTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var dispatcher = mc.getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        float pt = event.getPartialTick();
        double time = mc.level.getGameTime() + pt;
        boolean drew = false;
        for (var en : COUNTS.entrySet()) {
            if (!(mc.level.getEntity(en.getKey()) instanceof Player p) || !p.isAlive() || p.isSpectator() || ClientTruesight.sees(p)) continue;
            Vec3 at = p.getPosition(pt);
            float yaw = Mth.lerp(pt, p.yRotO, p.getYRot());
            int count = en.getValue().count();
            for (int i = 0; i < count; i++) {
                double[] o = IllusionRules.imageOffset(i, count, time);
                double x = at.x + o[0], y = at.y, z = at.z + o[1];
                int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(mc.level, net.minecraft.core.BlockPos.containing(x, y + 0.5, z));
                dispatcher.render(p, x - cam.x, y - cam.y, z - cam.z, yaw, pt, pose, buffers, light);
                drew = true;
            }
        }
        if (drew) buffers.endBatch();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) COUNTS.clear();
    }
}
