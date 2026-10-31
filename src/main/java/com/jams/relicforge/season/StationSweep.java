package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Crafting stations cleared by a season wipe (`stations`, Jams 2026-10-31): the blocks in tag
 * {@code relicforge:season_stations} (the Hearth, the workshop stations, the Athanor and the lab) are taken out with
 * whatever is in them, nothing dropped. With `stations` alone ClaimPurge does it in the wiped players' claims; with
 * `stations everywhere` this sweeps the whole server, the loaded chunks at once and every other one the first time
 * it loads after, each chunk once (SeasonData.swept), so stations built after the sweep reached a chunk stay.
 * {@code /relicforge season sweep stop} ends a sweep.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StationSweep {
    private StationSweep() {}

    public static final TagKey<Block> STATIONS = TagKey.create(Registries.BLOCK, RelicForge.id("season_stations"));
    private static final int BUDGET = 4, EVERY = 10;
    /** Chunks waiting for their pass, by dimension (not saved: a restart queues them again as they load). */
    private static final Map<String, LinkedHashSet<Long>> PENDING = new HashMap<>();

    /** Takes every station out of {@code chunk}; the station items (for an undo through Owed). */
    static List<ItemStack> clear(ServerLevel level, LevelChunk chunk) {
        List<ItemStack> out = new ArrayList<>();
        List<BlockPos> found = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockEntity> e : chunk.getBlockEntities().entrySet())
            if (e.getValue().getBlockState().is(STATIONS)) found.add(e.getKey().immutable());
        // A station without a block entity (none now, but the tag is a datapack's to fill) is found by its sections.
        if (found.isEmpty() && !anyStationsIn(chunk)) return out;
        if (found.isEmpty()) found.addAll(scan(level, chunk));
        for (BlockPos pos : found) {
            BlockState st = level.getBlockState(pos);
            if (!st.is(STATIONS)) continue;
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof Container c) c.clearContent();
            level.removeBlockEntity(pos); // so its onRemove finds nothing to drop
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            out.add(new ItemStack(st.getBlock()));
        }
        return out;
    }

    private static boolean anyStationsIn(LevelChunk chunk) {
        for (var section : chunk.getSections())
            if (section != null && !section.hasOnlyAir() && section.maybeHas(s -> s.is(STATIONS))) return true;
        return false;
    }

    private static List<BlockPos> scan(ServerLevel level, LevelChunk chunk) {
        List<BlockPos> out = new ArrayList<>();
        ChunkPos cp = chunk.getPos();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < chunk.getSections().length; i++) {
            var section = chunk.getSections()[i];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(s -> s.is(STATIONS))) continue;
            int y0 = level.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
                if (section.getBlockState(x, y, z).is(STATIONS)) out.add(m.set(cp.getMinBlockX() + x, y0 + y, cp.getMinBlockZ() + z).immutable());
        }
        return out;
    }

    // --- the server-wide sweep ----------------------------------------------------------------------------------------

    /** Starts (or restarts) the sweep: every loaded chunk queued now, the rest as they load. */
    static void start(MinecraftServer server, String by) {
        SeasonData d = SeasonData.of(server);
        d.sweepBy = by;
        d.swept.clear();
        d.setDirty();
        PENDING.clear();
        for (ServerLevel level : server.getAllLevels()) {
            // The chunks loaded now are those round the players (ChunkMap's own list isn't open to us); any other
            // loaded one is queued as soon as it loads again, and a restart reloads everything.
            LinkedHashSet<Long> q = PENDING.computeIfAbsent(level.dimension().location().toString(), k -> new LinkedHashSet<>());
            int r = server.getPlayerList().getViewDistance() + 1;
            for (var p : level.players()) {
                ChunkPos at = p.chunkPosition();
                for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
                    if (level.getChunkSource().getChunkNow(at.x + dx, at.z + dz) != null) q.add(ChunkPos.asLong(at.x + dx, at.z + dz));
            }
        }
        SeasonLog.write(server, "station sweep started everywhere by " + by);
    }

    static boolean stop(MinecraftServer server) {
        SeasonData d = SeasonData.of(server);
        if (d.sweepBy == null) return false;
        SeasonLog.write(server, "station sweep (started by " + d.sweepBy + ") stopped after " + count(d) + " chunks");
        d.sweepBy = null;
        d.swept.clear();
        d.setDirty();
        PENDING.clear();
        return true;
    }

    static int count(SeasonData d) {
        int n = 0;
        for (Set<Long> s : d.swept.values()) n += s.size();
        return n;
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk c)) return;
        SeasonData d = SeasonData.of(level.getServer());
        if (d.sweepBy == null) return;
        String dim = level.dimension().location().toString();
        Set<Long> done = d.swept.get(dim);
        long key = c.getPos().toLong();
        if (done == null || !done.contains(key)) PENDING.computeIfAbsent(dim, k -> new LinkedHashSet<>()).add(key);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.getGameTime() % EVERY != 7) return;
        String dim = level.dimension().location().toString();
        LinkedHashSet<Long> q = PENDING.get(dim);
        if (q == null || q.isEmpty()) return;
        SeasonData d = SeasonData.of(level.getServer());
        if (d.sweepBy == null) {
            PENDING.clear();
            return;
        }
        int budget = BUDGET, cleared = 0;
        for (Iterator<Long> it = q.iterator(); it.hasNext() && budget > 0; ) {
            long key = it.next();
            ChunkPos cp = new ChunkPos(key);
            LevelChunk chunk = level.getChunkSource().getChunkNow(cp.x, cp.z);
            it.remove();
            if (chunk == null) continue; // unloaded again before its turn: queued again when it next loads
            budget--;
            cleared += clear(level, chunk).size();
            d.swept.computeIfAbsent(dim, k -> new HashSet<>()).add(key);
            d.setDirty();
        }
        if (cleared > 0) SeasonLog.write(level.getServer(), "station sweep cleared " + cleared + " station(s) in " + dim);
    }
}
