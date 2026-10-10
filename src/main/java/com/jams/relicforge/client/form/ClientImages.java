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

    private static final Map<Integer, Integer> COUNTS = new HashMap<>();

    public static void apply(ImagesPacket msg) {
        if (msg.count() <= 0) COUNTS.remove(msg.entityId());
        else COUNTS.put(msg.entityId(), msg.count());
    }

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
            int count = en.getValue();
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
