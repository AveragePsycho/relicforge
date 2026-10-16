package com.jams.relicforge.loot;

import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.drop.ChunkBudget;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Iterator;

/**
 * rf374: each chunk's budget for relic loot from creatures (the rules are in
 * {@link ChunkBudget}). Kept per dimension in that level's saved data; only chunks that have
 * spent something are stored, and a chunk drops out again once it has refilled. Bearer spawns,
 * bearers' relic drops and the relic, shard and artifact loot modifiers all read and spend it.
 * The server config's {@code loot.chunkBudget} turns it off.
 */
public final class ChunkRelicBudget {
    private ChunkRelicBudget() {}

    /** Where a bearer was armed, so killing it also spends that chunk (a farm's spawning floor, not just its kill room). */
    public static final String HOME = "RelicforgeBudgetHome";

    /** On a dying creature: the share its chunk gave as the kill's first roll read it, and what the kill has spent. */
    private static final String KILL_SHARE = "RelicforgeKillShare", KILL_SPENT = "RelicforgeKillSpent";

    /**
     * The share (0 to 1) of the usual odds the chunk at {@code pos} still gives. Off the server thread (a structure's
     * mobs spawning as worldgen builds the chunk, rf396) the saved data isn't safe to touch, and nothing has been farmed
     * in a chunk still being made, so it gives the full odds.
     */
    public static double share(ServerLevel level, BlockPos pos) {
        if (!ServerConfig.chunkBudget() || !level.getServer().isSameThread()) return 1;
        double size = ServerConfig.chunkBudgetSize();
        return ChunkBudget.share(budget(level, ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4)), size);
    }

    public static double share(Entity e) {
        return e.level() instanceof ServerLevel level ? share(level, e.blockPosition()) : 1;
    }

    /**
     * rf396: one kill is one charge. Every roll a dying creature makes (its relic or shard, an artifact, worn armour, a
     * bearer's relics) reads the share its chunk had as the first of them looked, so the kill's own drops don't thin
     * each other's odds.
     */
    public static double killShare(Entity e) {
        CompoundTag d = e.getPersistentData();
        if (d.contains(KILL_SHARE, Tag.TAG_DOUBLE)) return d.getDouble(KILL_SHARE);
        double share = share(e);
        d.putDouble(KILL_SHARE, share);
        return share;
    }

    /**
     * Spends for a kill's drop: the kill as a whole costs what its dearest drop does (a relic and an artifact off one
     * bearer spend 1, not 3), so each later charge only pays the difference.
     */
    public static void spendKill(Entity e, double cost) {
        CompoundTag d = e.getPersistentData();
        double spent = d.getDouble(KILL_SPENT);
        if (cost <= spent) return;
        spend(e, cost - spent);
        d.putDouble(KILL_SPENT, cost);
    }

    /** Spends {@code cost} from the chunk at {@code pos}. */
    public static void spend(ServerLevel level, BlockPos pos, double cost) {
        spend(level, ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4), cost);
    }

    /** Spends from the chunk an entity stands in. */
    public static void spend(Entity e, double cost) {
        if (e.level() instanceof ServerLevel level) spend(level, e.blockPosition(), cost);
    }

    /** A bearer slain by a player: spends where it died (as the kill's one charge) and, if it came from elsewhere, where it was armed. */
    public static void bearerKilled(ServerLevel level, Entity mob) {
        long here = ChunkPos.asLong(mob.blockPosition().getX() >> 4, mob.blockPosition().getZ() >> 4);
        spendKill(mob, ChunkBudget.BEARER_KILL);
        CompoundTag data = mob.getPersistentData();
        if (data.contains(HOME, Tag.TAG_LONG) && data.getLong(HOME) != here) spend(level, data.getLong(HOME), ChunkBudget.BEARER_KILL);
    }

    /** Notes where a bearer got its relics. */
    public static void markHome(Entity mob) {
        mob.getPersistentData().putLong(HOME, ChunkPos.asLong(mob.blockPosition().getX() >> 4, mob.blockPosition().getZ() >> 4));
    }

    /** Fills the chunk at {@code pos} back up (the test command). */
    public static void refill(ServerLevel level, BlockPos pos) {
        Data d = data(level);
        if (d.chunks.remove(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4)) != null) d.setDirty();
    }

    /** The chunk's budget right now, in points. */
    public static double budget(ServerLevel level, BlockPos pos) {
        return budget(level, ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
    }

    private static double budget(ServerLevel level, long chunk) {
        double size = ServerConfig.chunkBudgetSize();
        Entry e = data(level).chunks.get(chunk);
        if (e == null) return size;
        return ChunkBudget.regrown(e.budget, level.getGameTime() - e.at, size, perTick());
    }

    private static void spend(ServerLevel level, long chunk, double cost) {
        if (!ServerConfig.chunkBudget() || cost <= 0 || !level.getServer().isSameThread()) return;
        Data d = data(level);
        long now = level.getGameTime();
        Entry e = d.chunks.get(chunk);
        double current = budget(level, chunk);
        if (e == null) d.chunks.put(chunk, e = new Entry());
        e.budget = ChunkBudget.spend(current, cost);
        e.at = now;
        d.now = now;
        d.setDirty();
    }

    private static double perTick() {
        return ChunkBudget.perTick(ServerConfig.chunkBudgetMinutesPerPoint());
    }

    private static Data data(ServerLevel level) {
        Data d = level.getDataStorage().computeIfAbsent(Data::load, Data::new, Data.NAME);
        d.now = Math.max(d.now, level.getGameTime());
        return d;
    }

    static final class Entry {
        double budget;
        long at;
    }

    static final class Data extends SavedData {
        static final String NAME = "relicforge_chunk_budget";
        final Long2ObjectMap<Entry> chunks = new Long2ObjectOpenHashMap<>();
        /** The latest game time seen, so saving can drop chunks that have refilled. */
        long now;

        @Override
        public CompoundTag save(CompoundTag tag) {
            double size = ServerConfig.chunkBudgetSize(), perTick = perTick();
            ListTag list = new ListTag();
            for (Iterator<Long2ObjectMap.Entry<Entry>> it = chunks.long2ObjectEntrySet().iterator(); it.hasNext(); ) {
                Long2ObjectMap.Entry<Entry> e = it.next();
                if (ChunkBudget.regrown(e.getValue().budget, now - e.getValue().at, size, perTick) >= size) {
                    it.remove();
                    continue;
                }
                CompoundTag t = new CompoundTag();
                t.putLong("Chunk", e.getLongKey());
                t.putDouble("Budget", e.getValue().budget);
                t.putLong("At", e.getValue().at);
                list.add(t);
            }
            tag.put("Chunks", list);
            tag.putLong("Now", now);
            return tag;
        }

        static Data load(CompoundTag tag) {
            Data d = new Data();
            d.now = tag.getLong("Now");
            for (Tag raw : tag.getList("Chunks", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) raw;
                Entry e = new Entry();
                e.budget = t.getDouble("Budget");
                e.at = t.getLong("At");
                d.chunks.put(t.getLong("Chunk"), e);
            }
            return d;
        }
    }
}
