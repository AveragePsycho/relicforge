package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.WritScore;
import com.jams.relicforge.party.Crews;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every writ-language writ's scores on the server (core.rune.works.WritScore), by module kind: what the Works page charts
 * a writ against (its carver's and their Crew's writs for that kind).
 */
public final class WritScores extends SavedData {
    private static final String NAME = "relicforge_writ_scores";

    /** Each module kind's scored writs, oldest first. */
    private final Map<String, List<WritScore.Score>> byKind = new HashMap<>();

    private WritScores() {}

    static WritScores get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(WritScores::load, WritScores::new, NAME);
    }

    /** A run of {@code s}'s writ on a {@code kind}: kept with its best scores so far, newest last. */
    static void record(MinecraftServer server, ModuleKind kind, WritScore.Score s) {
        WritScores d = get(server);
        List<WritScore.Score> list = d.byKind.computeIfAbsent(kind.id, k -> new ArrayList<>());
        WritScore.Score was = null;
        for (int i = 0; i < list.size(); i++) {
            WritScore.Score o = list.get(i);
            if (o.writ() == s.writ() && o.owner().equals(s.owner())) {
                was = list.remove(i);
                break;
            }
        }
        WritScore.Score now = was == null ? s : was.best(s);
        list.add(now);
        if (!now.equals(was)) d.setDirty();
        // Each carver keeps their newest writs for a kind.
        int mine = 0;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (!list.get(i).owner().equals(s.owner())) continue;
            if (++mine > WritScore.KEPT) {
                list.remove(i);
                d.setDirty();
            }
        }
    }

    /** {@code owner}'s scores for writ {@code writ} on a {@code kind}, or null when it hasn't been scored. */
    static WritScore.Score of(MinecraftServer server, ModuleKind kind, UUID owner, long writ) {
        for (WritScore.Score s : get(server).byKind.getOrDefault(kind.id, List.of())) if (s.writ() == writ && s.owner().equals(owner)) return s;
        return null;
    }

    /** The scores of every writ {@code owner} and their Crew have cut for a {@code kind}. */
    static List<WritScore.Score> crew(MinecraftServer server, ModuleKind kind, UUID owner) {
        Crews crews = Crews.of(server);
        List<WritScore.Score> out = new ArrayList<>();
        for (WritScore.Score s : get(server).byKind.getOrDefault(kind.id, List.of())) {
            if (s.owner().equals(owner) || crews.same(owner, s.owner())) out.add(s);
        }
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag kinds = new CompoundTag();
        byKind.forEach((kind, list) -> {
            ListTag l = new ListTag();
            for (WritScore.Score s : list) {
                CompoundTag e = new CompoundTag();
                e.putLong("Writ", s.writ());
                e.putUUID("Owner", s.owner());
                e.putDouble("Ink", s.ink());
                e.putInt("Rate", s.rate());
                e.putInt("Cells", s.cells());
                if (s.coil() > 0) e.putDouble("Coil", s.coil());
                l.add(e);
            }
            kinds.put(kind, l);
        });
        tag.put("Kinds", kinds);
        return tag;
    }

    static WritScores load(CompoundTag tag) {
        WritScores d = new WritScores();
        CompoundTag kinds = tag.getCompound("Kinds");
        for (String kind : kinds.getAllKeys()) {
            List<WritScore.Score> list = new ArrayList<>();
            for (Tag t : kinds.getList(kind, Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                if (!e.hasUUID("Owner")) continue;
                list.add(new WritScore.Score(e.getLong("Writ"), e.getUUID("Owner"), e.getDouble("Ink"), e.getInt("Rate"), e.getInt("Cells"), e.getDouble("Coil")));
            }
            d.byKind.put(kind, list);
        }
        return d;
    }
}
