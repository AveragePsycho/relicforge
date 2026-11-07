package com.jams.relicforge.item;

import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.FittingSlot;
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
 * rf753 (forging rework step 3): one fitting (a grip, a guard, padding, a gem...), made at its own station and joined to a
 * finished piece at the Fitter's Bench. It carries its {@link Fitting} as text. The relic thread's bezel, lens and coil
 * are fittings too ({@link FittingSlot#relic()}).
 */
public class FittingItem extends Item {
    public static final String TAG = "Fitting";

    public FittingItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(Fitting f) {
        ItemStack s = new ItemStack(ModItems.FITTING.get());
        s.getOrCreateTag().putString(TAG, f.encode());
        return s;
    }

    @Nullable
    public static Fitting read(ItemStack stack) {
        if (!(stack.getItem() instanceof FittingItem) || stack.getTag() == null) return null;
        return Fitting.decode(stack.getTag().getString(TAG));
    }

    /** A material's short name: "minecraft:oak_planks" reads "Oak", "minecraft:iron_ingot" "Iron". */
    public static Component material(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        for (String cut : new String[]{"_planks", "_log", "_wood", "_ingot", "_wool", "_block", "stripped_"}) path = path.replace(cut, "");
        StringBuilder b = new StringBuilder();
        for (String w : path.split("_")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        return Component.translatableWithFallback("fitting.relicforge.material." + path, b.toString());
    }

    public static Component describe(Fitting f) {
        return Component.translatable("item.relicforge.fitting.of", material(f.material()), Component.translatable("fitting.relicforge.slot." + f.slot().id()));
    }

    @Override
    public Component getName(ItemStack stack) {
        Fitting f = read(stack);
        return f == null ? super.getName(stack) : describe(f);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        Fitting f = read(stack);
        if (f == null) return;
        int pct = (int) Math.round(f.quality() * 100);
        ChatFormatting c = pct >= 82 ? ChatFormatting.GREEN : pct >= 42 ? ChatFormatting.YELLOW : ChatFormatting.RED;
        tooltip.add(Component.translatable("tooltip.relicforge.fitting.quality", pct + "%").withStyle(c));
        if (!f.element().isEmpty()) tooltip.add(Component.translatable("relicforge.element." + f.element()).withStyle(ChatFormatting.DARK_AQUA));
    }
}
