package com.jams.relicforge.realm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.realm.PlacedIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The blocks players placed, per dimension (rf67, {@link PlacedIndex}): a placement by a player marks
 * the spot, and breaking it (or an explosion taking it) clears the mark. A fold's regrowth skips
 * marked spots, so the world grows back what nature put there and never a copy of someone's build.
 * <p>
 * Polish package 4: the marks are saved inside each chunk ({@code relicforge_placed} in its data, as
 * {@code BackroomsShuffle} keeps its stamps), held in memory only while the chunk is loaded, so a long-running
 * server no longer keeps (and rewrites, every autosave) one file of every block anyone ever placed. The
 * dimension's own file keeps just which chunks have marks; asking about one that isn't loaded answers
 * "built" (see {@link PlacedIndex}). Pistons carry marks along; a mark whose block has gone (a quarry, another
 * mod) is dropped when its chunk saves. Worlds saved before keep their old file until each chunk has loaded
 * once and taken its marks.
 * <p>
 * rf544: a chunk where players have set {@link PlacedIndex#SETTLED_AT} blocks or more is settled, for good: the
 * Blight never roots near it, nor grows, takes over or builds in it ({@link #spared}). It is kept in the dimension's
 * file, so it holds even when the build has been taken down again. A chunk built up inside a living Hive's territory
 * (a siege tower, a bridge to its Heart) doesn't settle: its blocks are still spared one by one.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PlacedBlocks extends SavedData {
    private static final String NAME = "relicforge_placed";
    /** The key in a chunk's data. */
    private static final String TAG = "relicforge_placed";

    /** Each loaded dimension's marks by its id (a chunk's data load doesn't say which level it's in). */
    private static final Map<String, PlacedBlocks> BY_LEVEL = new ConcurrentHashMap<>();

    private final PlacedIndex index = new PlacedIndex();
    /** Marks from the old one-file save (before polish package 4), handed to each chunk as it loads. */
    private PlacedIndex legacy;
    /** The dimension these are of (so a change can flag its chunk for saving). */
    private ServerLevel level;
    /** Settled chunks by key (rf544): kept for good. */
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet settled = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    public static PlacedBlocks get(ServerLevel level) {
        PlacedBlocks d = level.getDataStorage().computeIfAbsent(PlacedBlocks::load, PlacedBlocks::new, NAME);
        d.level = level;
        return d;
    }

    public boolean placed(BlockPos pos) {
        return index.contains(pos.getX(), pos.getY(), pos.getZ())
                || legacy != null && legacy.contains(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Whether players built anything in the columns x0..x1, z0..z1 (inclusive). */
    public boolean anyIn(int x0, int z0, int x1, int z1) {
        return index.anyIn(x0, z0, x1, z1) || legacy != null && legacy.anyIn(x0, z0, x1, z1);
    }

    public void mark(BlockPos pos) {
        int before = index.builtChunks();
        if (!index.add(pos.getX(), pos.getY(), pos.getZ())) return;
        changed(pos, before);
        long k = PlacedIndex.chunkOf(pos.getX(), pos.getZ());
        if (index.settles(k)) settle(k, pos);
    }

    // --- settled chunks (rf544) ------------------------------------------------------------------

    /** Whether the chunk {@code pos} is in is settled. */
    public boolean settled(BlockPos pos) {
        return settled.contains(PlacedIndex.chunkOf(pos.getX(), pos.getZ()));
    }

    /** Whether any chunk within {@code r} blocks (as a square) of column ({@code x}, {@code z}) is settled. */
    public boolean settledNear(int x, int z, int r) {
        return settledIn(x - r, z - r, x + r, z + r);
    }

    /** Whether any chunk the columns x0..x1, z0..z1 (inclusive) reach is settled. */
    public boolean settledIn(int x0, int z0, int x1, int z1) {
        if (settled.isEmpty()) return false;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) if (settled.contains(PlacedIndex.chunkKey(cx, cz))) return true;
        return false;
    }

    /** Whether the Blight must leave the block at {@code pos} be: a player set it, or its chunk is settled. */
    public boolean spared(BlockPos pos) {
        return settled(pos) || placed(pos);
    }

    /** How many chunks of this dimension are settled. */
    public int settledChunks() {
        return settled.size();
    }

    /** The chunk has enough of players' blocks to settle: it does, unless it's being built up inside a Hive's territory. */
    private void settle(long key, BlockPos at) {
        if (settled.contains(key) || level == null) return;
        if (level.getServer().isSameThread() && com.jams.relicforge.blight.Hives.of(level).at(at.getX() + 0.5, at.getY(), at.getZ() + 0.5) != null) return;
        settled.add(key);
        setDirty();
    }

    public void unmark(BlockPos pos) {
        int before = index.builtChunks();
        boolean gone = index.remove(pos.getX(), pos.getY(), pos.getZ());
        if (legacy != null && legacy.remove(pos.getX(), pos.getY(), pos.getZ())) {
            gone = true;
            setDirty();
        }
        if (gone) changed(pos, before);
    }

    /** The chunk saves its marks next time; the dimension's file only when the set of built chunks changed. */
    private void changed(BlockPos pos, int before) {
        ChunkAccess c = level == null ? null : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (c != null) c.setUnsaved(true);
        if (index.builtChunks() != before) setDirty();
    }

    private static String id(Level level) {
        return level.dimension().location().toString();
    }

    private static long key(ChunkPos p) {
        return PlacedIndex.chunkKey(p.x, p.z);
    }

    // --- placing and breaking --------------------------------------------------------------------

    /** Covers multi-block placements too (beds, doors): their event is a subclass and lists every part. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        // FakePlayers (deployers, placers) count: a fold mustn't copy what a machine built either.
        if (event.isCanceled() || !(event.getEntity() instanceof Player) || !(event.getLevel() instanceof ServerLevel level)) return;
        PlacedBlocks data = get(level);
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (BlockSnapshot s : multi.getReplacedBlockSnapshots()) data.mark(s.getPos());
        } else {
            data.mark(event.getPos());
        }
        // A bed is a home (tone-down T8): its chunk settles at once.
        if (event.getPlacedBlock().getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
            long k = PlacedIndex.chunkOf(event.getPos().getX(), event.getPos().getZ());
            data.settle(k, event.getPos());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level) get(level).unmark(event.getPos());
    }

    @SubscribeEvent
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        PlacedBlocks data = get(level);
        for (BlockPos p : event.getAffectedBlocks()) data.unmark(p);
    }

    /** A piston carries the marks of the blocks it moves; what it breaks loses its mark. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPiston(PistonEvent.Pre event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)) return;
        PlacedBlocks data = get(level);
        PistonStructureResolver moving = event.getStructureHelper();
        if (moving == null || !moving.resolve()) return;
        for (BlockPos p : moving.getToDestroy()) data.unmark(p);
        Direction dir = moving.getPushDirection();
        List<BlockPos> marked = new ArrayList<>();
        for (BlockPos p : moving.getToPush()) {
            if (data.placed(p)) marked.add(p);
        }
        for (BlockPos p : marked) data.unmark(p);
        for (BlockPos p : marked) data.mark(p.relative(dir));
    }

    // --- chunks ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) BY_LEVEL.put(id(level), get(level));
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) BY_LEVEL.remove(id(level));
    }

    @SubscribeEvent
    public static void onChunkRead(ChunkDataEvent.Load event) {
        if (!event.getData().contains(TAG, Tag.TAG_COMPOUND)) return;
        CompoundTag t = event.getData().getCompound(TAG);
        PlacedBlocks data = BY_LEVEL.get(t.getString("Level"));
        if (data != null) data.index.loadChunk(key(event.getChunk().getPos()), t.getLongArray("Marks"));
    }

    /** Marks of a chunk saved before polish package 4 move into the chunk now it's here. */
    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        PlacedBlocks data = BY_LEVEL.get(id(level));
        if (data == null) return;
        long k = key(chunk.getPos());
        data.index.arrived(k);
        // A chunk built up before rf544 (or whose marks came from its own save) settles as it loads.
        if (data.index.settles(k)) data.settle(k, chunk.getPos().getMiddleBlockPosition(level.getSeaLevel()));
        if (data.legacy == null) return;
        long[] old = data.legacy.take(k);
        if (old == null) return;
        data.index.loadChunk(k, old);
        if (data.index.settles(k)) data.settle(k, chunk.getPos().getMiddleBlockPosition(level.getSeaLevel()));
        chunk.setUnsaved(true);
        if (data.legacy.isEmpty()) data.legacy = null;
        data.setDirty();
    }

    @SubscribeEvent
    public static void onChunkSave(ChunkDataEvent.Save event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        PlacedBlocks data = BY_LEVEL.get(id(level));
        if (data == null) return;
        ChunkAccess chunk = event.getChunk();
        long k = key(chunk.getPos());
        // A mark whose block has gone (moved or taken by something that doesn't say so) goes with it.
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int before = data.index.builtChunks();
        data.index.prune(k, p -> !chunk.getBlockState(m.set(PlacedIndex.unpackX(p), PlacedIndex.unpackY(p), PlacedIndex.unpackZ(p))).isAir());
        if (data.index.builtChunks() != before) data.setDirty();
        long[] marks = data.index.chunk(k);
        if (marks == null) return;
        CompoundTag t = new CompoundTag();
        t.putString("Level", id(level));
        t.putLongArray("Marks", marks);
        event.getData().put(TAG, t);
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        PlacedBlocks data = BY_LEVEL.get(id(level));
        if (data == null) return;
        ChunkPos pos = chunk.getPos();
        // The chunk is saved right after this; let go of its marks once it has been (unless it came straight back).
        level.getServer().tell(new TickTask(level.getServer().getTickCount() + 1, () -> {
            if (!level.hasChunk(pos.x, pos.z)) data.index.unloadChunk(key(pos));
        }));
    }

    // --- saving ----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Version", 2);
        tag.putLongArray("Built", index.built());
        tag.putLongArray("Settled", settled.toLongArray());
        if (legacy != null) {
            ListTag chunks = new ListTag();
            for (long[] packed : legacy.export().values()) chunks.add(new LongArrayTag(packed));
            tag.put("Chunks", chunks);
        }
        return tag;
    }

    public static PlacedBlocks load(CompoundTag tag) {
        PlacedBlocks d = new PlacedBlocks();
        d.index.away(tag.getLongArray("Built"));
        for (long k : tag.getLongArray("Settled")) d.settled.add(k);
        ListTag chunks = tag.getList("Chunks", Tag.TAG_LONG_ARRAY);
        if (!chunks.isEmpty()) {
            d.legacy = new PlacedIndex();
            for (int i = 0; i < chunks.size(); i++) {
                if (chunks.get(i) instanceof LongArrayTag arr) d.legacy.load(arr.getAsLongArray());
            }
        }
        return d;
    }
}
