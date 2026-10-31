package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The world's seasons (season soft wipe, 2026-10-29), kept on the overworld: which season it is and its name, the
 * wipe every player still owes the season turn ({@link #turnSpec}), the season below which old relics and artifacts
 * fade ({@link #fadeBelow}), wipes queued for players who were offline, what the server last knew of each player
 * (for filters while they're away), the seasons each one played (their mark) and last seasons' Hall of Records.
 */
public final class SeasonData extends SavedData {
    private static final String NAME = RelicForge.MODID + "_season";

    /** A wipe waiting for a player's next login. */
    public record Queued(String spec, String by, long at) {}

    /** What the server last knew of a player, read by filters while they're offline. */
    public record Known(String name, long seenAt, double hours, int level, double power, int pages, int peak, int bestTier) {}

    /** One season's Hall of Records: its number, name, the day it closed and its lines. */
    public record Hall(int season, String name, long closedAt, List<String> lines) {}

    int season;
    String name = "";
    int fadeBelow;
    /** Which pieces fade ({@link Fading#RELICS}, {@link Fading#ARTIFACTS}): those the season turn took. */
    int fadeKinds;
    /** The last turn said `erase`: stale pieces vanish instead of fading. */
    boolean fadeErase;
    String turnSpec = "";
    long turnedAt;
    final Map<UUID, Integer> seasonOf = new HashMap<>();
    final Map<UUID, Queued> queued = new LinkedHashMap<>();
    final Map<UUID, Integer> wipes = new HashMap<>();
    final Map<UUID, TreeSet<Integer>> played = new HashMap<>();
    final Map<UUID, Known> known = new HashMap<>();
    final List<Hall> halls = new ArrayList<>();
    /** Who started the station sweep going now (season.StationSweep), or null; and the chunks it has been through. */
    String sweepBy;
    final Map<String, java.util.Set<Long>> swept = new HashMap<>();
    /** Claim purges still going (season.ClaimPurge), by player. */
    final Map<UUID, ClaimPurge.Purge> purges = new LinkedHashMap<>();

    public static SeasonData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(SeasonData::load, SeasonData::new, NAME);
    }

    public int season() {
        return season;
    }

    public String name() {
        return name;
    }

    public int fadeBelow() {
        return fadeBelow;
    }

    public int wipes(UUID id) {
        return wipes.getOrDefault(id, 0);
    }

    /** Seasons before this one that {@code id} played in. */
    public int pastSeasons(UUID id) {
        TreeSet<Integer> s = played.get(id);
        return s == null ? 0 : s.headSet(season).size();
    }

    public List<Hall> halls() {
        return List.copyOf(halls);
    }

    public Map<UUID, Known> known() {
        return Map.copyOf(known);
    }

    public Map<UUID, ClaimPurge.Purge> purges() {
        return Map.copyOf(purges);
    }

    public Map<UUID, Queued> queued() {
        return Map.copyOf(queued);
    }

    void markPlayed(UUID id) {
        if (played.computeIfAbsent(id, k -> new TreeSet<>()).add(season)) setDirty();
    }

    private static SeasonData load(CompoundTag t) {
        SeasonData d = new SeasonData();
        d.season = t.getInt("Season");
        d.name = t.getString("Name");
        d.fadeBelow = t.getInt("FadeBelow");
        d.fadeKinds = t.getInt("FadeKinds");
        d.fadeErase = t.getBoolean("FadeErase");
        d.turnSpec = t.getString("TurnSpec");
        d.turnedAt = t.getLong("TurnedAt");
        CompoundTag so = t.getCompound("SeasonOf");
        for (String k : so.getAllKeys()) d.seasonOf.put(UUID.fromString(k), so.getInt(k));
        CompoundTag q = t.getCompound("Queued");
        for (String k : q.getAllKeys()) {
            CompoundTag e = q.getCompound(k);
            d.queued.put(UUID.fromString(k), new Queued(e.getString("Spec"), e.getString("By"), e.getLong("At")));
        }
        CompoundTag w = t.getCompound("Wipes");
        for (String k : w.getAllKeys()) d.wipes.put(UUID.fromString(k), w.getInt(k));
        CompoundTag pl = t.getCompound("Played");
        for (String k : pl.getAllKeys()) {
            TreeSet<Integer> s = new TreeSet<>();
            for (int n : pl.getIntArray(k)) s.add(n);
            d.played.put(UUID.fromString(k), s);
        }
        CompoundTag kn = t.getCompound("Known");
        for (String k : kn.getAllKeys()) {
            CompoundTag e = kn.getCompound(k);
            d.known.put(UUID.fromString(k), new Known(e.getString("Name"), e.getLong("Seen"), e.getDouble("Hours"), e.getInt("Level"),
                    e.getDouble("Power"), e.getInt("Pages"), e.getInt("Peak"), e.contains("Best") ? e.getInt("Best") : -1));
        }
        for (Tag x : t.getList("Halls", Tag.TAG_COMPOUND)) {
            CompoundTag h = (CompoundTag) x;
            List<String> lines = new ArrayList<>();
            for (Tag l : h.getList("Lines", Tag.TAG_STRING)) lines.add(l.getAsString());
            d.halls.add(new Hall(h.getInt("Season"), h.getString("Name"), h.getLong("Closed"), lines));
        }
        if (t.contains("SweepBy")) d.sweepBy = t.getString("SweepBy");
        CompoundTag sw = t.getCompound("Swept");
        for (String dim : sw.getAllKeys()) {
            java.util.Set<Long> set = new java.util.HashSet<>();
            for (long l : sw.getLongArray(dim)) set.add(l);
            d.swept.put(dim, set);
        }
        CompoundTag pu = t.getCompound("Purges");
        for (String k : pu.getAllKeys()) {
            CompoundTag e = pu.getCompound(k);
            Map<String, java.util.Set<Long>> chunks = new LinkedHashMap<>();
            CompoundTag c = e.getCompound("Chunks");
            for (String dim : c.getAllKeys()) {
                java.util.Set<Long> set = new java.util.HashSet<>();
                for (long l : c.getLongArray(dim)) set.add(l);
                if (!set.isEmpty()) chunks.put(dim, set);
            }
            if (!chunks.isEmpty()) d.purges.put(UUID.fromString(k), new ClaimPurge.Purge(e.getString("Name"), e.getString("Spec"), e.getString("By"), chunks));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putInt("Season", season);
        t.putString("Name", name);
        t.putInt("FadeBelow", fadeBelow);
        t.putInt("FadeKinds", fadeKinds);
        t.putBoolean("FadeErase", fadeErase);
        t.putString("TurnSpec", turnSpec);
        t.putLong("TurnedAt", turnedAt);
        CompoundTag so = new CompoundTag();
        seasonOf.forEach((k, v) -> so.putInt(k.toString(), v));
        t.put("SeasonOf", so);
        CompoundTag q = new CompoundTag();
        queued.forEach((k, v) -> {
            CompoundTag e = new CompoundTag();
            e.putString("Spec", v.spec());
            e.putString("By", v.by());
            e.putLong("At", v.at());
            q.put(k.toString(), e);
        });
        t.put("Queued", q);
        CompoundTag w = new CompoundTag();
        wipes.forEach((k, v) -> w.putInt(k.toString(), v));
        t.put("Wipes", w);
        CompoundTag pl = new CompoundTag();
        played.forEach((k, v) -> pl.putIntArray(k.toString(), v.stream().mapToInt(Integer::intValue).toArray()));
        t.put("Played", pl);
        CompoundTag kn = new CompoundTag();
        known.forEach((k, v) -> {
            CompoundTag e = new CompoundTag();
            e.putString("Name", v.name());
            e.putLong("Seen", v.seenAt());
            e.putDouble("Hours", v.hours());
            e.putInt("Level", v.level());
            e.putDouble("Power", v.power());
            e.putInt("Pages", v.pages());
            e.putInt("Peak", v.peak());
            e.putInt("Best", v.bestTier());
            kn.put(k.toString(), e);
        });
        t.put("Known", kn);
        ListTag hs = new ListTag();
        for (Hall h : halls) {
            CompoundTag e = new CompoundTag();
            e.putInt("Season", h.season());
            e.putString("Name", h.name());
            e.putLong("Closed", h.closedAt());
            ListTag lines = new ListTag();
            for (String l : h.lines()) lines.add(StringTag.valueOf(l));
            e.put("Lines", lines);
            hs.add(e);
        }
        t.put("Halls", hs);
        if (sweepBy != null) t.putString("SweepBy", sweepBy);
        CompoundTag sw = new CompoundTag();
        swept.forEach((dim, set) -> sw.putLongArray(dim, set.stream().mapToLong(Long::longValue).toArray()));
        t.put("Swept", sw);
        CompoundTag pu = new CompoundTag();
        purges.forEach((k, v) -> {
            CompoundTag e = new CompoundTag();
            e.putString("Name", v.name());
            e.putString("Spec", v.spec());
            e.putString("By", v.by());
            CompoundTag c = new CompoundTag();
            v.chunks().forEach((dim, set) -> c.putLongArray(dim, set.stream().mapToLong(Long::longValue).toArray()));
            e.put("Chunks", c);
            pu.put(k.toString(), e);
        });
        t.put("Purges", pu);
        return t;
    }
}
