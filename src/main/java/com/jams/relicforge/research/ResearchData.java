package com.jams.relicforge.research;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.core.research.Finding;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.research.Verb;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Research (rf398): every player's {@link Dossier}, and the server's Firsts (R8A: the first player to make each
 * Breakthrough or Legend deed), kept on the overworld's data beside the Ledger.
 */
public final class ResearchData extends SavedData {
    private static final String NAME = RelicForge.MODID + "_research";
    /** Firsts kept for the page, newest first. */
    public static final int FIRSTS_SHOWN = 12;

    /** A server First: the title's name, who, and the day. */
    public record First(String signature, String title, String player, long day) {}

    final Map<UUID, Dossier> dossiers = new HashMap<>();
    final Set<String> firstSignatures = new LinkedHashSet<>();
    final List<First> firsts = new ArrayList<>();

    public static ResearchData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(ResearchData::load, ResearchData::new, NAME);
    }

    /** Season wipe: takes {@code id}'s dossier out as it saves (empty with none). Server Firsts stay, as history. */
    public CompoundTag seasonTake(UUID id) {
        Dossier d = dossiers.remove(id);
        if (d == null) return new CompoundTag();
        setDirty();
        return write(d);
    }

    /** Season undo: puts back a dossier {@link #seasonTake} took. */
    public void seasonGive(UUID id, CompoundTag t) {
        if (t.isEmpty()) return;
        dossiers.put(id, read(t));
        setDirty();
    }

    /** Season turn (Q12 A): every First opens again; the names go to the Hall of Records first. */
    public List<First> seasonOpenFirsts() {
        List<First> was = List.copyOf(firsts);
        firsts.clear();
        firstSignatures.clear();
        setDirty();
        return was;
    }

    public Dossier dossier(UUID id) {
        return dossiers.computeIfAbsent(id, k -> new Dossier());
    }

    /** Forgets a player's dossier (the test command's reset). */
    public void reset(UUID id) {
        dossiers.remove(id);
        setDirty();
    }

    /** Everyone with a dossier (the Archivist's Recall counts them all, rf424). */
    public Set<UUID> players() {
        return Set.copyOf(dossiers.keySet());
    }

    /**
     * Strikes off what a Rune Array's stand-in was paid before stand-ins stopped counting: the dossier under each
     * known player's array caster id (so the Archivist's Recall counts only players), and Firsts in a stand-in's
     * name, whose titles are open again to the first real player.
     */
    void forgetStandIns(MinecraftServer server) {
        Set<UUID> known = new java.util.HashSet<>(dossiers.keySet());
        java.io.File[] files = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR).toFile().listFiles();
        if (files != null) for (java.io.File f : files) {
            String n = f.getName();
            if (!n.endsWith(".dat")) continue;
            try {
                known.add(UUID.fromString(n.substring(0, n.length() - 4)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        boolean changed = false;
        for (UUID id : known) {
            Dossier gone = dossiers.remove(com.jams.relicforge.rune.ArrayRuntime.casterId(id));
            if (gone == null) continue;
            for (Title t : gone.titles) if (t.first()) firstSignatures.remove(t.signature());
            changed = true;
        }
        // Player names never hold brackets: "[Rune Array]" and other mods' stand-ins ("[Minecraft]", "[Create]"...).
        for (java.util.Iterator<First> it = firsts.iterator(); it.hasNext(); ) {
            First f = it.next();
            if (!f.player().startsWith("[")) continue;
            it.remove();
            firstSignatures.remove(f.signature());
            changed = true;
        }
        if (changed) setDirty();
    }

    public Dossier peek(UUID id) {
        return dossiers.get(id);
    }

    public List<First> firsts() {
        return List.copyOf(firsts);
    }

    private static ResearchData load(CompoundTag t) {
        ResearchData d = new ResearchData();
        CompoundTag ds = t.getCompound("Dossiers");
        for (String k : ds.getAllKeys()) {
            try {
                d.dossiers.put(UUID.fromString(k), read(ds.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        for (Tag x : t.getList("FirstSignatures", Tag.TAG_STRING)) d.firstSignatures.add(x.getAsString());
        for (Tag x : t.getList("Firsts", Tag.TAG_COMPOUND)) {
            CompoundTag f = (CompoundTag) x;
            d.firsts.add(new First(f.getString("Signature"), f.getString("Title"), f.getString("Player"), f.getLong("Day")));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        CompoundTag ds = new CompoundTag();
        dossiers.forEach((k, v) -> ds.put(k.toString(), write(v)));
        t.put("Dossiers", ds);
        ListTag sigs = new ListTag();
        for (String s : firstSignatures) sigs.add(StringTag.valueOf(s));
        t.put("FirstSignatures", sigs);
        ListTag fs = new ListTag();
        for (First f : firsts) {
            CompoundTag x = new CompoundTag();
            x.putString("Signature", f.signature());
            x.putString("Title", f.title());
            x.putString("Player", f.player());
            x.putLong("Day", f.day());
            fs.add(x);
        }
        t.put("Firsts", fs);
        return t;
    }

    // --- one dossier ----------------------------------------------------------------------------------------------

    static CompoundTag write(Dossier d) {
        CompoundTag t = new CompoundTag();
        t.putDouble("Fund", d.fund);
        t.putLong("FundAt", d.fundAt);
        t.putDouble("Owed", d.owed);
        t.put("OwedTags", strings(d.owedTags));
        CompoundTag heat = new CompoundTag();
        d.heat.forEach((k, v) -> {
            CompoundTag h = new CompoundTag();
            h.putDouble("Heat", v);
            h.putLong("At", d.heatAt.getOrDefault(k, 0L));
            heat.put(k, h);
        });
        t.put("Heat", heat);
        ListTag fs = new ListTag();
        for (Finding f : d.findings) fs.add(finding(f));
        t.put("Findings", fs);
        t.put("Inquiries", strings(d.inquiries));
        CompoundTag hist = new CompoundTag();
        d.history.forEach(hist::putInt);
        t.put("History", hist);
        ListTag ts = new ListTag();
        for (Title x : d.titles) ts.add(title(x));
        t.put("Titles", ts);
        t.put("Worn", strings(d.worn));
        long[] at = new long[d.swappedAt.size()];
        for (int i = 0; i < at.length; i++) at[i] = d.swappedAt.get(i);
        t.putLongArray("SwappedAt", at);
        return t;
    }

    static Dossier read(CompoundTag t) {
        Dossier d = new Dossier();
        d.fund = t.contains("Fund") ? t.getDouble("Fund") : Double.NaN;
        d.fundAt = t.getLong("FundAt");
        d.owed = t.getDouble("Owed");
        d.owedTags = new LinkedHashSet<>(strings(t.getList("OwedTags", Tag.TAG_STRING)));
        CompoundTag heat = t.getCompound("Heat");
        for (String k : heat.getAllKeys()) {
            d.heat.put(k, heat.getCompound(k).getDouble("Heat"));
            d.heatAt.put(k, heat.getCompound(k).getLong("At"));
        }
        for (Tag x : t.getList("Findings", Tag.TAG_COMPOUND)) {
            Finding f = finding((CompoundTag) x);
            if (f != null) d.findings.add(f);
        }
        d.inquiries.addAll(strings(t.getList("Inquiries", Tag.TAG_STRING)));
        CompoundTag hist = t.getCompound("History");
        for (String k : hist.getAllKeys()) d.history.put(k, hist.getInt(k));
        for (Tag x : t.getList("Titles", Tag.TAG_COMPOUND)) {
            Title ti = title((CompoundTag) x);
            if (ti != null) d.titles.add(ti);
        }
        d.worn.addAll(strings(t.getList("Worn", Tag.TAG_STRING)));
        for (long a : t.getLongArray("SwappedAt")) d.swappedAt.add(a);
        while (d.swappedAt.size() < d.worn.size()) d.swappedAt.add(Long.MIN_VALUE);
        return d;
    }

    public static CompoundTag finding(Finding f) {
        CompoundTag x = new CompoundTag();
        x.putString("Verb", f.verb().id());
        x.putString("Subject", f.subject());
        x.put("Qualifiers", strings(f.qualifiers()));
        x.putString("Grade", f.grade().id());
        x.putDouble("Score", f.score());
        x.putDouble("Paid", f.paid());
        x.putLong("Day", f.day());
        x.putString("Place", f.place());
        x.putBoolean("Inquiry", f.inquiry());
        x.putString("Title", f.title());
        return x;
    }

    public static Finding finding(CompoundTag x) {
        Verb v = Verb.byId(x.getString("Verb"));
        Grade g = Grade.byId(x.getString("Grade"));
        if (v == null || g == null) return null;
        return new Finding(v, x.getString("Subject"), strings(x.getList("Qualifiers", Tag.TAG_STRING)), g, x.getDouble("Score"),
                x.getDouble("Paid"), x.getLong("Day"), x.getString("Place"), x.getBoolean("Inquiry"), x.getString("Title"));
    }

    public static CompoundTag title(Title t) {
        CompoundTag x = new CompoundTag();
        x.putString("Key", t.key());
        x.putString("Theme", t.theme());
        x.putString("Name", t.name());
        x.putInt("Boon", t.boon());
        x.putIntArray("Quirks", t.quirks().stream().mapToInt(Integer::intValue).toArray());
        x.putString("Rank", t.rank().name());
        x.putBoolean("First", t.first());
        x.putString("Signature", t.signature());
        x.putString("Deed", t.deed());
        x.putLong("Day", t.day());
        return x;
    }

    public static Title title(CompoundTag x) {
        Rarity r;
        try {
            r = Rarity.valueOf(x.getString("Rank"));
        } catch (IllegalArgumentException e) {
            return null;
        }
        List<Integer> qs = new ArrayList<>();
        for (int q : x.getIntArray("Quirks")) qs.add(q);
        return new Title(x.getString("Key"), x.getString("Theme"), x.getString("Name"), x.getInt("Boon"), qs, r, x.getBoolean("First"),
                x.getString("Signature"), x.getString("Deed"), x.getLong("Day"));
    }

    public static ListTag strings(java.util.Collection<String> s) {
        ListTag l = new ListTag();
        for (String x : s) l.add(StringTag.valueOf(x));
        return l;
    }

    public static List<String> strings(ListTag l) {
        List<String> out = new ArrayList<>();
        for (Tag x : l) out.add(x.getAsString());
        return out;
    }
}
