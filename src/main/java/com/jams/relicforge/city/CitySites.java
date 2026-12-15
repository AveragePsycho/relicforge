package com.jams.relicforge.city;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.city.SiteMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * Site lookup for outbreak cities (zombie outbreak brief C, "site lookup"): which kind of building a block stands in
 * (hospital, military, metro, sewer, home ...), for strains, spawns and city dressing. Ground Zero builds its cities in
 * code with no structure pieces, so the site is read from what it does leave: each building's containers are given a
 * loot table named for the building ({@code groundzero:chests/hospital}). The first time a city chunk loads, its
 * containers' tables are read once and kept per chunk ({@link SiteMap} marks) in this level's saved data; a lookup is a
 * few map reads, nothing per tick.
 *
 * <p>Checked against groundzero 1.4.0 (2026-12-15): its {@code build.Loot.place} puts a vanilla chest or barrel and
 * calls {@code RandomizableContainerBlockEntity.setLootTable(groundzero:chests/<kind>)} during generation, and also
 * writes the kind into the container's Forge data under {@code groundzero_table}, which survives opening. Reading is
 * spread over level ticks ({@link #PER_TICK} chunks a tick) and asks only the vanilla container class, the saved
 * {@code LootTable} key and that data key, so a Ground Zero update that changes its internals leaves this reading
 * nothing (sites {@link CitySite#NONE}, strains by biome only), never a crash.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CitySites extends SavedData {
    static final String NAME = RelicForge.MODID + "_city_sites";
    /** Forge-data key Ground Zero 1.4.0 leaves on every city container it places: the chest kind (survives opening). */
    static final String GZ_KIND_KEY = "groundzero_table";
    /** City chunks read per level tick. */
    static final int PER_TICK = 4;

    /** Marks per read chunk (an empty array: read, nothing in it). */
    final Long2ObjectOpenHashMap<int[]> marks = new Long2ObjectOpenHashMap<>();

    /** Chunks loaded and waiting to be read, per level (this server's memory). */
    private static final Map<ServerLevel, LongLinkedOpenHashSet> PENDING = new HashMap<>();

    public static CitySites of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(CitySites::load, CitySites::new, NAME);
    }

    /** The site at {@code pos}: {@link CitySite#NONE} outside cities, on open street, or in a building read too late. */
    public static CitySite at(ServerLevel level, BlockPos pos) {
        CitySites d = of(level);
        if (d.marks.isEmpty()) return CitySite.NONE;
        return SiteMap.at(pos.getX(), pos.getY(), pos.getZ(), d.marks::get);
    }

    /** Whether the chunk has been read. */
    public static boolean read(ServerLevel level, ChunkPos chunk) {
        return of(level).marks.containsKey(chunk.toLong());
    }

    /** Reads a chunk now (also used by tests and {@code /relicforge city site}): its containers' sites. */
    public static int[] read(ServerLevel level, LevelChunk chunk) {
        int[] found = scan(chunk);
        CitySites d = of(level);
        d.marks.put(chunk.getPos().toLong(), found);
        d.setDirty();
        return found;
    }

    /** Forgets a chunk's reading (tests, and a re-read on demand). */
    public static void forget(ServerLevel level, ChunkPos chunk) {
        CitySites d = of(level);
        if (d.marks.remove(chunk.toLong()) != null) d.setDirty();
    }

    static int[] scan(LevelChunk chunk) {
        int[] out = new int[8];
        int n = 0;
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (!(be instanceof RandomizableContainerBlockEntity)) continue;
            CitySite s;
            try {
                CompoundTag tag = be.saveWithoutMetadata();
                if (tag.contains(RandomizableContainerBlockEntity.LOOT_TABLE_TAG, Tag.TAG_STRING))
                    s = CitySite.fromTable(tag.getString(RandomizableContainerBlockEntity.LOOT_TABLE_TAG));
                else s = CitySite.NONE;
                // Opened already: Ground Zero also writes the kind into the container's Forge data, and that stays.
                if (s == CitySite.NONE) {
                    String kind = be.getPersistentData().getString(GZ_KIND_KEY);
                    if (!kind.isEmpty()) s = CitySite.fromTable("groundzero:" + (kind.startsWith("chests/") ? kind : "chests/" + kind));
                }
            } catch (RuntimeException e) {
                continue;
            }
            if (s == CitySite.NONE) continue;
            BlockPos p = be.getBlockPos();
            if (n == out.length) out = java.util.Arrays.copyOf(out, n * 2);
            out[n++] = SiteMap.pack(s, p.getX() & 15, p.getZ() & 15, p.getY());
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /** A city chunk is one whose surface (or middle) stands in a city biome. Sewers and metro lie under cave biomes. */
    static boolean cityChunk(LevelChunk c) {
        ChunkPos cp = c.getPos();
        int x = cp.getMiddleBlockX(), z = cp.getMiddleBlockZ();
        int y = c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        return c.getNoiseBiome(x >> 2, y >> 2, z >> 2).is(CityBiomes.OUTBREAK_CITY);
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk)) return;
        if (!CityBiomes.exist(level.getServer())) return;
        long key = event.getChunk().getPos().toLong();
        if (of(level).marks.containsKey(key)) return;
        PENDING.computeIfAbsent(level, k -> new LongLinkedOpenHashSet()).add(key);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        LongLinkedOpenHashSet q = PENDING.get(level);
        if (q == null || q.isEmpty()) return;
        CitySites d = null;
        for (int i = 0; i < PER_TICK && !q.isEmpty(); i++) {
            long key = q.removeFirstLong();
            LevelChunk c = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (c == null || !cityChunk(c)) continue;
            if (d == null) d = of(level);
            if (d.marks.containsKey(key)) continue;
            d.marks.put(key, scan(c));
            d.setDirty();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) PENDING.remove(level);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Long2ObjectOpenHashMap.Entry<int[]> e : marks.long2ObjectEntrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("K", e.getLongKey());
            if (e.getValue().length > 0) c.putIntArray("M", e.getValue());
            list.add(c);
        }
        tag.put("Chunks", list);
        return tag;
    }

    static CitySites load(CompoundTag tag) {
        CitySites d = new CitySites();
        for (Tag t : tag.getList("Chunks", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            d.marks.put(c.getLong("K"), c.getIntArray("M"));
        }
        return d;
    }
}
