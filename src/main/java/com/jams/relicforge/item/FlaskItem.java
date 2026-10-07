package com.jams.relicforge.item;

import com.jams.relicforge.alchemy.AlchemyService;
import com.jams.relicforge.alchemy.BrewNbt;
import com.jams.relicforge.alchemy.BrewText;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.entity.ThrownFlask;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A flask of a brew (rf108), its {@link Brew} in NBT ({@link BrewNbt}). What using it does depends on its form: a
 * draught is drunk, a splash flask thrown, an oil wiped onto the melee weapon in the other hand.
 */
public class FlaskItem extends Item {
    public FlaskItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(Brew brew, long gameTime) {
        ItemStack stack = new ItemStack(com.jams.relicforge.registry.ModItems.FLASK.get());
        BrewNbt.put(stack, brew, gameTime);
        return stack;
    }

    @Override
    public Component getName(ItemStack stack) {
        return BrewNbt.fromStack(stack).<Component>map(BrewText::name).orElseGet(() -> super.getName(stack));
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return form(stack) == Form.DRAUGHT ? UseAnim.DRINK : UseAnim.NONE;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return form(stack) == Form.DRAUGHT ? 32 : 0;
    }

    static Form form(ItemStack stack) {
        return BrewNbt.fromStack(stack).map(Brew::form).orElse(Form.DRAUGHT);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Brew brew = BrewNbt.fromStack(stack).orElse(null);
        if (brew == null) return InteractionResultHolder.fail(stack);
        switch (brew.form()) {
            case DRAUGHT -> {
                return ItemUtils.startUsingInstantly(level, player, hand);
            }
            case SPLASH -> {
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SPLASH_POTION_THROW, SoundSource.PLAYERS,
                        0.5f, 0.4f / (level.getRandom().nextFloat() * 0.4f + 0.8f));
                if (!level.isClientSide()) {
                    ThrownFlask thrown = new ThrownFlask(level, player);
                    thrown.setItem(stack.copyWithCount(1));
                    thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), -20f, 0.6f, 1f);
                    level.addFreshEntity(thrown);
                }
                if (!player.getAbilities().instabuild) stack.shrink(1);
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
            }
            case OIL -> {
                ItemStack weapon = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
                if (!isWeapon(weapon)) {
                    if (!level.isClientSide()) {
                        player.displayClientMessage(Component.translatable("message.relicforge.alchemy.oil_needs_weapon").withStyle(ChatFormatting.GRAY), true);
                    }
                    return InteractionResultHolder.fail(stack);
                }
                if (!level.isClientSide()) AlchemyService.coat(player, weapon, brew);
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                    giveBottle(player);
                }
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
            }
        }
        return InteractionResultHolder.pass(stack);
    }

    /** Anything that hits harder than a bare hand in the main hand. */
    public static boolean isWeapon(ItemStack stack) {
        return !stack.isEmpty() && stack.getAttributeModifiers(EquipmentSlot.MAINHAND).containsKey(Attributes.ATTACK_DAMAGE);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        Brew brew = BrewNbt.fromStack(stack).orElse(null);
        if (brew != null && !level.isClientSide()) {
            AlchemyService.drink(entity, brew, brew.freshness(BrewNbt.daysOld(stack, level.getGameTime())));
            if (entity instanceof ServerPlayer p) com.jams.relicforge.alchemy.AlchemyEvents.discovered(p, brew);
        }
        if (entity instanceof Player p && p.getAbilities().instabuild) return stack;
        stack.shrink(1);
        if (stack.isEmpty()) return new ItemStack(Items.GLASS_BOTTLE);
        if (entity instanceof Player p) giveBottle(p);
        return stack;
    }

    private static void giveBottle(Player p) {
        if (!p.getInventory().add(new ItemStack(Items.GLASS_BOTTLE))) p.drop(new ItemStack(Items.GLASS_BOTTLE), false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        BrewNbt.fromStack(stack).ifPresentOrElse(b -> {
                    tooltip.addAll(com.jams.relicforge.alchemy.Seals.lines(stack, b.form()));
                    int doses = com.jams.relicforge.alchemy.Doses.left(stack);
                    if (doses > 0) tooltip.add(Component.translatable("tooltip.relicforge.doses", doses,
                            com.jams.relicforge.core.alchemy.Brewing.DOSES[b.rarity().ordinal()]).withStyle(ChatFormatting.AQUA));
                    tooltip.addAll(BrewText.lines(b, b.freshness(level == null ? 0 : BrewNbt.daysOld(stack, level.getGameTime()))));
                },
                () -> tooltip.add(Component.translatable("item.relicforge.flask.empty").withStyle(ChatFormatting.GRAY)));
    }
}
