package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.client.companion.ClientCompanions;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.CompanionPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;

/**
 * Polish P10: a Facsimile that is someone's companion reads as one at a glance (audit 02 M10: thralls, puppets and
 * spirits shared one body with only a nameplate between them). The body is drawn again a shade larger as a shell:
 * a puppet in a warm wood varnish, a Covenant spirit in a pale glow that breathes. Which creatures are companions comes
 * from client.companion.ClientCompanions (support.CompanionMarks on the server).
 */
public class CompanionLayer extends RenderLayer<Facsimile, FacsimileModel> {
    static final int PUPPET_RGB = 0xC8945A, SPIRIT_RGB = 0xBFE8FF;

    public CompanionLayer(RenderLayerParent<Facsimile, FacsimileModel> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Facsimile entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        ClientCompanions.Mark m = ClientCompanions.mark(entity.getId());
        if (m == null || entity.isInvisible()) return;
        boolean spirit = m.kind() == CompanionPacket.SPIRIT;
        if (!spirit && m.kind() != CompanionPacket.PUPPET) return;
        int rgb = spirit ? SPIRIT_RGB : PUPPET_RGB;
        float a = spirit ? 0.32f + 0.12f * Mth.sin(ageInTicks * 0.12f) : 0.3f;
        RenderType type = spirit ? RenderType.entityTranslucentEmissive(FacsimileRenderer.TEXTURE) : RenderType.entityTranslucent(FacsimileRenderer.TEXTURE);
        pose.pushPose();
        float grow = spirit ? 1.05f : 1.025f;
        pose.scale(grow, grow, grow);
        getParentModel().renderToBuffer(pose, buffers.getBuffer(type), spirit ? LightTexture.FULL_BRIGHT : light,
                LivingEntityRenderer.getOverlayCoords(entity, 0), (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, a);
        pose.popPose();
    }
}
