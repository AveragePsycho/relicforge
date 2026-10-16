package com.jams.relicforge.item;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.emblem.Purpose;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * An Emblem (Jams 2026-10-16): several relics of one purpose bound into one item that takes a single Spatial Core slot.
 * Its members live in its NBT ({@link EmblemNbt}) and are time-locked. Right-click binds it to the first free core slot,
 * as a relic does.
 */
public class EmblemItem extends Item {
    public EmblemItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!EmblemNbt.isEmblem(stack)) return InteractionResultHolder.pass(stack);
        if (level.isClientSide()) return InteractionResultHolder.success(stack);
        return SpatialCore.get(player).map(core -> {
            int slot = core.firstEmpty();
            if (slot < 0) {
                player.displayClientMessage(Component.translatable("message.relicforge.core_full").withStyle(ChatFormatting.RED), true);
                return InteractionResultHolder.fail(stack);
            }
            core.setSlot(slot, stack.copy());
            player.displayClientMessage(Component.translatable("message.relicforge.equipped", getName(stack), slot + 1), true);
            return InteractionResultHolder.consume(ItemStack.EMPTY);
        }).orElse(InteractionResultHolder.pass(stack));
    }

    @Override
    public Component getName(ItemStack stack) {
        return EmblemNbt.fromStack(stack)
                .map(c -> (Component) Component.translatable("item.relicforge.emblem.named", purposeName(c.purpose())))
                .orElseGet(() -> super.getName(stack));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }

    public static Component purposeName(String purpose) {
        int colour = RelicContent.purposes().get(purpose).map(Purpose::colour).orElse(0xC8A050);
        return Component.translatable("purpose.relicforge." + purpose).withStyle(s -> s.withColor(TextColor.fromRgb(colour)));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        EmblemNbt.fromStack(stack).ifPresent(c -> {
            lines.add(Component.translatable("tooltip.relicforge.emblem.purpose", purposeName(c.purpose())).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("tooltip.relicforge.emblem_blank.metal", EmblemBlankItem.metalName(EmblemNbt.metal(stack))).withStyle(ChatFormatting.DARK_GRAY));
            for (ItemStack m : c.members()) {
                RelicGenome g = RelicNbt.fromStack(m).orElse(null);
                if (g == null) continue;
                lines.add(Component.literal(" - ").withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.literal(g.name()).withStyle(RelicItem.color(g.rarity())))
                        .append(Component.literal(" (" + String.join("/", g.roles()) + ")").withStyle(ChatFormatting.DARK_GRAY)));
            }
            lines.add(Component.translatable("tooltip.relicforge.emblem.resonance",
                    String.format(Locale.ROOT, "%.1f", c.resonance() * 100), c.grade().name()).withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable("tooltip.relicforge.emblem.locked").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        });
    }
}
