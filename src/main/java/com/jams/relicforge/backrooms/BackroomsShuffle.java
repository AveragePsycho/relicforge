package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.realm.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The Backrooms never hold still. Every region of a level has an epoch ({@link Epochs}); a region at a
 * new epoch draws new rooms. This class decides when epochs move and rebuilds what's already generated.
 *
 * <ul>
 *   <li><b>Cold regions shuffle.</b> A region no player has been within {@link #WARM} blocks of for five
 *       to ten minutes moves to its next epoch. Its chunks are redrawn: at once if they're loaded (no one
 *       is near enough to see), otherwise when they next load. Each chunk remembers the epochs it was
 *       drawn at (in its own save data), so it knows when it's behind.</li>
 *   <li><b>Builds pin their region</b> (Jams, 2026-10-08): a region holding a block a player placed
 *       ({@link PlacedBlocks}) never shuffles while it stands.</li>
 *   <li><b>Big shifts.</b> Every twenty to forty minutes the lights stutter through the whole level, a
 *       deep thud rolls through, and every region nobody is near moves on at once.</li>
 * </ul>
 * The borders between regions never change, so whatever shuffles, every level stays connected. Small
 * shifts in sight-adjacent halls (a doorway closing behind you) are {@link BackroomsShifts}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BackroomsShuffle {
    private BackroomsShuffle() {}

    /** A region is warm while a player is this close to it (blocks, either axis). */
    public static final int WARM = 96;
    /** Ticks a region must be cold before it shuffles: somewhere between these. */
    static final long COLD_MIN = 6000, COLD_MAX = 12000;
    /** Ticks between big shifts: somewhere between these. */
    static final long BIG_MIN = 24000, BIG_MAX = 48000;
    static final int CHECK_EVERY = 100;
    /** Stale chunks redrawn per tick. */
    static final int REBUILDS_PER_TICK = 2;
    /** Stamps kept beyond the loaded chunks' before the spares are dropped. */
    static final int STAMP_SLACK = 4096;
    private static final String TAG = "RelicforgeEpochs";

    /** Called after a level's big shift (door links between levels come undone, for one). */
    private static final List<Consumer<ServerLevel>> ON_BIG_SHIFT = new ArrayList<>();

    public static void onBigShift(Consumer<ServerLevel> listener) {
        ON_BIG_SHIFT.add(listener);
    }

    /** A level's shuffle state, saved with the level. */
    static final class State extends SavedData {
        static final String NAME = "relicforge_backrooms_shuffle";

        /** Added to every region's epoch; a big shift bumps it (and holds warm regions back). */
        volatile int global;
        /** Each region's own offset from {@link #global}. */
        final Map<Long, Integer> local = new ConcurrentHashMap<>();
        /** Game time a player was last near each region that hasn't shuffled since. Main thread. */
        final Map<Long, Long> warm = new HashMap<>();
        long nextBig = -1;
        /** Per chunk: the regions it was drawn from and their epochs, as (key, epoch) pairs. */
        final Map<Long, long[]> stamps = new ConcurrentHashMap<>();
        /** Loaded chunks, and those waiting to be redrawn. Main thread. */
        final Set<Long> loaded = ConcurrentHashMap.newKeySet();
        final ArrayDeque<Long> pending = new ArrayDeque<>();
        final Set<Long> queued = new java.util.HashSet<>();
        /** rf318: where each player who logged out in this level stands; the regions round them hold still till they're back. */
        final Map<java.util.UUID, Long> away = new HashMap<>();

        /**
         * rf570: each region's epoch when the world first ran this generation ({@code legacyGlobal} plus its local
         * offset then); an epoch past it is drawn with the new generation ({@link Epochs#MODERN}), one at or before it
         * the old way, matching the rooms already built. 0 for a level first made with it (its state may not have been
         * saved before chunks were drawn, so epoch 0 stays the old generation everywhere and a region gets the new one at
         * its first shuffle, GQ4 A).
         */
        int legacyGlobal = 0;
        final Map<Long, Integer> legacyLocal = new ConcurrentHashMap<>();
        /**
         * rf633: the region size the level was laid out with (0: a level made just now; -1: saved before it was kept, so
         * the size it had then, {@link #OLD_SPANS}). When the plan's size differs, the level is laid out again once
         * ({@link #relayout}).
         */
        int span = 0;

        final Epochs epochs = (rx, rz) -> {
            long k = key(rx, rz);
            int raw = global + local.getOrDefault(k, 0);
            return raw > legacyGlobal + legacyLocal.getOrDefault(k, 0) ? raw | Epochs.MODERN : raw;
        };

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putInt("Global", global);
            tag.putLong("NextBig", nextBig);
            long[] l = new long[local.size() * 2];
            int i = 0;
            for (Map.Entry<Long, Integer> e : local.entrySet()) { l[i++] = e.getKey(); l[i++] = e.getValue(); }
            tag.put("Local", new LongArrayTag(l));
            long[] w = new long[warm.size() * 2];
            i = 0;
            for (Map.Entry<Long, Long> e : warm.entrySet()) { w[i++] = e.getKey(); w[i++] = e.getValue(); }
            tag.put("Warm", new LongArrayTag(w));
            CompoundTag a = new CompoundTag();
            for (Map.Entry<java.util.UUID, Long> e : away.entrySet()) a.putLong(e.getKey().toString(), e.getValue());
            tag.put("Away", a);
            tag.putInt("LegacyGlobal", legacyGlobal);
            long[] g = new long[legacyLocal.size() * 2];
            i = 0;
            for (Map.Entry<Long, Integer> e : legacyLocal.entrySet()) { g[i++] = e.getKey(); g[i++] = e.getValue(); }
            tag.put("LegacyLocal", new LongArrayTag(g));
            tag.putInt("Span", span);
            return tag;
        }

        static State load(CompoundTag tag) {
            State s = new State();
            s.global = tag.getInt("Global");
            s.nextBig = tag.getLong("NextBig");
            long[] l = tag.getLongArray("Local");
            for (int i = 0; i + 1 < l.length; i += 2) s.local.put(l[i], (int) l[i + 1]);
            long[] w = tag.getLongArray("Warm");
            for (int i = 0; i + 1 < w.length; i += 2) s.warm.put(w[i], w[i + 1]);
            CompoundTag a = tag.getCompound("Away");
            for (String k : a.getAllKeys()) {
                try {
                    s.away.put(java.util.UUID.fromString(k), a.getLong(k));
                } catch (IllegalArgumentException ignored) {}
            }
            if (tag.contains("LegacyGlobal")) {
                s.legacyGlobal = tag.getInt("LegacyGlobal");
                long[] g = tag.getLongArray("LegacyLocal");
                for (int i = 0; i + 1 < g.length; i += 2) s.legacyLocal.put(g[i], (int) g[i + 1]);
            } else {
                // A level from before rf570: everything as it stands now is the old generation.
                s.legacyGlobal = s.global;
                s.legacyLocal.putAll(s.local);
                s.setDirty();
            }
            s.span = tag.contains("Span") ? tag.getInt("Span") : -1;
            return s;
        }
    }

    /**
     * rf633 (Jams 2026-10-31, "regions a touch smaller"): each level's region size before it changed, for levels saved
     * before the size was kept. Levels not listed kept theirs.
     */
    static final Map<String, Integer> OLD_SPANS = Map.of("lobby", 72, "boiler_rooms", 60, "parkade", 80,
            "hotel", 60, "mall", 72, "school", 72, "pool_rooms", 64, "library", 72);   // rf658: the five shrunk too

    /** A chunk stamp meaning "drawn on another region grid": every region it touches is stale. */
    static final long[] ALL_STALE = {Long.MIN_VALUE};

    /**
     * rf633: the level's regions changed size since it was laid out. Every region moves on to an epoch no lair, copy or
     * stamp has seen (so nothing saved against the old grid matches the new one), everything is drawn with the newest
     * generation, and every chunk drawn on the old grid is redrawn as it loads ({@link #ALL_STALE}). Players' blocks stay
     * where they are, as through any shuffle; anyone caught in a new wall is set down somewhere open.
     */
    static void relayout(State s, int span) {
        s.global += 1000;
        s.local.clear();
        s.warm.clear();
        s.legacyGlobal = -1;
        s.legacyLocal.clear();
        for (Map.Entry<Long, long[]> e : s.stamps.entrySet()) e.setValue(ALL_STALE);
        s.span = span;
        s.setDirty();
    }

    private static final Map<String, State> STATES = new ConcurrentHashMap<>();

    static long key(int rx, int rz) {
        return ((long) rx << 32) | (rz & 0xFFFFFFFFL);
    }

    static int rx(long key) {
        return (int) (key >> 32);
    }

    static int rz(long key) {
        return (int) key;
    }

    /** A level's regions at their current epochs (nothing shuffled when the level isn't loaded). */
    public static Epochs epochs(String level) {
        State s = STATES.get(level);
        return s == null ? Epochs.NONE : s.epochs;
    }

    /** Current epoch of the region holding block (x, z) in a level. */
    public static int epochAt(ServerLevel level, int x, int z) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (d == null || plan == null) return 0;
        return epochs(d.id()).epoch(plan.regionOf(x), plan.regionOf(z));
    }

    /**
     * The regions a chunk's columns depend on: those its columns are in, and those of the column just
     * west and north of it (a wall line's corner posts look at the walls on both sides).
     */
    static List<long[]> regionsOf(LevelPlan plan, int cx, int cz) {
        int x0 = cx << 4, z0 = cz << 4;
        List<long[]> out = new ArrayList<>(4);
        for (int rx = plan.regionOf(x0 - 1); rx <= plan.regionOf(x0 + 15); rx++)
            for (int rz = plan.regionOf(z0 - 1); rz <= plan.regionOf(z0 + 15); rz++) out.add(new long[] {rx, rz});
        return out;
    }

    /**
     * For the generator: notes the epochs a chunk is about to be drawn at and returns them fixed, so the
     * chunk is drawn exactly as stamped even if an epoch moves meanwhile. Any thread.
     */
    static Epochs stamp(String level, LevelPlan plan, ChunkPos cp) {
        State s = STATES.get(level);
        if (s == null) return Epochs.NONE;
        List<long[]> rs = regionsOf(plan, cp.x, cp.z);
        long[] pairs = new long[rs.size() * 2];
        Map<Long, Integer> fixed = new HashMap<>();
        int i = 0;
        for (long[] r : rs) {
            int e = s.epochs.epoch((int) r[0], (int) r[1]);
            long k = key((int) r[0], (int) r[1]);
            pairs[i++] = k;
            pairs[i++] = e;
            fixed.put(k, e);
        }
        s.stamps.put(cp.toLong(), pairs);
        return (rx, rz) -> {
            Integer e = fixed.get(key(rx, rz));
            return e != null ? e : s.epochs.epoch(rx, rz);
        };
    }

    /** The regions a chunk was drawn at an older epoch than they're at now. */
    static List<Long> stale(State s, LevelPlan plan, long chunk) {
        ChunkPos cp = new ChunkPos(chunk);
        long[] pairs = s.stamps.get(chunk);
        List<Long> out = new ArrayList<>();
        for (long[] r : regionsOf(plan, cp.x, cp.z)) {
            long k = key((int) r[0], (int) r[1]);
            if (pairs == ALL_STALE) {
                out.add(k);
                continue;
            }
            int built = 0;
            if (pairs != null) for (int i = 0; i + 1 < pairs.length; i += 2) if (pairs[i] == k) { built = (int) pairs[i + 1]; break; }
            if (built != s.epochs.epoch((int) r[0], (int) r[1])) out.add(k);
        }
        return out;
    }

    static State state(ServerLevel level) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        return d == null ? null : STATES.get(d.id());
    }

    /**
     * The level's epochs as they'd be with region {@code region} moved on once (and nothing else): what a visible shift
     * ({@link VisibleShifts}) draws before it lets the region move on for real.
     */
    static Epochs movedOn(State s, long region) {
        int rx0 = rx(region), rz0 = rz(region);
        return (rx, rz) -> {
            if (rx != rx0 || rz != rz0) return s.epochs.epoch(rx, rz);
            long k = key(rx, rz);
            int raw = s.global + s.local.getOrDefault(k, 0) + 1;
            return raw > s.legacyGlobal + s.legacyLocal.getOrDefault(k, 0) ? raw | Epochs.MODERN : raw;
        };
    }

    // --- loading ------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        if (d == null || d == BackroomsLevels.OFF_PLAN) return;   // secrets step 5: the Off-Plan floors hold still
        State s = level.getDataStorage().computeIfAbsent(State::load, State::new, State.NAME);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (plan != null) {
            int was = s.span == -1 ? OLD_SPANS.getOrDefault(d.id(), plan.span()) : s.span;
            if (was == 0) {
                s.span = plan.span();
                s.setDirty();
            } else if (was != plan.span()) {
                relayout(s, plan.span());
            } else if (s.span != was) {
                s.span = was;
                s.setDirty();
            }
        }
        STATES.put(d.id(), s);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        if (d != null) STATES.remove(d.id());
    }

    /** The stamp is saved inside the chunk, with the level's id (the load event doesn't say which level). */
    @SubscribeEvent
    public static void onChunkSave(ChunkDataEvent.Save event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        if (d == null) return;
        State s = STATES.get(d.id());
        long[] pairs = s == null ? null : s.stamps.get(event.getChunk().getPos().toLong());
        if (pairs == null) return;
        CompoundTag t = new CompoundTag();
        t.putString("Level", d.id());
        t.putLongArray("Regions", pairs);
        if (s.span > 0) t.putInt("Span", s.span); // rf633: the grid it was drawn on
        event.getData().put(TAG, t);
        // rf318: a chunk that isn't loaded as a whole chunk (an unloading one, or a half-generated one, which never gets
        // load or unload events) has its stamp in its save data now, and reading it back restores it.
        if (!s.loaded.contains(event.getChunk().getPos().toLong())) s.stamps.remove(event.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onChunkRead(ChunkDataEvent.Load event) {
        if (!event.getData().contains(TAG, Tag.TAG_COMPOUND)) return;
        CompoundTag t = event.getData().getCompound(TAG);
        String level = t.getString("Level");
        State s = STATES.get(level);
        if (s == null) return;
        // rf633: drawn on another region grid (saved before the size was kept: the old size), so all of it is stale.
        int drawnOn = t.contains("Span") ? t.getInt("Span") : OLD_SPANS.getOrDefault(level, s.span);
        long[] pairs = t.getLongArray("Regions");
        s.stamps.put(event.getChunk().getPos().toLong(), drawnOn != s.span || pairs.length == 1 && pairs[0] == Long.MIN_VALUE ? ALL_STALE : pairs);
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        State s = state(level);
        if (s == null) return;
        long k = chunk.getPos().toLong();
        s.loaded.add(k);
        level.getServer().tell(new TickTask(level.getServer().getTickCount(), () -> check(level, s, k)));
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        State s = state(level);
        if (s == null) return;
        long k = chunk.getPos().toLong();
        s.loaded.remove(k);
        // The chunk is saved right after this; forget its stamp once it has been.
        level.getServer().tell(new TickTask(level.getServer().getTickCount() + 1, () -> {
            if (!s.loaded.contains(k)) s.stamps.remove(k);
        }));
    }

    /** Queues a loaded chunk to be redrawn if any region it draws from has moved on. */
    static void check(ServerLevel level, State s, long chunk) {
        LevelPlan plan = BackroomsLevels.plan(level);
        if (plan == null || !s.loaded.contains(chunk) || s.queued.contains(chunk)) return;
        if (!stale(s, plan, chunk).isEmpty()) {
            s.queued.add(chunk);
            s.pending.add(chunk);
        }
    }

    // --- ticking ------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        State s = state(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (s == null || plan == null) return;
        for (int i = 0; i < REBUILDS_PER_TICK && !s.pending.isEmpty(); i++) {
            long chunk = s.pending.poll();
            s.queued.remove(chunk);
            if (s.loaded.contains(chunk)) rebuild(level, s, plan, chunk);
        }
        long now = level.getGameTime();
        if (now % CHECK_EVERY != 0) return;
        // Backstop for stamps nothing else forgets: past a few thousand spare, keep only the loaded chunks' (a chunk
        // without one redraws at its regions' current epochs when it loads, which is what it was drawn at anyway).
        if (s.stamps.size() > s.loaded.size() + STAMP_SLACK) s.stamps.keySet().retainAll(s.loaded);
        if (s.nextBig < 0) s.nextBig = now + BIG_MIN + level.getRandom().nextInt((int) (BIG_MAX - BIG_MIN));
        warm(level, s, plan, now);
        cool(level, s, plan, now);
        if (now >= s.nextBig) bigShift(level, s, plan, now);
    }

    /** Marks the regions near every player warm, and near everyone who logged out in here (rf318). */
    private static void warm(ServerLevel level, State s, LevelPlan plan, long now) {
        boolean any = false;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            warmAround(s, plan, p.getBlockX(), p.getBlockZ(), now);
            any = true;
        }
        for (long at : s.away.values()) {
            BlockPos p = BlockPos.of(at);
            warmAround(s, plan, p.getX(), p.getZ(), now);
            any = true;
        }
        if (any) s.setDirty();
    }

    private static void warmAround(State s, LevelPlan plan, int x, int z, long now) {
        for (int rx = plan.regionOf(x - WARM); rx <= plan.regionOf(x + WARM); rx++)
            for (int rz = plan.regionOf(z - WARM); rz <= plan.regionOf(z + WARM); rz++) s.warm.put(key(rx, rz), now);
    }

    /** rf318: logging out in a level holds the ground round you, so you don't log back in inside a new wall. */
    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        State s = state(p.serverLevel());
        if (s == null) return;
        s.away.put(p.getUUID(), p.blockPosition().asLong());
        s.setDirty();
    }

    /** Back again (wherever they log in): the ground they left is free to move on once they've gone from it. */
    @SubscribeEvent
    public static void onLogin(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        java.util.UUID id = event.getEntity().getUUID();
        for (State s : STATES.values()) if (s.away.remove(id) != null) s.setDirty();
    }

    /** Whether players have built in a region, or something lives there that holds it (it holds still while they do). */
    static boolean pinned(ServerLevel level, LevelPlan plan, long region) {
        int x0 = rx(region) * plan.span(), z0 = rz(region) * plan.span();
        return PlacedBlocks.get(level).anyIn(x0, z0, x0 + plan.span() - 1, z0 + plan.span() - 1)
                || com.jams.relicforge.blight.Outposts.pins(level, x0, z0, x0 + plan.span() - 1, z0 + plan.span() - 1) // rf234
                || BossLairs.pins(level, x0, z0, x0 + plan.span() - 1, z0 + plan.span() - 1); // rf279: a Department Head's lair
    }

    /** Regions left cold long enough move on (unless pinned), and their loaded chunks are redrawn. */
    private static void cool(ServerLevel level, State s, LevelPlan plan, long now) {
        Iterator<Map.Entry<Long, Long>> it = s.warm.entrySet().iterator();
        List<Long> moved = new ArrayList<>();
        while (it.hasNext()) {
            Map.Entry<Long, Long> e = it.next();
            long k = e.getKey();
            long wait = COLD_MIN + Math.floorMod(Seeds.combine(k, s.global + s.local.getOrDefault(k, 0)), COLD_MAX - COLD_MIN);
            if (now - e.getValue() < wait || pinned(level, plan, k)) continue;
            it.remove();
            s.local.merge(k, 1, Integer::sum);
            moved.add(k);
        }
        if (moved.isEmpty()) return;
        s.setDirty();
        for (long k : moved) queueRegion(level, s, plan, k);
    }

    /** Queues every loaded chunk a region's columns (and the wall lines east and south of it) are in. */
    private static void queueRegion(ServerLevel level, State s, LevelPlan plan, long region) {
        int x0 = rx(region) * plan.span(), z0 = rz(region) * plan.span();
        for (int cx = x0 >> 4; cx <= (x0 + plan.span()) >> 4; cx++)
            for (int cz = z0 >> 4; cz <= (z0 + plan.span()) >> 4; cz++) check(level, s, ChunkPos.asLong(cx, cz));
    }

    /**
     * The whole level lurches: lights stutter for everyone in it, a thud rolls through, and every region
     * nobody is near (and nobody has built in) moves on at once.
     */
    static void bigShift(ServerLevel level, State s, LevelPlan plan, long now) {
        s.nextBig = now + BIG_MIN + level.getRandom().nextInt((int) (BIG_MAX - BIG_MIN));
        // Warm and pinned regions hold still: the global bump is taken back off them.
        for (long k : s.warm.keySet()) s.local.merge(k, -1, Integer::sum);
        s.global++;
        s.setDirty();
        for (ServerPlayer p : level.players()) {
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false));
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.Holder.direct(SoundEvents.WARDEN_HEARTBEAT), SoundSource.AMBIENT,
                    p.getX(), p.getY() - 6, p.getZ(), 3.0f, 0.5f, level.getRandom().nextLong()));
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.Holder.direct(SoundEvents.GENERIC_EXPLODE), SoundSource.AMBIENT,
                    p.getX(), p.getY(), p.getZ(), 0.35f, 0.35f, level.getRandom().nextLong()));
        }
        for (long chunk : s.loaded) check(level, s, chunk);
        for (Consumer<ServerLevel> l : ON_BIG_SHIFT) l.accept(level);
    }

    /** Moves one region on now (for the op command that shows a copy), redrawing what's loaded of it. */
    public static int bump(ServerLevel level, int rx, int rz) {
        State s = state(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (s == null || plan == null) return -1;
        long k = key(rx, rz);
        s.warm.remove(k);
        s.local.merge(k, 1, Integer::sum);
        s.setDirty();
        queueRegion(level, s, plan, k);
        return s.epochs.epoch(rx, rz);
    }

    /**
     * A visible shift's last beat: region {@code region} moves on now and its loaded chunks are redrawn this tick (not
     * queued), so the new rooms stand the moment the client's ghosts settle into them.
     */
    static void moveOnNow(ServerLevel level, State s, LevelPlan plan, long region) {
        s.warm.remove(region);
        s.local.merge(region, 1, Integer::sum);
        s.setDirty();
        int x0 = rx(region) * plan.span(), z0 = rz(region) * plan.span();
        for (int cx = x0 >> 4; cx <= (x0 + plan.span()) >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= (z0 + plan.span()) >> 4; cz++) {
                long chunk = ChunkPos.asLong(cx, cz);
                if (!s.loaded.contains(chunk)) continue;
                if (s.queued.remove(chunk)) s.pending.remove(chunk);
                rebuild(level, s, plan, chunk);
            }
        }
    }

    /** For the op command: a big shift now. */
    public static boolean forceBigShift(ServerLevel level) {
        State s = state(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (s == null || plan == null) return false;
        bigShift(level, s, plan, level.getGameTime());
        return true;
    }

    // --- redrawing ----------------------------------------------------------------------------------

    /**
     * Whether a redraw leaves the block at {@code pos} where it is: a block entity stays (a player's chest, a lift), but
     * what the building hung on its own walls comes down with them (rf668): clue notices, bells, flaps and lamps, Head
     * portraits, House Signs, and region plaques a relayout left off the border lines (rf633). Their keepers put them
     * up again in the new rooms.
     */
    public static boolean keeps(ServerLevel level, LevelPlan plan, BlockPos pos, BlockState have) {
        if (level.getBlockEntity(pos) == null) return false;
        net.minecraft.world.level.block.Block b = have.getBlock();
        if (b instanceof RegionPlaqueBlock) return RegionPlaques.onBorder(plan, pos, have);
        return !(b instanceof com.jams.relicforge.secret.HouseSignBlock || b instanceof com.jams.relicforge.secret.ClueBlock
                || b instanceof com.jams.relicforge.secret.HeadPortraitBlock);
    }

    /**
     * Redraws a loaded chunk's columns that belong to regions that moved on. Players' blocks stay put;
     * whatever was standing in a column that's now wall is set down on the nearest open floor.
     */
    static void rebuild(ServerLevel level, State s, LevelPlan plan, long chunk) {
        List<Long> stale = stale(s, plan, chunk);
        if (stale.isEmpty()) return;
        ChunkPos cp = new ChunkPos(chunk);
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ(), h = plan.height();
        boolean[] redo = new boolean[256];
        int count = 0;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = x0 + dx, z = z0 + dz;
                for (long k : stale) {
                    int rx = rx(k), rz = rz(k);
                    boolean ix = plan.regionOf(x) == rx || plan.regionOf(x - 1) == rx;
                    boolean iz = plan.regionOf(z) == rz || plan.regionOf(z - 1) == rz;
                    if (ix && iz) { redo[dx + dz * 16] = true; count++; break; }
                }
            }
        }
        // Stamp first: the fill below is drawn at exactly these epochs.
        Epochs epochs = stamp(BackroomsLevels.of(level).id(), plan, cp);
        if (count == 0) return;
        int[] tiles = new int[256 * h];
        plan.fill(x0, z0, 16, 16, epochs, (x, y, z, t) -> {
            if (y >= 0 && y < h) tiles[(x - x0) + 16 * ((z - z0) + 16 * y)] = t;
        });
        PlacedBlocks placed = PlacedBlocks.get(level);
        // A Vault's claimed ground (core.withheld.Reserves) is never redrawn.
        String dim = level.dimension().location().toString();
        boolean reserved = com.jams.relicforge.core.withheld.Reserves.overlaps(dim, x0, z0, x0 + 15, z0 + 15);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = 0; y < h; y++) {
            for (int dz = 0; dz < 16; dz++) {
                for (int dx = 0; dx < 16; dx++) {
                    if (!redo[dx + dz * 16]) continue;
                    pos.set(x0 + dx, y, z0 + dz);
                    BlockState want = BackroomsPalette.state(tiles[dx + 16 * (dz + 16 * y)]);
                    BlockState have = level.getBlockState(pos);
                    if (have == want || placed.placed(pos)) continue;
                    if (reserved && com.jams.relicforge.core.withheld.Reserves.covers(dim, pos.getX(), pos.getY(), pos.getZ())) continue;
                    // rf633: a region plaque left off the border lines by a relayout comes down with the old rooms
                    if (keeps(level, plan, pos, have)) continue;
                    level.setBlock(pos, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
        com.jams.relicforge.secret.HouseSigns.decorate(level, level.getChunk(cp.x, cp.z));   // rf667: the redrawn rooms get their signs
        // Wild rune traps on stone that moved go with it; the redrawn rooms get fresh ones (rf148).
        com.jams.relicforge.rune.RuneTraps.queue(level, chunk);
        // Whoever is near enough to have loaded it (coming back to rooms that moved on while they were away).
        for (ServerPlayer near : level.players()) {
            double ex = near.getX() - (x0 + 8), ez = near.getZ() - (z0 + 8);
            if (!near.isSpectator() && ex * ex + ez * ez <= 160 * 160) com.jams.relicforge.advancement.CodeAdvancements.award(near, "personnel/regrow");
        }
        // Anything caught inside a new wall is set down somewhere open nearby; a player too (rf318: one who logged
        // in on ground that shuffled while they were away), or, with nowhere open near, somewhere open in the rooms
        // round about. Dropped things go the same way (polish audit P8): a shuffle never destroys an item.
        AABB box = new AABB(x0, 0, z0, x0 + 16, h, z0 + 16);
        for (Entity e : level.getEntities((Entity) null, box, e -> !e.isPassenger() && !e.isSpectator())) {
            if (level.noCollision(e)) continue;
            BlockPos to = openNear(level, e.blockPosition(), h);
            if (to == null && (e instanceof ServerPlayer || e instanceof net.minecraft.world.entity.item.ItemEntity)) {
                int[] a = plan.arrival(Seeds.combine(e.getUUID().getLeastSignificantBits(), level.getGameTime()), s.epochs,
                        new com.jams.relicforge.core.backrooms.Arrivals.Area(e.getBlockX(), e.getBlockZ(), plan.span()));
                to = new BlockPos(a[0], a[1], a[2]);
            }
            if (e instanceof ServerPlayer p) {
                p.fallDistance = 0;
                p.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
                p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            } else if (to != null && (level.isLoaded(to) || !(e instanceof net.minecraft.world.entity.item.ItemEntity))) {
                e.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
                if (e instanceof Mob m) m.getNavigation().stop();
            } else if (e instanceof net.minecraft.world.entity.item.ItemEntity) {
                // Nowhere loaded to put it: it stays, and works its own way out of the wall as items do.
            } else if (!(e instanceof Mob m && m.isPersistenceRequired())) {
                e.discard();
            }
        }
    }

    /** The nearest spot within a few blocks with two blocks of room over solid floor. */
    static BlockPos openNear(ServerLevel level, BlockPos from, int h) {
        for (int r = 0; r <= 8; r++) {
            for (int dy = -3; dy <= 6; dy++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        BlockPos p = from.offset(dx, dy, dz);
                        if (p.getY() < 1 || p.getY() >= h - 1) continue;
                        if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                                && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return p;
                    }
                }
            }
        }
        return null;
    }
}
