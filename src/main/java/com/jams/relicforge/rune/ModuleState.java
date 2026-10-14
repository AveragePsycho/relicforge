package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What a module's keystone holds as it works (Runeworks): the items waiting to be worked, the items worked and
 * waiting to go out, a Kiln's banked heat, and the part of an item it's partway through. Saved with the keystone's
 * inscription; its shape and status are worked out again as it runs.
 */
public final class ModuleState {
    public final List<ItemStack> in = new ArrayList<>(), out = new ArrayList<>();
    public int heat;
    public double progress;

    /** Its shape as last looked over (null until it has been), and how many cycles since. */
    Shapes.Shape shape;
    int sinceShaped;
    /** What it's doing or why it isn't, a lang key under works.relicforge.status or .problem. */
    String status = "works.relicforge.status.idle";
    /** Items worked in the last minute, a cycle apart (for the panel's rate). */
    final int[] worked = new int[60];
    int cycle;

    public static int count(List<ItemStack> stacks) {
        int n = 0;
        for (ItemStack s : stacks) n += s.getCount();
        return n;
    }

    public int roomIn() {
        return Math.max(0, WorksRules.BUFFER - count(in));
    }

    public int roomOut() {
        return Math.max(0, WorksRules.BUFFER - count(out));
    }

    /** {@code stack} added to {@code into}, merged where it stacks; the buffer limit is the caller's to keep. */
    public static void add(List<ItemStack> into, ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemStack left = stack.copy();
        for (ItemStack s : into) {
            if (!ItemStack.isSameItemSameTags(s, left)) continue;
            int move = Math.min(left.getCount(), s.getMaxStackSize() - s.getCount());
            s.grow(move);
            left.shrink(move);
            if (left.isEmpty()) return;
        }
        into.add(left);
    }

    /** One item off the front of {@code from}, or empty. */
    public static ItemStack takeOne(List<ItemStack> from) {
        while (!from.isEmpty() && from.get(0).isEmpty()) from.remove(0);
        if (from.isEmpty()) return ItemStack.EMPTY;
        ItemStack one = from.get(0).split(1);
        if (from.get(0).isEmpty()) from.remove(0);
        return one;
    }

    public boolean isEmpty() {
        return in.isEmpty() && out.isEmpty() && heat == 0;
    }

    /** Everything it holds, for dropping when it's broken or scraped. */
    public List<ItemStack> spill() {
        List<ItemStack> all = new ArrayList<>(in);
        all.addAll(out);
        in.clear();
        out.clear();
        return all;
    }

    /** Items worked a minute, from the last 60 cycles. */
    public int perMinute() {
        int n = 0;
        for (int w : worked) n += w;
        return n;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.put("In", list(in));
        t.put("Out", list(out));
        if (heat != 0) t.putInt("Heat", heat);
        if (progress != 0) t.putDouble("Progress", progress);
        return t;
    }

    public static ModuleState load(CompoundTag t) {
        ModuleState m = new ModuleState();
        read(t.getList("In", Tag.TAG_COMPOUND), m.in);
        read(t.getList("Out", Tag.TAG_COMPOUND), m.out);
        m.heat = t.getInt("Heat");
        m.progress = t.getDouble("Progress");
        return m;
    }

    private static ListTag list(List<ItemStack> stacks) {
        ListTag l = new ListTag();
        for (ItemStack s : stacks) if (!s.isEmpty()) l.add(s.save(new CompoundTag()));
        return l;
    }

    private static void read(ListTag l, List<ItemStack> into) {
        for (Tag e : l) {
            ItemStack s = ItemStack.of((CompoundTag) e);
            if (!s.isEmpty()) into.add(s);
        }
    }
}
