package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.core.leaf.margin.MarginContent;
import com.jams.relicforge.core.leaf.margin.Quire;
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
import java.util.Locale;

/**
 * A Quire (New Leaf step 6c): stitched into a written Binding on the Margin at a Ledger board, it grafts its places on
 * beyond the Binding. The Quire itself is a string on the stack ({@link Quire#encode}); its wax takes its rank's colour.
 */
public class QuireItem extends Item {
    public static final String QUIRE = "Quire";

    public QuireItem(Properties p) {
        super(p);
    }

    public static ItemStack of(Quire quire) {
        ItemStack s = new ItemStack(ModItems.QUIRE.get());
        s.getOrCreateTag().putString(QUIRE, quire.encode());
        return s;
    }

    @Nullable
    public static Quire quire(ItemStack stack) {
        return stack.getItem() instanceof QuireItem && stack.getTag() != null ? Quire.decode(stack.getTag().getString(QUIRE)) : null;
    }

    public static int tint(ItemStack stack, int layer) {
        Quire q = quire(stack);
        return layer != 1 ? -1 : q == null ? 0x8A8A8A : JuiceItems.color(q.rank());
    }

    @Override
    public Component getName(ItemStack stack) {
        Quire q = quire(stack);
        if (q == null) return super.getName(stack);
        return Component.translatable(q.nameKey()).withStyle(s -> s.withColor(JuiceItems.color(q.rank())));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        Quire q = quire(stack);
        if (q == null) return;
        tip.add(Component.translatable("quire.relicforge.line", Component.translatable("quire.relicforge.family." + q.family()),
                Component.translatable("rarity.relicforge." + q.rank().id())).withStyle(ChatFormatting.GRAY));
        q.stroke().forEach((k, v) -> tip.add(Component.translatable("quire.relicforge.stroke_line", StatFormat.amount(k, v),
                Component.translatable("stat.relicforge." + k)).withStyle(ChatFormatting.BLUE)));
        for (String id : q.notables()) {
            tip.add(Component.translatable("quire.relicforge.notable." + id).withStyle(ChatFormatting.GOLD));
            MarginContent.Gloss g = q.notable(q.notables().indexOf(id));
            if (g == null) continue;
            if (g.when() != MarginContent.Cond.ALWAYS)
                tip.add(Component.literal("  ").append(Component.translatable("margin.relicforge.when." + g.when().name().toLowerCase(Locale.ROOT)))
                        .withStyle(ChatFormatting.DARK_AQUA));
            g.stats().forEach((k, v) -> tip.add(Component.literal("  ").append(Component.translatable("margin.relicforge.stat_line",
                    StatFormat.amount(k, v), Component.translatable("stat.relicforge." + k))).withStyle(ChatFormatting.BLUE)));
        }
        tip.add(Component.translatable("quire.relicforge.how").withStyle(ChatFormatting.DARK_GRAY));
    }
}
