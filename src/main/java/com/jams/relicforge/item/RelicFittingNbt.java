package com.jams.relicforge.item;

import com.jams.relicforge.core.workshop.Fitting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Relic forging rework (R11 A): a finished relic's fittings (bezel, lens, coil), kept on its stack beside its genome as
 * {@code Fittings}, a list of {@link Fitting#encode} strings. The core reads them when it builds the relic's cast profile.
 */
public final class RelicFittingNbt {
    private RelicFittingNbt() {}

    public static final String TAG = "Fittings";

    public static List<Fitting> read(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t == null || !t.contains(TAG, Tag.TAG_LIST)) return List.of();
        List<Fitting> out = new ArrayList<>();
        ListTag l = t.getList(TAG, Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) {
            Fitting f = Fitting.decode(l.getString(i));
            if (f != null && f.slot().relic()) out.add(f);
        }
        return out;
    }

    public static void write(ItemStack stack, List<Fitting> fittings) {
        ListTag l = new ListTag();
        for (Fitting f : fittings) if (f.slot().relic()) l.add(StringTag.valueOf(f.encode()));
        if (l.isEmpty()) {
            if (stack.getTag() != null) stack.getTag().remove(TAG);
        } else {
            stack.getOrCreateTag().put(TAG, l);
        }
    }
}
