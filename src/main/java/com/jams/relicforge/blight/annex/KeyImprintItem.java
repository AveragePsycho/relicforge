package com.jams.relicforge.blight.annex;

import com.jams.relicforge.core.blight.annex.KeyRisk;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * A key imprint (part 5, section 6; step 5): the Bargainer's top stock. Use it with a Breach Key in your other hand and
 * it presses a risk into the key ("add": one more, up to {@link KeyRisk#MAX}) or shuffles the ones it has ("reroll": as
 * many, rolled afresh). Its mode is in its tag ("Mode"); one without is an add.
 */
public class KeyImprintItem extends Item {
    public static final String MODE = "Mode", ADD = "add", REROLL = "reroll";

    public KeyImprintItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(String mode) {
        ItemStack s = new ItemStack(ModItems.KEY_IMPRINT.get());
        s.getOrCreateTag().putString(MODE, mode);
        return s;
    }

    public static boolean reroll(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && REROLL.equals(t.getString(MODE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        ItemStack key = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!key.is(ModItems.BREACH_KEY.get())) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("item.relicforge.key_imprint.no_key"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (key.getCount() > 1) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("item.relicforge.key_imprint.one_key"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        SeededRandom rng = new SeededRandom(level.getRandom().nextLong());
        Set<KeyRisk> risks = EnumSet.noneOf(KeyRisk.class);
        risks.addAll(BreachKeyItem.risks(key));
        Set<KeyRisk> after;
        if (reroll(stack)) after = KeyRisk.reroll(risks, rng);
        else {
            after = EnumSet.noneOf(KeyRisk.class);
            after.addAll(risks);
            if (!KeyRisk.add(after, rng)) {
                player.displayClientMessage(Component.translatable("item.relicforge.key_imprint.full", KeyRisk.MAX), true);
                return InteractionResultHolder.fail(stack);
            }
        }
        BreachKeyItem.risks(key, after);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        level.playSound(null, player.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 1f, 0.6f);
        level.playSound(null, player.blockPosition(), SoundEvents.SCULK_CLICKING, SoundSource.PLAYERS, 1f, 0.8f);
        player.displayClientMessage(Component.translatable("item.relicforge.key_imprint.done", String.format(java.util.Locale.ROOT, "%.2f", KeyRisk.pay(after))), true);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return reroll(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable(reroll(stack) ? "item.relicforge.key_imprint.reroll" : "item.relicforge.key_imprint.add").withStyle(ChatFormatting.GOLD));
        tip.add(Component.translatable("item.relicforge.key_imprint.desc").withStyle(ChatFormatting.GRAY));
    }
}
