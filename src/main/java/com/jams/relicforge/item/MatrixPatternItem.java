package com.jams.relicforge.item;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.workshop.Matrix;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Relic forging rework (Jams's R3 change): a matrix pattern found in the wild like a blueprint (chests, smiths). Used on
 * a Pattern Bench it is taught to the bench, which presses that lean's matrix from then on; the pattern is spent.
 */
public class MatrixPatternItem extends Item {
    public MatrixPatternItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(String lean) {
        ItemStack s = new ItemStack(ModItems.MATRIX_PATTERN.get());
        s.getOrCreateTag().putString(MatrixItem.LEAN, lean);
        return s;
    }

    /** A random lean's pattern (never a blank: that needs none). */
    public static ItemStack draw(SeededRandom rng) {
        return create(Matrix.LEANS.get(rng.nextInt(Matrix.LEANS.size())));
    }

    /** The pattern's lean, or null if this isn't one (or it's unreadable). */
    @Nullable
    public static String lean(ItemStack stack) {
        if (!(stack.getItem() instanceof MatrixPatternItem) || stack.getTag() == null) return null;
        String l = stack.getTag().getString(MatrixItem.LEAN);
        return Matrix.LEANS.contains(l) ? l : null;
    }

    @Override
    public Component getName(ItemStack stack) {
        String l = lean(stack);
        if (l == null) return super.getName(stack);
        return Component.translatable("item.relicforge.matrix_pattern.of", Component.translatable("workshop.relicforge.family." + l));
    }
}
