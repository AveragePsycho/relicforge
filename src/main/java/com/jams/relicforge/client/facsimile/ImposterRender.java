package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MimicFacsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * 2026-11-03 (threat package, idea 5): far off in the dark, a Facsimile hunting one of a group looks like another of
 * them. It's drawn as a person in that player's skin, walking. The tells are all there to be learnt, never told: no
 * name over its head, its arms hang still while it walks (nobody walks like that), its head sits a little on one side,
 * and it holds nothing. Close enough, or in the light, the borrowed shape splits and the body is there instead.
 *
 * <p>Client side only. Shown past {@link #FAR} blocks from the camera and taken off inside {@link #NEAR} (a gap
 * between, so it doesn't flicker at the edge), only where the light is {@link #DARK} or less, and never in the shape
 * of the player looking at it.
 */
public final class ImposterRender {
    private ImposterRender() {}

    public static final double FAR = 26, NEAR = 22;
    public static final int DARK = 7;

    private static PlayerModel<Facsimile> wide, slim;
    /** Whether each was drawn as a person last frame (for the gap between near and far, and the split when it ends). */
    private static final Map<Facsimile, Boolean> SHOWN = new WeakHashMap<>();

    /** Draws it as the player it's borrowing, if it should look like one this frame; false to draw its own body. */
    public static boolean draw(Facsimile e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        UUID id = e.imposter().orElse(null);
        Minecraft mc = Minecraft.getInstance();
        boolean was = SHOWN.getOrDefault(e, false);
        boolean show = id != null && mc.player != null && !id.equals(mc.player.getUUID()) && e.deathTime == 0 && !e.isInvisible()
                && !(e instanceof MimicFacsimile m && m.shownDisguise())
                && !com.jams.relicforge.client.form.ClientTruesight.sees(e);
        if (show) {
            double d = Math.sqrt(mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(e.position()));
            show = d > (was ? NEAR : FAR) && e.level().getMaxLocalRawBrightness(BlockPos.containing(e.getEyePosition())) <= DARK;
        }
        if (!show) {
            if (was) split(e);
            SHOWN.put(e, false);
            return false;
        }
        SHOWN.put(e, true);
        PlayerModel<Facsimile> model = model(id);
        pose.pushPose();
        float body = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - body));
        pose.scale(-1, -1, 1);
        pose.scale(0.9375f, 0.9375f, 0.9375f);
        pose.translate(0, -1.501f, 0);
        float swing = e.walkAnimation.position(partial), amount = Math.min(1, e.walkAnimation.speed(partial));
        float head = Mth.rotLerp(partial, e.yHeadRotO, e.yHeadRot) - body;
        model.attackTime = 0;
        model.crouching = false;
        model.riding = false;
        model.young = false;
        model.setupAnim(e, swing, amount, e.tickCount + partial, head, Mth.lerp(partial, e.xRotO, e.getXRot()));
        // Its tells: arms hanging dead still while its legs walk, its head on one side.
        model.rightArm.xRot = 0;
        model.leftArm.xRot = 0;
        model.rightArm.zRot = 0.05f;
        model.leftArm.zRot = -0.05f;
        model.head.zRot = 0.22f;
        model.hat.copyFrom(model.head);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(FacsimileFaceLayer.skinOf(id))), light,
                LivingEntityRenderer.getOverlayCoords(e, 0), 1, 1, 1, 1);
        pose.popPose();
        return true;
    }

    private static PlayerModel<Facsimile> model(UUID id) {
        Minecraft mc = Minecraft.getInstance();
        boolean thin = false;
        Player p = mc.level == null ? null : mc.level.getPlayerByUUID(id);
        if (p instanceof AbstractClientPlayer acp) thin = "slim".equals(acp.getModelName());
        else if (mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(id);
            thin = info != null && "slim".equals(info.getModelName());
        }
        if (thin) {
            if (slim == null) slim = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
            return slim;
        }
        if (wide == null) wide = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        return wide;
    }

    /** The borrowed shape splitting off it: a burst of dark flecks where it stood, as the body comes out. */
    private static void split(Facsimile e) {
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(0.18f, 0.05f, 0.05f), 1.2f);
        for (int i = 0; i < 18; i++) {
            e.level().addParticle(dust, e.getX() + (e.getRandom().nextDouble() - 0.5) * 0.8, e.getY() + e.getRandom().nextDouble() * 1.8,
                    e.getZ() + (e.getRandom().nextDouble() - 0.5) * 0.8, 0, 0, 0);
        }
    }
}
