package com.jams.relicforge.archivist.writing;

import com.jams.relicforge.core.archivist.writing.WritingDraft;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Original Ink (writes a relic) and Vellum (writes an artifact), the Archivist's blighted parts (the finale, section 8).
 * Use one to open the writing; a piece is written, and one is spent, only when the server takes the finished draft
 * ({@link WritingService}).
 */
public class WritingMaterialItem extends Item {
    private final WritingDraft.Kind kind;

    public WritingMaterialItem(WritingDraft.Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public WritingDraft.Kind kind() {
        return kind;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) WritingService.open(sp, kind);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String key = kind == WritingDraft.Kind.RELIC ? "tooltip.relicforge.original_ink" : "tooltip.relicforge.vellum";
        com.jams.relicforge.item.RelicItem.wrap(tooltip, Component.translatable(key).getString(), "", ChatFormatting.DARK_AQUA);
        com.jams.relicforge.item.RelicItem.wrap(tooltip, Component.translatable("tooltip.relicforge.writing_rules").getString(), "",
                ChatFormatting.GRAY);
    }
}
