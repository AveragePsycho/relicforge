package com.jams.relicforge.client.armor;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactArmorItem;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.client.workshop.ComposedModels;
import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.FittingShape;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.Workmanship;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Assemblies step 3c: worn artifact armour shows the fittings it's made of. Each fitting (padding, straps, gem, inlay)
 * is painted on the armour's shell (textures/models/armor/fitting/, tools/gen_fitting_armor.py), which every worn style
 * keeps with vanilla's UVs, and drawn over the piece with the style's own model in the fitting's material colour. A
 * piece never put on the Assembly Bench shows only what its style paints.
 */
public class FittingArmorLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final List<FittingSlot> SHOWN = List.of(FittingSlot.PADDING, FittingSlot.STRAPS, FittingSlot.INLAY, FittingSlot.GEM);
    private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();

    public FittingArmorLayer(RenderLayerParent<T, M> parent) {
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
            Workmanship wm = ArtifactNbt.workmanship(stack);
            if (wm == null || wm.fittings().isEmpty()) continue;
            String style = ArtifactArmorModels.style(ArtifactArmorItem.armorClass(stack));
            HumanoidModel<LivingEntity> model = ArtifactArmorModels.model(style, slot);
            if (model == null) continue;
            parent.copyPropertiesTo(model);
            show(model, slot);
            for (FittingSlot fs : SHOWN) {
                Fitting f = wm.fitting(fs);
                if (f == null) continue;
                FittingShape.Shape shape = FittingShape.get(fs, f.shape());
                if (shape == null) continue;
                int c = ComposedModels.material(f.material(), fs);
                float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
                model.renderToBuffer(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(texture(slot, style, fs, shape.id()))),
                        light, OverlayTexture.NO_OVERLAY, r, g, b, 1F);
            }
        }
    }

    private static void show(HumanoidModel<?> m, EquipmentSlot slot) {
        m.setAllVisible(false);
        switch (slot) {
            case HEAD -> m.head.visible = true;
            case CHEST -> { m.body.visible = true; m.rightArm.visible = true; m.leftArm.visible = true; }
            case LEGS -> { m.body.visible = true; m.rightLeg.visible = true; m.leftLeg.visible = true; }
            default -> { m.rightLeg.visible = true; m.leftLeg.visible = true; }
        }
    }

    /** Whether a style's slot texture is 128 x 128 (tools/gen_armor_model.py): every chest but leather's. */
    static boolean big(String style, EquipmentSlot slot) {
        return slot == EquipmentSlot.CHEST && !"leather".equals(style);
    }

    private static ResourceLocation texture(EquipmentSlot slot, String style, FittingSlot fs, String shape) {
        String part = switch (slot) {
            case HEAD -> "head";
            case LEGS -> "legs";
            case FEET -> "feet";
            default -> "chest";
        };
        String name = part + "_" + fs.id() + "_" + shape + (big(style, slot) ? "_128" : "");
        return TEXTURES.computeIfAbsent(name, k -> RelicForge.id("textures/models/armor/fitting/" + k + ".png"));
    }
}
