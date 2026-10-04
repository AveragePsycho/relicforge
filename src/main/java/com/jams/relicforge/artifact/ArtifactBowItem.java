package com.jams.relicforge.artifact;

import com.google.common.collect.Multimap;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/** Artifact bows: a vanilla bow whose arrows hit as hard as the genome says. */
public class ArtifactBowItem extends BowItem implements ArtifactItem {
    public ArtifactBowItem(Properties properties) {
        super(properties);
    }

    @Override
    public ArtifactKind kind() {
        return ArtifactKind.BOW;
    }

    /** The bow being drawn is still its owner's use item when the arrow is made. */
    @Override
    public AbstractArrow customArrow(AbstractArrow arrow) {
        if (arrow.getOwner() instanceof LivingEntity owner && owner.getUseItem().getItem() == this) {
            ArtifactProfile p = ArtifactNbt.profile(owner.getUseItem());
            if (p != null && p.number("damage") > 0) arrow.setBaseDamage(arrow.getBaseDamage() * p.number("damage"));
        }
        return arrow;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        return ArtifactItem.modifiers(ArtifactKind.BOW, slot, stack);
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

    /** How far drawn, 0 to 1, for the model's pull frames (vanilla's bow, twenty ticks to full). */
    public static float pull(ItemStack stack, @Nullable LivingEntity entity) {
        if (entity == null || entity.getUseItem() != stack) return 0;
        return (stack.getUseDuration() - entity.getUseItemRemainingTicks()) / 20f;
    }
}
