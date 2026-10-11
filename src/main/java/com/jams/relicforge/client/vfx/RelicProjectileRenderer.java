package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.cast.ProjectileSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.LiquidShape;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.entity.RelicProjectile;
import com.jams.relicforge.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A relic in flight: a bright pulsing core and a tapering ribbon trail in the relic's colours.
 * Its look comes from its shot (rf201, core.cast.ProjectileSpec): spears and lances draw a shaft along their heading,
 * orbs churn, pellets are small, discs spin flat, charges pulse faster as their fuse runs down. Thrown conjured weapons (javelin, harpoon,
 * chakram, flask, grenade) and Armoury of Ages weapons fly as the weapon's own model. The element particles that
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
        ProjectileSpec spec = entity.spec();
        ProjectileSpec.Look look = spec.look();
        boolean clinging = entity.state() == RelicProjectile.State.CLINGING;

        // Ribbon trail: the recorded positions plus the current interpolated one (none once it clings).
        List<Vec3> pts = new ArrayList<>(entity.trailPoints());
        pts.add(pos);
        if (pts.size() >= 2 && !clinging) {
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            float w = (0.32f + 0.05f * rarity) * switch (look) {
                case PELLET -> 0.35f;
                case LANCE -> 0.55f;
                case ORB -> 1.3f;
                default -> 1f;
            };
            d.ribbon(beam, pts, 0f, w * 1.8f, v.primary(), 0f, 0.6f, -time * 0.2f, 0.6f);
            d.ribbon(beam, pts, 0f, w * 0.7f, v.highlight(), 0f, 0.9f, -time * 0.35f, 0.9f);
        }

        Vec3 heading = entity.getDeltaMovement();
        // rf252: a thrown form written as data with a model of its own flies as that model, turning as its "spin" says.
        boolean ownForm = g.hasForm() && com.jams.relicforge.client.form.FormModels.of(g.form()) != null && ModItems.conjured(g.form()) != null;
        boolean ownModel = ownForm || !entity.arms().isEmpty() || thrownAsItself(com.jams.relicforge.core.conjure.FormSpec.look(com.jams.relicforge.RelicContent.pool(), g.form()));
        if ((look == ProjectileSpec.Look.SPEAR || look == ProjectileSpec.Look.LANCE) && !ownModel && heading.lengthSqr() > 1e-6) {
            // A spear's shaft along its heading; a lance is a longer, thinner needle of white-hot light.
            boolean lance = look == ProjectileSpec.Look.LANCE;
            Vec3 dir = heading.normalize();
            List<Vec3> shaft = List.of(pos.subtract(dir.scale(lance ? 2.2 : 1.1)), pos.add(dir.scale(lance ? 0.7 : 0.5)));
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            d.ribbon(beam, shaft, lance ? 0.05f : 0.12f, lance ? 0.2f : 0.3f, ColorMath.mix(v.highlight(), 0xFFFFFF, lance ? 0.6f : 0.3f),
                    0.5f, 1f, 0, 1.5f);
            if (lance) d.ribbon(beam, shaft, 0.1f, 0.42f, v.primary(), 0.2f, 0.6f, -time * 0.5f, 1.5f);
        }

        // rf124: an Armoury of Ages weapon flies as the weapon itself, with only the faint ribbon behind it.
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

        if (ownForm) {
            VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
            d.billboard(glow, pos, (0.4f + 0.05f * rarity) * pulse, v.primary(), 0.25f);
            Vec3 dir = heading.lengthSqr() > 1e-6 ? heading.normalize() : new Vec3(0, 0, 1);
            ItemStack item = ArmouryFx.stack(g, com.jams.relicforge.core.conjure.FormSpec.look(com.jams.relicforge.RelicContent.pool(), g.form()));
            poseStack.pushPose();
            switch (com.jams.relicforge.core.conjure.FormSpec.spinOf(com.jams.relicforge.RelicContent.pool(), g.form())) {
                case "flat" -> {
                    // A shuriken: flat, whirling in its own plane.
                    poseStack.mulPose(Axis.YP.rotation(-time * 1.4f));
                    poseStack.mulPose(Axis.XP.rotationDegrees(90));
                    poseStack.scale(0.7f, 0.7f, 0.7f);
                    renderItem(poseStack, buffers, item, light, mc);
                }
                case "tumble" -> {
                    // A hatchet or a knife: end over end about an axis across its flight, head first at the start.
                    Vec3 across = dir.cross(new Vec3(0, 1, 0));
                    if (across.lengthSqr() < 1e-6) across = new Vec3(1, 0, 0);
                    across = across.normalize();
                    poseStack.mulPose(new org.joml.Quaternionf().rotateAxis(-time * 0.9f, (float) across.x, (float) across.y, (float) across.z));
                    poseStack.mulPose(ArmouryFx.along(dir));
                    poseStack.scale(0.75f, 0.75f, 0.75f);
                    renderItem(poseStack, buffers, item, light, mc);
                }
                default -> ArmouryFx.draw(poseStack, buffers, item, dir, 0f, 0.9f, light, mc.level);
            }
            poseStack.popPose();
            super.render(entity, yaw, partialTick, poseStack, buffers, light);
            return;
        }

        // A thrown conjured javelin, harpoon, chakram, flask or grenade flies as the thing itself, inside a faint halo.
        String form = com.jams.relicforge.core.conjure.FormSpec.look(com.jams.relicforge.RelicContent.pool(), g.form());
        if (thrownAsItself(form) && ModItems.conjured(form) != null) {
            VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
            d.billboard(glow, pos, (0.45f + 0.05f * rarity) * pulse, v.primary(), 0.3f);
            Vec3 dir = heading.lengthSqr() > 1e-6 ? heading.normalize() : new Vec3(0, 0, 1);
            poseStack.pushPose();
            switch (form) {
                case "javelin", "harpoon" -> ArmouryFx.draw(poseStack, buffers, ArmouryFx.stack(g, form), dir, 0f, 0.9f, light, mc.level);
                case "chakram" -> {
                    // Flat, spinning in its own plane like a thrown disc.
                    poseStack.mulPose(Axis.YP.rotation(-time * 0.8f));
                    poseStack.mulPose(Axis.XP.rotationDegrees(90));
                    poseStack.scale(0.8f, 0.8f, 0.8f);
                    renderItem(poseStack, buffers, ArmouryFx.stack(g, form), light, mc);
                }
                default -> {
                    // Lobbed: tumbling end over end about an axis across its flight.
                    Vec3 across = dir.cross(new Vec3(0, 1, 0));
                    if (across.lengthSqr() < 1e-6) across = new Vec3(1, 0, 0);
                    across = across.normalize();
                    poseStack.mulPose(new org.joml.Quaternionf().rotateAxis(-time * 0.35f, (float) across.x, (float) across.y, (float) across.z));
                    poseStack.scale(0.55f, 0.55f, 0.55f);
                    renderItem(poseStack, buffers, ArmouryFx.stack(g, form), light, mc);
                }
            }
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

        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        if (look == ProjectileSpec.Look.DISC) {
            disc(d, pos, heading, spec, v, time, rarity);
            super.render(entity, yaw, partialTick, poseStack, buffers, light);
            return;
        }
        if (look == ProjectileSpec.Look.CHARGE) {
            // A charge: a hard bright core in a rune ring; once it clings it pulses faster and whiter as the fuse runs.
            float left = clinging ? entity.fuseLeft() : 1f;
            float beat = 0.5f + 0.5f * Mth.sin(time * (clinging ? 0.6f + 2.2f * (1 - left) : 0.5f));
            float core = 0.3f + 0.04f * rarity;
            int hot = ColorMath.mix(v.highlight(), 0xFFFFFF, 1 - left);
            d.billboard(glow, pos, core * (2.0f + 1.2f * beat * (1 - left)), v.primary(), 0.45f + 0.3f * beat);
            d.billboard(glow, pos, core * 1.1f, hot, 0.95f);
            d.billboard(glow, pos, core * 0.45f, 0xFFFFFF, 1f);
            ring(d, pos, core * 1.6f, time * (clinging ? 0.4f + 1.4f * (1 - left) : 0.25f), hot, 0.5f + 0.4f * beat);
            super.render(entity, yaw, partialTick, poseStack, buffers, light);
            return;
        }
        // Core: a white-hot centre inside a coloured glow, sized by its look (and a big shot's hitbox).
        float core = switch (look) {
            case FLASK, GRENADE -> 0.38f;
            case ORB -> 0.5f;
            case PELLET -> 0.14f;
            case LANCE -> 0.22f;
            default -> 0.32f;
        } + (look == ProjectileSpec.Look.PELLET ? 0.01f : 0.04f) * rarity + (float) spec.size() * 0.5f;
        d.billboard(glow, pos, core * 2.4f * pulse, v.primary(), 0.55f);
        d.billboard(glow, pos, core * 1.2f * pulse, v.highlight(), 0.9f);
        d.billboard(glow, pos, core * 0.5f, 0xFFFFFF, 1f);
        if (look == ProjectileSpec.Look.ORB) {
            // A heavy orb churns: a second highlight wheeling round inside the glow.
            Vec3 swirl = new Vec3(Mth.cos(time * 0.4f), Mth.sin(time * 0.55f) * 0.6f, Mth.sin(time * 0.4f)).scale(core * 0.45f);
            d.billboard(glow, pos.add(swirl), core * 0.7f, v.secondary(), 0.7f);
        }
        super.render(entity, yaw, partialTick, poseStack, buffers, light);
    }

    /** A thrown disc: a spinning ring of light, flat in the air, with two bright blades on its rim. */
    private static void disc(WorldFx.Draw d, Vec3 pos, Vec3 heading, ProjectileSpec spec, VisualProfile v, float time, int rarity) {
        float size = 0.45f + (float) spec.size() * 0.6f + 0.03f * rarity;
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        float spin = -time * 0.9f;
        List<Vec3> rim = new ArrayList<>();
        for (int i = 0; i <= 24; i++) {
            double a = spin + i * Math.PI * 2 / 24;
            rim.add(pos.add(Math.cos(a) * size, 0, Math.sin(a) * size));
        }
        d.ribbon(beam, rim, 0.16f, 0.16f, v.primary(), 0.6f, 0.6f, -time * 0.3f, 1f);
        for (int blade = 0; blade < 2; blade++) {
            List<Vec3> arc = new ArrayList<>();
            for (int i = 0; i <= 8; i++) {
                double a = spin + blade * Math.PI + i * 0.12;
                arc.add(pos.add(Math.cos(a) * size, 0, Math.sin(a) * size));
            }
            d.ribbon(beam, arc, 0.3f, 0.05f, ColorMath.mix(v.highlight(), 0xFFFFFF, 0.4f), 1f, 0.3f, 0, 1f);
        }
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        d.billboard(glow, pos, size * 0.9f, v.highlight(), 0.45f);
    }

    /** A thin ring of light round a charge, turning at {@code turn}. */
    private static void ring(WorldFx.Draw d, Vec3 pos, float radius, float turn, int rgb, float alpha) {
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        List<Vec3> pts = new ArrayList<>();
        for (int i = 0; i <= 16; i++) {
            double a = turn + i * Math.PI * 2 / 16;
            pts.add(pos.add(Math.cos(a) * radius, Math.sin(a * 2) * radius * 0.15, Math.sin(a) * radius));
        }
        d.ribbon(beam, pts, 0.06f, 0.06f, rgb, alpha, alpha, 0, 1f);
    }

    private static boolean thrownAsItself(String form) {
        return switch (form) {
            case "javelin", "harpoon", "chakram", "flask", "grenade" -> true;
            default -> false;
        };
    }

    private static void renderItem(PoseStack poseStack, MultiBufferSource buffers, ItemStack item, int light, Minecraft mc) {
        mc.getItemRenderer().renderStatic(item, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, poseStack, buffers, mc.level, 0);
    }

    @Override
    public ResourceLocation getTextureLocation(RelicProjectile entity) {
        return RelicRenderTypes.GLOW;
    }
}
