package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.core.leaf.margin.Inkstone;
import com.jams.relicforge.core.stats.StatFormat;
import com.jams.relicforge.juice.JuiceItems;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * An Inkstone (New Leaf step 6): set in a Well on the Margin at a Ledger board, it gives what it holds while the Well is
 * lit. The stone itself is a string on the stack ({@link Inkstone#encode}); its bead takes its rank's colour.
 */
public class InkstoneItem extends Item {
    public static final String STONE = "Stone";

    public InkstoneItem(Properties p) {
        super(p);
    }

    public static ItemStack of(Inkstone stone) {
        ItemStack s = new ItemStack(ModItems.INKSTONE.get());
        s.getOrCreateTag().putString(STONE, stone.encode());
        return s;
    }

    @Nullable
    public static Inkstone stone(ItemStack stack) {
        return stack.getItem() instanceof InkstoneItem && stack.getTag() != null ? Inkstone.decode(stack.getTag().getString(STONE)) : null;
    }

    public static int tint(ItemStack stack, int layer) {
        Inkstone st = stone(stack);
        return layer != 1 ? -1 : st == null ? 0x8A8A8A : JuiceItems.color(st.rank());
    }

    @Override
    public Component getName(ItemStack stack) {
        Inkstone st = stone(stack);
        if (st == null) return super.getName(stack);
        return Component.translatable(st.nameKey()).withStyle(s -> s.withColor(JuiceItems.color(st.rank())));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        Inkstone st = stone(stack);
        if (st == null) return;
        tip.add(Component.translatable("inkstone.relicforge.rank", Component.translatable("rarity.relicforge." + st.rank().id())).withStyle(ChatFormatting.GRAY));
        lines(st, tip);
        tip.add(Component.translatable("inkstone.relicforge.how").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** What a stone does, line by line (the tooltip, and the Margin's panel). */
    static void lines(Inkstone st, List<Component> tip) {
        if (!st.plain()) {
            Object arg = st.arg().isEmpty() ? "" : st.is("forbidden_margin") ? Component.translatable("ascend.relicforge.node." + st.arg())
                    : Component.translatable("margin.relicforge.rubric." + st.arg());
            tip.add(Component.translatable(st.nameKey() + ".desc", arg).withStyle(ChatFormatting.GOLD));
        }
        st.mods().forEach((k, v) -> tip.add(Component.translatable("margin.relicforge.stat_line", StatFormat.amount(k, v),
                Component.translatable("stat.relicforge." + k)).withStyle(ChatFormatting.BLUE)));
    }
}
