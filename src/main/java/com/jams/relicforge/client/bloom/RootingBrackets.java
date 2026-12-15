package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicForge;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Predicate;

/**
 * The Rooting tell (outbreak thread A, sheet approved by Jams 2026-12-15): a player at infection level Rooting has small
 * brackets breaking through at the right shoulder, one at the back of it and a little one on the left. Nothing else says
 * so (tells only). The infection thread says who is Rooting by setting {@link #SHOWN}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class RootingBrackets {
    private RootingBrackets() {}

    /** Whether a player shows the brackets (the infection thread installs its own; none show until it does). */
    public static volatile Predicate<Player> SHOWN = p -> false;

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer r) r.addLayer(new Layer(r));
        }
    }

    /** Where they sit: part (0 body, 2 left arm, 3 right arm), box in the part's space (pixels), material. */
    private static final Object[][] BRACKETS = {
            {3, new double[]{-5.6, -0.4, -0.6}, new double[]{-2.9, 0.6, 1.6}, "inf_cap2_overgrown"},
            {3, new double[]{-5.1, 0.6, -0.3}, new double[]{-2.9, 1.4, 1.3}, "inf_gill_overgrown"},
            {3, new double[]{-4.8, 2.9, 0.4}, new double[]{-2.9, 3.7, 2.0}, "inf_cap_overgrown"},
            {0, new double[]{-3.6, 1.4, 2.1}, new double[]{-0.6, 2.3, 3.6}, "inf_cap2_overgrown"},
            {0, new double[]{-3.3, 2.3, 2.1}, new double[]{-0.9, 2.9, 3.2}, "inf_gill_overgrown"},
            {2, new double[]{2.9, -0.3, -0.5}, new double[]{4.5, 0.5, 0.6}, "inf_cap_overgrown"},
    };

    static final class Layer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Layer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer p, float limbSwing, float amount,
                           float partial, float age, float headYaw, float headPitch) {
            if (p.isInvisible() || !SHOWN.test(p)) return;
            PlayerModel<AbstractClientPlayer> m = getParentModel();
            var vc = buffers.getBuffer(RenderType.entityCutoutNoCull(com.jams.relicforge.client.facsimile.FacsimileRenderer.TEXTURE));
            for (Object[] b : BRACKETS) {
                var part = switch ((int) b[0]) {
                    case 2 -> m.leftArm;
                    case 3 -> m.rightArm;
                    default -> m.body;
                };
                pose.pushPose();
                part.translateAndRotate(pose);
                AtlasCubes.draw(pose, vc, null, (double[]) b[1], (double[]) b[2], (String) b[3], light);
                pose.popPose();
            }
        }
    }
}
