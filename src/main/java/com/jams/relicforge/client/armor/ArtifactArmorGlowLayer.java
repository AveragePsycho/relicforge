package com.jams.relicforge.client.armor;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactArmorItem;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.relic.Rarity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * The rank glow on worn artifact armour: the piece's model drawn again over the armour layer with its
 * rank's glow texture (textures/models/armor/artifact_&lt;slot&gt;_&lt;style&gt;_glow_&lt;rank&gt;.png,
 * from tools/gen_armor_model.py), additive and full-bright, like a spider's eyes. The trim underneath is
 * a muted inlay at every rank; the glow on it grows with the rank (none at Common, a halo round the trim
 * from Fabled), and a Mythic piece's glow breathes.
 */
public class ArtifactArmorGlowLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();

    public ArtifactArmorGlowLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T e, float limbSwing, float limbSwingAmount, float partial,
                       float age, float headYaw, float headPitch) {
        if (!(getParentModel() instanceof HumanoidModel parent)) return;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack stack = e.getItemBySlot(slot);
            if (!(stack.getItem() instanceof ArtifactArmorItem)) continue;
            Rarity rank = ArtifactNbt.fromStack(stack).map(g -> g.rarity()).orElse(Rarity.COMMON);
            if (rank == Rarity.COMMON) continue;
            String style = ArtifactArmorModels.style(ArtifactArmorItem.armorClass(stack));
            HumanoidModel<LivingEntity> model = ArtifactArmorModels.model(style, slot);
            if (model == null) continue;
            parent.copyPropertiesTo(model);
            show(model, slot);
            float k = rank == Rarity.MYTHIC ? 0.84F + 0.16F * Mth.sin(age * 0.09F) : 1F;
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(texture(slot, style, rank))), 0xF000F0,
                    OverlayTexture.NO_OVERLAY, k, k, k, 1F);
        }
    }

    /** The slot's parts only, as HumanoidArmorLayer shows them. */
    private static void show(HumanoidModel<?> m, EquipmentSlot slot) {
        m.setAllVisible(false);
        switch (slot) {
            case HEAD -> { m.head.visible = true; m.hat.visible = true; }
            case CHEST -> { m.body.visible = true; m.rightArm.visible = true; m.leftArm.visible = true; }
            case LEGS -> { m.body.visible = true; m.rightLeg.visible = true; m.leftLeg.visible = true; }
            default -> { m.rightLeg.visible = true; m.leftLeg.visible = true; }
        }
    }

    private static ResourceLocation texture(EquipmentSlot slot, String style, Rarity rank) {
        String part = switch (slot) {
            case HEAD -> "head";
            case LEGS -> "legs";
            case FEET -> "feet";
            default -> "chest";
        };
        return TEXTURES.computeIfAbsent(part + "/" + style + "/" + rank.id(),
                k -> RelicForge.id("textures/models/armor/artifact_" + part + "_" + style + "_glow_" + rank.id() + ".png"));
    }
}
