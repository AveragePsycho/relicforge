package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.LiquidShape;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.entity.RelicProjectile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A relic in flight: a bright pulsing core and a tapering ribbon trail in the relic's colours.
 * Spears draw an elongated shaft along their heading; flasks wobble. The element particles that
 * stream off it come from RelicVfx.trail.
 */
public class RelicProjectileRenderer extends EntityRenderer<RelicProjectile> {

    public RelicProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(RelicProjectile entity, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
        RelicGenome g = entity.clientGenome();
        if (g == null) return;
        VisualProfile v = VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal());
        Minecraft mc = Minecraft.getInstance();
        Vec3 pos = new Vec3(Mth.lerp(partialTick, entity.xo, entity.getX()), Mth.lerp(partialTick, entity.yo, entity.getY()),
                Mth.lerp(partialTick, entity.zo, entity.getZ()));
        float time = entity.tickCount + partialTick;
        WorldFx.Draw d = new WorldFx.Draw(poseStack.last().pose(), buffers, pos, mc.gameRenderer.getMainCamera(), time);
        int rarity = g.rarity().ordinal();
        float pulse = 0.85f + 0.15f * Mth.sin(time * 0.9f);

        // Ribbon trail: the recorded positions plus the current interpolated one.
        List<Vec3> pts = new ArrayList<>(entity.trailPoints());
        pts.add(pos);
        if (pts.size() >= 2) {
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            float w = 0.32f + 0.05f * rarity;
            d.ribbon(beam, pts, 0f, w * 1.8f, v.primary(), 0f, 0.6f, -time * 0.2f, 0.6f);
            d.ribbon(beam, pts, 0f, w * 0.7f, v.highlight(), 0f, 0.9f, -time * 0.35f, 0.9f);
        }

        Vec3 heading = entity.getDeltaMovement();
        if (entity.kind() == RelicProjectile.Kind.SPEAR && entity.arms().isEmpty() && heading.lengthSqr() > 1e-6) {
            Vec3 dir = heading.normalize();
            List<Vec3> shaft = List.of(pos.subtract(dir.scale(1.1)), pos.add(dir.scale(0.5)));
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            d.ribbon(beam, shaft, 0.12f, 0.3f, ColorMath.mix(v.highlight(), 0xFFFFFF, 0.3f), 0.5f, 1f, 0, 1.5f);
        }

        // rf118: an Armoury of Ages weapon flies as the weapon itself, with only the faint ribbon behind it.
        String arms = entity.arms();
        if (!arms.isEmpty()) {
            Vec3 dir = heading.lengthSqr() > 1e-6 ? heading.normalize() : new Vec3(0, 0, 1);
            poseStack.pushPose();
            float spin = ArmouryFx.spins(arms) ? -time * 0.9f : 0f;
            ArmouryFx.draw(poseStack, buffers, ArmouryFx.stack(g, arms), dir, spin, light, mc.level);
            poseStack.popPose();
            super.render(entity, yaw, partialTick, poseStack, buffers, light);
            return;
        }

        // rf77: a liquid relic flies as a body of its liquid, with only a faint glow behind it.
        LiquidShape.Liquid liquid = ClientConfig.physicalVfx() ? LiquidShape.of(g.elements()) : null;
        if (liquid != null) {
            VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
            d.billboard(glow, pos, (0.5f + 0.06f * rarity) * pulse, v.primary(), 0.3f);
            VertexConsumer glass = buffers.getBuffer(RelicRenderTypes.GLASSY);
            Liquids.drawBlob(glass, poseStack.last(), pos, mc.gameRenderer.getMainCamera().getPosition(), pos,
                    0.26 + 0.035 * rarity, heading, time, liquid, RelicVfx.liquidColour(liquid, v.primary()), g.seed(), light, false);
            super.render(entity, yaw, partialTick, poseStack, buffers, light);
            return;
        }

        // Core: a white-hot centre inside a coloured glow.
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        float core = (entity.kind() == RelicProjectile.Kind.FLASK || entity.kind() == RelicProjectile.Kind.GRENADE ? 0.38f : 0.32f) + 0.04f * rarity;
        d.billboard(glow, pos, core * 2.4f * pulse, v.primary(), 0.55f);
        d.billboard(glow, pos, core * 1.2f * pulse, v.highlight(), 0.9f);
        d.billboard(glow, pos, core * 0.5f, 0xFFFFFF, 1f);
        super.render(entity, yaw, partialTick, poseStack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(RelicProjectile entity) {
        return RelicRenderTypes.GLOW;
    }
}
