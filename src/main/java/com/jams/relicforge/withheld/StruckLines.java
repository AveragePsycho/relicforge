package com.jams.relicforge.withheld;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.WithheldRules;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Struck lines (Withheld Index, Q3 A): a withheld entry kept on a relic's stack, off the relic itself. It shows as a black
 * bar the length of its name and does nothing: the relic casts, fuses and ranks as if it weren't there. When its suite is
 * filed the line goes back on the next time its owner carries it, with a soft click and a page turning.
 */
public final class StruckLines {
    private StruckLines() {}

    /** The stack tag holding a relic's struck lines. */
    public static final String TAG = "RelicforgeStruck";
    /** Ticks between looks through a player's things for lines to put back. */
    static final int EVERY = 100;

    /** A stack's struck lines (none for a stack that has none). */
    public static List<WithheldRules.Struck> of(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG, Tag.TAG_LIST)) return List.of();
        List<WithheldRules.Struck> out = new ArrayList<>();
        for (Tag x : tag.getList(TAG, Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            Suite s = Suite.byId(t.getString("Suite"));
            if (s == null) continue;
            WithheldRules.Slot slot = t.getString("Slot").equals("motif") ? WithheldRules.Slot.MOTIF : WithheldRules.Slot.PAYLOAD;
            out.add(new WithheldRules.Struck(s, slot, t.getString("Entry")));
        }
        return out;
    }

    /**
     * A relic's struck lines in its tooltip: black bars, each as long as its entry's name, so the same line matches on
     * every relic that carries it. Nothing says what they are.
     */
    public static void tooltip(ItemStack stack, java.util.List<net.minecraft.network.chat.Component> tooltip) {
        for (WithheldRules.Struck s : of(stack))
            tooltip.add(net.minecraft.network.chat.Component.literal("  " + "\u2588".repeat(WithheldRules.barLength(s.entry())))
                    .withStyle(net.minecraft.ChatFormatting.BLACK));
    }

    /** Adds a struck line to a relic stack. */
    public static void add(ItemStack stack, WithheldRules.Struck s) {
        ListTag list = stack.getOrCreateTag().getList(TAG, Tag.TAG_COMPOUND);
        CompoundTag t = new CompoundTag();
        t.putString("Suite", s.suite().id);
        t.putString("Slot", s.slot() == WithheldRules.Slot.MOTIF ? "motif" : "payload");
        t.putString("Entry", s.entry());
        list.add(t);
        stack.getOrCreateTag().put(TAG, list);
    }

    /**
     * {@code stack}'s lines of filed suites put back on its relic. Returns whether anything changed. Lines whose entry
     * is no longer in the pool (a datapack took it out) are dropped quietly.
     */
    public static boolean restore(ItemStack stack, Set<Suite> filed) {
        List<WithheldRules.Struck> lines = of(stack);
        if (lines.isEmpty()) return false;
        Optional<RelicGenome> read = RelicNbt.fromStack(stack);
        if (read.isEmpty()) return false;
        RelicGenome g = read.get();
        List<WithheldRules.Struck> keep = new ArrayList<>();
        boolean changed = false;
        for (WithheldRules.Struck s : lines) {
            if (!filed.contains(s.suite())) {
                keep.add(s);
                continue;
            }
            var axis = s.slot() == WithheldRules.Slot.MOTIF ? com.jams.relicforge.core.axis.AxisType.MOTIF : com.jams.relicforge.core.axis.AxisType.PAYLOAD;
            if (RelicContent.pool().get(axis, s.entry()).isPresent()) g = WithheldRules.restore(g, s.slot(), s.entry());
            changed = true;
        }
        if (!changed) return false;
        stack.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(g));
        if (keep.isEmpty()) stack.removeTagKey(TAG);
        else {
            stack.removeTagKey(TAG);
            for (WithheldRules.Struck s : keep) add(stack, s);
        }
        return true;
    }

    /** Puts back every filed struck line on what {@code p} carries: their inventory and the relics set in their core. */
    public static void merge(ServerPlayer p) {
        Set<Suite> filed = Withheld.filedSet(p.server);
        if (filed.isEmpty()) return;
        boolean any = false;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && restore(st, filed)) any = true;
        }
        var core = com.jams.relicforge.spatial.SpatialCore.get(p);
        if (core.isPresent()) {
            for (int i = 0; i < com.jams.relicforge.spatial.SpatialCore.SLOTS; i++) {
                ItemStack st = core.get().getSlot(i);
                if (st == null || st.isEmpty() || of(st).isEmpty()) continue;
                ItemStack copy = st.copy();
                if (restore(copy, filed)) {
                    core.get().setSlot(i, copy);
                    any = true;
                }
            }
        }
        if (any) {
            p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7f, 0.8f);
            p.playNotifySound(com.jams.relicforge.secret.BuildingSounds.LATCH, SoundSource.PLAYERS, 0.4f, 1.3f);
            p.inventoryMenu.broadcastChanges();
        }
    }
}
