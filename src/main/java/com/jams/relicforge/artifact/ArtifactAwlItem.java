package com.jams.relicforge.artifact;

import com.google.common.collect.Multimap;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.rune.InscriptionService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/** Awls (rf90): an artifact tool that mines stone slowly and, used on a block face, opens its slate to carve runes into it (rune.InscriptionService). */
public class ArtifactAwlItem extends PickaxeItem implements ArtifactItem {
    private final ArtifactKind kind;

    public ArtifactAwlItem(ArtifactKind kind, Properties properties) {
        super(Tiers.IRON, 0, -2.8f, properties);
        this.kind = kind;
    }

    @Override
    public ArtifactKind kind() {
        return kind;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer() == null) return InteractionResult.PASS;
        if (ctx.getPlayer() instanceof ServerPlayer sp) InscriptionService.openSlate(sp, ctx.getClickedPos(), ctx.getClickedFace());
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        return ArtifactTools.speed(kind, stack, state);
    }

    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        return ArtifactTools.correct(kind, stack, state);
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
