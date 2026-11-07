package com.jams.relicforge.item;

import com.jams.relicforge.core.workshop.Matrix;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Relic forging rework: a relic's matrix, pressed at the Pattern Bench and set on a Casting Table like a mold. Shards or
 * relics melted in the kiln run into it as lumen; its lean steers the relic's delivery ({@link Matrix}). It lasts, and
 * cracks after {@link #CASTS} casts. A blank one needs no pattern.
 */
public class MatrixItem extends Item {
    public static final String LEAN = "Lean", CAST = "Casts";
    public static final int CASTS = 32;

    public MatrixItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(String lean) {
        ItemStack s = new ItemStack(ModItems.MATRIX.get());
        s.getOrCreateTag().putString(LEAN, Matrix.known(lean) ? lean : Matrix.BLANK);
        return s;
    }

    /** The matrix's lean ("blank" for none), or null if this isn't a matrix. */
    @Nullable
    public static String lean(ItemStack stack) {
        if (!(stack.getItem() instanceof MatrixItem)) return null;
        String l = stack.getTag() == null ? "" : stack.getTag().getString(LEAN);
        return Matrix.known(l) ? l : Matrix.BLANK;
    }

    /** Counts a cast; true when the matrix cracked and is spent. */
    public static boolean cast(ItemStack stack) {
        int n = stack.getOrCreateTag().getInt(CAST) + 1;
        stack.getOrCreateTag().putInt(CAST, n);
        return n >= CASTS;
    }

    @Override
    public Component getName(ItemStack stack) {
        String l = lean(stack);
        if (l == null || Matrix.BLANK.equals(l)) return Component.translatable("item.relicforge.matrix.blank");
        return Component.translatable("item.relicforge.matrix.of", Component.translatable("workshop.relicforge.family." + l));
    }
}
