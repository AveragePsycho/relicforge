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
 */
public final class InscriptionData extends SavedData {
    private static final String NAME = "relicforge_inscriptions";

    public record Face(BlockPos pos, Direction face, Inscription inscription) {}

    private final Map<Long, Map<BlockPos, EnumMap<Direction, Inscription>>> byChunk = new HashMap<>();
    /** The last carving order handed out (rf391, {@link Inscription#order}). */
    private long lastOrder;
    /** Bumped whenever a chunk gains its first face or loses its last (rf474, {@link #chunkSetVersion}). */
    private int chunkSetVersion;

    public static InscriptionData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(InscriptionData::load, InscriptionData::new, NAME);
    }

    public Inscription get(BlockPos pos, Direction face) {
        Map<BlockPos, EnumMap<Direction, Inscription>> c = byChunk.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Inscription> faces = c == null ? null : c.get(pos);
        return faces == null ? null : faces.get(face);
    }

    public void put(BlockPos pos, Direction face, Inscription i) {
        // Carving order: kept if it has one (loaded from the save), else the next.
        if (i.order == 0) i.order = ++lastOrder;
        else lastOrder = Math.max(lastOrder, i.order);
        byChunk.computeIfAbsent(ChunkPos.asLong(pos), k -> { chunkSetVersion++; return new HashMap<>(); })
                .computeIfAbsent(pos.immutable(), k -> new EnumMap<>(Direction.class)).put(face, i);
        setDirty();
    }

    public void remove(BlockPos pos, Direction face) {
        Map<BlockPos, EnumMap<Direction, Inscription>> c = byChunk.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Inscription> faces = c == null ? null : c.get(pos);
        if (faces == null || faces.remove(face) == null) return;
        if (faces.isEmpty()) c.remove(pos);
        if (c.isEmpty()) { byChunk.remove(ChunkPos.asLong(pos)); chunkSetVersion++; }
        setDirty();
    }

    /** Every face carved on this block, removed. */
    public List<Face> removeAll(BlockPos pos) {
        Map<BlockPos, EnumMap<Direction, Inscription>> c = byChunk.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Inscription> faces = c == null ? null : c.remove(pos);
        List<Face> out = new ArrayList<>();
        if (faces == null) return out;
        faces.forEach((d, i) -> out.add(new Face(pos.immutable(), d, i)));
        if (c.isEmpty()) { byChunk.remove(ChunkPos.asLong(pos)); chunkSetVersion++; }
        setDirty();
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
        for (Face f : all()) {
            Inscription i = f.inscription();
            if (i.owner.equals(owner) && !i.strokes.isEmpty() && i.worksRole() == null) n++;
        }
        return n;
    }

    /** Module keystones {@code owner} has carved (Runeworks). */
    public int countModules(UUID owner) {
        int n = 0;
        for (Face f : all()) {
            if (!f.inscription().owner.equals(owner) || f.inscription().worksRole() != com.jams.relicforge.core.rune.works.Works.Role.MODULE) continue;
            // rf401: grand works have their own cap (server config), not the awl's module count.
            if (!com.jams.relicforge.core.rune.works.Works.module(f.inscription().compiled().program()).grand()) n++;
        }
        return n;
    }

    /** Grand work keystones {@code owner} has carved (rf401). */
    public int countGrand(UUID owner) {
        int n = 0;
        for (Face f : all()) {
            if (!f.inscription().owner.equals(owner) || f.inscription().worksRole() != com.jams.relicforge.core.rune.works.Works.Role.MODULE) continue;
            if (com.jams.relicforge.core.rune.works.Works.module(f.inscription().compiled().program()).grand()) n++;
        }
        return n;
    }

    /** Anchor keystones {@code owner} has carved (Runeworks, rf391: they're capped apart from other modules). */
    public int countAnchors(UUID owner) {
        int n = 0;
        for (Face f : all()) {
            Inscription i = f.inscription();
            if (i.owner.equals(owner) && i.worksRole() == com.jams.relicforge.core.rune.works.Works.Role.MODULE
                    && com.jams.relicforge.core.rune.works.Works.module(i.compiled().program()) == com.jams.relicforge.core.rune.works.ModuleKind.ANCHOR) n++;
        }
        return n;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Face f : all()) {
            CompoundTag t = f.inscription().save();
            t.putLong("Pos", f.pos().asLong());
            t.putByte("Face", (byte) f.face().get3DDataValue());
            list.add(t);
        }
        tag.put("Faces", list);
        tag.putLong("LastOrder", lastOrder);
        return tag;
    }

    public static InscriptionData load(CompoundTag tag) {
        InscriptionData d = new InscriptionData();
        d.lastOrder = tag.getLong("LastOrder");
        // Faces saved before carving order was kept get theirs after every saved one.
        List<Object[]> unordered = new ArrayList<>();
        for (Tag e : tag.getList("Faces", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) e;
            Inscription i = Inscription.load(t);
            BlockPos pos = BlockPos.of(t.getLong("Pos"));
            Direction face = Direction.from3DDataValue(t.getByte("Face"));
            if (i.order == 0) unordered.add(new Object[] {pos, face, i});
            else d.put(pos, face, i);
        }
        for (Object[] u : unordered) d.put((BlockPos) u[0], (Direction) u[1], (Inscription) u[2]);
        d.setDirty(false);
        return d;
    }
}
