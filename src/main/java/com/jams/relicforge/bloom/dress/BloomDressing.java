package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.city.CityOutbreak;
import com.jams.relicforge.city.CitySites;
import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.dressing.DressRules;
import com.jams.relicforge.core.dressing.DressView;
import com.jams.relicforge.core.dressing.Dresser;
import com.jams.relicforge.core.dressing.Growth;
import com.jams.relicforge.core.dressing.Placement;
import com.jams.relicforge.realm.PlacedBlocks;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dresses city buildings with Bloom growth (outbreak thread G; performance plan approved by Jams 2026-12-15). Nothing
 * spreads: when a city chunk loads for the first time (after {@link CitySites} has read which buildings it holds), each of
 * its sections is planned once by {@link Dresser} (a fixed function of site, stage, world seed and cell) and the plan is
 * written a few hundred blocks a tick, without neighbour updates, and never right next to a player. The chunk is stamped
 * with the day; while the outbreak is active a chunk dressed {@link #REGROW_DAYS} days ago or more is re-planned now and
 * then when it loads, filling only cells that are empty again (burnt or broken growth grows back, G3 A). A quieted city
 * keeps what it has but grows no more. Settled chunks and blocks players put down are never grown on.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BloomDressing extends SavedData {
    static final String NAME = RelicForge.MODID + "_bloom_dressing";
    static final int PLANS_PER_TICK = 3;
    /** Planning stops for the tick once it has taken this long (at least one section of a chunk is always planned). */
    static final long PLAN_BUDGET_NS = 1_000_000L;
    static final int WRITES_PER_TICK = 256;
    /** Writes wait while a player is this close (blocks). */
    static final double UNSEEN = 20;
    static final long REGROW_DAYS = 3;
    /** The plan's version: 2 = the density pass (Jams 2026-12-15). */
    static final int VERSION = 2;
    static final int MAX_DEFERS = 2400;

    /** Chunk key to the game day it was last dressed. */
    final Long2LongOpenHashMap dressed = new Long2LongOpenHashMap();

    private static final Map<ServerLevel, LongLinkedOpenHashSet> PENDING = new HashMap<>();
    private static final Map<ServerLevel, ArrayDeque<Write>> WRITES = new HashMap<>();

    /** One growth to put down: a block, and for two-block growth its second block one step on. */
    /** One growth to put down: its block, maybe a second, and for longer pieces (v3) the rest in {@code more}. */
    record Write(long pos, BlockState state, long pos2, BlockState state2, int defers, long[] morePos, BlockState[] more) {
        Write(long pos, BlockState state, long pos2, BlockState state2, int defers) {
            this(pos, state, pos2, state2, defers, null, null);
        }

        Write deferred() {
            return new Write(pos, state, pos2, state2, defers + 1, morePos, more);
        }

        /** A piece of {@code states.length} blocks at {@code cells} (the first is its own spot). */
        static Write of(int[][] cells, BlockState[] states) {
            long[] ps = new long[cells.length];
            for (int i = 0; i < cells.length; i++) ps[i] = BlockPos.asLong(cells[i][0], cells[i][1], cells[i][2]);
            if (ps.length == 1) return new Write(ps[0], states[0], 0, null, 0);
            if (ps.length == 2) return new Write(ps[0], states[0], ps[1], states[1], 0);
            return new Write(ps[0], states[0], ps[1], states[1], 0, java.util.Arrays.copyOfRange(ps, 2, ps.length),
                    java.util.Arrays.copyOfRange(states, 2, states.length));
        }
    }

    public static BloomDressing of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(BloomDressing::load, BloomDressing::new, NAME);
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getChunk() instanceof LevelChunk)) return;
        if (!CityBiomes.exist(level.getServer())) return;
        PENDING.computeIfAbsent(level, k -> new LongLinkedOpenHashSet()).add(e.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        // The horde benchmark (W0) times this as bloom.dressing.
        com.jams.relicforge.core.perf.PerfProbe.SERVER.begin(com.jams.relicforge.core.perf.BenchSections.BLOOM_DRESSING);
        try {
            levelTick(level);
        } finally {
            com.jams.relicforge.core.perf.PerfProbe.SERVER.end(com.jams.relicforge.core.perf.BenchSections.BLOOM_DRESSING);
        }
    }

    private static void levelTick(ServerLevel level) {
        LongLinkedOpenHashSet q = PENDING.get(level);
        if (q != null && !q.isEmpty() && !CityOutbreak.present(level.getServer())) q.clear();
        Job job = JOBS.get(level);
        if (job != null || (q != null && !q.isEmpty())) {
            // Spark 2026-12-17: a whole chunk used to be planned before the budget was looked at (ticks of 190-270 ms as a
            // city loaded). A chunk is now a job worked a section at a time, carried over ticks; one section always runs.
            int planned = 0, looked = 0, n = q == null ? 0 : q.size(), sections = 0;
            long until = System.nanoTime() + PLAN_BUDGET_NS;
            while (planned < PLANS_PER_TICK && ((sections == 0 && looked < 64) || System.nanoTime() < until)) {
                if (job == null) {
                    if (q == null || q.isEmpty() || looked >= n) break;
                    long key = q.removeFirstLong();
                    looked++;
                    switch (consider(level, key)) {
                        case WAIT -> q.add(key);
                        case PLANNED -> job = JOBS.get(level);
                        default -> {}
                    }
                    continue;
                }
                if (level.getChunkSource().getChunkNow(job.c.getPos().x, job.c.getPos().z) != job.c) {
                    // Unloaded half way: it is planned again when it next loads.
                    JOBS.remove(level);
                    job = null;
                    continue;
                }
                sections++;
                if (job.step(level, WRITES.computeIfAbsent(level, k -> new ArrayDeque<>())::add)) {
                    BloomDressing d = of(level);
                    d.dressed.put(job.c.getPos().toLong(), level.getDayTime() / 24000L);
                    d.setDirty();
                    JOBS.remove(level);
                    job = null;
                    planned++;
                }
            }
        }
        write(level);
    }

    enum Outcome { SKIP, WAIT, PLANNED }

    static Outcome consider(ServerLevel level, long key) {
        LevelChunk c = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
        if (c == null) return Outcome.SKIP;
        ChunkPos cp = c.getPos();
        int mx = cp.getMiddleBlockX(), mz = cp.getMiddleBlockZ();
        BlockPos top = new BlockPos(mx, c.getHeight(Heightmap.Types.WORLD_SURFACE, mx & 15, mz & 15), mz);
        if (!CityBiomes.city(level, top)) return Outcome.SKIP;
        if (!CitySites.read(level, cp)) return Outcome.WAIT;
        if (PlacedBlocks.get(level).settledIn(cp.getMinBlockX(), cp.getMinBlockZ(), cp.getMaxBlockX(), cp.getMaxBlockZ())) return Outcome.SKIP;
        BloomDressing d = of(level);
        long day = level.getDayTime() / 24000L;
        if (d.dressed.containsKey(key)) {
            if (!CityOutbreak.active(level.getServer()) || day - d.dressed.get(key) < REGROW_DAYS) return Outcome.SKIP;
            if (Dresser.h(level.getSeed(), cp.x, (int) day, cp.z, 31) >= 0.25) return Outcome.SKIP;
        }
        JOBS.put(level, new Job(level, c));
        return Outcome.PLANNED;
    }

    private static final Map<ServerLevel, Job> JOBS = new HashMap<>();

    /** One chunk being planned, a section a step (the tick's budget is checked between steps). */
    static final class Job {
        final LevelChunk c;
        final View view;
        final boolean ashen;
        int next;

        Job(ServerLevel level, LevelChunk c) {
            this.c = c;
            this.view = new View(level, c);
            ChunkPos cp = c.getPos();
            this.ashen = level.getBiome(new BlockPos(cp.getMiddleBlockX(), 64, cp.getMiddleBlockZ())).is(BloomSites.ASHEN);
        }

        /** Plans the next section that has anything to grow on; true once the chunk is done. */
        boolean step(ServerLevel level, java.util.function.Consumer<Write> sink) {
            LevelChunkSection[] sections = c.getSections();
            while (next < sections.length) {
                int i = next++;
                if (section(level, c, view, i, ashen, sink) >= 0) break;
            }
            return next >= sections.length;
        }
    }

    /** Plans section {@code i} of {@code c}; the growth blocks planned, or -1 when the section was skipped unread. */
    static int section(ServerLevel level, LevelChunk c, View view, int i, boolean ashen, java.util.function.Consumer<Write> sink) {
        LevelChunkSection s = c.getSections()[i];
        // Palette skips: nothing to grow in, or nowhere open to grow.
        if (s.hasOnlyAir() || !s.maybeHas(BlockState::isAir)) return -1;
        ChunkPos cp = c.getPos();
        long seed = level.getSeed();
        int sy = SectionPos.sectionToBlockCoord(c.getSectionYFromSectionIndex(i));
        int sx = cp.getMinBlockX(), sz = cp.getMinBlockZ();
        if (sy >= view.highest) return -1;
        CitySite site = site(level, sx, sy, sz);
        BlockPos mid = new BlockPos(sx + 8, sy + 8, sz + 8);
        double roll = Dresser.h(seed, cp.x, sy, cp.z, 7);
        int stage = DressRules.stage(BloomSites.edge(level, mid), roll);
        List<Placement> plan = Dresser.plan(view, sx, sy, sz, site, stage, seed);
        int count = 0;
        for (Placement p : plan) {
            Write w = toWrite(p, ashen);
            if (w != null) {
                sink.accept(w);
                count++;
            }
        }
        return count;
    }

    /** Plans every section of {@code c} and queues the writes; returns how many growth blocks were planned. */
    public static int dress(ServerLevel level, LevelChunk c) {
        return dress(level, c, WRITES.computeIfAbsent(level, k -> new ArrayDeque<>())::add);
    }

    /** As {@link #dress(ServerLevel, LevelChunk)}, handing each write to {@code sink}. */
    static int dress(ServerLevel level, LevelChunk c, java.util.function.Consumer<Write> sink) {
        ChunkPos cp = c.getPos();
        boolean ashen = level.getBiome(new BlockPos(cp.getMiddleBlockX(), 64, cp.getMiddleBlockZ())).is(BloomSites.ASHEN);
        View view = new View(level, c);
        int count = 0;
        for (int i = 0; i < c.getSections().length; i++) count += Math.max(0, section(level, c, view, i, ashen, sink));
        return count;
    }

    /** The building a section stands in: its middle, or failing that a quarter point (streets between read as none). */
    static CitySite site(ServerLevel level, int sx, int sy, int sz) {
        int[][] probes = {{8, 8}, {4, 4}, {12, 12}, {4, 12}, {12, 4}};
        for (int[] p : probes) {
            CitySite s = CitySites.at(level, new BlockPos(sx + p[0], sy + 8, sz + p[1]));
            if (s != CitySite.NONE) return s;
        }
        return CitySite.NONE;
    }

    static Write toWrite(Placement p, boolean ashen) {
        long pos = BlockPos.asLong(p.x(), p.y(), p.z());
        int tier = Math.max(1, Math.min(3, p.tier()));
        switch (p.growth()) {
            case FILM -> {
                BlockState s = BloomBlocks.FILM.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen)
                        .setValue(BloomFilmBlock.LEVEL, Math.max(0, Math.min(3, p.tier())));
                boolean any = false;
                for (int f = 0; f < 6; f++) {
                    if ((p.data() & 1 << f) == 0) continue;
                    s = s.setValue(MultifaceBlock.getFaceProperty(Direction.from3DDataValue(f)), true);
                    any = true;
                }
                return any ? new Write(pos, s, 0, null, 0) : null;
            }
            case BRACKET -> {
                return new Write(pos, BloomBlocks.BRACKET.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen)
                        .setValue(GrowthBlock.TIER, tier).setValue(BracketBlock.FACING, Direction.from3DDataValue(p.data())), 0, null, 0);
            }
            case GILLS -> {
                return new Write(pos, BloomBlocks.GILLS.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen)
                        .setValue(BracketBlock.FACING, Direction.from3DDataValue(p.data())), 0, null, 0);
            }
            case CAPS -> {
                return new Write(pos, BloomBlocks.CAPS.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen).setValue(GrowthBlock.TIER, tier), 0, null, 0);
            }
            case CURTAIN -> {
                return new Write(pos, BloomBlocks.CURTAIN.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen).setValue(GrowthBlock.TIER, tier), 0, null, 0);
            }
            case SAC -> {
                return new Write(pos, BloomBlocks.SAC.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen)
                        .setValue(SacBlock.HANGING, p.data() == Placement.UP), 0, null, 0);
            }
            case PUFFBALL -> {
                return new Write(pos, BloomBlocks.PUFFBALL.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen), 0, null, 0);
            }
            case STALK -> {
                BlockState lower = BloomBlocks.STALK.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen);
                return new Write(pos, lower, BlockPos.asLong(p.x(), p.y() + 1, p.z()), lower.setValue(StalkBlock.HALF, DoubleBlockHalf.UPPER), 0);
            }
            case NEST -> {
                boolean x = p.data() == 0;
                BlockState foot = BloomBlocks.NEST.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen).setValue(GrowthBlock.TIER, tier)
                        .setValue(NestBlock.AXIS, x ? Direction.Axis.X : Direction.Axis.Z);
                long head = x ? BlockPos.asLong(p.x() + 1, p.y(), p.z()) : BlockPos.asLong(p.x(), p.y(), p.z() + 1);
                return new Write(pos, foot, head, foot.setValue(NestBlock.PART, BedPart.HEAD), 0);
            }
            case TOWERING_CAP, STIPE_PILLAR, CAP_STAND, VEIL -> {
                StackedGrowthBlock b = (StackedGrowthBlock) (switch (p.growth()) {
                    case TOWERING_CAP -> BloomBlocks.TOWERING_CAP;
                    case STIPE_PILLAR -> BloomBlocks.STIPE_PILLAR;
                    case CAP_STAND -> BloomBlocks.CAP_STAND;
                    default -> BloomBlocks.VEIL;
                }).get();
                int[][] cells = Dresser.cells(p);
                Direction turn = p.growth() == Growth.STIPE_PILLAR ? Direction.NORTH : Direction.from2DDataValue(p.data() & 3);
                return Write.of(cells, b.piece(cells.length, ashen, turn));
            }
            case LANTERNS, MOUND -> {
                Block b = (p.growth() == Growth.LANTERNS ? BloomBlocks.LANTERNS : BloomBlocks.MOUND).get();
                return new Write(pos, b.defaultBlockState().setValue(GrowthBlock.ASHEN, ashen)
                        .setValue(StackedGrowthBlock.FACING, Direction.from2DDataValue(p.data() & 3)), 0, null, 0);
            }
            case TRIPSTRAND -> {
                return new Write(pos, BloomBlocks.TRIPSTRAND.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen)
                        .setValue(TripstrandBlock.AXIS, p.data() == 1 ? Direction.Axis.Z : Direction.Axis.X), 0, null, 0);
            }
            case SPORE_MINE, SNARE_MAT, CRIER_CAP -> {
                Block b = (p.growth() == Growth.SPORE_MINE ? BloomBlocks.SPORE_MINE : p.growth() == Growth.SNARE_MAT ? BloomBlocks.SNARE_MAT : BloomBlocks.CRIER_CAP).get();
                return new Write(pos, b.defaultBlockState().setValue(GrowthBlock.ASHEN, ashen), 0, null, 0);
            }
        }
        return null;
    }

    /** Puts down up to {@link #WRITES_PER_TICK} queued growths: only into air still there, only out of players' sight. */
    static void write(ServerLevel level) {
        ArrayDeque<Write> q = WRITES.get(level);
        if (q == null || q.isEmpty()) return;
        List<ServerPlayer> players = level.players();
        int done = 0, looked = 0, n = Math.min(q.size(), 1024);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        while (done < WRITES_PER_TICK && looked < n && !q.isEmpty()) {
            Write w = q.pollFirst();
            looked++;
            m.set(BlockPos.getX(w.pos()), BlockPos.getY(w.pos()), BlockPos.getZ(w.pos()));
            if (!level.hasChunkAt(m)) continue;
            if (near(players, m)) {
                if (w.defers() < MAX_DEFERS) q.addLast(w.deferred());
                else unfinished(level, m);   // given up while players stayed: grow the chunk again when it next loads
                continue;
            }
            if (!put(level, w)) continue;
            done++;
        }
    }

    /** Plans {@code c} and puts it all down at once, players or no (the op command). Returns the blocks placed. */
    public static int dressNow(ServerLevel level, LevelChunk c) {
        List<Write> all = new java.util.ArrayList<>();
        dress(level, c, all::add);
        int done = 0;
        for (Write w : all) if (put(level, w)) done++;
        BloomDressing d = of(level);
        d.dressed.put(c.getPos().toLong(), level.getDayTime() / 24000L);
        d.setDirty();
        return done;
    }

    static boolean put(ServerLevel level, Write w) {
        BlockPos m = BlockPos.of(w.pos());
        if (!level.hasChunkAt(m) || !level.getBlockState(m).isAir()) return false;
        BlockPos m2 = w.state2() == null ? null : BlockPos.of(w.pos2());
        if (m2 != null && (!level.hasChunkAt(m2) || !level.getBlockState(m2).isAir())) return false;
        if (w.morePos() != null) for (long q : w.morePos()) {
            BlockPos b = BlockPos.of(q);
            if (!level.hasChunkAt(b) || !level.getBlockState(b).isAir()) return false;
        }
        if (!w.state().canSurvive(level, m)) return false;
        level.setBlock(m, w.state(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        if (m2 != null) level.setBlock(m2, w.state2(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        if (w.morePos() != null) for (int i = 0; i < w.morePos().length; i++)
            level.setBlock(BlockPos.of(w.morePos()[i]), w.more()[i], Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return true;
    }

    /** A chunk whose growth wasn't all put down: its stamp goes, so it is planned again (only empty cells fill). */
    static void unfinished(ServerLevel level, BlockPos p) {
        BloomDressing d = of(level);
        long k = ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4);
        if (d.dressed.containsKey(k)) {
            d.dressed.remove(k);
            d.setDirty();
        }
    }

    static boolean near(List<ServerPlayer> players, BlockPos p) {
        for (ServerPlayer pl : players) {
            if (pl.isSpectator()) continue;
            if (pl.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) < UNSEEN * UNSEEN) return true;
        }
        return false;
    }

    /** How many growth writes wait in this level (tests, the op command). */
    public static int queued(ServerLevel level) {
        ArrayDeque<Write> q = WRITES.get(level);
        return q == null ? 0 : q.size();
    }

    /** Forgets a chunk's stamp (op command: dress it again next time it's looked at). */
    public static void forget(ServerLevel level, ChunkPos cp) {
        BloomDressing d = of(level);
        if (d.dressed.containsKey(cp.toLong())) {
            d.dressed.remove(cp.toLong());
            d.setDirty();
        }
    }

    /** The world as the dresser asks it: one chunk's blocks, its neighbours' at the edges (unloaded counts as not solid). */
    static final class View implements DressView {
        final ServerLevel level;
        final LevelChunk home;
        final PlacedBlocks placed;
        final int highest;
        private final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        private LevelChunk last;

        View(ServerLevel level, LevelChunk home) {
            this.level = level;
            this.home = home;
            this.placed = PlacedBlocks.get(level);
            int hi = level.getMinBuildHeight();
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) hi = Math.max(hi, home.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
            this.highest = hi;
            this.last = home;
        }

        private LevelChunk chunk(int x, int z) {
            int cx = x >> 4, cz = z >> 4;
            if (last != null && last.getPos().x == cx && last.getPos().z == cz) return last;
            LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
            if (c != null) last = c;
            return c;
        }

        private BlockState state(int x, int y, int z) {
            LevelChunk c = chunk(x, z);
            if (c == null) return null;
            return c.getBlockState(m.set(x, y, z));
        }

        @Override
        public boolean solid(int x, int y, int z) {
            BlockState s = state(x, y, z);
            return s != null && s.isSolidRender(level, m.set(x, y, z));
        }

        @Override
        public boolean air(int x, int y, int z) {
            BlockState s = state(x, y, z);
            return s != null && s.isAir();
        }

        @Override
        public boolean covered(int x, int y, int z) {
            LevelChunk c = chunk(x, z);
            return c != null && y < c.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
        }

        @Override
        public boolean guarded(int x, int y, int z) {
            return placed.placed(m.set(x, y, z));
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel level) {
            PENDING.remove(level);
            JOBS.remove(level);
            WRITES.remove(level);
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        long[] k = new long[dressed.size()], v = new long[dressed.size()];
        int i = 0;
        for (var e : dressed.long2LongEntrySet()) {
            k[i] = e.getLongKey();
            v[i++] = e.getLongValue();
        }
        tag.putInt("Version", VERSION);
        tag.putLongArray("K", k);
        tag.putLongArray("D", v);
        return tag;
    }

    static BloomDressing load(CompoundTag tag) {
        BloomDressing d = new BloomDressing();
        // Stamps from an older plan (the sparse first build) are dropped, so those chunks fill in when they next load.
        if (tag.getInt("Version") < VERSION) return d;
        long[] k = tag.getLongArray("K"), v = tag.getLongArray("D");
        for (int i = 0; i < Math.min(k.length, v.length); i++) d.dressed.put(k[i], v[i]);
        return d;
    }
}
