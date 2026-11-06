package com.jams.relicforge.withheld.confiscation;

import com.jams.relicforge.core.withheld.ConfiscationRules;
import com.jams.relicforge.core.withheld.ConfiscationRules.Kind;
import com.jams.relicforge.core.withheld.ConfiscationRules.Lot;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** A Confiscation relic's Lost Property shelf, kept on its stack (client-safe: the tooltip reads it). */
public final class Shelf {
    private Shelf() {}

    public static final String TAG = "RelicShelf";

    public static List<Lot> read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG, Tag.TAG_LIST)) return List.of();
        List<Lot> out = new ArrayList<>();
        for (Tag x : tag.getList(TAG, Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            Kind k = Kind.byId(t.getString("Kind"));
            if (k != null) out.add(new Lot(k, t.getString("Effect"), t.getInt("Amp"), t.getString("From"), t.getLong("Auction")));
        }
        return out;
    }

    public static void write(ItemStack stack, List<Lot> shelf) {
        if (stack.isEmpty()) return;
        if (shelf.isEmpty()) {
            stack.removeTagKey(TAG);
            return;
        }
        ListTag list = new ListTag();
        for (Lot l : shelf) {
            CompoundTag t = new CompoundTag();
            t.putString("Kind", l.kind().id());
            t.putString("Effect", l.effect());
            t.putInt("Amp", l.amplifier());
            t.putString("From", l.from());
            t.putLong("Auction", l.auction());
            list.add(t);
        }
        stack.getOrCreateTag().put(TAG, list);
    }

    /** The ledger: every kind of thing this relic ever confiscated (a kind is a lot's kind, effect and owner). */
    public static final String LEDGER = "RelicShelfLedger";

    public static void logKind(ItemStack stack, Lot l) {
        if (stack.isEmpty()) return;
        String key = l.kind().id() + "|" + l.effect() + "|" + l.from();
        ListTag ledger = stack.getOrCreateTag().getList(LEDGER, Tag.TAG_STRING);
        for (Tag t : ledger) if (t.getAsString().equals(key)) return;
        if (ledger.size() >= 256) return;
        ledger.add(net.minecraft.nbt.StringTag.valueOf(key));
        stack.getOrCreateTag().put(LEDGER, ledger);
    }

    /** How many kinds of thing the ledger holds. */
    public static int ledger(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getList(LEDGER, Tag.TAG_STRING).size();
    }

    /** The shelf in the relic's tooltip: one tag per lot, newest last. */
    public static void tooltip(ItemStack stack, List<Component> tooltip) {
        List<Lot> shelf = read(stack);
        if (shelf.isEmpty()) return;
        tooltip.add(Component.translatable("tooltip.relicforge.shelf").withStyle(ChatFormatting.GOLD));
        for (Lot l : shelf) tooltip.add(Component.literal("  ").append(name(l)).withStyle(ChatFormatting.GRAY));
    }

    /** What a lot is, as a player reads it. */
    public static Component name(Lot l) {
        if (l.kind() == Kind.EFFECT) {
            ResourceLocation id = ResourceLocation.tryParse(l.effect());
            Component e = id == null ? Component.literal(l.effect())
                    : Component.translatable("effect." + id.getNamespace() + "." + id.getPath());
            return l.amplifier() > 0 ? Component.translatable("tooltip.relicforge.shelf.effect_level", e, l.amplifier() + 1) : e;
        }
        ResourceLocation from = ResourceLocation.tryParse(l.from());
        Component who = from == null ? Component.literal("?") : Component.translatable("entity." + from.getNamespace() + "." + from.getPath());
        return Component.translatable("tooltip.relicforge.shelf." + l.kind().id(), who);
    }

    /** {@code shelf} without what's gone to auction. */
    static List<Lot> fresh(List<Lot> shelf, long now) {
        return ConfiscationRules.unclaimed(shelf, now);
    }
}
