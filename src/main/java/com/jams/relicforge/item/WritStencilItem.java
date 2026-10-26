package com.jams.relicforge.item;

import com.jams.relicforge.core.rune.works.WritStencil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Writ Stencil (design automation/writ-language): paper, charcoal and a shard. Held in the off hand on a writ-language
 * Writ page it stamps any glyph its holder has cut by hand for a charge of ink, and shows a guttering glyph's shape to
 * trace. A Common shard fills it again (rune.WritService).
 */
public class WritStencilItem extends Item {
    private static final String SPENT = "Spent";

    public WritStencilItem(Properties props) {
        super(props.stacksTo(1));
    }

    /** Charges of ink left (a new Stencil is full). */
    public static int ink(ItemStack s) {
        return s.getTag() == null ? WritStencil.INK : Math.max(0, WritStencil.INK - s.getTag().getInt(SPENT));
    }

    /** Spends one charge: false when it's dry. */
    public static boolean spend(ItemStack s) {
        if (ink(s) <= 0) return false;
        s.getOrCreateTag().putInt(SPENT, WritStencil.INK - ink(s) + 1);
        return true;
    }

    public static void fill(ItemStack s) {
        if (s.getTag() != null) s.getTag().remove(SPENT);
    }

    /** The Stencil in {@code p}'s off hand, or empty. */
    public static ItemStack held(Player p) {
        ItemStack s = p.getOffhandItem();
        return s.getItem() instanceof WritStencilItem ? s : ItemStack.EMPTY;
    }

    @Override
    public boolean isBarVisible(ItemStack s) {
        return ink(s) < WritStencil.INK;
    }

    @Override
    public int getBarWidth(ItemStack s) {
        return Math.round(13f * ink(s) / WritStencil.INK);
    }

    @Override
    public int getBarColor(ItemStack s) {
        return 0x3A3A44;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.relicforge.writ_stencil.ink", ink(stack), WritStencil.INK).withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("item.relicforge.writ_stencil.how").withStyle(ChatFormatting.DARK_GRAY));
    }
}
