package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.entity.FacsimileSpit;
import com.jams.relicforge.registry.ModEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * rf295: a Facsimile's acid spit drawn as what it is, a wobbling glob of sick green with a glowing core and a trailing
 * drip, stretched along its flight, instead of a thrown slime ball. Registered last (lowest priority) so it replaces the
 * item renderer ClientRegistration still names for the spit.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SpitRendering {
    private SpitRendering() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.FACSIMILE_SPIT.get(), Glob::new);
    }

    /** The glob: a skin of translucent acid round a bright core, two lumps that slosh about, a drip behind. */
    static final class Glob extends EntityRenderer<FacsimileSpit> {
        Glob(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 0.1f;
        }

        @Override
        public ResourceLocation getTextureLocation(FacsimileSpit e) {
            return RelicRenderTypes.WHITE;
        }

        @Override
        public void render(FacsimileSpit e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            float t = e.tickCount + partial;
            Vec3 v = e.getDeltaMovement();
            pose.pushPose();
            pose.translate(0, 0.12, 0);
            // Pointed along its flight, a little stretched by the speed.
            float flat = (float) Math.sqrt(v.x * v.x + v.z * v.z);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(v.x, v.z)));
            pose.mulPose(Axis.XP.rotation((float) -Math.atan2(v.y, flat)));
            float stretch = 1 + Mth.clamp((float) v.length() * 0.5f, 0, 0.6f);
            pose.scale(1 / (float) Math.sqrt(stretch), 1 / (float) Math.sqrt(stretch), stretch);
            pose.mulPose(Axis.ZP.rotation(t * 0.35f));

            VertexConsumer skin = buffers.getBuffer(RenderType.entityTranslucent(RelicRenderTypes.WHITE));
            float wob = Mth.sin(t * 0.9f) * 0.025f;
            cube(pose, skin, 0, 0, 0, 0.13f + wob, 0.13f - wob, 0.14f, 0.52f, 0.78f, 0.1f, 0.82f, light);
            cube(pose, skin, 0.07f + wob, 0.05f, 0.02f, 0.07f, 0.07f, 0.07f, 0.6f, 0.86f, 0.14f, 0.78f, light);
            cube(pose, skin, -0.06f, -0.06f - wob, -0.04f, 0.06f, 0.06f, 0.06f, 0.44f, 0.7f, 0.08f, 0.78f, light);
            // The drip it trails, thinning behind it.
            cube(pose, skin, 0, 0, -0.2f, 0.05f, 0.05f, 0.07f, 0.48f, 0.74f, 0.1f, 0.6f, light);
            cube(pose, skin, 0, 0, -0.32f, 0.03f, 0.03f, 0.05f, 0.48f, 0.74f, 0.1f, 0.4f, light);
            // The core burns: lit whatever the dark.
            VertexConsumer core = buffers.getBuffer(RenderType.entityTranslucent(RelicRenderTypes.WHITE));
            cube(pose, core, 0, 0, 0.01f, 0.07f, 0.07f, 0.08f, 0.82f, 1f, 0.35f, 0.95f, LightTexture.FULL_BRIGHT);
            pose.popPose();
            super.render(e, yaw, partial, pose, buffers, light);
        }

        /** An axis-aligned box of half-size (hx, hy, hz) at (x, y, z), flat-shaded by face. */
        private static void cube(PoseStack pose, VertexConsumer vc, float x, float y, float z, float hx, float hy, float hz,
                                 float r, float g, float b, float a, int light) {
            Matrix4f m = pose.last().pose();
            Matrix3f n = pose.last().normal();
            float x0 = x - hx, x1 = x + hx, y0 = y - hy, y1 = y + hy, z0 = z - hz, z1 = z + hz;
            face(vc, m, n, r, g, b, a, light, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
            face(vc, m, n, r * 0.6f, g * 0.6f, b * 0.6f, a, light, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
            face(vc, m, n, r * 0.85f, g * 0.85f, b * 0.85f, a, light, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            face(vc, m, n, r * 0.85f, g * 0.85f, b * 0.85f, a, light, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
            face(vc, m, n, r * 0.75f, g * 0.75f, b * 0.75f, a, light, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
            face(vc, m, n, r * 0.75f, g * 0.75f, b * 0.75f, a, light, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        }

        private static void face(VertexConsumer vc, Matrix4f m, Matrix3f n, float r, float g, float b, float a, int light,
                                 float nx, float ny, float nz, float... p) {
            for (int i = 0; i < 4; i++) {
                vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, a).uv(i == 1 || i == 2 ? 1 : 0, i >= 2 ? 1 : 0)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
            }
        }
    }
}
