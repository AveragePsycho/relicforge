package com.jams.relicforge.item;

import com.jams.relicforge.core.assembly.Makes;
import com.jams.relicforge.core.assembly.PartKind;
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
 * Assemblies step 2: a component mold, pressed at the Pattern Bench and set on a Casting Table like an Ingot Mold: each
 * pour casts one component (a chamber, barrel, lock, muzzle, tank or reservoir) of the kiln's bottom metal, or sixteen
 * cast shot an ingot. Fired clay: it is never used up. Its grade (the Pattern Bench's level when pressed) sets how many
 * rune grooves its castings have.
 */
public class PartMoldItem extends Item {
    public static final String TAG = "PartMold", GRADE = "Grade";
    /** The shot mold's make. */
    public static final String SHOT = "shot";

    public PartMoldItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(String make, int grade) {
        ItemStack s = new ItemStack(ModItems.PART_MOLD.get());
        s.getOrCreateTag().putString(TAG, make);
        s.getOrCreateTag().putInt(GRADE, Math.max(0, Math.min(2, grade)));
        return s;
    }

    /** The make the mold casts ({@link Makes} part, or {@link #SHOT}), or null. */
    @Nullable
    public static String make(ItemStack s) {
        if (!(s.getItem() instanceof PartMoldItem) || s.getTag() == null) return null;
        String m = s.getTag().getString(TAG);
        return m.isEmpty() ? null : m;
    }

    public static int grade(ItemStack s) {
        return s.getTag() == null ? 0 : s.getTag().getInt(GRADE);
    }

    @Override
    public Component getName(ItemStack stack) {
        String m = make(stack);
        if (SHOT.equals(m)) return Component.translatable("item.relicforge.part_mold.shot");
        Makes mk = Makes.decode(m);
        if (mk == null || !mk.isPart()) return super.getName(stack);
        return Component.translatable("item.relicforge.part_mold.of",
                Component.translatable("assembly.relicforge.variant." + mk.what() + "." + mk.shape()));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        Makes mk = Makes.decode(make(stack));
        if (mk != null && mk.isPart()) tooltip.add(Component.translatable("tooltip.relicforge.component.mount." + mk.mount().id()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.relicforge.part_mold.grade." + grade(stack)).withStyle(ChatFormatting.DARK_GRAY));
    }

    /** Whether a part kind is cast (a mold for it is pressed at the Pattern Bench) rather than turned, sewn or drawn. */
    public static boolean cast(PartKind k) {
        return switch (k) {
            case CHAMBER, BARREL, LOCK, MUZZLE, TANK, RESERVOIR -> true;
            default -> false;
        };
    }
}
