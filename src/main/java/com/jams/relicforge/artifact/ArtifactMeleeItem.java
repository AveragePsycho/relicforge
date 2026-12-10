package com.jams.relicforge.artifact;

import com.google.common.collect.Multimap;
import com.jams.relicforge.core.artifact.ArtifactKind;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Blades, hammers, spears and the Better Combat archetypes (daggers to claws): sword-like weapons
 * whose numbers come from the genome. Only the bladed swingers sweep ({@link ArtifactKind#sweeps}).
 */
public class ArtifactMeleeItem extends SwordItem implements ArtifactItem {
    private final ArtifactKind kind;

    public ArtifactMeleeItem(ArtifactKind kind, Properties properties) {
        super(Tiers.IRON, 0, -2.4f, properties);
        this.kind = kind;
    }

    @Override
    public ArtifactKind kind() {
        return kind;
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction action) {
        if (action == ToolActions.SWORD_SWEEP && !kind.sweeps()) return false;
        return super.canPerformAction(stack, action);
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

    /** Assemblies step 6: a rig's charge coming back isn't a new item (only a different piece is). */
    @Override
    public boolean shouldCauseReequipAnimation(net.minecraft.world.item.ItemStack oldStack, net.minecraft.world.item.ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem()
                || !com.jams.relicforge.workshop.RigStacks.samePiece(oldStack, newStack);
    }
}
