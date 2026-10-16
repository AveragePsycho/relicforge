package com.jams.relicforge.blight;

import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.Errands;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The structures a Delve could ask for near where books were opened, by dimension and cell (rf399). Looking for them
 * is a /locate per structure, which loads and even generates chunks, so it was a long stall the first time the Ledger
 * opened after a restart: now each open only queues a search, one structure is looked for per server tick, and what
 * was found is saved with the world so a restart doesn't look again.
 */
final class DelveSites extends SavedData {
    private static final String NAME = "relicforge_delve_sites";

    /** One site found: which structure, and where. */
    record Site(String structure, int x, int y, int z) {}

    /** What one cell's search found, and when. */
    record Cell(long at, String dim, List<Site> sites) {
        List<Board.Offer> offers() {
            List<Board.Offer> out = new ArrayList<>();
            for (Site s : sites) out.add(Errands.delve(s.structure, dim, s.x, s.y, s.z));
            return out;
        }
    }

    /** A search under way: the structures still to look for, one a tick. */
    private static final class Search {
        final String cell;
        final ResourceKey<Level> dim;
        final BlockPos at;
        final Iterator<String> next = Errands.STRUCTURES.keySet().iterator();
        final List<Site> found = new ArrayList<>();

        Search(String cell, ResourceKey<Level> dim, BlockPos at) {
            this.cell = cell;
            this.dim = dim;
            this.at = at;
        }
    }

    final Map<String, Cell> cells = new LinkedHashMap<>();
    private final ArrayDeque<Search> searches = new ArrayDeque<>();

    static DelveSites of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(DelveSites::load, DelveSites::new, NAME);
    }

    /** Whether {@code cell} has a search waiting or under way. */
    boolean searching(String cell) {
        for (Search s : searches) if (s.cell.equals(cell)) return true;
        return false;
    }

    void queue(String cell, ResourceKey<Level> dim, BlockPos at) {
        if (!searching(cell)) searches.add(new Search(cell, dim, at.immutable()));
    }

    /** Looks for the next structure of the oldest search; true when a search finished this tick. */
    boolean step(MinecraftServer server, long now, int chunks, int keep, int max) {
        Search s = searches.peek();
        if (s == null) return false;
        ServerLevel level = server.getLevel(s.dim);
        if (level == null) {
            searches.poll();
            return false;
        }
        if (s.next.hasNext()) {
            String id = s.next.next();
            var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
            Optional<Holder.Reference<Structure>> h = reg.getHolder(ResourceKey.create(Registries.STRUCTURE, new ResourceLocation(id)));
            // A structure this world never places (a fortress in the overworld) costs nothing to skip.
            if (h.isPresent() && !level.getChunkSource().getGeneratorState().getPlacementsForStructure(h.get()).isEmpty()) {
                try {
                    Pair<BlockPos, Holder<Structure>> hit = level.getChunkSource().getGenerator()
                            .findNearestMapStructure(level, HolderSet.direct(h.get()), s.at, chunks, false);
                    if (hit != null) s.found.add(new Site(id, hit.getFirst().getX(), hit.getFirst().getY(), hit.getFirst().getZ()));
                } catch (RuntimeException ignored) {
                    // a modded structure that can't be located: no Delve for it
                }
            }
            if (s.next.hasNext()) return false;
        }
        searches.poll();
        s.found.sort(Comparator.comparingDouble(f -> {
            double dx = f.x - s.at.getX(), dz = f.z - s.at.getZ();
            return dx * dx + dz * dz;
        }));
        cells.remove(s.cell);
        cells.put(s.cell, new Cell(now, s.dim.location().toString(), List.copyOf(s.found.subList(0, Math.min(keep, s.found.size())))));
        while (cells.size() > max) cells.remove(cells.keySet().iterator().next());
        setDirty();
        return true;
    }

    private static DelveSites load(CompoundTag t) {
        DelveSites d = new DelveSites();
        ListTag cs = t.getList("Cells", Tag.TAG_COMPOUND);
        for (int i = 0; i < cs.size(); i++) {
            CompoundTag c = cs.getCompound(i);
            List<Site> sites = new ArrayList<>();
            ListTag ss = c.getList("Sites", Tag.TAG_COMPOUND);
            for (int j = 0; j < ss.size(); j++) {
                CompoundTag s = ss.getCompound(j);
                sites.add(new Site(s.getString("Structure"), s.getInt("X"), s.getInt("Y"), s.getInt("Z")));
            }
            d.cells.put(c.getString("Cell"), new Cell(c.getLong("At"), c.getString("Dim"), List.copyOf(sites)));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        ListTag cs = new ListTag();
        for (Map.Entry<String, Cell> e : cells.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putString("Cell", e.getKey());
            c.putLong("At", e.getValue().at());
            c.putString("Dim", e.getValue().dim());
            ListTag ss = new ListTag();
            for (Site s : e.getValue().sites()) {
                CompoundTag st = new CompoundTag();
                st.putString("Structure", s.structure());
                st.putInt("X", s.x());
                st.putInt("Y", s.y());
                st.putInt("Z", s.z());
                ss.add(st);
            }
            c.put("Sites", ss);
            cs.add(c);
        }
        t.put("Cells", cs);
        return t;
    }
}
