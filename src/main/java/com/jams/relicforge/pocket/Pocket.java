package com.jams.relicforge.pocket;

import com.jams.relicforge.core.pocket.PocketPiles;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/**
 * The Sub-space Pocket: a player's own store in sub-space for Relicforge things (design:
 * subspace-storage/subspace-pocket-design.md). Piles of exact items with uncapped counts, room counted in items,
 * Kept flags, the drawers that auto-stow, and the stations allowed to pick from it on their own.
 */
public final class Pocket {
    public static final Capability<Pocket> CAPABILITY = CapabilityManager.get(new CapabilityToken<>() {});

    private final PocketPiles<PocketKey> piles = new PocketPiles<>();
    private final EnumSet<Drawer> autoStow = EnumSet.noneOf(Drawer.class);
    private final Set<String> remembered = new LinkedHashSet<>();
    private boolean dirty = true;

    public Pocket() {
        for (Drawer d : Drawer.values()) if (d.stowsByDefault()) autoStow.add(d);
    }

    public static Optional<Pocket> get(Player player) {
        return player.getCapability(CAPABILITY).resolve();
    }

    public PocketPiles<PocketKey> piles() {
        return piles;
    }

    // --- changes -----------------------------------------------------------------------------

    /** Stows as much of {@code stack} as fits, shrinking it by that much. Returns how many went in. */
    public int stow(ItemStack stack) {
        if (!Pocketable.accepts(stack)) return 0;
        int in = (int) piles.insert(PocketKey.of(stack), stack.getCount(), Pocketable.keptByDefault(stack));
        if (in > 0) {
            stack.shrink(in);
            dirty = true;
        }
        return in;
    }

    /** Takes up to {@code n} (at most one stack's worth) of a pile out as an item stack; empty if there is none. */
    public ItemStack take(PocketKey key, int n) {
        int out = (int) piles.take(key, Math.min(n, key.view().getMaxStackSize()));
        if (out > 0) dirty = true;
        return out > 0 ? key.stack(out) : ItemStack.EMPTY;
    }

    public void setKept(PocketKey key, boolean kept) {
        piles.setKept(key, kept);
        dirty = true;
    }

    /** Takes a set of picks, all or nothing; unkept piles only. */
    public boolean takeAll(Map<PocketKey, Long> picks) {
        boolean ok = piles.takeAll(picks);
        if (ok) dirty = true;
        return ok;
    }

    public Map<PocketKey, Long> autoPick(Predicate<ItemStack> fits, long need, Map<PocketKey, Long> chosen) {
        // Lowest-ranked shards go first (as Tempering and the Essence quench take them, rf396), then the biggest piles.
        return piles.autoPick(k -> fits.test(k.view()), need, chosen,
                java.util.Comparator.comparingInt(k -> com.jams.relicforge.item.RelicShardItem.rarity(k.view()).map(Enum::ordinal).orElse(0)));
    }

    public long spendable(Predicate<ItemStack> fits) {
        return piles.spendable(k -> fits.test(k.view()));
    }

    public boolean stows(Drawer d) {
        return autoStow.contains(d);
    }

    public void setStows(Drawer d, boolean on) {
        if (on) autoStow.add(d);
        else autoStow.remove(d);
        dirty = true;
    }

    public boolean remembers(String station) {
        return remembered.contains(station);
    }

    public void setRemembered(String station, boolean on) {
        if (on) remembered.add(station);
        else remembered.remove(station);
        dirty = true;
    }

    public Set<String> remembered() {
        return Set.copyOf(remembered);
    }

    public Set<Drawer> autoStow() {
        return EnumSet.copyOf(autoStow.isEmpty() ? EnumSet.noneOf(Drawer.class) : autoStow);
    }

    public int tier() {
        return piles.tier();
    }

    public void setTier(int tier) {
        piles.setTier(tier);
        dirty = true;
    }

    public void clear() {
        piles.clear();
        dirty = true;
    }

    public void markDirty() {
        dirty = true;
    }

    /** True once after any change: the open Pocket screen is sent the new contents. */
    public boolean takeDirty() {
        boolean d = dirty;
        dirty = false;
        return d;
    }

    // --- saving ------------------------------------------------------------------------------

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        ListTag list = new ListTag();
        for (PocketPiles.Pile<PocketKey> p : piles.piles()) {
            CompoundTag e = new CompoundTag();
            e.put("Item", p.key.view().save(new CompoundTag()));
            e.putLong("Count", p.count());
            if (p.kept()) e.putBoolean("Kept", true);
            list.add(e);
        }
        t.put("Piles", list);
        t.putInt("Tier", piles.tier());
        ListTag stow = new ListTag();
        for (Drawer d : autoStow) stow.add(StringTag.valueOf(d.id()));
        t.put("AutoStow", stow);
        ListTag rem = new ListTag();
        for (String s : remembered) rem.add(StringTag.valueOf(s));
        t.put("Remembered", rem);
        return t;
    }

    public void load(CompoundTag t) {
        piles.clear();
        piles.setTier(t.getInt("Tier"));
        for (Tag e : t.getList("Piles", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            ItemStack stack = ItemStack.of(c.getCompound("Item"));
            if (!stack.isEmpty()) piles.restore(PocketKey.of(stack), c.getLong("Count"), c.getBoolean("Kept"));
        }
        if (t.contains("AutoStow")) {
            autoStow.clear();
            for (Tag e : t.getList("AutoStow", Tag.TAG_STRING)) {
                for (Drawer d : Drawer.values()) if (d.id().equals(e.getAsString())) autoStow.add(d);
            }
        }
        remembered.clear();
        for (Tag e : t.getList("Remembered", Tag.TAG_STRING)) remembered.add(e.getAsString());
        dirty = true;
    }

    /** Through death and the End's exit portal alike: sub-space goes where you go (P5 A). */
    public void copyFrom(Pocket old) {
        load(old.save());
    }
}
