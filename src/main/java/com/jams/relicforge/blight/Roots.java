package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.BlightPace;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.plenum.MainsData;
import com.jams.relicforge.plenum.PlenumRegistry;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.blight.block.BlightBlocks;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Blight's roots in the Plenum (Nether expansion 3.6, step 3; the rules in core.plenum.Roots). A Nether Hive under
 * an overworld Hive (its point times eight within 128 blocks) is that Hive's root: the Hive above ages half as fast
 * again while watched, its Hold keeps Wardens in reserve, and a thread of lit comb grows down from under its Heart,
 * found only from below. Breaking the root's Heart cuts it: the Hive above drops a strain band and its reserve is spent.
 * A wounded overworld Hive a day old (any, at the standard pace) rolls once to send a root down; it founds itself once
 * someone loads the Nether ground under it, in solid rock, clear of spawn, portals, homes and other Hives. Every Nether
 * Hive plates the Mains near it with its own plating (the Main can't climb past a quarter) and sinks a lit drill into
 * the lava sea that feeds it. Nothing is said; it's seen and heard.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Roots {
    private Roots() {}

    /** How often the Nether side looks round (ticks). */
    static final int EVERY = 100;
    /** How many plating blocks a Nether Hive lays a look. */
    static final int PLATE_STEP = 2;

    // --- what's kept --------------------------------------------------------------------------------------------

    /** A root waiting to be founded under an overworld Hive, at Nether (x, z). */
    record Pending(long hive, int x, int z, int strain) {}

    /** Kept on the overworld. */
    static final class Data extends SavedData {
        static final String NAME = RelicForge.MODID + "_blight_roots";
        final List<Pending> pending = new ArrayList<>();
        /** Overworld Hives that have rolled for their root. */
        final LongSet rolled = new LongOpenHashSet();
        /** An overworld Hive's Warden reserve, and when the root last sent one up. */
        final Map<Long, Integer> reserve = new HashMap<>();
        final Map<Long, Long> filled = new HashMap<>();
        /** An overworld Hive's thread of comb: what it grew through rock, and through open air. */
        final Map<Long, LongArrayList> threadRock = new HashMap<>(), threadAir = new HashMap<>();
        /** A Nether Hive's plating on the Mains, and its drill's blocks (and when the drill last fed it). */
        final Map<Long, LongArrayList> plating = new HashMap<>(), drill = new HashMap<>();
        final Map<Long, Long> fed = new HashMap<>();

        static Data of(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(Data::load, Data::new, NAME);
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag pl = new ListTag();
            for (Pending p : pending) {
                CompoundTag t = new CompoundTag();
                t.putLong("Hive", p.hive());
                t.putInt("X", p.x());
                t.putInt("Z", p.z());
                t.putInt("Strain", p.strain());
                pl.add(t);
            }
            tag.put("Pending", pl);
            tag.put("Rolled", new LongArrayTag(rolled.toLongArray()));
            CompoundTag rs = new CompoundTag();
            reserve.forEach((k, v) -> rs.putInt(Long.toString(k), v));
            tag.put("Reserve", rs);
            tag.put("Filled", longs(filled));
            tag.put("ThreadRock", lists(threadRock));
            tag.put("ThreadAir", lists(threadAir));
            tag.put("Plating", lists(plating));
            tag.put("Drill", lists(drill));
            tag.put("Fed", longs(fed));
            return tag;
        }

        static Data load(CompoundTag tag) {
            Data d = new Data();
            for (Tag t : tag.getList("Pending", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                d.pending.add(new Pending(c.getLong("Hive"), c.getInt("X"), c.getInt("Z"), c.getInt("Strain")));
            }
            for (long l : tag.getLongArray("Rolled")) d.rolled.add(l);
            CompoundTag rs = tag.getCompound("Reserve");
            for (String k : rs.getAllKeys()) {
                Long id = id(k);
                if (id != null) d.reserve.put(id, rs.getInt(k));
            }
            longs(tag.getCompound("Filled"), d.filled);
            lists(tag.getCompound("ThreadRock"), d.threadRock);
            lists(tag.getCompound("ThreadAir"), d.threadAir);
            lists(tag.getCompound("Plating"), d.plating);
            lists(tag.getCompound("Drill"), d.drill);
            longs(tag.getCompound("Fed"), d.fed);
            return d;
        }

        private static CompoundTag longs(Map<Long, Long> m) {
            CompoundTag t = new CompoundTag();
            m.forEach((k, v) -> t.putLong(Long.toString(k), v));
            return t;
        }

        private static void longs(CompoundTag t, Map<Long, Long> into) {
            for (String k : t.getAllKeys()) {
                Long id = id(k);
                if (id != null) into.put(id, t.getLong(k));
            }
        }

        private static CompoundTag lists(Map<Long, LongArrayList> m) {
            CompoundTag t = new CompoundTag();
            m.forEach((k, v) -> t.putLongArray(Long.toString(k), v.toLongArray()));
            return t;
        }

        private static void lists(CompoundTag t, Map<Long, LongArrayList> into) {
            for (String k : t.getAllKeys()) {
                Long id = id(k);
                if (id != null) into.put(id, new LongArrayList(t.getLongArray(k)));
            }
        }

        @Nullable
        private static Long id(String k) {
            try {
                return Long.parseLong(k);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    private static boolean on() {
        return ServerConfig.plenumRoots() && ServerConfig.plenumMains();
    }

    // --- linking ------------------------------------------------------------------------------------------------

    /** The root of overworld Hive {@code h}: a Nether Hive under it, or null. */
    @Nullable
    public static Hives.Hive rootOf(MinecraftServer server, Hives.Hive h) {
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) return null;
        for (Hives.Hive n : Hives.of(nether).all()) {
            if (com.jams.relicforge.core.plenum.Roots.linked(h.heart.getX(), h.heart.getZ(), n.heart.getX(), n.heart.getZ())) return n;
        }
        return null;
    }

    /** The overworld Hives Nether Hive {@code n} is the root of. */
    public static List<Hives.Hive> above(MinecraftServer server, Hives.Hive n) {
        List<Hives.Hive> out = new ArrayList<>();
        for (Hives.Hive h : Hives.of(server.overworld()).all()) {
            if (com.jams.relicforge.core.plenum.Roots.linked(h.heart.getX(), h.heart.getZ(), n.heart.getX(), n.heart.getZ())) out.add(h);
        }
        return out;
    }

    // --- the Hive above (Hives.tick, every 40 ticks) ------------------------------------------------------------

    /**
     * An overworld Hive's beat: it rolls for its root once it's due, its root sends Wardens up and grows its thread.
     * Returns the extra watched ticks it gets (it ages faster while rooted).
     */
    static long beat(ServerLevel level, Hives.Hive h, long now, long beat) {
        if (level.dimension() != Level.OVERWORLD || !on() || h.lingering) return 0;
        MinecraftServer server = level.getServer();
        Data d = Data.of(server);
        Hives.Hive root = rootOf(server, h);
        if (root == null) {
            roll(level, d, h, now);
            return 0;
        }
        d.rolled.add(h.id); // rooted already: nothing to send down
        long last = d.filled.getOrDefault(h.id, 0L);
        int have = d.reserve.getOrDefault(h.id, 0);
        if (have < com.jams.relicforge.core.plenum.Roots.RESERVE_MAX && now - last >= com.jams.relicforge.core.plenum.Roots.RESERVE_EVERY) {
            d.reserve.put(h.id, have + 1);
            d.filled.put(h.id, now);
            d.setDirty();
        }
        thread(level, d, h);
        return com.jams.relicforge.core.plenum.Roots.rootedExtra(beat);
    }

    /** A day old (and, calm, wounded and left standing), it rolls once to send a root down under itself. */
    private static void roll(ServerLevel level, Data d, Hives.Hive h, long now) {
        long watched = h.watched < 0 ? now - h.born : h.watched;
        boolean calm = BlightPace.calm(Hives.pace(level));
        if (!com.jams.relicforge.core.plenum.Roots.rolls(watched, d.rolled.contains(h.id), calm, h.stirred())) return;
        if (!level.getGameRules().getBoolean(Hives.NATURAL)) return;
        d.rolled.add(h.id);
        d.setDirty();
        if (level.getRandom().nextDouble() >= com.jams.relicforge.core.plenum.Roots.ROOT_CHANCE) return;
        int strain = (int) Math.round(h.strain(now) * com.jams.relicforge.core.plenum.Roots.ROOT_STRAIN);
        d.pending.add(new Pending(h.id, com.jams.relicforge.core.plenum.Roots.under(h.heart.getX()),
                com.jams.relicforge.core.plenum.Roots.under(h.heart.getZ()), strain));
    }

    /** One more block of the lit thread down from under the Heart: through rock and through any cave it crosses. */
    private static void thread(ServerLevel level, Data d, Hives.Hive h) {
        LongArrayList rock = d.threadRock.computeIfAbsent(h.id, k -> new LongArrayList());
        LongArrayList air = d.threadAir.computeIfAbsent(h.id, k -> new LongArrayList());
        int grown = rock.size() + air.size();
        // Blocks it couldn't go through (ore, water, anything built) still count toward its depth.
        for (int step = 0; step < 4 && grown < com.jams.relicforge.core.plenum.Roots.THREAD_DEPTH; step++) {
            BlockPos at = h.heart.below(com.jams.relicforge.core.plenum.Roots.THREAD_FROM + depth(d, h.id));
            if (at.getY() <= level.getMinBuildHeight() + 2 || !level.isLoaded(at)) return;
            BlockState s = level.getBlockState(at);
            BlockState comb = ModBlocks.BLIGHT_COMB.get().defaultBlockState();
            if (s.isAir()) {
                level.setBlock(at, comb, 2);
                air.add(at.asLong());
            } else if (s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL)) {
                level.setBlock(at, comb, 2);
                rock.add(at.asLong());
            } else {
                skipped.merge(h.id, 1, Integer::sum);
                grown++;
                continue;
            }
            d.setDirty();
            return; // one block a beat
        }
    }

    /** Blocks a thread passed over (not saved: it just looks again). */
    private static final Map<Long, Integer> skipped = new HashMap<>();

    private static int depth(Data d, long hive) {
        LongArrayList r = d.threadRock.get(hive), a = d.threadAir.get(hive);
        return (r == null ? 0 : r.size()) + (a == null ? 0 : a.size()) + skipped.getOrDefault(hive, 0);
    }

    private static void unthread(ServerLevel over, Data d, long hive) {
        LongArrayList rock = d.threadRock.remove(hive), air = d.threadAir.remove(hive);
        skipped.remove(hive);
        BlockState comb = ModBlocks.BLIGHT_COMB.get().defaultBlockState();
        if (rock != null) for (long l : rock) {
            BlockPos p = BlockPos.of(l);
            if (over.isLoaded(p) && over.getBlockState(p).is(comb.getBlock()))
                over.setBlock(p, (p.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(), 2);
        }
        if (air != null) for (long l : air) {
            BlockPos p = BlockPos.of(l);
            if (over.isLoaded(p) && over.getBlockState(p).is(comb.getBlock())) over.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        }
        d.setDirty();
    }

    /** A Hold's Knot room wakes: one of its Hive's reserve Wardens stands with it, if it has one. */
    static boolean takeWarden(MinecraftServer server, long hive) {
        Data d = Data.of(server);
        int have = d.reserve.getOrDefault(hive, 0);
        if (have <= 0) return false;
        d.reserve.put(hive, have - 1);
        d.setDirty();
        return true;
    }

    /** Whether a Nether Hive takes this creature anywhere in its territory: it eats the Nether's own. */
    static boolean feeds(ServerLevel level, Mob m) {
        if (level.dimension() != Level.NETHER || !on()) return false;
        EntityType<?> t = m.getType();
        return t == EntityType.PIGLIN || t == EntityType.PIGLIN_BRUTE || t == EntityType.HOGLIN;
    }

    // --- a Hive dies (Hives.collapse) ---------------------------------------------------------------------------

    static void collapsed(ServerLevel level, Hives.Hive h, @Nullable ServerPlayer by) {
        MinecraftServer server = level.getServer();
        Data d = Data.of(server);
        if (level.dimension() == Level.OVERWORLD) {
            d.pending.removeIf(p -> p.hive() == h.id);
            d.rolled.remove(h.id);
            d.reserve.remove(h.id);
            d.filled.remove(h.id);
            unthread(level, d, h.id);
            d.setDirty();
            return;
        }
        if (level.dimension() != Level.NETHER) return;
        unplate(level, d, h.id);
        undrill(level, d, h.id);
        d.fed.remove(h.id);
        d.setDirty();
        List<Hives.Hive> above = above(server, h);
        if (above.isEmpty()) return;
        // A root cut: each Hive above drops a band, its Hold's reserve spent, and it shudders where anyone up there hears.
        ServerLevel over = server.overworld();
        long now = over.getGameTime();
        for (Hives.Hive o : above) {
            int strain = o.strain(now);
            long[] cut = com.jams.relicforge.core.plenum.Roots.cutFrom(strain - com.jams.relicforge.core.plenum.Roots.cutTo(strain), o.start,
                    o.watched < 0 ? 0 : o.watched);
            o.start -= (int) cut[0];
            if (o.watched >= 0) o.watched -= cut[1];
            d.reserve.remove(o.id);
            d.filled.put(o.id, now);
            unthread(over, d, o.id);
            if (over.isLoaded(o.heart)) {
                over.playSound(null, o.heart, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 3f, 0.4f);
                over.playSound(null, o.heart, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.5f, 0.5f);
                SceneFx.play(over, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(o.heart.getX() + 0.5, o.heart.getY() + 0.5, o.heart.getZ() + 0.5), 1.8f, 10); // was SCULK_SOUL
            }
        }
        Hives.of(over).setDirty();
        d.setDirty();
        if (by != null) {
            com.jams.relicforge.blight.spine.Spine.reach(com.jams.relicforge.blight.spine.Spine.present(by, net.minecraft.world.phys.Vec3.atCenterOf(h.heart)),
                    com.jams.relicforge.core.blight.spine.Step.ROOT);
            LedgerErrands.rootCut(by);
            com.jams.relicforge.interstice.NetherEndDeeds.award(by, "plenum/root_cut");
        }
    }

    // --- the Nether side ----------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != Level.NETHER) return;
        if (level.getGameTime() % EVERY != 37 || !on()) return;
        MinecraftServer server = level.getServer();
        Data d = Data.of(server);
        for (Pending p : List.copyOf(d.pending)) found(level, d, p);
        long now = level.getGameTime();
        // Nether/End step 7 (design 5.5): after the cure the Mains run clean; what plating there was comes away.
        boolean cured = com.jams.relicforge.archivist.Cured.is(server);
        for (Hives.Hive h : Hives.of(level).all()) {
            if (cured && d.plating.containsKey(h.id)) unplate(level, d, h.id);
            if (!level.isLoaded(h.heart) || !BlightLoad.watched(level, h.heart) || h.sealed(now)) continue;
            if (com.jams.relicforge.secret.Containment.contained(server)) continue; // final review 1: under glass, asleep
            if (!cured) plate(level, d, h);
            drill(level, d, h, now);
        }
    }

    /** A waiting root founds itself once its ground is loaded; it's dropped where it never could. */
    private static void found(ServerLevel nether, Data d, Pending p) {
        BlockPos c = new BlockPos(p.x(), 64, p.z());
        if (!nether.isLoaded(c)) return;
        d.pending.remove(p);
        d.setDirty();
        MinecraftServer server = nether.getServer();
        Hives.Hive above = Hives.of(server.overworld()).byId(p.hive());
        if (above == null || rootOf(server, above) != null || !Hives.mayRoot(nether)) return;
        BlockPos spawn = server.overworld().getSharedSpawnPos();
        if (!com.jams.relicforge.core.plenum.Roots.clearOfSpawn(p.x(), p.z(), spawn.getX(), spawn.getZ())) return;
        Hives hs = Hives.of(nether);
        RandomSource rng = nether.getRandom();
        for (int tries = 0; tries < 9; tries++) {
            int x = p.x() + (tries == 0 ? 0 : rng.nextInt(25) - 12), z = p.z() + (tries == 0 ? 0 : rng.nextInt(25) - 12);
            if (!com.jams.relicforge.core.plenum.Roots.linked(above.heart.getX(), above.heart.getZ(), x, z)) continue;
            BlockPos at = solid(nether, x, z);
            if (at == null || !clear(nether, hs, at)) continue;
            Hives.Hive root = Hives.create(nether, at, p.strain());
            RelicForge.LOGGER.debug("Blight: root of Hive {} founded at {}", p.hive(), root.heart.toShortString());
            return;
        }
    }

    /** A point in solid rock in the column at (x, z), nearest the Nether's middle height; or null. */
    @Nullable
    private static BlockPos solid(ServerLevel nether, int x, int z) {
        for (int dy = 0; dy <= 40; dy++) {
            for (int sign : new int[] {1, -1}) {
                int y = 64 + dy * sign;
                if (y < 40 || y > 104) continue;
                BlockPos p = new BlockPos(x, y, z);
                if (inRock(nether, p)) return p;
            }
        }
        return null;
    }

    private static boolean inRock(ServerLevel nether, BlockPos p) {
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, -2, -2), p.offset(2, 2, 2))) {
            BlockState s = nether.getBlockState(q);
            if (s.isAir() || !s.getFluidState().isEmpty() || s.hasBlockEntity() || s.is(Blocks.BEDROCK)) return false;
        }
        return true;
    }

    /** Clear of other Hives, homes, Ward seals and the Nether's portals, and nothing built near. */
    private static boolean clear(ServerLevel nether, Hives hs, BlockPos at) {
        for (Hives.Hive o : hs.all()) if (o.heart.distSqr(at) < (double) com.jams.relicforge.core.blight.HiveGrowth.APART * com.jams.relicforge.core.blight.HiveGrowth.APART) return false;
        if (Hives.homeNear(nether, at.getX(), at.getZ()) || com.jams.relicforge.rune.Wards.sealedQuietly(nether, at)) return false;
        if (com.jams.relicforge.realm.PlacedBlocks.get(nether).anyIn(at.getX() - 16, at.getZ() - 16, at.getX() + 16, at.getZ() + 16)) return false;
        int ring = com.jams.relicforge.core.plenum.Roots.PORTAL_RING;
        return nether.getPoiManager().getInRange(t -> t.is(PoiTypes.NETHER_PORTAL), at, ring, PoiManager.Occupancy.ANY).findAny().isEmpty();
    }

    // --- plating the Mains ----------------------------------------------------------------------------------------

    private static boolean shell(BlockState s) {
        return s.is(PlenumRegistry.PLATE.get()) || s.is(PlenumRegistry.BAND.get());
    }

    private static BlockState plating() {
        return ModBlocks.BLIGHT_PLATING.get().defaultBlockState().setValue(BlightBlocks.ASPECT, Aspect.CINDER.ordinal());
    }

    /**
     * A Nether Hive near a Main plates it: first on its roof nearest the Hive, then on out over the shell from plating
     * already laid (and back into gaps someone broke). The Main it plates holds no more than a quarter.
     */
    private static void plate(ServerLevel level, Data d, Hives.Hive h) {
        long seed = level.getSeed();
        int[] roof = Mains.nearestRoof(seed, h.heart.getX(), h.heart.getZ(), h.radius() + com.jams.relicforge.core.plenum.Roots.PLATE_REACH);
        if (roof == null) return;
        LongArrayList laid = d.plating.computeIfAbsent(h.id, k -> new LongArrayList());
        MainsData mains = MainsData.of(level);
        RandomSource rng = level.getRandom();
        BlockState plating = plating();
        int placed = 0;
        for (int tries = 0; tries < 8 && placed < PLATE_STEP; tries++) {
            BlockPos at;
            if (laid.isEmpty()) {
                at = new BlockPos(roof[0], roof[1] - 1, roof[2]);
            } else {
                BlockPos from = BlockPos.of(laid.getLong(rng.nextInt(laid.size())));
                if (level.isLoaded(from) && level.getBlockState(from).isAir()) at = from; // broken off: it grows back
                else if (laid.size() >= com.jams.relicforge.core.plenum.Roots.PLATE_MAX) continue;
                else at = from.relative(Direction.getRandom(rng));
            }
            if (!level.isLoaded(at)) continue;
            BlockState s = level.getBlockState(at);
            boolean regrow = s.isAir() && laid.contains(at.asLong());
            if (!shell(s) && !regrow) continue;
            level.setBlock(at, plating, 3);
            if (!regrow) laid.add(at.asLong());
            Mains.Edge e = Mains.edgeAt(seed, at.getX(), at.getY(), at.getZ());
            if (e != null) mains.plate(e.id(), h.id);
            placed++;
        }
        if (placed > 0) {
            d.setDirty();
            level.playSound(null, BlockPos.of(laid.getLong(laid.size() - 1)), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 1f, 0.6f);
        }
    }

    /** A Nether Hive's plating comes away, the Mains' own plate back under it. */
    private static void unplate(ServerLevel nether, Data d, long hive) {
        LongArrayList laid = d.plating.remove(hive);
        MainsData.of(nether).unplate(hive);
        if (laid == null) return;
        BlockState plate = PlenumRegistry.PLATE.get().defaultBlockState();
        for (long l : laid) {
            BlockPos p = BlockPos.of(l);
            if (!nether.isLoaded(p)) continue;
            BlockState s = nether.getBlockState(p);
            if (s.is(ModBlocks.BLIGHT_PLATING.get()) || s.isAir()) nether.setBlock(p, plate, 3);
        }
    }

    /** Whether {@code pos} is a piece of a Nether Hive's plating on a Main. */
    private static boolean onMain(MinecraftServer server, BlockPos pos) {
        long l = pos.asLong();
        for (LongArrayList laid : Data.of(server).plating.values()) if (laid.contains(l)) return true;
        return false;
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.NETHER) return;
        if (!event.getState().is(ModBlocks.BLIGHT_PLATING.get()) || !(event.getPlayer() instanceof ServerPlayer p)) return;
        if (onMain(level.getServer(), event.getPos())) LedgerErrands.salvaged(p);
    }

    // --- the drill ------------------------------------------------------------------------------------------------

    /**
     * A Nether Hive near the lava sea sinks a drill into it once: a column of plating round a lit core, standing in the
     * sea, that feeds the Hive as a Siphon does.
     */
    private static void drill(ServerLevel level, Data d, Hives.Hive h, long now) {
        LongArrayList blocks = d.drill.get(h.id);
        int sea = com.jams.relicforge.core.plenum.Roots.LAVA_SEA;
        if (blocks == null) {
            BlockPos at = seaSpot(level, h);
            if (at == null) return;
            blocks = new LongArrayList();
            BlockState plating = plating(), core = ModBlocks.BLIGHT_COMB.get().defaultBlockState();
            for (int y = sea - com.jams.relicforge.core.plenum.Roots.DRILL_DOWN; y <= sea + com.jams.relicforge.core.plenum.Roots.DRILL_UP + 1; y++) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        boolean middle = dx == 0 && dz == 0, top = y == sea + com.jams.relicforge.core.plenum.Roots.DRILL_UP + 1;
                        if (top && !middle) continue;
                        BlockPos p = new BlockPos(at.getX() + dx, y, at.getZ() + dz);
                        BlockState s = level.getBlockState(p);
                        if (!s.isAir() && !s.is(Blocks.LAVA)) continue;
                        level.setBlock(p, middle ? core : plating, 3);
                        blocks.add(p.asLong());
                    }
                }
            }
            d.drill.put(h.id, blocks);
            d.fed.put(h.id, now);
            d.setDirty();
            level.playSound(null, at, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 3f, 0.5f);
            return;
        }
        if (blocks.isEmpty()) return;
        BlockPos top = BlockPos.of(blocks.getLong(blocks.size() - 1));
        if (!level.isLoaded(top)) return;
        // The sea drawn up it.
        SceneFx.play(level, SceneVerb.SPARKS, SceneLook.CHITIN, new Vec3(top.getX() + 0.5, top.getY() + 1, top.getZ() + 0.5), 0.45f, 1); // was LAVA
        SceneFx.play(level, SceneVerb.JET, SceneLook.CHITIN, new Vec3(top.getX() + 0.5, top.getY() - 3, top.getZ() + 0.5), 1.05f, 2); // was FLAME
        if (now - d.fed.getOrDefault(h.id, now) >= HivePlan.SIPHON_EVERY) {
            d.fed.put(h.id, now);
            h.food++;
            Hives.of(level).setDirty();
            d.setDirty();
            level.playSound(null, top, SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 2f, 0.4f);
        }
    }

    /** A spot of open lava sea near the Hive (lava three across, air over it); or null. */
    @Nullable
    private static BlockPos seaSpot(ServerLevel level, Hives.Hive h) {
        RandomSource rng = level.getRandom();
        int sea = com.jams.relicforge.core.plenum.Roots.LAVA_SEA, reach = com.jams.relicforge.core.plenum.Roots.DRILL_REACH;
        for (int tries = 0; tries < 12; tries++) {
            BlockPos at = new BlockPos(h.heart.getX() + rng.nextInt(2 * reach + 1) - reach, sea, h.heart.getZ() + rng.nextInt(2 * reach + 1) - reach);
            if (!level.isLoaded(at)) continue;
            boolean ok = true;
            for (int dx = -1; dx <= 1 && ok; dx++) {
                for (int dz = -1; dz <= 1 && ok; dz++) {
                    BlockPos p = at.offset(dx, 0, dz);
                    ok = level.getBlockState(p).is(Blocks.LAVA) && level.getBlockState(p.above()).isAir() && level.getBlockState(p.above(4)).isAir();
                }
            }
            if (ok) return at;
        }
        return null;
    }

    private static void undrill(ServerLevel nether, Data d, long hive) {
        LongArrayList blocks = d.drill.remove(hive);
        if (blocks == null) return;
        for (long l : blocks) {
            BlockPos p = BlockPos.of(l);
            if (!nether.isLoaded(p)) continue;
            BlockState s = nether.getBlockState(p);
            if (!s.is(ModBlocks.BLIGHT_PLATING.get()) && !s.is(ModBlocks.BLIGHT_COMB.get())) continue;
            nether.setBlock(p, p.getY() <= com.jams.relicforge.core.plenum.Roots.LAVA_SEA ? Blocks.LAVA.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        }
    }

    /** For the debug command: sends {@code h}'s root down now (founded once the ground under it is loaded). */
    public static void sendDown(ServerLevel over, Hives.Hive h) {
        Data d = Data.of(over.getServer());
        d.rolled.add(h.id);
        d.pending.add(new Pending(h.id, com.jams.relicforge.core.plenum.Roots.under(h.heart.getX()),
                com.jams.relicforge.core.plenum.Roots.under(h.heart.getZ()), (int) Math.round(h.strain(over.getGameTime()) * com.jams.relicforge.core.plenum.Roots.ROOT_STRAIN)));
        d.setDirty();
    }
}
