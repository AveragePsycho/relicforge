package com.jams.relicforge.artifact;

import com.google.common.collect.Multimap;
import com.jams.relicforge.core.artifact.ArmorClass;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * Artifact armour. Worn, each armour class renders as its own 3D model per slot
 * (client.armor.ArtifactArmorModels: a hood and robe, a jerkin, mail and tabard, lamellar, a knight's
 * harness, horned heavy plate), its greyscale texture
 * tinted by its material (dyeable-leather style, so the armour layer takes
 * {@link #getColor}; a dye still overrides it), with an untinted overlay of trim in its rank's colour.
 */
public class ArtifactArmorItem extends ArmorItem implements DyeableLeatherItem, ArtifactItem {
    private final ArtifactKind kind;

    public ArtifactArmorItem(ArtifactKind kind, Type type, Properties properties) {
        super(ArtifactArmorMaterial.INSTANCE, type, properties);
        this.kind = kind;
    }

    @Override
    public ArtifactKind kind() {
        return kind;
    }

    @Override
    public int getColor(ItemStack stack) {
        return hasCustomColor(stack) ? DyeableLeatherItem.super.getColor(stack) : ArtifactColors.material(stack);
    }

    /** The base texture for the slot, or (type "overlay") the rank's trim drawn over it. */
    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        String part = switch (slot) {
            case HEAD -> "head";
            case LEGS -> "legs";
            case FEET -> "feet";
            default -> "chest";
        };
        // Each armour class wears its own model (client.armor.ArtifactArmorModels), with its own textures.
        ArmorClass cls = armorClass(stack);
        String path = "relicforge:textures/models/armor/artifact_" + part + "_" + (cls == null ? "plate" : cls.id());
        if ("overlay".equals(type)) {
            String rank = ArtifactNbt.fromStack(stack).map(g -> g.rarity().id()).orElse("common");
            return path + "_overlay_" + rank + ".png";
        }
        return path + ".png";
    }

    /** The piece's armour class, or null (unmade, or a base a pack left unclassed). */
    @Nullable
    public static ArmorClass armorClass(ItemStack stack) {
        ArtifactProfile p = ArtifactNbt.profile(stack);
        return p == null ? null : p.armorClass();
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(com.jams.relicforge.client.armor.ArtifactArmorModels.EXTENSIONS);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        return ArtifactItem.modifiers(kind, slot, stack);
    }

    @Override
    public Component getName(ItemStack stack) {
        Component n = ArtifactItem.name(stack);
        return n != null ? n : super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ArtifactTooltip.append(stack, tooltip, flag);
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        return ArtifactItem.maxDamage(stack, super.getMaxDamage(stack));
    }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
        return ArtifactItem.repairsWith(stack, repair);
    }
}
