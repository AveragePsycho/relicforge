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
                case LANCE, DART, ARROW -> 0.55f;
                case ORB -> 1.3f;
                case GLOBE -> 1.6f + (float) spec.size() * 0.8f;
                case MINE -> 0.5f;
                // P7b: a paper plane leaves only a faint wake of air.
                case PLANE -> 0.2f;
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

        // rf257: the falling arrows, seeking darts, death orbs and mines have shapes of their own.
        if (!ownModel) {
            switch (look) {
                case DART -> {
                    dart(d, pos, heading, v, time, rarity);
                    super.render(entity, yaw, partialTick, poseStack, buffers, light);
                    return;
                }
                case ARROW -> {
                    arrow(d, pos, heading, v, rarity);
                    super.render(entity, yaw, partialTick, poseStack, buffers, light);
                    return;
                }
                case GLOBE -> {
                    globe(d, pos, spec, v, time, rarity);
                    super.render(entity, yaw, partialTick, poseStack, buffers, light);
                    return;
                }
                case MINE -> {
                    mine(d, pos, v, time, rarity, clinging, clinging ? entity.fuseLeft() : 1f, entity.armed());
                    super.render(entity, yaw, partialTick, poseStack, buffers, light);
                    return;
                }
                case CARD -> {
                    card(d, pos, heading, v, time, rarity);
                    super.render(entity, yaw, partialTick, poseStack, buffers, light);
                    return;
                }
                case BALL -> {
                    ball(d, pos, heading, spec, v, time, rarity);
                    super.render(entity, yaw, partialTick, poseStack, buffers, light);
                    return;
                }
                case PLANE -> {
                    plane(d, pos, heading, v, time, rarity, entity.getId());
                    super.render(entity, yaw, partialTick, poseStack, buffers, light);
                    return;
                }
                default -> { }
            }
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

    /** rf257: a magic missile: a short faceted arrowhead of light that flickers, its point white-hot. */
    private static void dart(WorldFx.Draw d, Vec3 pos, Vec3 heading, VisualProfile v, float time, int rarity) {
        Vec3 dir = heading.lengthSqr() > 1e-6 ? heading.normalize() : new Vec3(0, 0, 1);
        float flicker = 0.8f + 0.2f * Mth.sin(time * 2.3f);
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        List<Vec3> body = List.of(pos.subtract(dir.scale(0.55)), pos.add(dir.scale(0.25)));
        d.ribbon(beam, body, 0.16f + 0.02f * rarity, 0.02f, v.primary(), 0.7f, 1f, 0, 1.5f);
        d.ribbon(beam, body, 0.07f, 0.01f, ColorMath.mix(v.highlight(), 0xFFFFFF, 0.6f), 0.9f, 1f, 0, 1.5f);
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        d.billboard(glow, pos, (0.34f + 0.03f * rarity) * flicker, v.primary(), 0.5f);
        d.billboard(glow, pos.add(dir.scale(0.2)), 0.12f, 0xFFFFFF, 1f);
    }

    /**
     * rf291: an index card (the Library's Card Fan): a short pale oblong turning end over end about its heading, ruled
     * with a thin line of the relic's colour, and a faint glow behind it.
     */
    private static void card(WorldFx.Draw d, Vec3 pos, Vec3 heading, VisualProfile v, float time, int rarity) {
        Vec3 dir = heading.lengthSqr() > 1e-6 ? heading.normalize() : new Vec3(0, 0, 1);
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        Vec3 up = side.cross(dir).normalize();
        double turn = time * 0.7;
        Vec3 across = side.scale(Math.cos(turn)).add(up.scale(Math.sin(turn))).scale(0.2);
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        int paper = ColorMath.mix(v.highlight(), 0xF4EEDC, 0.8f);
        d.ribbon(beam, List.of(pos.subtract(across), pos.add(across)), 0.26f, 0.26f, paper, 0.95f, 0.95f, 0, 1f);
        d.ribbon(beam, List.of(pos.subtract(across.scale(0.8)), pos.add(across.scale(0.8))), 0.03f, 0.03f, v.primary(), 1f, 1f, 0, 1f);
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        d.billboard(glow, pos.subtract(dir.scale(0.2)), 0.22f + 0.02f * rarity, v.primary(), 0.4f);
    }

    /**
     * P7b: a paper plane (the School's Paper Planes): a folded dart, nose first, two wings back from it and the keel's
     * fold under them in the element's colour, banking gently from side to side as it glides.
     */
    private static void plane(WorldFx.Draw d, Vec3 pos, Vec3 heading, VisualProfile v, float time, int rarity, int id) {
        Vec3 dir = heading.lengthSqr() > 1e-6 ? heading.normalize() : new Vec3(0, 0, 1);
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        Vec3 up = side.cross(dir).normalize();
        double bank = 0.45 * Math.sin(time * 0.18 + id);
        Vec3 wing = side.scale(Math.cos(bank)).add(up.scale(Math.sin(bank)));
        Vec3 keelDir = up.scale(Math.cos(bank)).subtract(side.scale(Math.sin(bank)));
        Vec3 nose = pos.add(dir.scale(0.32)), back = pos.subtract(dir.scale(0.3));
        Vec3 left = back.add(wing.scale(0.24)).add(keelDir.scale(0.03)), right = back.subtract(wing.scale(0.24)).add(keelDir.scale(0.03));
        Vec3 keel = back.subtract(keelDir.scale(0.1));
        int paper = ColorMath.mix(v.highlight(), 0xF8F4EA, 0.85f);
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        d.ribbon(beam, List.of(nose, left), 0.02f, 0.2f, paper, 0.95f, 0.95f, 0, 1f);
        d.ribbon(beam, List.of(nose, right), 0.02f, 0.2f, paper, 0.95f, 0.95f, 0, 1f);
        d.ribbon(beam, List.of(nose, keel), 0.02f, 0.08f, v.primary(), 1f, 1f, 0, 1f);
        d.ribbon(beam, List.of(left, right), 0.03f, 0.03f, ColorMath.mix(paper, 0x9A9488, 0.4f), 0.8f, 0.8f, 0, 1f);
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        d.billboard(glow, back, 0.16f + 0.02f * rarity, v.primary(), 0.35f);
    }

    /** rf257: a falling arrow of light: a long thin shaft, its head bright, and two fletching vanes at the tail. */
    private static void arrow(WorldFx.Draw d, Vec3 pos, Vec3 heading, VisualProfile v, int rarity) {
        Vec3 dir = heading.lengthSqr() > 1e-6 ? heading.normalize() : new Vec3(0, -1, 0);
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        Vec3 tail = pos.subtract(dir.scale(1.1));
        d.ribbon(beam, List.of(tail, pos.add(dir.scale(0.3))), 0.06f, 0.06f, ColorMath.mix(v.highlight(), 0xFFFFFF, 0.3f), 0.8f, 1f, 0, 1.5f);
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        Vec3 other = dir.cross(side).normalize();
        for (Vec3 s : new Vec3[] {side, other}) {
            d.ribbon(beam, List.of(tail.add(s.scale(0.12)), tail.add(dir.scale(0.3))), 0.08f, 0.02f, v.primary(), 0.8f, 0.4f, 0, 1f);
            d.ribbon(beam, List.of(tail.subtract(s.scale(0.12)), tail.add(dir.scale(0.3))), 0.08f, 0.02f, v.primary(), 0.8f, 0.4f, 0, 1f);
        }
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        d.billboard(glow, pos.add(dir.scale(0.3)), 0.2f + 0.02f * rarity, v.highlight(), 0.9f);
        d.billboard(glow, pos, 0.4f, v.primary(), 0.35f);
    }

    /**
     * rf257: a death orb: a vast slow sphere with a dim heart and a bright rim, three rings of light turning round it
     * on different axes like a gyroscope, and a wide faint halo.
     */
    private static void globe(WorldFx.Draw d, Vec3 pos, ProjectileSpec spec, VisualProfile v, float time, int rarity) {
        float radius = 0.7f + (float) spec.size() * 0.6f + 0.05f * rarity;
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        float breathe = 0.92f + 0.08f * Mth.sin(time * 0.25f);
        d.billboard(glow, pos, radius * 3.2f * breathe, v.primary(), 0.22f);
        d.billboard(glow, pos, radius * 2.0f, v.secondary(), 0.45f);
        d.billboard(glow, pos, radius * 0.9f, v.highlight(), 0.35f);
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        for (int k = 0; k < 3; k++) {
            float spin = time * (0.05f + 0.03f * k);
            Vec3 axisA = switch (k) { case 0 -> new Vec3(1, 0, 0); case 1 -> new Vec3(0, 1, 0); default -> new Vec3(0, 0, 1); };
            Vec3 axisB = switch (k) { case 0 -> new Vec3(0, 1, 0); case 1 -> new Vec3(0, 0, 1); default -> new Vec3(1, 0, 0); };
            // Each ring tips slowly about its own axis so the three never line up.
            double tip = spin * 0.7;
            Vec3 a = axisA.scale(Math.cos(tip)).add(axisB.scale(Math.sin(tip)));
            Vec3 b = axisA.cross(axisB).normalize();
            List<Vec3> rim = new ArrayList<>();
            for (int i = 0; i <= 28; i++) {
                double q = spin + i * Math.PI * 2 / 28;
                rim.add(pos.add(a.scale(Math.cos(q) * radius * 1.15)).add(b.scale(Math.sin(q) * radius * 1.15)));
            }
            d.ribbon(beam, rim, 0.07f, 0.07f, k == 0 ? v.highlight() : v.primary(), 0.75f, 0.75f, -time * 0.2f, 1f);
        }
    }

    /**
     * rf257: a limpet mine: a flat ring with four short spikes and an eye in the middle. In flight it spins; stuck fast it
     * lies still and its eye blinks, faster and whiter as its fuse runs down, and brighter once it's armed.
     */
    private static void mine(WorldFx.Draw d, Vec3 pos, VisualProfile v, float time, int rarity, boolean stuck, float fuseLeft, boolean armed) {
        float size = 0.32f + 0.03f * rarity;
        float turn = stuck ? 0 : -time * 0.7f;
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        List<Vec3> rim = new ArrayList<>();
        for (int i = 0; i <= 20; i++) {
            double a = turn + i * Math.PI * 2 / 20;
            rim.add(pos.add(Math.cos(a) * size, 0, Math.sin(a) * size));
        }
        d.ribbon(beam, rim, 0.09f, 0.09f, v.primary(), 0.8f, 0.8f, 0, 1f);
        for (int k = 0; k < 4; k++) {
            double a = turn + k * Math.PI / 2;
            Vec3 base = pos.add(Math.cos(a) * size, 0, Math.sin(a) * size);
            d.ribbon(beam, List.of(base, base.add(Math.cos(a) * 0.18, 0.08, Math.sin(a) * 0.18)), 0.06f, 0.01f,
                    ColorMath.mix(v.highlight(), 0xFFFFFF, 0.3f), 0.9f, 0.9f, 0, 1f);
        }
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        float rate = stuck ? 0.25f + 1.6f * (1 - fuseLeft) : 0.4f;
        float blink = Mth.sin(time * rate) > 0.6f ? 1f : 0.25f;
        int eye = armed ? ColorMath.mix(v.highlight(), 0xFFFFFF, 0.5f + 0.5f * (1 - fuseLeft)) : v.primary();
        d.billboard(glow, pos.add(0, 0.05, 0), size * (armed ? 1.1f : 0.8f) * (0.6f + 0.4f * blink), eye, 0.5f + 0.5f * blink);
        d.billboard(glow, pos, size * 1.9f, v.primary(), 0.2f);
    }

    /** A thin ring of light round a charge, turning at {@code turn}. */
    /**
     * rf291: a playground ball: a rubber-red body with its two pale seams wheeling round it as it rolls along its heading, a
     * thin rim of the relic's colour.
     */
    private static void ball(WorldFx.Draw d, Vec3 pos, Vec3 heading, ProjectileSpec spec, VisualProfile v, float time, int rarity) {
        float radius = 0.28f + (float) spec.size() * 0.4f + 0.02f * rarity;
        VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
        d.billboard(glow, pos, radius * 2.6f, 0xC8281E, 0.85f);
        d.billboard(glow, pos, radius * 1.6f, 0xE04A32, 0.9f);
        d.billboard(glow, pos, radius * 0.7f, 0xFF9A80, 0.6f);
        Vec3 dir = heading.lengthSqr() > 1e-6 ? heading.normalize() : new Vec3(1, 0, 0);
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        Vec3 up = side.cross(dir).normalize();
        VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
        float roll = time * 0.6f;
        for (int k = 0; k < 2; k++) {
            // Each seam is a great circle through the axle (side), turned by the roll; the second a quarter turn on.
            double r0 = roll + k * Math.PI / 2;
            Vec3 a = dir.scale(Math.cos(r0)).add(up.scale(Math.sin(r0)));
            List<Vec3> rim = new ArrayList<>();
            for (int i = 0; i <= 20; i++) {
                double q = i * Math.PI * 2 / 20;
                rim.add(pos.add(a.scale(Math.cos(q) * radius * 1.05)).add(side.scale(Math.sin(q) * radius * 1.05)));
            }
            d.ribbon(beam, rim, 0.035f, 0.035f, 0xFFE6D8, 0.55f, 0.55f, 0, 1f);
        }
        ring(d, pos, radius * 1.15f, time * 0.2f, v.highlight(), 0.35f);
    }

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
