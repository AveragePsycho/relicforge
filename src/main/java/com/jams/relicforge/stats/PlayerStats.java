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
    /** XP balancing pass (X4): the boss kinds killed since the last New Leaf (a repeat pays half). */
    private final Set<String> bosses = new HashSet<>();
    /** The highest level ever reached (New Leaf: what research and Standing read once a page is turned). */
    private int peak = 1;
    /** New Leaf pages turned, the Path walked, Echoes carried. */
    private final com.jams.relicforge.core.leaf.LeafBook leaf = new com.jams.relicforge.core.leaf.LeafBook();
    private boolean dirty = true;
    /** Game time the player was last hurt (health regeneration waits a few seconds after). Not saved. */
    private long lastHurt = Long.MIN_VALUE / 2;

    public void hurtAt(long gameTime) { lastHurt = gameTime; }

    /** When a hit last landed on them (game time). */
    public long lastHurt() { return lastHurt; }

    public boolean outOfCombat(long gameTime) { return gameTime - lastHurt > 100; }

    public long xp() { return xp; }

    public int level() { return Assimilation.levelFor(xp); }

    /** The highest level ever reached, through every page turned. */
    public int peak() { return Math.max(peak, level()); }

    public com.jams.relicforge.core.leaf.LeafBook leaf() { return leaf; }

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
        peak = Math.max(peak, level());
        dirty = true;
        return level() - before;
    }

    /** Takes up to {@code amount} XP away (a death); never below zero. */
    public void loseXp(long amount) {
        if (amount <= 0) return;
        xp = Math.max(0, xp - amount);
        dirty = true;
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

    /**
     * New Leaf: turns a fresh page. Assimilation back to level 1 and every point with it (discoveries stay: they pay
     * once per player, not per page); the page goes in the book.
     */
    public com.jams.relicforge.core.leaf.LeafBook.Page newLeaf(com.jams.relicforge.core.leaf.Path path,
                                                              com.jams.relicforge.core.leaf.Echo echo, int paragon, long day) {
        peak = peak();
        xp = 0;
        java.util.Arrays.fill(spent, 0);
        bosses.clear(); // a fresh page meets its bosses fresh
        dirty = true;
        return leaf.turn(path, echo, paragon, day);
    }

    /** Records a boss kind killed; true the first time since the last New Leaf. */
    public boolean firstBoss(String kind) {
        boolean first = bosses.add(kind);
        if (first) dirty = true;
        return first;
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
        ListTag killed = new ListTag();
        for (String b : bosses) killed.add(StringTag.valueOf(b));
        tag.put("Bosses", killed);
        tag.putInt("Peak", peak());
        tag.put("Leaf", saveLeaf());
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
        bosses.clear();
        ListTag killed = tag.getList("Bosses", Tag.TAG_STRING);
        for (int i = 0; i < killed.size(); i++) bosses.add(killed.getString(i));
        peak = Math.max(level(), tag.getInt("Peak"));
        loadLeaf(tag.getCompound("Leaf"));
        // A pack that changed the curve can leave points overspent: give them back rather than going negative.
        if (totalSpent() > Assimilation.pointsAt(level())) java.util.Arrays.fill(spent, 0);
        dirty = true;
    }

    public void copyFrom(PlayerStats other) {
        xp = other.xp;
        System.arraycopy(other.spent, 0, spent, 0, spent.length);
        discovered.clear();
        discovered.addAll(other.discovered);
        bosses.clear();
        bosses.addAll(other.bosses);
        peak = other.peak;
        leaf.copyFrom(other.leaf);
        dirty = true;
    }

    private CompoundTag saveLeaf() {
        CompoundTag t = new CompoundTag();
        ListTag pages = new ListTag();
        for (com.jams.relicforge.core.leaf.LeafBook.Page p : leaf.pages()) {
            CompoundTag e = new CompoundTag();
            e.putString("Path", p.path().id());
            if (p.echo() != null) e.putString("Echo", p.echo().id());
            e.putInt("Paragon", p.paragon());
            e.putLong("Day", p.day());
            pages.add(e);
        }
        t.put("Pages", pages);
        ListTag echoes = new ListTag();
        for (com.jams.relicforge.core.leaf.Echo e : leaf.echoes()) echoes.add(StringTag.valueOf(e.id()));
        t.put("Echoes", echoes);
        t.putIntArray("Tally", leaf.tally());
        t.put("Margin", saveMargin(leaf.margin()));
        t.put("Ascend", saveAscend(leaf.ascend()));
        return t;
    }

    /** The Margin (New Leaf depth pass): Incipits opened, places written in order, Hands chosen, sockets. */
    public static CompoundTag saveMargin(com.jams.relicforge.core.leaf.margin.MarginBook m) {
        CompoundTag t = new CompoundTag();
        t.putIntArray("Incipits", m.incipits().stream().mapToInt(Integer::intValue).toArray());
        ListTag plan = new ListTag();
        for (String k : m.plan()) plan.add(StringTag.valueOf(k));
        t.put("Plan", plan);
        CompoundTag hands = new CompoundTag();
        m.hands().forEach(hands::putInt);
        t.put("Hands", hands);
        CompoundTag sockets = new CompoundTag();
        m.sockets().forEach(sockets::putString);
        t.put("Sockets", sockets);
        t.putLong("FreeErase", m.freeEraseDay());
        ListTag pencil = new ListTag();
        for (String k : m.pencil()) pencil.add(StringTag.valueOf(k));
        t.put("Pencil", pencil);
        CompoundTag inked = new CompoundTag();
        m.inkedOnAll().forEach(inked::putInt);
        t.put("InkedOn", inked);
        return t;
    }

    public static void loadMargin(com.jams.relicforge.core.leaf.margin.MarginBook m, CompoundTag t) {
        java.util.List<Integer> opened = new java.util.ArrayList<>();
        for (int s : t.getIntArray("Incipits")) opened.add(s);
        java.util.List<String> plan = new java.util.ArrayList<>();
        ListTag pl = t.getList("Plan", Tag.TAG_STRING);
        for (int i = 0; i < pl.size(); i++) plan.add(pl.getString(i));
        java.util.Map<String, Integer> hands = new java.util.LinkedHashMap<>();
        CompoundTag h = t.getCompound("Hands");
        for (String k : h.getAllKeys()) hands.put(k, h.getInt(k));
        java.util.Map<String, String> sockets = new java.util.LinkedHashMap<>();
        CompoundTag so = t.getCompound("Sockets");
        for (String k : so.getAllKeys()) sockets.put(k, so.getString(k));
        java.util.Set<String> pencil = new java.util.LinkedHashSet<>();
        ListTag pe = t.getList("Pencil", Tag.TAG_STRING);
        for (int i = 0; i < pe.size(); i++) pencil.add(pe.getString(i));
        java.util.Map<String, Integer> inked = new java.util.LinkedHashMap<>();
        CompoundTag io = t.getCompound("InkedOn");
        for (String k : io.getAllKeys()) inked.put(k, io.getInt(k));
        m.restore(opened, plan, hands, sockets, t.contains("FreeErase") ? t.getLong("FreeErase") : Long.MIN_VALUE, pencil, inked);
    }

    private void loadLeaf(CompoundTag t) {
        java.util.List<com.jams.relicforge.core.leaf.LeafBook.Page> pages = new java.util.ArrayList<>();
        ListTag pl = t.getList("Pages", Tag.TAG_COMPOUND);
        for (int i = 0; i < pl.size(); i++) {
            CompoundTag e = pl.getCompound(i);
            com.jams.relicforge.core.leaf.Path path = com.jams.relicforge.core.leaf.Path.byId(e.getString("Path"));
            pages.add(new com.jams.relicforge.core.leaf.LeafBook.Page(i + 1, path == null ? com.jams.relicforge.core.leaf.Path.UNBOUND : path,
                    com.jams.relicforge.core.leaf.Echo.byId(e.getString("Echo")), e.getInt("Paragon"), e.getLong("Day")));
        }
        java.util.List<com.jams.relicforge.core.leaf.Echo> held = new java.util.ArrayList<>();
        ListTag el = t.getList("Echoes", Tag.TAG_STRING);
        for (int i = 0; i < el.size(); i++) {
            com.jams.relicforge.core.leaf.Echo e = com.jams.relicforge.core.leaf.Echo.byId(el.getString(i));
            if (e != null) held.add(e);
        }
        leaf.restore(pages, held, t.getIntArray("Tally"));
        loadMargin(leaf.margin(), t.getCompound("Margin"));
        loadAscend(leaf.ascend(), t.getCompound("Ascend"));
    }

    /** This run's Ascendancy: nodes taken, trials along and cleared, capstones ever taken. */
    public static CompoundTag saveAscend(com.jams.relicforge.core.leaf.ascend.AscendBook a) {
        CompoundTag t = new CompoundTag();
        ListTag taken = new ListTag();
        for (String k : a.taken()) taken.add(StringTag.valueOf(k));
        t.put("Taken", taken);
        CompoundTag along = new CompoundTag();
        a.progress().forEach(along::putInt);
        t.put("Progress", along);
        ListTag done = new ListTag();
        for (String k : a.done()) done.add(StringTag.valueOf(k));
        t.put("Done", done);
        ListTag caps = new ListTag();
        for (String k : a.capstones()) caps.add(StringTag.valueOf(k));
        t.put("Capstones", caps);
        CompoundTag tallies = new CompoundTag();
        a.counters().forEach(tallies::putInt);
        t.put("Counters", tallies);
        ListTag borrowed = new ListTag();
        for (String k : a.borrowed()) borrowed.add(StringTag.valueOf(k));
        t.put("Borrowed", borrowed);
        t.putString("Lent", a.lent());
        if (!a.bond().isEmpty()) t.putString("Bond", a.bond());
        return t;
    }

    public static void loadAscend(com.jams.relicforge.core.leaf.ascend.AscendBook a, CompoundTag t) {
        java.util.Map<String, Integer> along = new java.util.LinkedHashMap<>();
        CompoundTag pr = t.getCompound("Progress");
        for (String k : pr.getAllKeys()) along.put(k, pr.getInt(k));
        java.util.Map<String, Integer> tallies = new java.util.LinkedHashMap<>();
        CompoundTag co = t.getCompound("Counters");
        for (String k : co.getAllKeys()) tallies.put(k, co.getInt(k));
        a.restore(strings(t, "Taken"), along, new java.util.LinkedHashSet<>(strings(t, "Done")), new java.util.LinkedHashSet<>(strings(t, "Capstones")), tallies,
                strings(t, "Borrowed"), t.getString("Lent"));
        a.bond(t.getString("Bond"));
    }

    private static java.util.List<String> strings(CompoundTag t, String key) {
        java.util.List<String> out = new java.util.ArrayList<>();
        ListTag l = t.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out;
    }
}
