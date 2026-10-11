package com.jams.relicforge.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.jams.relicforge.cast.ConjuredForms;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;

import java.util.UUID;

/**
 * Wielded forms: blade, greataxe, hammer, spear, chakram, shield, gauntlet, and since rf84 dagger,
 * greatsword, katana, rapier, scythe, mace, halberd, staff and claws. Weapon-like damage, speed and
 * reach per form; every hit also delivers the relic (see ConjuredForms.meleeHit). Right-click: the
 * chakram is thrown and flies back, the shield blocks, the staff looses a bolt, the claws pounce.
 */
public class ConjuredWeaponItem extends ConjuredItem {
    private static final UUID REACH_UUID = UUID.fromString("6f0c2b1e-3d0a-4c55-9d8e-5f1c0b7a2e61");

    public ConjuredWeaponItem(Properties properties, String form) {
        super(properties, form);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot != EquipmentSlot.MAINHAND) return super.getAttributeModifiers(slot, stack);
        ConjuredSpec spec = spec(stack);
        if (spec == null) return super.getAttributeModifiers(slot, stack);
        ImmutableMultimap.Builder<Attribute, AttributeModifier> b = ImmutableMultimap.builder();
        b.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Conjured weapon", spec.weaponDamage(),
                AttributeModifier.Operation.ADDITION));
        b.put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Conjured weapon", spec.attackSpeed() - 4.0,
                AttributeModifier.Operation.ADDITION));
        // Better Combat gives each moveset its own range; adding ours on top would double it.
        if (spec.reachBonus() > 0 && !com.jams.relicforge.compat.BetterCombatCompat.loaded()) {
            b.put(ForgeMod.ENTITY_REACH.get(), new AttributeModifier(REACH_UUID, "Conjured reach", spec.reachBonus(),
                    AttributeModifier.Operation.ADDITION));
        }
        return b.build();
    }

    /** Every melee hit delivers the relic on top of the weapon's own damage. */
    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        ServerPlayer p = user(attacker, stack);
        if (p != null) ConjuredForms.meleeHit(p, stack, target);
        return true;
    }

    /** Conjured weapons don't dig. */
    @Override
    public boolean canAttackBlock(BlockState state, Level level, net.minecraft.core.BlockPos pos, Player player) {
        return false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        switch (form()) {
            case "shield" -> {
                player.startUsingItem(hand);
                return InteractionResultHolder.consume(stack);
            }
            case "chakram" -> {
                if (!level.isClientSide()) {
                    ServerPlayer p = user(player, stack);
                    if (p == null) return InteractionResultHolder.fail(stack);
                    ConjuredForms.throwChakram(p, stack);
                }
                player.swing(hand);
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
            }
            case "staff", "claws" -> {
                if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.pass(stack);
                if (!level.isClientSide()) {
                    ServerPlayer p = user(player, stack);
                    if (p == null) return InteractionResultHolder.fail(stack);
                    if (form().equals("staff")) ConjuredForms.focus(p, stack);
                    else ConjuredForms.pounce(p, stack);
                }
                player.swing(hand);
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
            }
            default -> {
                return InteractionResultHolder.pass(stack);
            }
        }
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return form().equals("shield") ? UseAnim.BLOCK : UseAnim.NONE;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return form().equals("shield") ? 72000 : 0;
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction action) {
        if (form().equals("shield")) return ToolActions.DEFAULT_SHIELD_ACTIONS.contains(action);
        // The bladed swingers sweep like a sword without Better Combat (as ArtifactKind.sweeps does), unless the
        // weapon's trick is a cleave (a data form like the nodachi): that already cuts the arc, so no second sweep.
        if (action != ToolActions.SWORD_SWEEP) return false;
        ConjuredSpec spec = ConjuredItem.spec(stack);
        if (spec != null && spec.trick().equals("cleave")) return false;
        return switch (form()) {
            case "blade", "greatsword", "katana", "scythe" -> true;
            default -> false;
        };
    }
}
