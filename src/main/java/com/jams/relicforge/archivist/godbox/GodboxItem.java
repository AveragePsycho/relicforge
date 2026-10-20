package com.jams.relicforge.archivist.godbox;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.core.archivist.Stage;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The Godbox (design section 7): single use, for the whole world. Opened in the overworld once the Archivist is
 * beaten (it asks twice), it plays the fight's damage journal back ({@link Rewinding}): the craters fill, the bleeds
 * and stations and cracks go, the sky closes, and the Archivist is cured. Builds made during the fight stay. Once
 * used it stays as an empty box that ticks, gently.
 */
public class GodboxItem extends Item {
    /** In the stack's tag: when it last asked (game time), and whether it has been opened. */
    static final String ASKED = "Asked", USED = "Used";
    /** How long the second use has, after the first asks. */
    static final long CONFIRM = 200;

    public GodboxItem(Properties properties) {
        super(properties);
    }

    public static boolean used(ItemStack stack) {
        return stack.hasTag() && stack.getTag().getBoolean(USED);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp) || sp.getServer() == null) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        GodboxState gs = GodboxState.of(sp.getServer());
        Stage stage = ArchivistState.of(sp.getServer()).stage();
        if (used(stack) || gs.used || stage == Stage.CURED) {
            stack.getOrCreateTag().putBoolean(USED, true);
            sp.displayClientMessage(Component.translatable("item.relicforge.godbox.empty"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (level.dimension() != Level.OVERWORLD) {
            sp.displayClientMessage(Component.translatable("item.relicforge.godbox.overworld"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (stage != Stage.AFTERMATH) {
            sp.displayClientMessage(Component.translatable(stage.fighting() ? "item.relicforge.godbox.fighting" : "item.relicforge.godbox.shut"), true);
            return InteractionResultHolder.fail(stack);
        }
        long now = level.getGameTime(), asked = stack.getOrCreateTag().getLong(ASKED);
        if (asked <= 0 || now - asked > CONFIRM) {
            stack.getOrCreateTag().putLong(ASKED, now);
            sp.displayClientMessage(Component.translatable("item.relicforge.godbox.ask").withStyle(ChatFormatting.GOLD), false);
            level.playSound(null, sp.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1, 0.5f);
            return InteractionResultHolder.consume(stack);
        }
        stack.getOrCreateTag().remove(ASKED);
        stack.getOrCreateTag().putBoolean(USED, true);
        Rewinding.start(sp.getServer(), sp.getGameProfile().getName());
        com.jams.relicforge.advancement.CodeAdvancements.award(sp, "beyond/godbox");
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return !used(stack);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        // once used, an empty box that ticks, gently
        if (level.isClientSide && used(stack) && level.getRandom().nextInt(120) == 0 && holder instanceof Player p) {
            level.playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.12f, 1.8f, false);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        if (used(stack)) {
            lines.add(Component.translatable("item.relicforge.godbox.used_lore").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        lines.add(Component.translatable("item.relicforge.godbox.lore").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("item.relicforge.godbox.lore2").withStyle(ChatFormatting.GRAY));
    }
}
