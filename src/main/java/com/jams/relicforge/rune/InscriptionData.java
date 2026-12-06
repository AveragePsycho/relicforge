package com.jams.relicforge.rune;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every carved face in one level (rf90), by block and face, indexed by chunk so a player coming into
 * range can be sent that chunk's. The block itself is untouched: breaking it loses the carving.
 * <p>
 * Audit 2026-10-25 (P3): faces are also indexed by owner, so a carver's caps count only their own faces, and wild
 * traps are saved apart ({@link Wild}, {@code relicforge_wild_traps}), so works marking this dirty every cycle
 * don't rewrite every trap in the world on each autosave.
 */
public final class InscriptionData extends SavedData {
    private static final String NAME = "relicforge_inscriptions";

    public record Face(BlockPos pos, Direction face, Inscription inscription) {}

    private static final String WILD_NAME = "relicforge_wild_traps";

    private final Map<Long, Map<BlockPos, EnumMap<Direction, Inscription>>> byChunk = new HashMap<>();
    /** Every face by its owner (wild traps under {@link Inscription#WILD}). */
    private final Map<UUID, Map<Inscription, Face>> byOwner = new HashMap<>();
    /** The wild traps' own save, set once loaded. */
    private Wild wild;
    /** The last carving order handed out (rf391, {@link Inscription#order}). */
    private long lastOrder;
    /** Bumped whenever a chunk gains its first face or loses its last (rf474, {@link #chunkSetVersion}). */
    private int chunkSetVersion;

    public static InscriptionData get(ServerLevel level) {
        InscriptionData d = level.getDataStorage().computeIfAbsent(InscriptionData::load, InscriptionData::new, NAME);
        if (d.wild == null) {
            // Wild traps load into this one index; a save from before they were kept apart had them in the main file.
            boolean hadWild = d.byOwner.containsKey(Inscription.WILD);
            d.wild = level.getDataStorage().computeIfAbsent(t -> Wild.load(d, t), () -> new Wild(d), WILD_NAME);
            if (hadWild) {
                d.wild.setDirty();
                d.setDirty();
            }
        }
        return d;
    }

    /** Marks the save that holds {@code i} as changed: the wild traps' own for a wild trap, else this one. */
    public void changed(Inscription i) {
        if (i.wild() && wild != null) wild.setDirty();
        else setDirty();
    }

    private void index(BlockPos pos, Direction face, Inscription i) {
        byOwner.computeIfAbsent(i.owner, k -> new java.util.IdentityHashMap<>()).put(i, new Face(pos, face, i));
    }

    private void unindex(Inscription i) {
        Map<Inscription, Face> m = byOwner.get(i.owner);
        if (m != null && m.remove(i) != null && m.isEmpty()) byOwner.remove(i.owner);
    }

    /** The faces {@code owner} has carved in this level (a copy). */
    public List<Face> owned(UUID owner) {
        Map<Inscription, Face> m = byOwner.get(owner);
        return m == null ? List.of() : new ArrayList<>(m.values());
    }

    public Inscription get(BlockPos pos, Direction face) {
        Map<BlockPos, EnumMap<Direction, Inscription>> c = byChunk.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Inscription> faces = c == null ? null : c.get(pos);
        return faces == null ? null : faces.get(face);
    }

    /** Whether any face of this block is carved (wild traps included). */
    public boolean carved(BlockPos pos) {
        Map<BlockPos, EnumMap<Direction, Inscription>> c = byChunk.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Inscription> faces = c == null ? null : c.get(pos);
        return faces != null && !faces.isEmpty();
    }

    public void put(BlockPos pos, Direction face, Inscription i) {
        // Carving order: kept if it has one (loaded from the save), else the next.
        if (i.order == 0) i.order = ++lastOrder;
        else lastOrder = Math.max(lastOrder, i.order);
        Inscription was = byChunk.computeIfAbsent(ChunkPos.asLong(pos), k -> { chunkSetVersion++; return new HashMap<>(); })
                .computeIfAbsent(pos.immutable(), k -> new EnumMap<>(Direction.class)).put(face, i);
        if (was != null && was != i) {
            unindex(was);
            changed(was);
        }
        index(pos.immutable(), face, i);
        changed(i);
    }

    public void remove(BlockPos pos, Direction face) {
        Map<BlockPos, EnumMap<Direction, Inscription>> c = byChunk.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Inscription> faces = c == null ? null : c.get(pos);
        Inscription was = faces == null ? null : faces.remove(face);
        if (was == null) return;
        unindex(was);
        if (faces.isEmpty()) c.remove(pos);
        if (c.isEmpty()) { byChunk.remove(ChunkPos.asLong(pos)); chunkSetVersion++; }
        changed(was);
    }

    /** Every face carved on this block, removed. */
    public List<Face> removeAll(BlockPos pos) {
        Map<BlockPos, EnumMap<Direction, Inscription>> c = byChunk.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Inscription> faces = c == null ? null : c.remove(pos);
        List<Face> out = new ArrayList<>();
        if (faces == null) return out;
        faces.forEach((d, i) -> {
            out.add(new Face(pos.immutable(), d, i));
            unindex(i);
            changed(i);
        });
        if (c.isEmpty()) { byChunk.remove(ChunkPos.asLong(pos)); chunkSetVersion++; }
        return out;
    }

    public boolean isEmpty() {
        return byChunk.isEmpty();
    }

    public List<Face> inChunk(long chunk) {
        List<Face> out = new ArrayList<>();
        Map<BlockPos, EnumMap<Direction, Inscription>> c = byChunk.get(chunk);
        if (c != null) c.forEach((p, faces) -> faces.forEach((d, i) -> out.add(new Face(p, d, i))));
        return out;
    }

    /** Changes whenever {@link #chunks()} would list a different set, so callers can keep their copy. */
    public int chunkSetVersion() {
        return chunkSetVersion;
    }

    /** The chunks that hold any faces (a copy, safe to change the data while walking it). */
    public List<Long> chunks() {
        return new ArrayList<>(byChunk.keySet());
    }

    public List<Face> all() {
        List<Face> out = new ArrayList<>();
        for (long chunk : byChunk.keySet()) out.addAll(inChunk(chunk));
        return out;
    }

    /** Faces {@code owner} has runes cut into, but for works faces (Runeworks: modules have their own cap, ports and grooves none). */
    public int countOwned(UUID owner) {
        int n = 0;
        for (Face f : owned(owner)) {
            Inscription i = f.inscription();
            if (!i.strokes.isEmpty() && i.worksRole() == null) n++;
        }
        return n;
    }

    /** Module keystones {@code owner} has carved (Runeworks). */
    public int countModules(UUID owner) {
        int n = 0;
        for (Face f : owned(owner)) {
            if (f.inscription().worksRole() != com.jams.relicforge.core.rune.works.Works.Role.MODULE) continue;
            // rf401: grand works have their own cap (server config), not the awl's module count.
            if (!com.jams.relicforge.core.rune.works.Works.module(f.inscription().compiled().program()).grand()) n++;
        }
        return n;
    }

    /** Grand work keystones {@code owner} has carved (rf401). */
    public int countGrand(UUID owner) {
        int n = 0;
        for (Face f : owned(owner)) {
            if (f.inscription().worksRole() != com.jams.relicforge.core.rune.works.Works.Role.MODULE) continue;
            if (com.jams.relicforge.core.rune.works.Works.module(f.inscription().compiled().program()).grand()) n++;
        }
        return n;
    }

    /** Anchor keystones {@code owner} has carved (Runeworks, rf391: they're capped apart from other modules). */
    public int countAnchors(UUID owner) {
        int n = 0;
        for (Face f : owned(owner)) {
            Inscription i = f.inscription();
            if (i.worksRole() == com.jams.relicforge.core.rune.works.Works.Role.MODULE
                    && com.jams.relicforge.core.rune.works.Works.module(i.compiled().program()) == com.jams.relicforge.core.rune.works.ModuleKind.ANCHOR) n++;
        }
        return n;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Face f : all()) if (!f.inscription().wild()) list.add(save(f));
        tag.put("Faces", list);
        tag.putLong("LastOrder", lastOrder);
        return tag;
    }

    private static CompoundTag save(Face f) {
        CompoundTag t = f.inscription().save();
        t.putLong("Pos", f.pos().asLong());
        t.putByte("Face", (byte) f.face().get3DDataValue());
        return t;
    }

    public static InscriptionData load(CompoundTag tag) {
        InscriptionData d = new InscriptionData();
        d.lastOrder = tag.getLong("LastOrder");
        d.read(tag);
        d.setDirty(false);
        return d;
    }

    private void read(CompoundTag tag) {
        // Faces saved before carving order was kept get theirs after every saved one.
        List<Object[]> unordered = new ArrayList<>();
        for (Tag e : tag.getList("Faces", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) e;
            Inscription i = Inscription.load(t);
            BlockPos pos = BlockPos.of(t.getLong("Pos"));
            Direction face = Direction.from3DDataValue(t.getByte("Face"));
            if (i.order == 0) unordered.add(new Object[] {pos, face, i});
            else put(pos, face, i);
        }
        for (Object[] u : unordered) put((BlockPos) u[0], (Direction) u[1], (Inscription) u[2]);
    }

    /** The wild traps' own save: the faces of {@link Inscription#WILD} in its level's index, written apart. */
    static final class Wild extends SavedData {
        private final InscriptionData of;

        Wild(InscriptionData of) {
            this.of = of;
        }

        static Wild load(InscriptionData of, CompoundTag tag) {
            Wild w = new Wild(of);
            of.read(tag);
            of.setDirty(false);
            return w;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (Face f : of.owned(Inscription.WILD)) list.add(InscriptionData.save(f));
            tag.put("Faces", list);
            return tag;
        }
    }
}
