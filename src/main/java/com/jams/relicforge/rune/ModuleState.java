package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What a module's keystone holds as it works (Runeworks): the items waiting to be worked, the items worked and
 * waiting to go out, a Kiln's banked heat, the part of an item it's partway through, its fluids, a Cauldron's
 * purifier and pot, and the wear steam has done it. Saved with the keystone's
 * inscription; its shape and status are worked out again as it runs.
 */
public final class ModuleState {
    public final List<ItemStack> in = new ArrayList<>(), out = new ArrayList<>();
    public int heat;
    public double progress;
    /** Step 3: the fluid that came in (a Cistern's store), and the fluid it made, waiting to go out. */
    public FluidStack tank = FluidStack.EMPTY, made = FluidStack.EMPTY;
    /** A Cauldron's: grit its purifier will still purify, and the reagents steeping toward a brew. */
    public int charges;
    public final List<ItemStack> pot = new ArrayList<>();
    /** Whether it was warm enough last cycle (a Cauldron's or Still's heat, its Kiln neighbour's included), for the slate. */
    boolean warm;
    /** Cycles of steam its keystone has stood (it cracks at WorksRules.CRACK_CYCLES). */
    public int wear;
    /** A Bore's: how many layers under its hole it has cleared (step 5). */
    public int depth;
    /** Which hole {@link #depth} counts down from (its first cell and width packed), so a rebuilt Bore starts again at the top. */
    public long boreAt;

    /** A grand work's (rf401): woken by its charge (it stays awake while it's carved), and a Gatehouse left open. */
    public boolean awake, gateOpen;

    /** Its shape as last looked over (null until it has been), and how many cycles since. A module still waiting on its writ
     * shows the "writ" problem here, its frame's own shape kept in {@link #formed}. */
    Shapes.Shape shape;
    /** Its frame's shape as last looked over, writ or no writ (null until it has been). */
    Shapes.Shape formed;
    /** Its writ as last read (null when it needs none). */
    com.jams.relicforge.core.rune.works.Writs.Reading reading;
    /** Its writ-language writ as last read (null when it has none), and its last cycle as the quill read it (not saved). */
    com.jams.relicforge.core.rune.works.WritGrid grid;
    com.jams.relicforge.core.rune.works.Quill.Trace trace = com.jams.relicforge.core.rune.works.Quill.Trace.NONE;
    /** A grand work's: each of its other folios as last read, in its folios' order, and which folio of its data each is. */
    java.util.List<com.jams.relicforge.core.rune.works.Writs.Reading> folioReadings = java.util.List.of();
    int[] folioOf = new int[0];
    /** A grand work's writs bound to its crown (0 the crown, then 1 + each folio), in the order its bonds reach them. */
    java.util.List<Integer> bound = java.util.List.of();
    /** A grand work's waking rite under way (null when none; not saved: a restart starts it again). */
    GrandRite.State rite;
    int sinceShaped;
    /** What it's doing or why it isn't, a lang key under works.relicforge.status or .problem. */
    String status = "works.relicforge.status.idle";
    /** Items worked in the last minute, a cycle apart (for the panel's rate). */
    final int[] worked = new int[60];
    int cycle;
    /** What its Mana costs are multiplied by now, from its focus and neighbours (rf353, for hand etching; not saved). */
    double manaScale = 1;
    /** Where a Reaper's next look over its field starts (step 5; not saved). */
    int reapAt;
    /** Ports on it past its tier's cap, standing idle (rf391; not saved, counted each cycle). */
    int sparePorts;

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

    /** How many items like {@code like} (same item and tags) {@code stacks} hold. */
    public static int countSame(List<ItemStack> stacks, ItemStack like) {
        int n = 0;
        for (ItemStack s : stacks) if (ItemStack.isSameItemSameTags(s, like)) n += s.getCount();
        return n;
    }

    /** Takes up to {@code n} items like {@code like} out of {@code from}; returns how many it took. */
    public static int takeSame(List<ItemStack> from, ItemStack like, int n) {
        ItemStack proto = like.copy();
        int took = 0;
        for (int i = 0; i < from.size() && took < n; i++) {
            ItemStack s = from.get(i);
            if (!ItemStack.isSameItemSameTags(s, proto)) continue;
            int k = Math.min(n - took, s.getCount());
            s.shrink(k);
            took += k;
            if (s.isEmpty()) from.remove(i--);
        }
        return took;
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
        return in.isEmpty() && out.isEmpty() && pot.isEmpty() && heat == 0 && tank.isEmpty() && made.isEmpty() && charges == 0 && wear == 0 && depth == 0
                && !awake && !gateOpen;
    }

    /** Everything it holds, for dropping when it's broken or scraped. */
    public List<ItemStack> spill() {
        List<ItemStack> all = new ArrayList<>(in);
        all.addAll(out);
        all.addAll(pot);
        in.clear();
        out.clear();
        pot.clear();
        // Fluids have nowhere to go: they're lost.
        tank = FluidStack.EMPTY;
        made = FluidStack.EMPTY;
        charges = 0;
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
        if (!tank.isEmpty()) t.put("Tank", tank.writeToNBT(new CompoundTag()));
        if (!made.isEmpty()) t.put("Made", made.writeToNBT(new CompoundTag()));
        if (charges != 0) t.putInt("Charges", charges);
        if (!pot.isEmpty()) t.put("Pot", list(pot));
        if (wear != 0) t.putInt("Wear", wear);
        if (depth != 0) {
            t.putInt("Depth", depth);
            t.putLong("BoreAt", boreAt);
        }
        if (awake) t.putBoolean("Awake", true);
        if (gateOpen) t.putBoolean("GateOpen", true);
        return t;
    }

    public static ModuleState load(CompoundTag t) {
        ModuleState m = new ModuleState();
        read(t.getList("In", Tag.TAG_COMPOUND), m.in);
        read(t.getList("Out", Tag.TAG_COMPOUND), m.out);
        m.heat = t.getInt("Heat");
        m.progress = t.getDouble("Progress");
        m.tank = t.contains("Tank") ? FluidStack.loadFluidStackFromNBT(t.getCompound("Tank")) : FluidStack.EMPTY;
        m.made = t.contains("Made") ? FluidStack.loadFluidStackFromNBT(t.getCompound("Made")) : FluidStack.EMPTY;
        m.charges = t.getInt("Charges");
        read(t.getList("Pot", Tag.TAG_COMPOUND), m.pot);
        m.wear = t.getInt("Wear");
        m.depth = t.getInt("Depth");
        m.boreAt = t.getLong("BoreAt");
        m.awake = t.getBoolean("Awake");
        m.gateOpen = t.getBoolean("GateOpen");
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
