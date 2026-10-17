package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.fight.Rewind;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The fight's damage journal (archivist finale, section 7.2, F9 answer A): from the moment the sky is smashed open,
 * every block the fight changes (ground taken, bleeds, field stations, wall cracks, craters) is written down once with
 * what stood there before (and its block entity's data), and what the fight last left there. The Godbox plays it back
 * ({@code archivist.godbox.Rewinding}), and {@link Rewind#restore} keeps whatever players built since.
 *
 * <p>A world's journal can run to millions of blocks, so it lives in its own files, a page per chunk, under
 * {@code <world>/data/relicforge_archivist/journal/<dimension>/}; pages are read in when the fight touches their chunk
 * and let go a while after, and written with the world's saves.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DamageJournal {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<ResourceKey<Level>, DamageJournal> OPEN = new HashMap<>();
    /** A page untouched this long (ticks) and saved is let go from memory. */
    private static final long IDLE = 6000;

    /** One block's record: what stood there (and its data), and what the fight left. */
    public static final class Entry {
        public final BlockState was;
        @Nullable
        public final CompoundTag data;
        public BlockState left;

        Entry(BlockState was, @Nullable CompoundTag data, BlockState left) {
            this.was = was;
            this.data = data;
            this.left = left;
        }
    }

    private static final class Page {
        final Int2ObjectOpenHashMap<Entry> map = new Int2ObjectOpenHashMap<>();
        long touched;
        boolean dirty;
    }

    private final ServerLevel level;
    private final Path dir;
    private final LongOpenHashSet chunks = new LongOpenHashSet();
    private final Long2ObjectOpenHashMap<Page> pages = new Long2ObjectOpenHashMap<>();
    private long entries;
    private boolean indexDirty;

    private DamageJournal(ServerLevel level) {
        this.level = level;
        String dim = level.dimension().location().toString().replace(':', '_').replace('/', '_');
        this.dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve("relicforge_archivist").resolve("journal").resolve(dim);
        readIndex();
    }

    public static DamageJournal of(ServerLevel level) {
        return OPEN.computeIfAbsent(level.dimension(), k -> new DamageJournal(level));
    }

    // ---- writing ----------------------------------------------------------------------------------------------------

    /** Notes that the fight changed the block at {@code pos} from {@code was} (with {@code data}) to {@code left}. */
    public void note(BlockPos pos, BlockState was, @Nullable CompoundTag data, BlockState left) {
        long c = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        Page p = page(c, true);
        int key = Rewind.key(pos.getX() & 15, pos.getY(), pos.getZ() & 15);
        Entry e = p.map.get(key);
        if (e == null) {
            p.map.put(key, new Entry(was, data, left));
            entries++;
        } else {
            e.left = left;
        }
        p.dirty = true;
        p.touched = level.getGameTime();
    }

    // ---- reading ----------------------------------------------------------------------------------------------------

    /** Whether the fight has already written this block down (its first record, and the data with it, stands). */
    public boolean has(BlockPos pos) {
        Page p = page(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4), false);
        return p != null && p.map.containsKey(Rewind.key(pos.getX() & 15, pos.getY(), pos.getZ() & 15));
    }

    /** Every chunk the fight has touched. */
    public List<Long> chunks() {
        List<Long> out = new ArrayList<>(chunks.size());
        for (long c : chunks) out.add(c);
        return out;
    }

    public int chunkCount() {
        return chunks.size();
    }

    /** Roughly how many blocks are written down (exact for pages read this session). */
    public long size() {
        return entries;
    }

    /** One chunk's records, keyed by {@link Rewind#key}; empty if it has none. */
    public Int2ObjectOpenHashMap<Entry> entries(long chunk) {
        Page p = page(chunk, false);
        return p == null ? new Int2ObjectOpenHashMap<>() : p.map;
    }

    /** Forgets one chunk's page, in memory and on disk (it has been played back). */
    public void forget(long chunk) {
        Page p = pages.remove(chunk);
        if (p != null) entries -= p.map.size();
        if (chunks.remove(chunk)) indexDirty = true;
        try {
            Files.deleteIfExists(file(chunk).toPath());
        } catch (IOException ex) {
            LOG.warn("Archivist journal: couldn't delete page {}: {}", ChunkPos.getX(chunk) + "," + ChunkPos.getZ(chunk), ex.toString());
        }
    }

    /** Forgets the whole journal (test reset, or after the Godbox has played it all back). */
    public void clear() {
        for (long c : chunks()) forget(c);
        pages.clear();
        entries = 0;
        indexDirty = true;
        writeIndex();
    }

    // ---- pages ------------------------------------------------------------------------------------------------------

    @Nullable
    private Page page(long chunk, boolean create) {
        Page p = pages.get(chunk);
        if (p != null) {
            p.touched = level.getGameTime();
            return p;
        }
        if (chunks.contains(chunk)) {
            p = read(chunk);
        } else if (create) {
            p = new Page();
            chunks.add(chunk);
            indexDirty = true;
        } else {
            return null;
        }
        p.touched = level.getGameTime();
        pages.put(chunk, p);
        return p;
    }

    private File file(long chunk) {
        return dir.resolve("c." + ChunkPos.getX(chunk) + "." + ChunkPos.getZ(chunk) + ".nbt").toFile();
    }

    private Page read(long chunk) {
        Page p = new Page();
        File f = file(chunk);
        if (!f.exists()) return p;
        try {
            CompoundTag t = NbtIo.readCompressed(f);
            HolderGetter<Block> blocks = level.holderLookup(Registries.BLOCK);
            ListTag pal = t.getList("Palette", Tag.TAG_COMPOUND);
            BlockState[] palette = new BlockState[pal.size()];
            for (int i = 0; i < palette.length; i++) palette[i] = NbtUtils.readBlockState(blocks, pal.getCompound(i));
            int[] keys = t.getIntArray("Keys"), was = t.getIntArray("Was"), left = t.getIntArray("Left");
            CompoundTag data = t.getCompound("Data");
            for (int i = 0; i < keys.length && i < was.length && i < left.length; i++) {
                String dk = Integer.toString(keys[i]);
                p.map.put(keys[i], new Entry(palette[was[i]], data.contains(dk) ? data.getCompound(dk) : null, palette[left[i]]));
            }
        } catch (IOException | RuntimeException ex) {
            LOG.warn("Archivist journal: couldn't read page {}: {}", f.getName(), ex.toString());
        }
        return p;
    }

    private void write(long chunk, Page p) {
        CompoundTag t = new CompoundTag();
        ListTag pal = new ListTag();
        Map<BlockState, Integer> index = new HashMap<>();
        int n = p.map.size();
        int[] keys = new int[n], was = new int[n], left = new int[n];
        CompoundTag data = new CompoundTag();
        int i = 0;
        for (Int2ObjectOpenHashMap.Entry<Entry> e : p.map.int2ObjectEntrySet()) {
            keys[i] = e.getIntKey();
            was[i] = index.computeIfAbsent(e.getValue().was, s -> {
                pal.add(NbtUtils.writeBlockState(s));
                return pal.size() - 1;
            });
            left[i] = index.computeIfAbsent(e.getValue().left, s -> {
                pal.add(NbtUtils.writeBlockState(s));
                return pal.size() - 1;
            });
            if (e.getValue().data != null) data.put(Integer.toString(keys[i]), e.getValue().data);
            i++;
        }
        t.put("Palette", pal);
        t.putIntArray("Keys", keys);
        t.putIntArray("Was", was);
        t.putIntArray("Left", left);
        t.put("Data", data);
        try {
            Files.createDirectories(dir);
            NbtIo.writeCompressed(t, file(chunk));
            p.dirty = false;
        } catch (IOException ex) {
            LOG.warn("Archivist journal: couldn't write page {}: {}", ChunkPos.getX(chunk) + "," + ChunkPos.getZ(chunk), ex.toString());
        }
    }

    private void readIndex() {
        File f = dir.resolve("index.nbt").toFile();
        if (!f.exists()) return;
        try {
            CompoundTag t = NbtIo.readCompressed(f);
            for (long c : t.getLongArray("Chunks")) chunks.add(c);
            entries = t.getLong("Entries");
        } catch (IOException ex) {
            LOG.warn("Archivist journal: couldn't read its index: {}", ex.toString());
        }
    }

    private void writeIndex() {
        CompoundTag t = new CompoundTag();
        t.putLongArray("Chunks", chunks.toLongArray());
        t.putLong("Entries", entries);
        try {
            Files.createDirectories(dir);
            NbtIo.writeCompressed(t, dir.resolve("index.nbt").toFile());
            indexDirty = false;
        } catch (IOException ex) {
            LOG.warn("Archivist journal: couldn't write its index: {}", ex.toString());
        }
    }

    /** Writes what changed, and lets go of pages nobody has touched in a while. */
    public void save() {
        long now = level.getGameTime();
        var it = pages.long2ObjectEntrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Page p = e.getValue();
            if (p.dirty) write(e.getLongKey(), p);
            if (!p.dirty && now - p.touched > IDLE) it.remove();
        }
        if (indexDirty) writeIndex();
    }

    @SubscribeEvent
    public static void onSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level) {
            DamageJournal j = OPEN.get(level.dimension());
            if (j != null) j.save();
        }
    }

    /**
     * A chunk going to disk takes its page with it: the fight's changes are never saved without the record of them
     * (a crash before the next autosave would otherwise leave damage the Godbox can't undo).
     */
    @SubscribeEvent
    public static void onChunkUnload(net.minecraftforge.event.level.ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        DamageJournal j = OPEN.get(level.dimension());
        if (j == null) return;
        long c = event.getChunk().getPos().toLong();
        Page p = j.pages.get(c);
        if (p != null && p.dirty) {
            j.write(c, p);
            if (j.indexDirty) j.writeIndex();
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        OPEN.clear();
    }

    /** For the command: how much is written down. */
    public String describe() {
        return entries + " blocks in " + chunks.size() + " chunks";
    }
}
