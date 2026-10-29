package com.jams.relicforge.pvp;

import com.jams.relicforge.core.pvp.PvpRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Backrooms PvP: what the Ledger remembers between players (pvp/backrooms-pvp-design.md 5.3-5.5). Notice points (and
 * when they were last counted), Grievances (who struck whom down, and when), and when each player last killed each
 * other one (for kill-trading). Kept on the overworld; stale entries are dropped as they're read.
 */
public final class PvpData extends SavedData {
    static final String NAME = "relicforge_pvp";

    /** Notice points per player, and the game time they were counted to. */
    final Map<UUID, Double> notice = new HashMap<>();
    final Map<UUID, Long> noticeAt = new HashMap<>();
    /** "victim|killer": when the killer struck the victim down; the victim holds a Grievance against them. */
    final Map<String, Long> grievances = new HashMap<>();
    /** "killer|victim": when the killer last killed the victim. */
    final Map<String, Long> kills = new HashMap<>();

    public static PvpData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(PvpData::load, PvpData::new, NAME);
    }

    /** Season wipe: takes {@code p}'s Notice and every Grievance and kill they are part of, as they save. */
    public CompoundTag seasonTake(UUID p) {
        CompoundTag t = new CompoundTag();
        Double n = notice.remove(p);
        Long at = noticeAt.remove(p);
        if (n != null) {
            t.putDouble("P", n);
            t.putLong("At", at == null ? 0 : at);
        }
        String id = p.toString();
        CompoundTag g = new CompoundTag(), k = new CompoundTag();
        grievances.entrySet().removeIf(e -> e.getKey().contains(id) && put(g, e));
        kills.entrySet().removeIf(e -> e.getKey().contains(id) && put(k, e));
        t.put("Grievances", g);
        t.put("Kills", k);
        setDirty();
        return t;
    }

    private static boolean put(CompoundTag into, Map.Entry<String, Long> e) {
        into.putLong(e.getKey(), e.getValue());
        return true;
    }

    /** Season undo: puts back what {@link #seasonTake} took. */
    public void seasonGive(UUID p, CompoundTag t) {
        if (t.contains("P")) {
            notice.put(p, t.getDouble("P"));
            noticeAt.put(p, t.getLong("At"));
        }
        CompoundTag g = t.getCompound("Grievances"), k = t.getCompound("Kills");
        for (String key : g.getAllKeys()) grievances.put(key, g.getLong(key));
        for (String key : k.getAllKeys()) kills.put(key, k.getLong(key));
        setDirty();
    }

    static String pair(UUID a, UUID b) {
        return a + "|" + b;
    }

    /** {@code p}'s Notice points now. */
    public double notice(UUID p, long now) {
        Double pts = notice.get(p);
        if (pts == null) return 0;
        return PvpRules.cooled(pts, now - noticeAt.getOrDefault(p, now));
    }

    void addNotice(UUID p, long now) {
        notice.put(p, notice(p, now) + 1);
        noticeAt.put(p, now);
        setDirty();
    }

    void clearNotice(UUID p) {
        if (notice.remove(p) != null) setDirty();
        noticeAt.remove(p);
    }

    public boolean noticed(UUID p, long now) {
        return PvpRules.noticed(notice(p, now));
    }

    long killed(UUID killer, UUID victim) {
        return kills.getOrDefault(pair(killer, victim), Long.MIN_VALUE);
    }

    void killed(UUID killer, UUID victim, long now) {
        kills.put(pair(killer, victim), now);
        setDirty();
    }

    /** When {@code holder} was struck down by {@code against}, while the Grievance holds; Long.MIN_VALUE otherwise. */
    long grievance(UUID holder, UUID against) {
        return grievances.getOrDefault(pair(holder, against), Long.MIN_VALUE);
    }

    void file(UUID holder, UUID against, long now) {
        grievances.put(pair(holder, against), now);
        setDirty();
    }

    void settle(UUID holder, UUID against) {
        if (grievances.remove(pair(holder, against)) != null) setDirty();
    }

    /** How many Grievances {@code holder} still holds. */
    int grievancesHeld(UUID holder, long now) {
        String head = holder + "|";
        int n = 0;
        for (Map.Entry<String, Long> e : grievances.entrySet())
            if (e.getKey().startsWith(head) && PvpRules.grievance(e.getValue(), now)) n++;
        return n;
    }

    void prune(long now) {
        boolean a = grievances.values().removeIf(t -> !PvpRules.grievance(t, now));
        boolean b = kills.values().removeIf(t -> now - t > PvpRules.TRADE_TICKS);
        boolean c = false;
        for (UUID p : notice.keySet().toArray(UUID[]::new)) {
            if (notice(p, now) <= 0) {
                notice.remove(p);
                noticeAt.remove(p);
                c = true;
            }
        }
        if (a || b || c) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag n = new CompoundTag();
        for (Map.Entry<UUID, Double> e : notice.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putDouble("P", e.getValue());
            c.putLong("At", noticeAt.getOrDefault(e.getKey(), 0L));
            n.put(e.getKey().toString(), c);
        }
        tag.put("Notice", n);
        CompoundTag g = new CompoundTag();
        for (Map.Entry<String, Long> e : grievances.entrySet()) g.putLong(e.getKey(), e.getValue());
        tag.put("Grievances", g);
        CompoundTag k = new CompoundTag();
        for (Map.Entry<String, Long> e : kills.entrySet()) k.putLong(e.getKey(), e.getValue());
        tag.put("Kills", k);
        return tag;
    }

    static PvpData load(CompoundTag tag) {
        PvpData d = new PvpData();
        CompoundTag n = tag.getCompound("Notice");
        for (String key : n.getAllKeys()) {
            try {
                UUID id = UUID.fromString(key);
                d.notice.put(id, n.getCompound(key).getDouble("P"));
                d.noticeAt.put(id, n.getCompound(key).getLong("At"));
            } catch (IllegalArgumentException ignored) {
                // not a player's id: skip it
            }
        }
        CompoundTag g = tag.getCompound("Grievances");
        for (String key : g.getAllKeys()) d.grievances.put(key, g.getLong(key));
        CompoundTag k = tag.getCompound("Kills");
        for (String key : k.getAllKeys()) d.kills.put(key, k.getLong(key));
        return d;
    }
}
