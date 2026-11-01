package com.jams.relicforge.artifact;

import com.google.common.collect.Multimap;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.BodyRunes;
import com.jams.relicforge.rune.BodySlates;
import com.jams.relicforge.rune.InscriptionService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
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

/**
 * Awls (rf90): an artifact tool that mines stone slowly and, used on a block face, opens its slate to carve runes into it
 * (rune.InscriptionService). Used in the air with armour in the off hand it carves the armour; used on a creature it cuts
 * flesh; a Sanguine awl in the off hand, used while sneaking, cuts your own (rune.BodySlates).
 */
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
        if (ctx.getPlayer() instanceof ServerPlayer sp) {
            // Sneaking beside one of your grooves carries it on (Runeworks); otherwise the slate opens.
            if (!(sp.isShiftKeyDown() && InscriptionService.extendGroove(sp, ctx.getClickedPos(), ctx.getClickedFace()))) {
                InscriptionService.openSlate(sp, ctx.getClickedPos(), ctx.getClickedFace());
            }
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand == InteractionHand.OFF_HAND) {
            // Your own flesh: a Sanguine awl in the off hand, sneaking. The main hand's sneak is left to dowsing.
            Awl awl = InscriptionService.awlOf(stack);
            if (!player.isShiftKeyDown() || awl == null || !BodyRunes.cutsFlesh(awl)) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer sp && !BodySlates.openOwnFlesh(sp)) return InteractionResultHolder.pass(stack);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (!(player.getOffhandItem().getItem() instanceof net.minecraft.world.item.ArmorItem)) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer sp && !BodySlates.openFromAir(sp)) return InteractionResultHolder.pass(stack);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) return BodySlates.openFlesh(sp, target) ? InteractionResult.SUCCESS : InteractionResult.PASS;
        // The client can only guess whose flesh may be cut: animals and thralls.
        return target instanceof net.minecraft.world.entity.animal.Animal || target instanceof com.jams.relicforge.entity.Facsimile
                ? InteractionResult.SUCCESS : InteractionResult.PASS;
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
