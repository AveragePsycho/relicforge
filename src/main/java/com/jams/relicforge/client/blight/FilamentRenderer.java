package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.entity.BlightFilament;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** A tether's filament (rf214): a lit thread from the post's tip to whoever it holds, through its knot (what you strike). */
public class FilamentRenderer extends EntityRenderer<BlightFilament> {
    public FilamentRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(BlightFilament e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public boolean shouldRender(BlightFilament e, Frustum frustum, double x, double y, double z) {
        return true;
    }

    @Override
    public void render(BlightFilament e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 origin = e.getPosition(partial);
        Entity held = e.level().getEntity(e.heldId());
        int c = e.colour();
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
        float flick = 0.75f + 0.25f * (float) Math.sin((e.tickCount + partial) * 0.9);
        var lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        Vector3f knot = new Vector3f(), tip = rel(e.tip(), origin);
        BlightDraw.thread(pose, lit, tip, knot, 0.035f, r * flick, g * flick, b * flick, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        if (held != null) {
            Vector3f chest = rel(held.getPosition(partial).add(0, held.getBbHeight() * 0.6, 0), origin);
            BlightDraw.thread(pose, lit, knot, chest, 0.03f, r * flick, g * flick, b * flick, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        }
        pose.pushPose();
        pose.scale(0.18f, 0.18f, 0.18f);
        BlightDraw.cube(pose, lit, Math.min(1, r + 0.3f), Math.min(1, g + 0.3f), Math.min(1, b + 0.3f), 1, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    private static Vector3f rel(Vec3 p, Vec3 origin) {
        return new Vector3f((float) (p.x - origin.x), (float) (p.y - origin.y), (float) (p.z - origin.z));
    }
}
