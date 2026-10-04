package com.jams.relicforge.stats;

import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.Attribute;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.HashSet;
import java.util.Set;

/**
 * A player's Variant Assimilation: total XP (the level follows from it), the attribute points they
 * spent, and the axis entries they've discovered (each pays XP once). Kept in the Spatial Core
 * capability, saved, and carried through death unchanged.
 */
public final class PlayerStats {
    private long xp;
    private final int[] spent = new int[Attribute.values().length];
    private final Set<String> discovered = new HashSet<>();
    private boolean dirty = true;
    /** Game time the player was last hurt (health regeneration waits a few seconds after). Not saved. */
    private long lastHurt = Long.MIN_VALUE / 2;

    public void hurtAt(long gameTime) { lastHurt = gameTime; }

    public boolean outOfCombat(long gameTime) { return gameTime - lastHurt > 100; }

    public long xp() { return xp; }

    public int level() { return Assimilation.levelFor(xp); }

    public int spent(Attribute a) { return spent[a.ordinal()]; }

    public int totalSpent() {
        int n = 0;
        for (int s : spent) n += s;
        return n;
    }

    public int unspent() {
        return Math.max(0, Assimilation.pointsAt(level()) - totalSpent());
    }

    /** Adds XP; returns the number of levels gained. */
    public int addXp(long amount) {
        if (amount <= 0) return 0;
        int before = level();
        xp = Math.min(Long.MAX_VALUE / 4, xp + amount);
        dirty = true;
        return level() - before;
    }

    /** Spends up to {@code count} points on an attribute; returns how many were spent. */
    public int spend(Attribute a, int count) {
        int n = Math.min(Math.max(0, count), unspent());
        spent[a.ordinal()] += n;
        if (n > 0) dirty = true;
        return n;
    }

    /** Gives every point back (the Assimilation Tonic). Returns how many. */
    public int refund() {
        int n = totalSpent();
        java.util.Arrays.fill(spent, 0);
        dirty = true;
        return n;
    }

    /** Records a discovery; true the first time. */
    public boolean discover(String key) {
        return discovered.add(key);
    }

    public boolean consumeDirty() {
        boolean d = dirty;
        dirty = false;
        return d;
    }

    public void markDirty() {
        dirty = true;
    }

    public int[] spentArray() {
        return spent.clone();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Xp", xp);
        tag.putIntArray("Spent", spent.clone());
        ListTag list = new ListTag();
        for (String d : discovered) list.add(StringTag.valueOf(d));
        tag.put("Discovered", list);
        return tag;
    }

    public void load(CompoundTag tag) {
        xp = Math.max(0, tag.getLong("Xp"));
        int[] s = tag.getIntArray("Spent");
        java.util.Arrays.fill(spent, 0);
        for (int i = 0; i < spent.length && i < s.length; i++) spent[i] = Math.max(0, s[i]);
        discovered.clear();
        ListTag list = tag.getList("Discovered", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) discovered.add(list.getString(i));
        // A pack that changed the curve can leave points overspent: give them back rather than going negative.
        if (totalSpent() > Assimilation.pointsAt(level())) java.util.Arrays.fill(spent, 0);
        dirty = true;
    }

    public void copyFrom(PlayerStats other) {
        xp = other.xp;
        System.arraycopy(other.spent, 0, spent, 0, spent.length);
        discovered.clear();
        discovered.addAll(other.discovered);
        dirty = true;
    }
}
