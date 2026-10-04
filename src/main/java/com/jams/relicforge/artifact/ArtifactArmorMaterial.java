package com.jams.relicforge.artifact;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * The one armour material every artifact piece shares: its numbers all come from the genome
 * (ArtifactItem.modifiers), so this only names the armour layer textures
 * ({@code relicforge:textures/models/armor/artifact_layer_1.png}, greyscale, tinted per piece).
 */
public final class ArtifactArmorMaterial implements ArmorMaterial {
    public static final ArtifactArmorMaterial INSTANCE = new ArtifactArmorMaterial();

    private ArtifactArmorMaterial() {}

    @Override
    public int getDurabilityForType(ArmorItem.Type type) {
        return 500; // a placeholder: each stack reports its own (ArtifactItem.maxDamage)
    }

    @Override
    public int getDefenseForType(ArmorItem.Type type) {
        return 0;
    }

    @Override
    public int getEnchantmentValue() {
        return 12;
    }

    @Override
    public SoundEvent getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_IRON;
    }

    @Override
    public Ingredient getRepairIngredient() {
        return Ingredient.EMPTY;
    }

    @Override
    public String getName() {
        return "relicforge:artifact";
    }

    @Override
    public float getToughness() {
        return 0;
    }

    @Override
    public float getKnockbackResistance() {
        return 0;
    }
}
