package com.jams.relicforge.blight;

import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.Errands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The structures a Delve could ask for near where books were opened, by dimension and cell (rf399). Looking for them
 * is a /locate per structure, which loads and even generates chunks, so it was a long stall the first time the Ledger
 * opened after a restart: now each open only queues a search, worked through a couple of milliseconds a server tick
 * (rf496: one /locate a tick still stalled 18 s), and what was found is saved with the world so a restart doesn't look
 * again.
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

    /** A search under way: the structures still to look for, and the places the current one could stand, nearest first. */
    private static final class Search {
        final String cell;
        final ResourceKey<Level> dim;
        final BlockPos at;
        final Iterator<String> next = Errands.STRUCTURES.keySet().iterator();
        final List<Site> found = new ArrayList<>();
        String id;
        Structure structure;
        final ArrayDeque<Spot> spots = new ArrayDeque<>();

        Search(String cell, ResourceKey<Level> dim, BlockPos at) {
            this.cell = cell;
            this.dim = dim;
            this.at = at;
        }
    }

    /** A chunk where the current structure could start, and how its placement names the spot. */
    private record Spot(StructurePlacement placement, ChunkPos chunk) {}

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

    /**
     * Works through the oldest search for up to {@code budgetNanos} (at least one place a tick); true when a search
     * finished this tick. A vanilla /locate here stalled the server for 18 s (2026-10-22 Spark profile): its radius
     * counts placement cells, not chunks, so a desert pyramid with no desert near looked through 2,401 cells, each
     * running the terrain noise. Now only the places within {@code chunks} are tried, nearest first, a few a tick.
     */
    boolean step(MinecraftServer server, long now, int chunks, int keep, int max, long budgetNanos) {
        Search s = searches.peek();
        if (s == null) return false;
        ServerLevel level = server.getLevel(s.dim);
        if (level == null) {
            searches.poll();
            return false;
        }
        long until = System.nanoTime() + budgetNanos;
        do {
            if (s.spots.isEmpty()) {
                if (!s.next.hasNext()) break;
                begin(level, s, s.next.next(), chunks);
                continue;
            }
            Spot spot = s.spots.poll();
            BlockPos hit = null;
            try {
                hit = startsAt(level, s.structure, spot);
            } catch (RuntimeException ignored) {
                // a modded structure that can't be located: no Delve for it
            }
            if (hit != null) {
                s.found.add(new Site(s.id, hit.getX(), hit.getY(), hit.getZ()));
                s.spots.clear();
            }
        } while (System.nanoTime() < until);
        if (!s.spots.isEmpty() || s.next.hasNext()) return false;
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

    /** Lists the chunks within {@code chunks} of the search where structure {@code id} could start, nearest first. */
    private static void begin(ServerLevel level, Search s, String id, int chunks) {
        s.id = id;
        s.structure = null;
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Optional<Holder.Reference<Structure>> h = reg.getHolder(ResourceKey.create(Registries.STRUCTURE, new ResourceLocation(id)));
        if (h.isEmpty()) return;
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        // A structure this world never places (a fortress in the overworld) has no placements, so costs nothing.
        List<StructurePlacement> placements = state.getPlacementsForStructure(h.get());
        if (placements.isEmpty()) return;
        s.structure = h.get().value();
        int cx = SectionPos.blockToSectionCoord(s.at.getX()), cz = SectionPos.blockToSectionCoord(s.at.getZ());
        long reach = (long) chunks * chunks;
        List<Spot> spots = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (StructurePlacement p : placements) {
            if (p instanceof RandomSpreadStructurePlacement r) {
                int sp = r.spacing();
                for (int gx = Math.floorDiv(cx - chunks, sp); gx <= Math.floorDiv(cx + chunks, sp); gx++) {
                    for (int gz = Math.floorDiv(cz - chunks, sp); gz <= Math.floorDiv(cz + chunks, sp); gz++) {
                        ChunkPos c = r.getPotentialStructureChunk(state.getLevelSeed(), gx, gz);
                        if (near(c, cx, cz, reach) && seen.add(c.toLong())) spots.add(new Spot(p, c));
                    }
                }
            } else if (p instanceof ConcentricRingsStructurePlacement ring) {
                List<ChunkPos> at = state.getRingPositionsFor(ring);
                if (at != null) for (ChunkPos c : at) if (near(c, cx, cz, reach) && seen.add(c.toLong())) spots.add(new Spot(p, c));
            }
            // other (modded) placements can't be walked cheaply: no Delve for them
        }
        spots.sort(Comparator.comparingLong(sp -> dist(sp.chunk(), cx, cz)));
        s.spots.addAll(spots);
    }

    private static boolean near(ChunkPos c, int cx, int cz, long reach) {
        return dist(c, cx, cz) <= reach;
    }

    private static long dist(ChunkPos c, int cx, int cz) {
        long dx = c.x - cx, dz = c.z - cz;
        return dx * dx + dz * dz;
    }

    /** Where {@code structure} starts in {@code spot}'s chunk, or null; as vanilla's /locate checks one place. */
    private static BlockPos startsAt(ServerLevel level, Structure structure, Spot spot) {
        ChunkPos c = spot.chunk();
        if (!spot.placement().isStructureChunk(level.getChunkSource().getGeneratorState(), c.x, c.z)) return null;
        StructureManager manager = level.structureManager();
        StructureCheckResult r = manager.checkStructurePresence(c, structure, false);
        if (r == StructureCheckResult.START_NOT_PRESENT) return null;
        if (r == StructureCheckResult.START_PRESENT) return spot.placement().getLocatePos(c);
        ChunkAccess chunk = level.getChunk(c.x, c.z, ChunkStatus.STRUCTURE_STARTS);
        StructureStart start = manager.getStartForStructure(SectionPos.bottomOf(chunk), structure, chunk);
        return start != null && start.isValid() ? spot.placement().getLocatePos(start.getChunkPos()) : null;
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
