package com.jams.relicforge.blight;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightCocoonBlockEntity;
import com.jams.relicforge.blight.block.BlightSealBlock;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Geometry;
import com.jams.relicforge.core.blight.HoldPlan;
import com.jams.relicforge.core.blight.works.HoldWorks;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.ThronePlan;
import com.jams.relicforge.core.blight.hegemon.HegemonSpawn;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.entity.BlightSovereign;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModBlocks;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds (part 2, step 1 of project files blight/blight-dungeons-design.md): a Hive that has fed long enough digs in.
 * Its first floor is carved into the world under its Heart (a spiral shaft down from the Heart's chamber); deeper floors
 * are grown in the pocket dimension behind resin seals (Jams's answer 9C). Each floor is planned by {@link HoldPlan};
 * its rooms wake when a player comes near (Nests and Choirs fill with blighted creatures, Larders' cocoons hatch, the
 * Knot's guards stand), and cutting its Knot opens the seal down and the Ossuary's door. Floors are built a slice a tick.
 * Kept on the overworld's data (server-wide); a Hold dies with its Hive.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Holds extends SavedData {
    private static final String NAME = RelicForge.MODID + "_blight_holds";
    /** In persistent data: a Choir's screecher (its alert carries three times as far). */
    public static final String CHOIR = "relicforge_blight_choir";
    /** On a Hold's creatures: they keep to their rooms, not to the Hive's territory above. */
    public static final String HELD = "relicforge_blight_held";
    /** Where pocket floors are grown: their own row of cells, clear of folds, duels and limbo. */
    static final int POCKET_Z = -65_536, POCKET_Y = 100, CELL = 512;
    /** Blocks placed per tick while a floor grows. */
    private static final int BUDGET = 2500;
    /** The most of a tick a floor's build may take (rf304), whatever its budget. */
    private static final long TICK_NANOS = 3_000_000L;
    /** Kinds the Hold fills its rooms with when its Hive hasn't eaten enough (Hollow: what lives underground). */
    private static final List<String> DEPTHS = List.of("minecraft:zombie", "minecraft:skeleton", "minecraft:spider",
            "minecraft:cave_spider", "minecraft:creeper", "minecraft:witch", "minecraft:husk");

    static final class Floor {
        int index;
        /** The Throne: the Sovereign's hall, the floor below the last Knot. */
        boolean throne;
        /** How many times it has regrown (its rooms are planned anew each time). */
        int generation;
        /** When a player was last on it. */
        long lastSeen;
        java.util.UUID sovereign;
        ResourceKey<Level> dim;
        BlockPos origin;
        int strain;
        boolean built, knotCut;
        /** Built as Works (rf224); a floor grown before then is rebuilt as Works when nobody is on it. */
        boolean works;
        /** Its seals stand in their gates (rf227); a floor grown before then gets them when next visited. */
        boolean framed;
        /**
         * Which stair it has (rf233: 1, the walkable spiral; rf330: 2, steps facing the way up and the way in cut through
         * the Apex's floor); an older first floor's is rebuilt when someone comes near.
         */
        int stair;
        /** Its hollows drained and the water round them walled off (rf331); an older first floor's are when next visited. */
        boolean drained;
        /** Its Knot chamber's window onto the Annex looked for (E2), and the panes it set (none if no wall would take one). */
        boolean windowed;
        long[] window = new long[0];
        int woken; // a bit per room
        BlockPos knot, down, up;
        final List<BlockPos> doors = new ArrayList<>();

        Floor(int index) {
            this.index = index;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Index", index);
            t.putBoolean("Throne", throne);
            t.putInt("Generation", generation);
            t.putLong("LastSeen", lastSeen);
            if (sovereign != null) t.putUUID("Sovereign", sovereign);
            if (dim != null) t.putString("Dim", dim.location().toString());
            if (origin != null) t.putLong("Origin", origin.asLong());
            t.putInt("Strain", strain);
            t.putBoolean("Built", built);
            t.putBoolean("KnotCut", knotCut);
            t.putBoolean("Works", works);
            t.putBoolean("Framed", framed);
            t.putInt("StairV", stair);
            t.putBoolean("Drained", drained);
            t.putBoolean("Windowed", windowed);
            t.putLongArray("Window", window);
            t.putInt("Woken", woken);
            if (knot != null) t.putLong("Knot", knot.asLong());
            if (down != null) t.putLong("Down", down.asLong());
            if (up != null) t.putLong("Up", up.asLong());
            t.putLongArray("Doors", doors.stream().mapToLong(BlockPos::asLong).toArray());
            return t;
        }

        static Floor load(CompoundTag t) {
            Floor f = new Floor(t.getInt("Index"));
            f.throne = t.getBoolean("Throne");
            f.generation = t.getInt("Generation");
            f.lastSeen = t.getLong("LastSeen");
            if (t.hasUUID("Sovereign")) f.sovereign = t.getUUID("Sovereign");
            if (t.contains("Dim")) f.dim = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(t.getString("Dim")));
            if (t.contains("Origin")) f.origin = BlockPos.of(t.getLong("Origin"));
            f.strain = t.getInt("Strain");
            f.built = t.getBoolean("Built");
            f.knotCut = t.getBoolean("KnotCut");
            f.works = t.getBoolean("Works");
            f.framed = t.getBoolean("Framed");
            f.drained = t.getBoolean("Drained");
            f.windowed = t.getBoolean("Windowed");
            f.window = t.getLongArray("Window");
            f.stair = t.contains("StairV") ? t.getInt("StairV") : t.getBoolean("Stair") ? 1 : 0;
            f.woken = t.getInt("Woken");
            if (t.contains("Knot")) f.knot = BlockPos.of(t.getLong("Knot"));
            if (t.contains("Down")) f.down = BlockPos.of(t.getLong("Down"));
            if (t.contains("Up")) f.up = BlockPos.of(t.getLong("Up"));
            for (long p : t.getLongArray("Doors")) f.doors.add(BlockPos.of(p));
            return f;
        }

        HoldPlan.Floor plan(Hold hold) {
            long seed = hold.seed + generation * 0x5851F42D4C957F2DL;
            return works ? HoldPlan.floor(seed, index, strain, spokes(hold.hive)) : HoldPlan.legacyFloor(seed, index, strain);
        }
    }

    public static final class Hold {
        public final long hive;
        final ResourceKey<Level> dim;
        final BlockPos heart;
        final long seed;
        final int cell;
        final Aspect aspect;
        final List<Floor> floors = new ArrayList<>();
        /** Once its Sovereign falls: when it comes down (-1 while it stands). */
        long collapseAt = -1;
        /** When it dug in (-1: before rf202, set when next seen). */
        long dugAt = -1;
        /** Once it has ascended (step 6): its Crucible under the Throne (-1: it hasn't). */
        int crucible = -1;
        /** An outpost's way down (rf234): the seal in its room's floor, gated, always open. */
        BlockPos gate;
        /**
         * A stretch of the Annex's Underbelly (part 5, step 6; {@link Underbelly}): the cell of the region it lies under
         * (-1: a Hive's own Hold), and which stretch of five floors it is (1 the first).
         */
        int annex = -1, stretch;

        /** Every floor of it lies in the pocket, the first too (an outpost's, or an Underbelly stretch's). */
        boolean pocketOnly() {
            return outpost() || annex >= 0;
        }

        /** An outpost's Hold (rf234): its Hive stands in a Backrooms level, so every floor, the first too, is in the pocket. */
        boolean outpost() {
            return com.jams.relicforge.backrooms.BackroomsLevels.of(dim) != null;
        }

        /** Where someone brought up out of it stands: by the Heart, or by an outpost's gate. */
        Vec3 surface() {
            return gate != null ? Vec3.atBottomCenterOf(gate.offset(2, 1, 0)) : Vec3.atBottomCenterOf(heart.above(2));
        }

        Hold(long hive, ResourceKey<Level> dim, BlockPos heart, long seed, int cell, Aspect aspect) {
            this.hive = hive;
            this.dim = dim;
            this.heart = heart;
            this.seed = seed;
            this.cell = cell;
            this.aspect = aspect;
        }

        public int depth() {
            return floors.size();
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("Hive", hive);
            t.putString("Dim", dim.location().toString());
            t.putLong("Heart", heart.asLong());
            t.putLong("Seed", seed);
            t.putInt("Cell", cell);
            t.putString("Aspect", aspect.id());
            ListTag l = new ListTag();
            for (Floor f : floors) l.add(f.save());
            t.put("Floors", l);
            t.putLong("CollapseAt", collapseAt);
            t.putLong("DugAt", dugAt);
            t.putInt("Crucible", crucible);
            if (gate != null) t.putLong("Gate", gate.asLong());
            if (annex >= 0) {
                t.putInt("Annex", annex);
                t.putInt("Stretch", stretch);
            }
            return t;
        }

        static Hold load(CompoundTag t) {
            Hold h = new Hold(t.getLong("Hive"), ResourceKey.create(Registries.DIMENSION, new ResourceLocation(t.getString("Dim"))),
                    BlockPos.of(t.getLong("Heart")), t.getLong("Seed"), t.getInt("Cell"), Aspect.byId(t.getString("Aspect")));
            for (Tag f : t.getList("Floors", Tag.TAG_COMPOUND)) h.floors.add(Floor.load((CompoundTag) f));
            h.collapseAt = t.contains("CollapseAt") ? t.getLong("CollapseAt") : -1;
            h.dugAt = t.contains("DugAt") ? t.getLong("DugAt") : -1;
            h.crucible = t.contains("Crucible") ? t.getInt("Crucible") : -1;
            if (t.contains("Gate")) h.gate = BlockPos.of(t.getLong("Gate"));
            if (t.contains("Annex")) {
                h.annex = t.getInt("Annex");
                h.stretch = t.getInt("Stretch");
            }
            if (h.floors.stream().noneMatch(f -> f.throne)) h.addThrone(); // dug before Thrones grew
            return h;
        }

        /** The Throne, below the last floor. */
        Floor throne() {
            Floor f = floors.get(floors.size() - 1);
            return f.throne ? f : null;
        }

        void addThrone() {
            Floor t = new Floor(floors.size());
            t.throne = true;
            floors.add(t);
        }
    }

    private final List<Hold> holds = new ArrayList<>();
    private int nextCell;

    List<Hold> holds() {
        return holds;
    }

    public static Holds of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Holds::load, Holds::new, NAME);
    }

    private static Holds load(CompoundTag t) {
        Holds hs = new Holds();
        for (Tag h : t.getList("Holds", Tag.TAG_COMPOUND)) hs.holds.add(Hold.load((CompoundTag) h));
        hs.nextCell = t.getInt("NextCell");
        return hs;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        ListTag l = new ListTag();
        for (Hold h : holds) l.add(h.save());
        t.put("Holds", l);
        t.putInt("NextCell", nextCell);
        return t;
    }

    /** A floor's creatures' strain: a Hold's grows 8 a floor; an Underbelly floor's is set when it's planned (step 6). */
    static int strainOf(Hold hold, Floor f) {
        return hold.annex >= 0 ? f.strain : HoldPlan.floorStrain(f.strain, f.index);
    }

    /** The strain a floor about to grow is built at: an Underbelly floor keeps its own. */
    static int growStrain(Hold hold, Floor to, int otherwise) {
        return hold.annex >= 0 && to.strain > 0 ? to.strain : otherwise;
    }

    /** Adds an Underbelly stretch (step 6), with a cell of its own in the pocket. */
    Hold addStretch(long hive, BlockPos mouth, long seed, Aspect aspect, int cell, int stretch) {
        Hold h = new Hold(hive, com.jams.relicforge.blight.annex.Breaches.ANNEX, mouth, seed, nextCell++, aspect);
        h.annex = cell;
        h.stretch = stretch;
        h.dugAt = Long.MAX_VALUE; // never ascends
        holds.add(h);
        setDirty();
        return h;
    }

    void remove(Hold h) {
        holds.remove(h);
        JOBS.removeIf(j -> j.hold == h);
        setDirty();
    }

    public Hold of(long hive) {
        for (Hold h : holds) if (h.hive == hive) return h;
        return null;
    }

    public List<Hold> all() {
        return List.copyOf(holds);
    }

    // --- digging in -------------------------------------------------------------------------------------------

    /** Whether a Hive is ready to dig in. */
    static boolean ready(Hives.Hive h, long now) {
        return com.jams.relicforge.core.blight.BlightPace.digs(h.food(), now - h.born, h.stirred, now);
    }

    /** {@code h} digs in: its Hold is planned and its first floor starts growing under the Heart. */
    public static Hold dig(ServerLevel level, Hives.Hive h) {
        Holds hs = of(level.getServer());
        Hold old = hs.of(h.id);
        if (old != null) return old;
        int strain = h.strain(level.getGameTime());
        Hold hold = new Hold(h.id, level.dimension(), h.heart, h.id ^ 0x4F1DL, hs.nextCell++, h.aspect);
        hold.dugAt = level.getGameTime();
        for (int i = 0; i < HoldPlan.floors(strain); i++) hold.floors.add(new Floor(i));
        hold.addThrone();
        hs.holds.add(hold);
        hs.setDirty();
        build(level, hold, hold.floors.get(0), strain);
        if (hold.outpost()) gate(level.getServer(), hold); // its way down stands at once, while the floor grows (rf234)
        level.playSound(null, h.heart, SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 2f, 0.6f);
        Component msg = Component.translatable("blight.relicforge.hold_digs");
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(h.heart, h.radius() + 32)) p.displayClientMessage(msg, true);
        return hold;
    }

    /**
     * The Hive died: its Hold dies with it. Its seals open; anyone still down in the pocket is brought up. Returns the
     * Hold it was (null: it had none), whose first floor its Hive then takes down ({@link #ruin}).
     */
    static Hold collapse(ServerLevel level, long hive) {
        Holds hs = of(level.getServer());
        Hold hold = hs.of(hive);
        if (hold == null) return null;
        hs.holds.remove(hold);
        hs.setDirty();
        JOBS.removeIf(j -> j.hold == hold);
        if (hold.crucible >= 0) Crucibles.abandon(level.getServer(), hold.crucible, hold.dim, BlockPos.containing(hold.surface()));
        // An outpost's gate closes over (rf234): chitin in its place until the level redraws the room.
        ServerLevel home = level.getServer().getLevel(hold.dim);
        if (hold.gate != null && home != null && home.getBlockState(hold.gate).is(ModBlocks.BLIGHT_SEAL.get()))
            home.setBlock(hold.gate, ModBlocks.BLIGHT_CHITIN.get().defaultBlockState(), 3);
        for (Floor f : hold.floors) {
            ServerLevel fl = f.dim == null ? null : level.getServer().getLevel(f.dim);
            if (fl == null || !f.built) continue;
            if (f.down != null) open(fl, f.down);
            for (BlockPos d : f.doors) if (fl.getBlockState(d).is(ModBlocks.BLIGHT_SEAL.get())) fl.removeBlock(d, false);
            if (f.index > 0 || hold.pocketOnly()) {
                for (ServerPlayer p : List.copyOf(fl.players())) {
                    if (p.blockPosition().closerThan(f.origin, CELL / 2.0)) {
                        DimensionTravel.send(p, hold.dim, hold.surface(), p.getYRot());
                    }
                }
            }
        }
        return hold;
    }

    /**
     * A dead Hive's Hold comes down in its world (rf550; Jams: Holds stood on after their Hive was destroyed): its first
     * floor and the shaft down to it heal over to the land round them ({@link HiveWorks#ruin}), never a block a player
     * set or one in {@code others} (where living Hives' Works stand). Its pocket floors are left: nothing leads to them now.
     */
    static void ruin(ServerLevel level, Hold hold, it.unimi.dsi.fastutil.longs.LongSet others) {
        if (hold.pocketOnly() || hold.floors.isEmpty() || !level.dimension().equals(hold.dim)) return;
        Floor f = hold.floors.get(0);
        if (f.origin == null) return;
        HiveWorks.ruin(level, Hives.of(level), firstFloorCells(hold, f), others);
    }

    /** Every cell a Hold's first floor took in its world: its rooms, walls and machinery, and its shaft. */
    static List<BlockPos> firstFloorCells(Hold hold, Floor f) {
        Long2ByteOpenHashMap marks = f.works ? worksMarks(f.plan(hold), f.origin, 0) : legacyMarks(f.plan(hold), f.origin);
        shaft(marks, hold.heart, f.origin);
        List<BlockPos> out = new ArrayList<>(marks.size());
        for (long p : marks.keySet()) out.add(BlockPos.of(p));
        return out;
    }

    /** How far round a dead Hold's seal {@link #cleanupRuin} looks for the rest of it. */
    static final int RUIN_REACH = 72;

    /**
     * /relicforge blight cleanup hold (rf550): the first floor of a Hold whose Hive died before Holds came down with their
     * Hives (nothing remembers where it was). Found by its seals and Knots within {@code r} of {@code at}: every block of
     * the Blight's within {@link #RUIN_REACH} of them, and the hollows between them, heals over as a dead Hold's does.
     * Leaves alone every block a player set, anything near a living Hive and every living Hold's floors. Loaded chunks
     * only. Returns the blocks queued (0: no dead Hold there).
     */
    public static int cleanupRuin(ServerLevel level, BlockPos at, int r) {
        if (level.dimension().equals(ModDimensions.POCKET) || level.dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)) return 0;
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        List<Hives.Hive> alive = new ArrayList<>(Hives.of(level).all());
        java.util.function.Predicate<BlockPos> spared = q -> {
            if (placed.placed(q) || within(level, q)) return true;
            for (Hives.Hive h : alive) {
                double dx = h.heart.getX() - q.getX(), dz = h.heart.getZ() - q.getZ(), keep = h.radius() + 64;
                if (dx * dx + dz * dz <= keep * keep) return true;
            }
            return false;
        };
        // Its seals and Knots: nothing but a Hold's floor has them in the world.
        List<BlockPos> marks = new ArrayList<>();
        scan(level, at, r, b -> b.is(ModBlocks.BLIGHT_SEAL.get()) || b.is(ModBlocks.BLIGHT_KNOT.get()), (q, b) -> {
            if (!spared.test(q)) marks.add(q.immutable());
        });
        if (marks.isEmpty()) return 0;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos m : marks) {
            x0 = Math.min(x0, m.getX());
            z0 = Math.min(z0, m.getZ());
            x1 = Math.max(x1, m.getX());
            z1 = Math.max(z1, m.getZ());
        }
        BlockPos centre = new BlockPos((x0 + x1) / 2, at.getY(), (z0 + z1) / 2);
        int reach = Math.max((x1 - x0) / 2, (z1 - z0) / 2) + RUIN_REACH;
        // Its blocks, and per column the band they span (the hollows inside it are its rooms).
        List<BlockPos> cells = new ArrayList<>();
        Map<Long, int[]> band = new HashMap<>();
        scan(level, centre, reach, Hives::blightMade, (q, b) -> {
            if (spared.test(q)) return;
            cells.add(q.immutable());
            band.merge(com.jams.relicforge.core.blight.works.HiveRegrade.column(q.getX(), q.getZ()), new int[]{q.getY(), q.getY()},
                    (a, n) -> new int[]{Math.min(a[0], n[0]), Math.max(a[1], n[1])});
        });
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (var e : band.entrySet()) {
            int x = com.jams.relicforge.core.blight.works.HiveRegrade.x(e.getKey()), z = com.jams.relicforge.core.blight.works.HiveRegrade.z(e.getKey());
            for (int y = e.getValue()[0] + 1; y < e.getValue()[1]; y++) {
                q.set(x, y, z);
                if (level.getBlockState(q).is(Blocks.CAVE_AIR)) cells.add(q.immutable());
            }
        }
        return HiveWorks.ruin(level, Hives.of(level), cells, it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET);
    }

    /** Every block in the loaded chunks within {@code r} (across) of {@code at} that {@code want} takes. */
    private static void scan(ServerLevel level, BlockPos at, int r, java.util.function.Predicate<BlockState> want,
                             java.util.function.BiConsumer<BlockPos, BlockState> found) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int cx = (at.getX() - r) >> 4; cx <= (at.getX() + r) >> 4; cx++) {
            for (int cz = (at.getZ() - r) >> 4; cz <= (at.getZ() + r) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                var sections = chunk.getSections();
                for (int si = 0; si < sections.length; si++) {
                    var section = sections[si];
                    if (section.hasOnlyAir() || !section.getStates().maybeHas(want)) continue;
                    int y0 = level.getSectionYFromSectionIndex(si) << 4;
                    for (int i = 0; i < 4096; i++) {
                        int lx = i & 15, lz = (i >> 4) & 15, ly = i >> 8;
                        BlockState b = section.getBlockState(lx, ly, lz);
                        if (!want.test(b)) continue;
                        q.set((cx << 4) + lx, y0 + ly, (cz << 4) + lz);
                        if (Math.abs(q.getX() - at.getX()) > r || Math.abs(q.getZ() - at.getZ()) > r) continue;
                        found.accept(q, b);
                    }
                }
            }
        }
    }

    // --- building a floor ---------------------------------------------------------------------------------------

    /** The Hive a Hold's floors mirror (rf224): its symmetry, its turn, and the rooms its Works become below. */
    static HoldPlan.Spokes spokes(long hive) {
        com.jams.relicforge.core.blight.works.HivePlan.Plan p = com.jams.relicforge.core.blight.works.HivePlan.plan(hive);
        List<HoldPlan.Mirror> ms = new ArrayList<>();
        for (com.jams.relicforge.core.blight.works.HivePlan.Site site : p.sites()) {
            HoldPlan.Room r = switch (site.kind()) {
                case SIPHON -> HoldPlan.Room.LARDER;
                case FOUNDRY -> HoldPlan.Room.NEST;
                case REFINERY -> HoldPlan.Room.GUT;
                case MAST -> HoldPlan.Room.CHOIR;
                default -> null;
            };
            if (r != null) ms.add(new HoldPlan.Mirror(Math.atan2(site.z(), site.x()), r));
        }
        return new HoldPlan.Spokes(p.order(), p.turn(), ms);
    }

    private static final class Job {
        final ServerLevel level;
        final Hold hold;
        final Floor floor;
        final long[] pos;
        final byte[] kind;
        final boolean world;
        int at;
        Runnable after;
        /** Its hollows (in the world), so its last pass knows which water is inside and which is beyond its walls. */
        it.unimi.dsi.fastutil.longs.LongSet hollows = it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET;
        /** Pipes it has laid (joined to their neighbours once it's done). */
        final List<BlockPos> pipes = new ArrayList<>();

        Job(ServerLevel level, Hold hold, Floor floor, long[] pos, byte[] kind, boolean world) {
            this.level = level;
            this.hold = hold;
            this.floor = floor;
            this.pos = pos;
            this.kind = kind;
            this.world = world;
        }
    }

    private static final List<Job> JOBS = new ArrayList<>();
    private static final byte SHELL = 1, CARVE = 2, TUNNEL = 3, RESIN = 4, DOOR = 5, CLEAR = 6, COMB = 7, SLEEPER = 8, REFILL = 9,
            DRAIN = 10;
    /** A Throne's built block (rf205): FINISH plus the {@link com.jams.relicforge.core.blight.Finish}'s ordinal. */
    private static final byte FINISH = 16;
    /** A Works block of a floor (rf224): PART plus the {@link Part}'s ordinal. */
    private static final byte PART = 32;

    /** The order a floor's blocks go in: what's cleared first, walls, then the hollows, then resin, doors and sleepers. */
    private static int pass(byte k) {
        return switch (k) {
            case CLEAR, REFILL -> 0;
            case SHELL, COMB -> 1;
            case CARVE, TUNNEL -> 3;
            case RESIN -> 4;
            case DOOR -> 5;
            default -> 2; // the Throne's finishes, Works blocks, sleepers
        };
    }

    private static boolean building(Floor f) {
        for (Job j : JOBS) if (j.floor == f) return true;
        return false;
    }

    /** Starts growing floor {@code f} at {@code strain}: the first under the Heart, the rest in the pocket. */
    static void build(ServerLevel any, Hold hold, Floor f, int strain) {
        build(any, hold, f, strain, null, null);
    }

    /**
     * {@code clear}: an old floor's blocks to take away where the new one has none ({@code after}: run once it's built,
     * after its fittings).
     */
    private static void build(ServerLevel any, Hold hold, Floor f, int strain, Long2ByteOpenHashMap clear, Runnable after) {
        if (f.built || building(f)) return;
        MinecraftServer server = any.getServer();
        ServerLevel level;
        if (f.index == 0 && !hold.pocketOnly()) {
            level = server.getLevel(hold.dim);
            f.origin = hold.heart.below(HoldPlan.FIRST_DEPTH);
            if (level != null && f.origin.getY() < level.getMinBuildHeight() + 6) {
                f.origin = new BlockPos(f.origin.getX(), level.getMinBuildHeight() + 6, f.origin.getZ());
            }
        } else {
            level = server.getLevel(ModDimensions.POCKET);
            // The Throne keeps its own cell, whatever floors grow above it; an outpost's first floor takes cell 0 (rf234).
            int slot = f.throne ? 7 : f.index;
            f.origin = new BlockPos((hold.cell * 8 + slot) * CELL + CELL / 2, POCKET_Y, POCKET_Z);
        }
        if (level == null) return;
        f.dim = level.dimension();
        f.strain = strain;
        if (!f.throne) f.works = true;
        HoldPlan.Floor plan = f.throne ? null : f.plan(hold);
        Long2ByteOpenHashMap marks = f.throne ? throneMarks(ThronePlan.plan(strain), f.origin) : worksMarks(plan, f.origin, f.index == 0 ? hold.hive : 0);
        boolean world = f.index == 0 && !hold.pocketOnly(); // dug under the Heart, in the Hive's own world
        if (world) shaft(marks, hold.heart, f.origin);
        if (clear != null) {
            // Regrowing: whatever the old floor had that the new one doesn't goes first (back to stone in the world).
            byte gone = world ? REFILL : CLEAR;
            for (var e : clear.long2ByteEntrySet()) if (!marks.containsKey(e.getLongKey())) marks.put(e.getLongKey(), gone);
        }
        // Last of all (rf331), every hollow again: any water that got in is drained and the way it came is sealed.
        it.unimi.dsi.fastutil.longs.LongOpenHashSet hollows = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        if (world) for (var e : marks.long2ByteEntrySet()) if (e.getByteValue() == CARVE || e.getByteValue() == TUNNEL) hollows.add(e.getLongKey());
        long[] pos = new long[marks.size() + hollows.size()];
        byte[] kind = new byte[pos.length];
        int i = 0;
        // Cleared first, then walls and machinery, then the hollows, then resin and doors (every kind: rf224 found the
        // Throne's finishes were never collected, so its walls never went up).
        for (int pass = 0; pass <= 5; pass++) {
            for (var e : marks.long2ByteEntrySet()) {
                if (pass(e.getByteValue()) != pass) continue;
                pos[i] = e.getLongKey();
                kind[i++] = e.getByteValue();
            }
        }
        for (long h : hollows) {
            pos[i] = h;
            kind[i++] = DRAIN;
        }
        Job job = new Job(level, hold, f, pos, kind, world);
        job.hollows = hollows;
        f.drained = true;
        job.after = () -> {
            for (BlockPos q : job.pipes) {
                BlockState st = level.getBlockState(q);
                if (st.getBlock() instanceof com.jams.relicforge.blight.block.BlightPipeBlock pb) level.setBlock(q, pb.joined(level, q, st), 2);
            }
            if (f.throne) furnishThrone(level, hold, f);
            else furnish(level, hold, f, plan);
            if (after != null) after.run();
        };
        JOBS.add(job);
        of(server).setDirty();
    }

    /**
     * Every block of a floor built as Works (rf224, {@link HoldWorks}): its blocks, hollows, resin and the Ossuary's
     * doors; on the first floor (in the Hive's world, {@code hive} not 0) some of its wall plating is sleepers.
     */
    private static Long2ByteOpenHashMap worksMarks(HoldPlan.Floor plan, BlockPos o, long hive) {
        Long2ByteOpenHashMap m = new Long2ByteOpenHashMap();
        HoldWorks.Layout l = HoldWorks.floor(plan);
        for (com.jams.relicforge.core.blight.works.Shape.Cell c : l.shape().cells()) {
            long p = BlockPos.asLong(o.getX() + c.x(), o.getY() + c.y(), o.getZ() + c.z());
            m.put(p, c.part() == Part.AIR || c.part() == Part.CUT ? CARVE : (byte) (PART + c.part().ordinal()));
        }
        for (int[] r : l.resin()) m.put(BlockPos.asLong(o.getX() + r[0], o.getY() + r[1], o.getZ() + r[2]), RESIN);
        // A Gut's floor is resin that burns (under its hollow, not under its tank or its conduits).
        for (HoldPlan.Chamber c : plan.chambers()) {
            if (c.type() != HoldPlan.Room.GUT) continue;
            for (int dx = -c.rx(); dx <= c.rx(); dx++) {
                for (int dz = -c.rx(); dz <= c.rx(); dz++) {
                    long above = BlockPos.asLong(o.getX() + c.x() + dx, o.getY() + c.y(), o.getZ() + c.z() + dz);
                    long under = BlockPos.asLong(o.getX() + c.x() + dx, o.getY() + c.y() - 1, o.getZ() + c.z() + dz);
                    if (m.get(above) == CARVE && m.containsKey(under) && m.get(under) != PART + Part.PIPE.ordinal()) m.put(under, RESIN);
                }
            }
        }
        for (int[] d : l.doors()) m.put(BlockPos.asLong(o.getX() + d[0], o.getY() + d[1], o.getZ() + d[2]), DOOR);
        if (hive != 0) {
            for (int[] q : l.plates()) {
                if (com.jams.relicforge.core.blight.works.Tender.sleeper(hive, q[0], q[1], q[2]))
                    m.put(BlockPos.asLong(o.getX() + q[0], o.getY() + q[1], o.getZ() + q[2]), SLEEPER);
            }
        }
        return m;
    }

    /** The cells of a floor's conduit pipes (rf224), in the world. */
    private static List<BlockPos> pipes(HoldPlan.Floor plan, BlockPos o) {
        List<BlockPos> out = new ArrayList<>();
        for (int[] p : HoldWorks.floor(plan).pipes()) out.add(o.offset(p[0], p[1], p[2]));
        return out;
    }

    /** Every block of a floor as grown before rf224: walls ({@link #SHELL}), room hollows, tunnels, resin and Ossuary doors. */
    private static Long2ByteOpenHashMap legacyMarks(HoldPlan.Floor plan, BlockPos o) {
        Long2ByteOpenHashMap m = new Long2ByteOpenHashMap();
        int w = HoldPlan.WALL;
        for (HoldPlan.Chamber c : plan.chambers()) {
            HoldPlan.Chamber big = new HoldPlan.Chamber(c.type(), c.x(), c.y(), c.z(), c.rx() + w, c.ry() + w);
            for (int dx = -big.rx(); dx <= big.rx(); dx++) {
                for (int dz = -big.rx(); dz <= big.rx(); dz++) {
                    for (int dy = -w; dy <= big.ry(); dy++) {
                        long p = BlockPos.asLong(o.getX() + c.x() + dx, o.getY() + c.y() + dy, o.getZ() + c.z() + dz);
                        switch (HoldPlan.cell(c, dx, dy, dz)) {
                            case AIR -> {
                                m.put(p, CARVE);
                                if (c.type() == HoldPlan.Room.GUT && dy == 0) {
                                    m.put(BlockPos.asLong(o.getX() + c.x() + dx, o.getY() + c.y() - 1, o.getZ() + c.z() + dz), RESIN);
                                }
                            }
                            case COMB -> {
                                byte was = m.getOrDefault(p, (byte) 0);
                                if (was == 0 || was == SHELL) m.put(p, COMB);
                            }
                            case SHELL -> {
                                if (!m.containsKey(p)) m.put(p, SHELL);
                            }
                            default -> {}
                        }
                    }
                }
            }
        }
        int half = HoldPlan.TUNNEL_WIDTH / 2;
        for (HoldPlan.Tunnel t : plan.tunnels()) {
            HoldPlan.Chamber a = plan.chambers().get(t.a()), b = plan.chambers().get(t.b());
            double len = Math.hypot(Math.hypot(b.x() - a.x(), b.z() - a.z()), b.y() - a.y());
            int steps = (int) Math.ceil(len * 2);
            for (int s = 0; s <= steps; s++) {
                double k = s / (double) steps;
                int cx = (int) Math.round(a.x() + (b.x() - a.x()) * k), cy = (int) Math.round(a.y() + (b.y() - a.y()) * k),
                        cz = (int) Math.round(a.z() + (b.z() - a.z()) * k);
                boolean wall = t.walled() && Math.abs(k - 0.5) < 0.04;
                boolean ring = s % 12 == 6;
                for (int dx = -half - w; dx <= half + w; dx++) {
                    for (int dz = -half - w; dz <= half + w; dz++) {
                        for (int dy = -w; dy < HoldPlan.TUNNEL_HEIGHT + w; dy++) {
                            long p = BlockPos.asLong(o.getX() + cx + dx, o.getY() + cy + dy, o.getZ() + cz + dz);
                            boolean hollow = Math.abs(dx) <= half && Math.abs(dz) <= half && dy >= 0 && dy < HoldPlan.TUNNEL_HEIGHT;
                            byte was = m.getOrDefault(p, (byte) 0);
                            if (hollow) {
                                if (was == CARVE || was == RESIN) continue;
                                m.put(p, wall ? RESIN : TUNNEL);
                            } else if (ring && Math.abs(dx) <= half + 1 && Math.abs(dz) <= half + 1 && dy >= -1 && dy <= HoldPlan.TUNNEL_HEIGHT
                                    && (was == 0 || was == SHELL)) {
                                m.put(p, COMB); // a lit band round the tunnel every few blocks
                            } else if (was == 0) {
                                m.put(p, SHELL);
                            }
                        }
                    }
                }
            }
        }
        // The Ossuary's doors: its tunnel's hollow just outside the room.
        int oss = plan.ossuary();
        if (oss > 0) {
            HoldPlan.Chamber c = plan.chambers().get(oss);
            for (var e : m.long2ByteEntrySet()) {
                if (e.getByteValue() != TUNNEL) continue;
                BlockPos p = BlockPos.of(e.getLongKey());
                double d = Math.hypot(p.getX() - o.getX() - c.x(), p.getZ() - o.getZ() - c.z());
                if (d <= c.rx() + 1.6 && Math.abs(p.getY() - o.getY() - c.y()) < HoldPlan.TUNNEL_HEIGHT + 1) e.setValue(DOOR);
            }
        }
        return m;
    }

    /** Whether {@code p} is in the first floor's shaft under the Heart (the Apex leaves it open, rf208). */
    static boolean inShaft(BlockPos heart, BlockPos p) {
        return p.getY() < heart.getY() && Math.hypot(p.getX() - heart.getX() - 3, p.getZ() - heart.getZ()) <= 2.6;
    }

    /** The first floor's way in: a spiral shaft from the Heart's chamber floor down to the entry. */
    private static void shaft(Long2ByteOpenHashMap m, BlockPos heart, BlockPos origin) {
        int cx = heart.getX() + 3, cz = heart.getZ();
        int top = heart.getY() - 1, bottom = origin.getY() + 1;
        for (int y = bottom; y <= top; y++) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    double r = Math.hypot(dx, dz);
                    long p = BlockPos.asLong(cx + dx, y, cz + dz);
                    byte was = m.getOrDefault(p, (byte) 0);
                    if (r <= 2.5) {
                        if (was != CARVE) m.put(p, TUNNEL);
                    } else if (r <= 3.6 && was == 0) {
                        m.put(p, SHELL);
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        JOBS.clear();
        LAST_TRAVEL.clear();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server != null) {
            long now = server.overworld().getGameTime();
            for (Hold hold : List.copyOf(of(server).holds)) {
                if (hold.collapseAt >= 0) collapsing(server, hold, now);
                else if (now % 1200 == 0 && !com.jams.relicforge.secret.Containment.contained(server)) grow(server, hold, now);
            }
        }
        if (JOBS.isEmpty()) return;
        Job j = JOBS.get(0);
        RandomSource rng = j.level.getRandom();
        int aspect = j.hold.aspect.ordinal();
        BlockState chitin = ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
        BlockState comb = ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState resin = ModBlocks.BLIGHT_RESIN.get().defaultBlockState();
        BlockState door = ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                .setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.DOOR);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // rf304: as hard as the server can bear (BlightLoad), and never more than a few milliseconds of a tick.
        int end = Math.min(j.pos.length, j.at + BlightLoad.scaled(j.world ? BUDGET : BUDGET * 3));
        long deadline = System.nanoTime() + TICK_NANOS;
        for (; j.at < end; j.at++) {
            if ((j.at & 255) == 255 && System.nanoTime() > deadline) break; // the rest next tick
            p.set(j.pos[j.at]);
            BlockState was = j.level.getBlockState(p);
            if (j.kind[j.at] == DRAIN) {
                drain(j, p, was, chitin);
                continue;
            }
            if (j.world && !natural(j.level, p, was)) continue; // nothing built is touched
            switch (j.kind[j.at]) {
                case SHELL -> {
                    if (j.world && was.isAir() && j.level.canSeeSky(p)) continue; // never walls up the open air
                    j.level.setBlock(p, rng.nextInt(12) == 0 ? comb : chitin, 2);
                }
                case CARVE, TUNNEL -> {
                    if (!Hives.nearVoid(j.level, p)) j.level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), 2);
                }
                case RESIN -> j.level.setBlock(p, resin, 2);
                case COMB -> j.level.setBlock(p, comb, 2);
                case CLEAR -> {
                    if (!Hives.nearVoid(j.level, p)) j.level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                }
                case REFILL -> {
                    // Stone goes back only where the ground is stone (rf234): never into a Backrooms room or the End's air.
                    if (Hives.stoneGround(j.level)) j.level.setBlock(p, (p.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(), 2);
                }
                case SLEEPER -> {
                    Hives.Hive hv = Hives.of(j.level).byId(j.hold.hive);
                    if (hv == null) {
                        j.level.setBlock(p, HiveWorks.block(Part.PLATE, aspect), 2);
                    } else {
                        j.level.setBlock(p, Tenders.sleeperState(hv, HiveWorks.plan(hv).order()), 2);
                        Tenders.addSleeper(hv, p.immutable());
                        Hives.of(j.level).setDirty();
                    }
                }
                case DOOR -> {
                    j.level.setBlock(p, door, 2);
                    j.floor.doors.add(p.immutable());
                }
                default -> {
                    int k = j.kind[j.at];
                    if (k >= PART && k - PART < Part.values().length) {
                        Part part = Part.values()[k - PART];
                        j.level.setBlock(p, HiveWorks.block(part, aspect), 2);
                        if (part == Part.PIPE) j.pipes.add(p.immutable());
                        break;
                    }
                    int f = k - FINISH;
                    if (f >= 0 && f < com.jams.relicforge.core.blight.Finish.values().length)
                        j.level.setBlock(p, BlightBlocks.finish(com.jams.relicforge.core.blight.Finish.values()[f], aspect), 2);
                }
            }
        }
        if (j.at >= j.pos.length) {
            JOBS.remove(0);
            j.after.run();
            j.floor.built = true;
            of(j.level.getServer()).setDirty();
        }
    }

    /**
     * Whether a Hold may dig or wall over the block at {@code p} in the world. rf331 (Jams: Holds "need to better clear
     * the area they're built in, particularly when it comes to water"): anything nobody placed, not just a list of
     * stones, so sandstone, clay, ice, every ore, roots, kelp and old mineshafts no longer stand in its rooms; but never
     * a player's block (PlacedBlocks), a block entity, an unbreakable block, or its Hive's own Works.
     */
    private static boolean natural(ServerLevel level, BlockPos p, BlockState s) {
        if (s.isAir() || s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || s.is(Blocks.BUBBLE_COLUMN)) return true;
        if (level.getBlockEntity(p) != null || s.getDestroySpeed(level, p) < 0) return false;
        if (s.is(ModBlocks.BLIGHT_CHITIN.get()) || s.is(ModBlocks.BLIGHT_COMB.get()) || s.is(ModBlocks.BLIGHT_VEIN.get())) return true;
        if (HiveWorks.works(s) || BlightBlocks.fabric(s)) return false;
        return !com.jams.relicforge.realm.PlacedBlocks.get(level).placed(p);
    }

    /** An older first floor's hollows drained in place (rf331), as a new floor's last pass does; nothing else is redone. */
    private static void drainOld(ServerLevel level, Hold hold, Floor f) {
        Long2ByteOpenHashMap marks = worksMarks(f.plan(hold), f.origin, 0);
        shaft(marks, hold.heart, f.origin);
        it.unimi.dsi.fastutil.longs.LongOpenHashSet hollows = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (var e : marks.long2ByteEntrySet()) if (e.getByteValue() == CARVE || e.getByteValue() == TUNNEL) hollows.add(e.getLongKey());
        long[] pos = hollows.toLongArray();
        byte[] kind = new byte[pos.length];
        java.util.Arrays.fill(kind, DRAIN);
        Job job = new Job(level, hold, f, pos, kind, true);
        job.hollows = hollows;
        job.after = () -> {};
        f.drained = true;
        JOBS.add(job);
        of(level.getServer()).setDirty();
    }

    /**
     * A hollow's last pass (rf331): water still in it (it ran in from beyond the walls while the floor grew, or stood in
     * something the dig had to leave) goes, and any water touching it from outside the hollows is walled off with chitin,
     * so nothing runs in once it's built.
     */
    private static void drain(Job j, BlockPos p, BlockState was, BlockState chitin) {
        ServerLevel level = j.level;
        if (!was.getFluidState().isEmpty() && natural(level, p, was) && !Hives.nearVoid(level, p))
            level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), 2);
        else if (was.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
                && was.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
                && !com.jams.relicforge.realm.PlacedBlocks.get(level).placed(p))
            level.setBlock(p, was.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, false), 2);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            q.setWithOffset(p, d);
            if (j.hollows.contains(q.asLong())) continue;
            BlockState n = level.getBlockState(q);
            if (n.getFluidState().isEmpty() || !natural(level, q, n)) continue;
            // Never over the shaft's mouth: that's the way in from the Heart's chamber (a drowned Heart's lets water down).
            if (q.getY() >= j.hold.heart.getY() && Math.hypot(q.getX() - j.hold.heart.getX() - 3, q.getZ() - j.hold.heart.getZ()) <= 2.6) continue;
            level.setBlock(q, chitin, 2);
        }
    }

    /** A floor's fittings once it has grown: the Knot, its seals, the Ossuary's cache, the Larders' cocoons, the stair. */
    private static void furnish(ServerLevel level, Hold hold, Floor f, HoldPlan.Floor plan) {
        int aspect = hold.aspect.ordinal();
        BlockPos o = f.origin;
        BlockState seal = ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState comb = ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        RandomSource rng = RandomSource.create(hold.seed + f.index);
        // The Knot on a pedestal of comb, the seal down beside it.
        int knot = plan.knot();
        HoldPlan.Chamber k = plan.chambers().get(knot);
        BlockPos kc = o.offset(k.x(), k.y(), k.z());
        level.setBlock(kc, comb, 2);
        f.knot = kc.above();
        level.setBlock(f.knot, ModBlocks.BLIGHT_KNOT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect), 3);
        if (f.index < hold.floors.size() - 1) {
            // Not on one of the conduits running in under the floor (rf224), and with room for its gate (rf227).
            int[] d = com.jams.relicforge.core.blight.works.SealFrame.down(kc.getX(), kc.getY(), kc.getZ(), (x, y, z, floor) -> free(level, new BlockPos(x, y, z), floor));
            f.down = new BlockPos(d[0], d[1], d[2]);
            level.setBlock(f.down, seal.setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.DOWN), 3);
        }
        // The way back up from a pocket floor: always open. An outpost's first floor is in the pocket too, its way in a
        // gate in the Hive's room (rf234).
        if (f.index > 0 || hold.pocketOnly()) {
            f.up = o.below();
            level.setBlock(f.up, seal.setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.UP).setValue(BlightSealBlock.OPEN, true), 3);
            if (f.index == 0 && hold.outpost()) gate(level.getServer(), hold);
        } else {
            stair(level, hold, f);
        }
        for (HoldPlan.Chamber c : plan.chambers()) {
            BlockPos cc = o.offset(c.x(), c.y(), c.z());
            switch (c.type()) {
                case OSSUARY -> {
                    level.setBlock(cc, Blocks.CHEST.defaultBlockState(), 3);
                    if (level.getBlockEntity(cc) instanceof ChestBlockEntity chest) {
                        List<net.minecraft.world.item.ItemStack> loot = BlightRewards.cache(level, strainOf(hold, f)); // floor strain already climbs 8 a floor (loot rebalance Q8)
                        // Below the Annex (step 6) it's haul, like everything found there.
                        if (hold.annex >= 0) for (net.minecraft.world.item.ItemStack s : loot) com.jams.relicforge.blight.annex.Haul.mark(s, hold.annex);
                        for (int i = 0; i < loot.size() && i < chest.getContainerSize(); i++) chest.setItem(i * 3 % chest.getContainerSize(), loot.get(i));
                    }
                }
                case LARDER -> {
                    List<String> kinds = kinds(level, hold);
                    for (int i = 0; i < HoldPlan.cocoons(f.strain); i++) {
                        double a = rng.nextDouble() * Math.PI * 2, r = Math.sqrt(rng.nextDouble()) * (c.rx() - 1.5);
                        BlockPos at = cc.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
                        if (!level.getBlockState(at).isAir() || level.getBlockState(at.below()).isAir()) continue;
                        level.setBlock(at, ModBlocks.BLIGHT_COCOON.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect), 3);
                        if (level.getBlockEntity(at) instanceof BlightCocoonBlockEntity be) {
                            be.setup(kinds.get(rng.nextInt(kinds.size())), hold.hive, Long.MAX_VALUE); // hatch when woken
                        }
                    }
                }
                default -> {}
            }
        }
        // Lit threads hang from the ceilings (grown floors only: a Works floor's rooms have their machinery).
        for (HoldPlan.Chamber c : f.works ? List.<HoldPlan.Chamber>of() : plan.chambers()) {
            for (int i = 0; i < 3; i++) {
                double a = rng.nextDouble() * Math.PI * 2, r = rng.nextDouble() * (c.rx() - 1);
                BlockPos top = o.offset(c.x() + (int) Math.round(Math.cos(a) * r), c.y() + c.ry(), c.z() + (int) Math.round(Math.sin(a) * r));
                for (int d = 0; d < 4 && level.getBlockState(top).isAir(); d++) top = top.above();
                BlockPos under = top.below();
                BlockState vein = ModBlocks.BLIGHT_VEIN.get().grown(level, under, aspect);
                if (vein != null && level.getBlockState(under).isAir()) level.setBlock(under, vein, 2);
            }
        }
        // Each room's centrepiece: the Blight's geometry grown into it.
        SeededRandom geo = new SeededRandom(hold.seed * 31 + f.index * 7919L + 5);
        for (int i = 0; i < (f.works ? 0 : plan.chambers().size()); i++) {
            HoldPlan.Chamber c = plan.chambers().get(i);
            List<double[]> ways = new ArrayList<>();
            for (int n : plan.links(i)) {
                HoldPlan.Chamber to = plan.chambers().get(n);
                double dx = to.x() - c.x(), dz = to.z() - c.z(), len = Math.max(1e-6, Math.hypot(dx, dz));
                ways.add(new double[]{dx / len, dz / len});
            }
            centrepiece(level, c, o.offset(c.x(), c.y(), c.z()), aspect, geo, ways);
        }
        if (f.down != null) {
            // Never stand anything over the seal down.
            for (int y = 1; y <= 2; y++) if (!level.getBlockState(f.down.above(y)).isAir()) level.setBlock(f.down.above(y), Blocks.CAVE_AIR.defaultBlockState(), 2);
        }
        frames(level, hold, f);
        // Rune traps cut into the walls, floors and ceilings: more, and worse, the deeper.
        List<net.minecraft.world.level.levelgen.structure.BoundingBox> rooms = new ArrayList<>();
        for (HoldPlan.Chamber c : plan.chambers()) {
            if (c.type() == HoldPlan.Room.ENTRY) continue;
            rooms.add(new net.minecraft.world.level.levelgen.structure.BoundingBox(o.getX() + c.x() - c.rx(), o.getY() + c.y(), o.getZ() + c.z() - c.rx(),
                    o.getX() + c.x() + c.rx(), o.getY() + c.y() + 1, o.getZ() + c.z() + c.rx()));
        }
        com.jams.relicforge.rune.RuneTraps.carveIn(level, rooms, HoldPlan.trapDanger(f.index, f.strain), HoldPlan.traps(f.index, f.strain),
                hold.seed * 13 + f.index);
        window(level, hold, f, plan);
    }

    // --- the window onto the Annex (E2, mid-game plan) ------------------------------------------------------------

    /** A Hold window's panes: this many across and up, the lowest row this far over the Knot chamber's floor. */
    static final int WINDOW_W = 5, WINDOW_H = 3, WINDOW_LIFT = 1;
    /** How many layers of wall in front of the panes it may cut back to stand them flush (a hex hall's walls slant). */
    static final int WINDOW_CUT = 3;

    /**
     * Sets a window into the Knot chamber's wall (E2): a flat run of panes facing into the room, the Annex through them
     * ({@code client.blight.HoldWindowRenderer}). It looks along each side in turn (from the Hold's seed) for a stretch
     * of wall that is whole (no doorway, duct, seal, conduit or anything with a block entity in it), standing the panes
     * at the stretch's deepest point and cutting the wall in front back to them. Never over a player's block.
     */
    private static void window(ServerLevel level, Hold hold, Floor f, HoldPlan.Floor plan) {
        f.windowed = true;
        of(level.getServer()).setDirty();
        int knot = plan.knot();
        if (knot < 0 || f.throne) return;
        HoldPlan.Chamber k = plan.chambers().get(knot);
        BlockPos kc = f.origin.offset(k.x(), k.y(), k.z());
        net.minecraft.core.Direction[] dirs = {net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.EAST,
                net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST};
        int first = (int) Math.floorMod(hold.seed + f.index * 7L, 4L);
        int aspect = hold.aspect.ordinal();
        for (int i = 0; i < 4; i++) {
            net.minecraft.core.Direction out = dirs[(first + i) % 4];
            for (int shift : new int[] {0, -2, 2, -4, 4}) {
                long[] cells = windowAt(level, kc, out, shift, k.rx() + WINDOW_CUT + 4);
                if (cells == null) continue;
                net.minecraft.core.Direction facing = out.getOpposite();
                BlockState pane = ModBlocks.BLIGHT_WINDOW.get().defaultBlockState()
                        .setValue(com.jams.relicforge.blight.block.BlightWindowBlock.FACING, facing).setValue(BlightBlocks.ASPECT, aspect);
                for (long c : cells) {
                    BlockPos q = BlockPos.of(c);
                    level.setBlock(q, pane, 2);
                    // the wall in front cut back to it
                    for (int d = 1; d <= WINDOW_CUT + 1; d++) {
                        BlockPos front = q.relative(facing, d);
                        if (!level.getBlockState(front).isAir()) level.setBlock(front, Blocks.CAVE_AIR.defaultBlockState(), 2);
                    }
                }
                f.window = cells;
                return;
            }
        }
    }

    /**
     * The panes' cells for a window on the wall {@code out} of {@code kc}, shifted {@code shift} sideways, or null where
     * the wall won't take one: the plane stands at the deepest of the middle row's first walls (no deeper than
     * {@link #WINDOW_CUT} behind the nearest), every pane cell there must be wall a Hold may build over, and everything
     * in front of it, that far and one more, open or wall it may cut.
     */
    private static long[] windowAt(ServerLevel level, BlockPos kc, net.minecraft.core.Direction out, int shift, int reach) {
        net.minecraft.core.Direction side = out.getClockWise();
        int mid = WINDOW_LIFT + WINDOW_H / 2;
        int deepest = -1, nearest = Integer.MAX_VALUE;
        for (int a = 0; a < WINDOW_W; a++) {
            int lat = shift + a - WINDOW_W / 2;
            int hit = -1;
            for (int d = 1; d <= reach; d++) {
                BlockPos q = kc.relative(side, lat).relative(out, d).above(mid);
                if (!level.getBlockState(q).isAir()) {
                    hit = d;
                    break;
                }
            }
            if (hit < 0) return null; // open all the way: a doorway or a tunnel
            deepest = Math.max(deepest, hit);
            nearest = Math.min(nearest, hit);
        }
        if (deepest - nearest > WINDOW_CUT || nearest < 2) return null;
        long[] cells = new long[WINDOW_W * WINDOW_H];
        int n = 0;
        for (int a = 0; a < WINDOW_W; a++) {
            int lat = shift + a - WINDOW_W / 2;
            for (int y = 0; y < WINDOW_H; y++) {
                BlockPos q = kc.relative(side, lat).relative(out, deepest).above(WINDOW_LIFT + y);
                BlockState s = level.getBlockState(q);
                if (s.isAir() || !paneMay(level, q, s)) return null;
                // what stands in front: open, or wall it may cut
                for (int d = 1; d <= WINDOW_CUT + 1; d++) {
                    BlockPos front = q.relative(out.getOpposite(), d);
                    BlockState fs = level.getBlockState(front);
                    if (!fs.isAir() && !paneMay(level, front, fs)) return null;
                }
                cells[n++] = q.asLong();
            }
        }
        return cells;
    }

    /** Whether a window may take or cut the block at {@code q}: plain wall or rock, never anything that works or anyone's. */
    private static boolean paneMay(ServerLevel level, BlockPos q, BlockState s) {
        if (!s.getFluidState().isEmpty() || HiveWorks.guarded(level, q, s)) return false;
        if (s.getBlock() instanceof com.jams.relicforge.blight.block.BlightPipeBlock || s.is(ModBlocks.BLIGHT_CONDUIT.get())) return false;
        if (HiveWorks.works(s) && !BlightBlocks.fabric(s)) return false;
        return !com.jams.relicforge.realm.PlacedBlocks.get(level).placed(q);
    }

    /** A floor's window taken down (it regrows, or is rebuilt): wall where its panes stood. */
    private static void unwindow(ServerLevel level, Floor f) {
        BlockState chitin = ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
        for (long c : f.window) {
            BlockPos q = BlockPos.of(c);
            if (level.getBlockState(q).is(ModBlocks.BLIGHT_WINDOW.get())) level.setBlock(q, chitin, 2);
        }
        f.window = new long[0];
        f.windowed = false;
    }

    /**
     * A room's centrepiece (rf193, after the protomolecule): a Nest's twisted spire, a Choir's hanging fractal rings,
     * a Larder's sponge pillars, a Gut's hanging shards, and a helix wound round the Knot. Grown only into
     * open air, and never across an aisle from a way in to the middle.
     */
    private static void centrepiece(ServerLevel level, HoldPlan.Chamber c, BlockPos cc, int aspect, SeededRandom rng, List<double[]> ways) {
        int top = c.ry() - 1;
        // An aisle from every way in to the middle is kept open.
        java.util.function.BiPredicate<Integer, Integer> aisle = (dx, dz) -> {
            if (Math.hypot(dx, dz) < 2.5) return false;
            for (double[] w : ways) {
                double along = dx * w[0] + dz * w[1], off = Math.abs(-w[1] * dx + w[0] * dz);
                if (along > 0 && off < 2.2) return true;
            }
            return false;
        };
        switch (c.type()) {
            case NEST -> raise(level, aisle, cc, Geometry.spire(top, Math.min(1.9, c.rx() / 3.0), 0.12 + rng.nextDouble() * 0.1), cc, aspect);
            case CHOIR -> {
                double r = Math.min(2.5, (c.ry() - 1) / 2.0);
                raise(level, aisle, cc, Geometry.frame(r, 1, rng.chance(0.5)), cc.above((int) Math.round(c.ry() - r - 0.5)), aspect);
            }
            case LARDER -> {
                for (int i = 0; i < 3; i++) {
                    double a = i * Math.PI * 2 / 3 + rng.nextDouble();
                    BlockPos at = cc.offset((int) Math.round(Math.cos(a) * c.rx() * 0.55), 0, (int) Math.round(Math.sin(a) * c.rx() * 0.55));
                    for (int y = 0; y + 3 <= c.ry(); y += 3) raise(level, aisle, cc, Geometry.lattice(1), at.above(y), aspect);
                }
            }
            case GUT -> {
                for (int i = 0; i < 4; i++) {
                    double a = rng.nextDouble() * Math.PI * 2, d = 1.5 + rng.nextDouble() * (c.rx() - 2.5);
                    BlockPos at = cc.offset((int) Math.round(Math.cos(a) * d), c.ry() - 1, (int) Math.round(Math.sin(a) * d));
                    raise(level, aisle, cc, Geometry.shard(2 + rng.nextInt(Math.max(1, c.ry() - 3)), 1.1, 0.2), at, aspect);
                }
            }
            case KNOT -> raise(level, aisle, cc, Geometry.helix(c.ry(), 3), cc, aspect);
            default -> {}
        }
    }

    /** Sets a shape's blocks at {@code at}, into open air only. */
    private static void raise(ServerLevel level, java.util.function.BiPredicate<Integer, Integer> aisle, BlockPos middle, List<Geometry.Voxel> shape,
                              BlockPos at, int aspect) {
        BlockState chitin = ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
        BlockState comb = ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        for (Geometry.Voxel v : shape) {
            BlockPos p = at.offset(v.x(), v.y(), v.z());
            if (aisle.test(p.getX() - middle.getX(), p.getZ() - middle.getZ())) continue;
            if (level.getBlockState(p).isAir()) level.setBlock(p, v.lit() ? comb : chitin, 2);
        }
    }

    // --- the Throne ---------------------------------------------------------------------------------------------

    /**
     * The Throne's blocks: a hexagonal hall (nested hex rings of lit comb in its floor), its walls ribbed inside, its
     * ceiling stepped up in hex terraces toward the middle with ribs spiralling in to the centre, and six hex pillars
     * wound with lit comb. Built, not grown: ribbed lattice and spirals, not caves.
     */
    private static Long2ByteOpenHashMap throneMarks(ThronePlan.Plan t, BlockPos o) {
        Long2ByteOpenHashMap m = new Long2ByteOpenHashMap();
        int w = ThronePlan.WALL, r = t.radius();
        for (int x = t.cx() - r - w - 1; x <= t.cx() + r + w + 1; x++) {
            for (int z = t.cz() - r - w - 1; z <= t.cz() + r + w + 1; z++) {
                for (int y = -w; y < t.height() + w; y++) {
                    ThronePlan.Block k = t.block(x, y, z);
                    if (k == ThronePlan.Block.NONE) continue;
                    byte b = k == ThronePlan.Block.SHELL ? (byte) (FINISH + t.finish(x, y, z).ordinal()) : k == ThronePlan.Block.COMB ? COMB : CARVE;
                    m.put(BlockPos.asLong(o.getX() + x, o.getY() + y, o.getZ() + z), b);
                }
            }
        }
        return m;
    }

    /** The Throne's fittings: its seal back up. The Sovereign stands when someone comes in. */
    private static void furnishThrone(ServerLevel level, Hold hold, Floor f) {
        BlockState seal = ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, hold.aspect.ordinal());
        f.up = f.origin.below();
        level.setBlock(f.up, seal.setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.UP).setValue(BlightSealBlock.OPEN, true), 3);
        frames(level, hold, f);
    }

    /** How many checks in a row each Throne's Sovereign was nowhere to be found (it may just not be loaded yet). */
    private static final Map<Floor, Integer> MISSING = new java.util.WeakHashMap<>();

    private static boolean missing(ServerLevel level, Floor f) {
        Entity e = level.getEntity(f.sovereign);
        if (e != null && e.isAlive()) {
            MISSING.remove(f);
            return false;
        }
        int n = MISSING.merge(f, 1, Integer::sum);
        if (n < 3) return false;
        MISSING.remove(f);
        return true;
    }

    /** Someone has come into the Throne: its Sovereign is crowned, wearing one of the Hold's creatures, and wakes. */
    private static void crownSovereign(ServerLevel level, Hold hold, Floor f) {
        ThronePlan.Plan t = ThronePlan.plan(f.strain);
        List<String> kinds = kinds(level, hold);
        // A Backrooms Hold crowns a Facsimile (question 51A, rf234).
        String host = hold.outpost() ? "relicforge:facsimile" : colossus(level, kinds, new SeededRandom(hold.seed ^ f.generation));
        BlightSovereign sov = ModEntities.BLIGHT_SOVEREIGN.get().create(level);
        if (sov == null) return;
        BlockPos centre = f.origin.offset(t.cx(), 0, t.cz());
        List<BlockPos> slots = new ArrayList<>();
        for (int[] n : t.nodes()) slots.add(f.origin.offset(n[0], n[1], n[2]));
        sov.moveTo(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5, 90, 0); // facing the way you came in
        sov.setup(host, strainOf(hold, f) + Sovereign.BONUS, hold.aspect, hold.hive, centre, t.radius(), slots, kinds);
        if (!level.addFreshEntity(sov)) return;
        f.sovereign = sov.getUUID();
        of(level.getServer()).setDirty();
        sov.awaken();
        Component msg = Component.translatable("blight.relicforge.sovereign_rises", sov.getDisplayName());
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(centre, t.radius() + 16)) p.displayClientMessage(msg, true);
    }

    /** A host for a Colossus: a walker of the Hold's kinds (not a flier or a swimmer), the same for the same Hold. */
    private static String colossus(ServerLevel level, List<String> kinds, SeededRandom rng) {
        List<String> walkers = new ArrayList<>();
        for (String k : new java.util.LinkedHashSet<>(kinds)) {
            Entity e = EntityType.byString(k).map(t -> t.create(level)).orElse(null);
            if (!(e instanceof Mob m) || !Blight.canTake(m)) continue;
            if (m instanceof net.minecraft.world.entity.FlyingMob || m instanceof net.minecraft.world.entity.animal.FlyingAnimal
                    || m instanceof net.minecraft.world.entity.animal.WaterAnimal || m.getBbHeight() > 4 || m.getBbHeight() < 0.4) continue;
            walkers.add(k);
        }
        if (walkers.isEmpty()) return "minecraft:zombie";
        return walkers.get(rng.nextInt(walkers.size()));
    }

    /**
     * Its Sovereign has fallen: its Hold comes down (15A). Every seal opens and the ceilings start to fall; you have
     * {@link Sovereign#COLLAPSE} ticks to climb out before it all comes down on whoever is still below, and its Hive's
     * Heart breaks with it.
     */
    public static void dethroned(ServerLevel level, long hive) {
        Holds hs = of(level.getServer());
        Hold hold = hs.of(hive);
        if (hold == null || hold.collapseAt >= 0) return;
        if (hold.crucible < 0) Crucibles.dethroned(level.getServer()); // the world has seen a Sovereign fall
        if (hold.annex >= 0) {
            // An Underbelly stretch doesn't come down: its way on and a way out open (step 6).
            Ledger.dethroned(level.getServer(), hold);
            Underbelly.dethroned(level.getServer(), hold);
            com.jams.relicforge.blight.spine.Reprisal.dethroned(below(level.getServer(), hold), level.getServer().getLevel(hold.dim), hold.heart);
            return;
        }
        Floor t = hold.throne();
        if (t != null) t.knotCut = true;
        hold.collapseAt = level.getGameTime() + Sovereign.COLLAPSE;
        hs.setDirty();
        Ledger.dethroned(level.getServer(), hold);
        com.jams.relicforge.blight.spine.Reprisal.dethroned(below(level.getServer(), hold), level.getServer().getLevel(hold.dim), hold.heart);
        for (ServerPlayer p : below(level.getServer(), hold)) com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/hive_cleared"); // its Hive's Heart breaks with it
        TornPages.dethroned(hold, below(level.getServer(), hold)); // mid-game E1
        for (Floor f : hold.floors) {
            ServerLevel fl = f.dim == null ? null : level.getServer().getLevel(f.dim);
            if (fl == null || !f.built) continue;
            if (f.down != null) open(fl, f.down);
            for (BlockPos d : f.doors) if (fl.getBlockState(d).is(ModBlocks.BLIGHT_SEAL.get())) fl.removeBlock(d, false);
        }
        // P4: a title-only banner and the roar; the open doors and seals show the way out (was a chat line saying "Climb out!").
        Component msg = Component.translatable("blight.relicforge.hold_collapsing");
        for (ServerPlayer p : below(level.getServer(), hold)) {
            com.jams.relicforge.juice.Juice.banner(p, msg, null, 0xFF6A3A, null);
            p.playNotifySound(SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.5f, 0.5f);
        }
    }

    /** Whether {@code pos} lies on a standing Hold's floor (rf403: no Lodestar tear opens there). */
    public static boolean within(ServerLevel level, BlockPos pos) {
        return floorStrainAt(level, pos) >= 0;
    }

    /** The strain of the Hold floor {@code pos} is on (rf231: what a Recover pays), or -1 off every floor. */
    static int floorStrainAt(ServerLevel level, BlockPos pos) {
        for (Hold hold : of(level.getServer()).holds) {
            if (hold.collapseAt >= 0) continue;
            for (Floor f : hold.floors) {
                if (f.built && level.dimension().equals(f.dim) && pos.closerThan(f.origin, f.throne ? 140 : 96))
                    return strainOf(hold, f);
            }
        }
        return -1;
    }

    /** On a Hold floor (rf233): its creatures' strain and its Hive's colour, for the thorns in it; null off every floor. */
    static int[] trapsAt(ServerLevel level, BlockPos pos) {
        for (Hold hold : of(level.getServer()).holds) {
            if (hold.collapseAt >= 0) continue;
            for (Floor f : hold.floors) {
                if (f.built && level.dimension().equals(f.dim) && pos.closerThan(f.origin, f.throne ? 140 : 96))
                    return new int[]{strainOf(hold, f), hold.aspect.colour};
            }
        }
        return null;
    }

    /** Each Works floor's turrets and mortars (rf233), found in its plan once a generation. */
    private record Traps(int generation, BlockPos[][] at) {}

    private static final Map<Floor, Traps> TRAPS = new java.util.WeakHashMap<>();

    private static BlockPos[][] traps(Hold hold, Floor f) {
        Traps t = TRAPS.get(f);
        if (t != null && t.generation() == f.generation) return t.at();
        BlockPos[][] at = find(hold, f);
        TRAPS.put(f, new Traps(f.generation, at));
        return at;
    }

    private static BlockPos[][] find(Hold hold, Floor f) {
        List<BlockPos> turrets = new ArrayList<>(), mortars = new ArrayList<>();
        for (com.jams.relicforge.core.blight.works.Shape.Cell c : HoldWorks.floor(f.plan(hold)).shape().cells()) {
            if (c.part() == Part.TURRET) turrets.add(f.origin.offset(c.x(), c.y(), c.z()));
            else if (c.part() == Part.MORTAR) mortars.add(f.origin.offset(c.x(), c.y(), c.z()));
        }
        return new BlockPos[][]{turrets.toArray(new BlockPos[0]), mortars.toArray(new BlockPos[0])};
    }

    /** Every tick: the machinery of each Works floor someone is on acts at them. */
    private static void machinery(ServerLevel level) {
        long now = level.getGameTime();
        for (Hold hold : of(level.getServer()).holds) {
            if (hold.collapseAt >= 0) continue;
            for (Floor f : hold.floors) {
                if (!f.built || f.throne || !f.works || f.origin == null || !level.dimension().equals(f.dim)) continue;
                List<ServerPlayer> foes = new ArrayList<>();
                for (ServerPlayer p : level.players()) {
                    if (!p.isCreative() && !p.isSpectator() && p.isAlive() && p.blockPosition().closerThan(f.origin, 96)) foes.add(p);
                }
                if (foes.isEmpty()) continue;
                BlockPos[][] t = traps(hold, f);
                if (t[0].length == 0 && t[1].length == 0) continue;
                Defences.hold(level, hold.hive * 31 + f.index * 7 + f.generation, hold.aspect.colour, hold.hive,
                        strainOf(hold, f), List.of(t[0]), List.of(t[1]), foes, now);
            }
        }
    }

    /** Players on any of a Hold's floors. */
    static List<ServerPlayer> below(MinecraftServer server, Hold hold) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSpectator()) continue;
            for (Floor f : hold.floors) {
                if (f.built && p.level().dimension().equals(f.dim) && p.blockPosition().closerThan(f.origin, f.throne ? 140 : 96)) {
                    out.add(p);
                    break;
                }
            }
        }
        return out;
    }

    /** While it comes down: the ceilings fall round whoever is still below; then it's over. */
    private static void collapsing(MinecraftServer server, Hold hold, long now) {
        if (now >= hold.collapseAt) {
            for (ServerPlayer p : below(server, hold)) {
                boolean pocket = !p.level().dimension().equals(hold.dim);
                p.hurt(p.damageSources().fellOutOfWorld(), (float) (p.getMaxHealth() * Sovereign.CRUSHED));
                if (pocket && p.isAlive()) DimensionTravel.send(p, hold.dim, Vec3.atBottomCenterOf(hold.heart.above(2)), p.getYRot());
            }
            ServerLevel home = server.getLevel(hold.dim);
            Hives.Hive h = home == null ? null : Hives.of(home).byId(hold.hive);
            if (h != null) {
                home.removeBlock(h.heart, false);
                Hives.collapse(home, h, null); // its Hold goes with it
            } else {
                Holds hs = of(server);
                hs.holds.remove(hold);
                hs.setDirty();
                if (home != null) ruin(home, hold, it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET);
            }
            return;
        }
        if (now % Sovereign.FALL_EVERY != 0) return;
        BlockState chitin = ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
        for (ServerPlayer p : below(server, hold)) {
            ServerLevel level = p.serverLevel();
            RandomSource rng = level.getRandom();
            for (int i = 0; i < 3; i++) {
                BlockPos at = p.blockPosition().offset(rng.nextInt(9) - 4, 2, rng.nextInt(9) - 4);
                for (int up = 0; up < 14; up++, at = at.above()) {
                    BlockState s = level.getBlockState(at);
                    if (s.isAir()) continue;
                    if (BlightBlocks.fabric(s)) {
                        net.minecraft.world.entity.item.FallingBlockEntity fall = net.minecraft.world.entity.item.FallingBlockEntity.fall(level, at, s);
                        fall.setHurtsEntities(2f, 40);
                        fall.dropItem = false;
                    }
                    break;
                }
            }
            if (rng.nextInt(3) == 0) level.playSound(null, p.blockPosition(), SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 2f, 0.5f);
            long left = (hold.collapseAt - now) / 20;
            if (left % 10 == 0 && (hold.collapseAt - now) % 20 < Sovereign.FALL_EVERY) {
                p.displayClientMessage(Component.translatable("blight.relicforge.hold_collapse_left", left), true);
            }
        }
    }

    /**
     * A Hold changes while it lives: as its Hive's strain climbs it digs more floors (above its Throne, until someone
     * has been down to it), and a pocket floor whose Knot was cut, left alone for two days, regrows with new rooms.
     */
    private static void grow(MinecraftServer server, Hold hold, long now) {
        ServerLevel home = server.getLevel(hold.dim);
        Hives.Hive h = home == null ? null : Hives.of(home).byId(hold.hive);
        Floor throne = hold.throne();
        if (hold.dugAt < 0) {
            hold.dugAt = now;
            of(server).setDirty();
        }
        if (h != null && hold.crucible < 0 && throne != null) {
            long seen = -1;
            for (Floor f : hold.floors) seen = Math.max(seen, f.lastSeen);
            int strain = h.strain(home.getGameTime());
            // Tone-down T5: calm, a Hold left alone never ascends on its own.
            if (com.jams.relicforge.core.blight.BlightPace.ascends(Hives.pace(home))
                    && HegemonSpawn.ascends(now, hold.dugAt, seen, strain, !below(server, hold).isEmpty()) && Crucibles.allowed(home, hold.heart)) {
                ascend(server, hold, strain);
                return;
            }
        }
        if (h != null && throne != null && !throne.built && !building(throne)) {
            int want = HoldPlan.floors(h.strain(home.getGameTime()));
            while (hold.floors.size() - 1 < want) {
                hold.floors.add(hold.floors.size() - 1, new Floor(hold.floors.size() - 1));
                throne.index = hold.floors.size() - 1;
                of(server).setDirty();
            }
        }
        boolean empty = below(server, hold).isEmpty();
        for (Floor f : hold.floors) {
            if (f.throne || !f.built || building(f)) continue;
            ServerLevel level = f.dim == null ? null : server.getLevel(f.dim);
            if (level == null) continue;
            if (!f.works) {
                if (empty && f.origin != null && level.isLoaded(f.origin)) rework(level, hold, f);
                continue;
            }
            if (f.index == 0 || !f.knotCut || now - f.lastSeen < REGROW) continue;
            regrow(level, hold, f);
        }
    }

    /**
     * A Hold left too long ascends (step 6): its Sovereign is unmade, its light running down into a Crucible that
     * grows one cell slot below its Throne (the Throne grows first if nobody has been down to it), with a seal down in
     * the Throne's middle where the Sovereign sat. Whoever is near its Heart feels it.
     */
    public static boolean ascend(MinecraftServer server, Hold hold, int hiveStrain) {
        if (hold.crucible >= 0 || hold.collapseAt >= 0) return false;
        Floor throne = hold.throne();
        if (throne == null) return false;
        int strain = HegemonSpawn.ascensionStrain(hiveStrain);
        int slot = hold.cell * 8 + 7;
        BlockPos origin = new BlockPos(slot * CELL + CELL / 2, POCKET_Y, POCKET_Z + CELL);
        BlockPos entry = new BlockPos(slot * CELL + CELL / 2 + 2, POCKET_Y, POCKET_Z);
        Crucibles.Crucible c = Crucibles.spawn(server, Crucibles.Source.ASCENSION, Seeds.combine(hold.seed, 0xA5CE4DL), strain, hold.aspect,
                hold.hive, origin, hold.dim, hold.heart, ModDimensions.POCKET, entry);
        if (c == null) return false;
        hold.crucible = c.id;
        of(server).setDirty();
        ServerLevel pocket = server.getLevel(ModDimensions.POCKET);
        if (!throne.built && pocket != null) build(pocket, hold, throne, hold.floors.get(0).strain > 0 ? hold.floors.get(0).strain : hiveStrain);
        if (throne.sovereign != null && pocket != null && pocket.getEntity(throne.sovereign) instanceof BlightSovereign sov) unmake(pocket, sov);
        ServerLevel home = server.getLevel(hold.dim);
        if (home != null) {
            home.playSound(null, hold.heart, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 4f, 0.4f); // P4: the sound alone tells it, no chat
        }
        return true;
    }

    /** How near the Throne's middle (where its Sovereign sits) a Heart Seed must be pressed. */
    static final double FEED_NEAR = 8;

    /**
     * Audit P12 (finding 6): a player chooses the ascension. A Heart Seed pressed into a standing Throne, by its middle,
     * feeds it: its Sovereign is unmade and its Crucible grows under it, as a Hold left
     * alone does at the standard pace. True if {@code pos} was such a Throne and it ascended (the item is spent).
     */
    public static boolean feedThrone(ServerLevel level, BlockPos pos, Player player) {
        MinecraftServer server = level.getServer();
        for (Hold hold : of(server).holds) {
            Floor t = hold.throne();
            if (t == null || !t.built || t.origin == null || !level.dimension().equals(t.dim)) continue;
            if (hold.annex >= 0 || hold.crucible >= 0 || hold.collapseAt >= 0) continue;
            ThronePlan.Plan plan = ThronePlan.plan(t.strain);
            BlockPos mid = t.origin.offset(plan.cx(), 0, plan.cz());
            if (Math.abs(pos.getY() - mid.getY()) > 6 || Math.hypot(pos.getX() - mid.getX(), pos.getZ() - mid.getZ()) > FEED_NEAR) continue;
            ServerLevel home = server.getLevel(hold.dim);
            Hives.Hive h = home == null ? null : Hives.of(home).byId(hold.hive);
            if (h == null || !Crucibles.allowed(home, hold.heart)) return false;
            SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5), 0.9f, 10); // was SCULK_SOUL
            level.playSound(null, pos, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 2f, 0.4f);
            return ascend(server, hold, h.strain(home.getGameTime()));
        }
        return false;
    }

    /** A Sovereign on an ascended Throne: its host flakes away upward, and it's gone. */
    public static void unmake(ServerLevel level, BlightSovereign sov) {
        DustParticleOptions dust = new DustParticleOptions(new org.joml.Vector3f(0.3f, 0.6f, 0.95f), 2.5f);
        for (int i = 0; i < 6; i++) {
            SceneFx.tint(level, 0x4D99F2, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(sov.getX(), sov.getY() + sov.getBbHeight() * (i / 6.0), sov.getZ()), (float) Math.max(0.2, sov.getBbWidth() * 0.6 * 1.5), 10); // was dust
        }
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(sov.getX(), sov.getY() + 1, sov.getZ()), 2.25f, 13); // was SCULK_SOUL
        level.playSound(null, sov.blockPosition(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 3f, 0.5f);
        sov.discard();
    }

    /** Whether {@code hive}'s Hold has ascended (its Sovereign has no place any more). */
    public static boolean ascended(MinecraftServer server, long hive) {
        Hold h = of(server).of(hive);
        return h != null && h.crucible >= 0;
    }

    /**
     * An ascended Hold's Hegemon is dead: the Hold comes down as if dethroned, and its Crucible's seal leads up to the
     * surface by the Heart.
     */
    public static void unmade(MinecraftServer server, long hive, int crucible) {
        Hold hold = of(server).of(hive);
        if (hold == null || hold.crucible != crucible) return;
        Crucibles.retarget(server, crucible, hold.dim, hold.heart.above(2));
        ServerLevel home = server.getLevel(hold.dim);
        if (home != null) dethroned(home, hive);
    }

    /** Its Throne's seal down into its Crucible, in the middle where its Sovereign sat. */
    private static void sealDown(ServerLevel level, Hold hold, Floor f) {
        ThronePlan.Plan t = ThronePlan.plan(f.strain);
        BlockPos at = f.origin.offset(t.cx(), -1, t.cz());
        level.setBlock(at, ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, hold.aspect.ordinal())
                .setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.DOWN).setValue(BlightSealBlock.OPEN, true), 3);
        for (int y = 0; y <= 2; y++) if (!level.getBlockState(at.above(y + 1)).isAir()) level.setBlock(at.above(y + 1), Blocks.CAVE_AIR.defaultBlockState(), 2);
        f.down = at;
        frame(level, at, hold.aspect.ordinal());
        Crucibles.retarget(level.getServer(), hold.crucible, level.dimension(), at.offset(-1, 1, 0));
        of(level.getServer()).setDirty();
    }

    /** Ticks a pocket floor must be left alone (with its Knot cut) before it regrows: two days. */
    private static final long REGROW = 48_000;

    private static void regrow(ServerLevel level, Hold hold, Floor f) {
        Long2ByteOpenHashMap old = f.works ? worksMarks(f.plan(hold), f.origin, 0) : legacyMarks(f.plan(hold), f.origin);
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(f.origin).inflate(CELL / 2.0, 64, CELL / 2.0), m -> m.getPersistentData().getBoolean(HELD))) {
            m.discard();
        }
        unwindow(level, f);
        f.generation++;
        f.built = false;
        f.knotCut = false;
        f.woken = 0;
        f.knot = null;
        f.down = null;
        f.doors.clear();
        build(level, hold, f, f.strain, old, null);
    }

    /**
     * A floor grown before rf224 is rebuilt as Works (step 8), while nobody is on it: the old rooms go (back to stone
     * in the world), the new floor goes up on the same spot. A floor whose Knot was cut stays cut.
     */
    private static void rework(ServerLevel level, Hold hold, Floor f) {
        Long2ByteOpenHashMap old = legacyMarks(f.plan(hold), f.origin);
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(f.origin).inflate(96, 48, 96), m -> m.getPersistentData().getBoolean(HELD))) {
            m.discard();
        }
        for (BlockPos q : new BlockPos[]{f.knot, f.down, f.up}) if (q != null) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
        for (BlockPos q : f.doors) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
        unwindow(level, f);
        boolean cut = f.knotCut;
        f.built = false;
        f.woken = 0;
        f.knot = null;
        f.down = null;
        f.up = null;
        f.doors.clear();
        build(level, hold, f, f.strain, old, cut ? () -> {
            // It was cut before: it stands cut (dark, its way down and its Ossuary open).
            if (f.knot != null) level.setBlock(f.knot, Blocks.AIR.defaultBlockState(), 3);
            if (f.down != null) open(level, f.down);
            for (BlockPos d : f.doors) if (level.getBlockState(d).is(ModBlocks.BLIGHT_SEAL.get())) level.removeBlock(d, false);
            darken(level, hold, f);
        } : null);
    }

    /** A cut Knot's floor goes dark (rf224): its conduits' light goes out, and its Tenders go back into the walls. */
    private static void darken(ServerLevel level, Hold hold, Floor f) {
        if (!f.works || f.throne) return;
        for (BlockPos q : pipes(f.plan(hold), f.origin)) {
            BlockState st = level.getBlockState(q);
            if (st.getBlock() instanceof com.jams.relicforge.blight.block.BlightPipeBlock)
                level.setBlock(q, st.setValue(com.jams.relicforge.blight.block.BlightPipeBlock.DARK, true), 2);
        }
        for (com.jams.relicforge.entity.BlightTender t : level.getEntitiesOfClass(com.jams.relicforge.entity.BlightTender.class,
                new AABB(f.origin).inflate(96, 32, 96), t -> t.hive == hold.hive)) {
            Tenders.sendHome(t);
        }
    }

    /** The stair every first floor should have ({@link Floor#stair}). */
    private static final int STAIR = 3; // rf332: outer corners as slabs

    /**
     * The stair down the first floor's shaft (rf233, {@link com.jams.relicforge.core.blight.works.HoldStair}): walkable
     * wedges of chitin stairs round a lit pillar. The whole shaft is set as the stair wants it (rf330), so an older
     * stair's steps and pillar give way, and so does any Works floor laid over its mouth (the Apex's plating stood
     * before the Hold was dug, and the dig never touches built blocks, so the way in stayed shut). An older Hold's is
     * redone the same way, its blocks swapped in place so nobody on it falls.
     */
    private static void stair(ServerLevel level, Hold hold, Floor f) {
        int aspect = hold.aspect.ordinal();
        int cx = hold.heart.getX() + 3, cz = hold.heart.getZ();
        int top = hold.heart.getY() - 1, bottom = f.origin.getY();
        Map<Long, BlockState> want = new HashMap<>();
        BlockState stairs = ModBlocks.BLIGHT_CHITIN_STAIRS.get().defaultBlockState();
        for (com.jams.relicforge.core.blight.works.HoldStair.Cell c : com.jams.relicforge.core.blight.works.HoldStair.cells(top, bottom)) {
            want.put(BlockPos.asLong(cx + c.dx(), c.y(), cz + c.dz()), switch (c.kind()) {
                case PILLAR -> HiveWorks.block(Part.PILLAR, aspect);
                case GLYPH -> HiveWorks.block(Part.GLYPH, aspect);
                case STEP -> stairs.setValue(net.minecraft.world.level.block.StairBlock.FACING,
                        net.minecraft.core.Direction.fromDelta(c.fx(), 0, c.fz()));
                case LANDING -> ModBlocks.BLIGHT_CHITIN_SLAB.get().defaultBlockState();
            });
        }
        int r = (int) Math.ceil(com.jams.relicforge.core.blight.works.HoldStair.RADIUS);
        // Its floor stays (the entry's own floor), and so does anything someone built in the shaft.
        for (int y = top; y > bottom; y--) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.hypot(dx, dz) > com.jams.relicforge.core.blight.works.HoldStair.RADIUS) continue;
                    BlockPos q = new BlockPos(cx + dx, y, cz + dz);
                    BlockState s = level.getBlockState(q), w = want.getOrDefault(q.asLong(), Blocks.CAVE_AIR.defaultBlockState());
                    if (s == w || (s.isAir() && w.isAir())) continue;
                    boolean ours = s.isAir() || natural(level, q, s) || HiveWorks.works(s) || s.is(ModBlocks.BLIGHT_CHITIN_STAIRS.get()) || s.is(ModBlocks.BLIGHT_CHITIN_SLAB.get())
                            || s.is(ModBlocks.BLIGHT_RESIN.get());
                    if (!ours || level.getBlockEntity(q) != null || (w.isAir() && Hives.nearVoid(level, q))) continue;
                    // Known shape: the steps stay straight (a neighbour's corner would turn half of one the wrong way).
                    level.setBlock(q, w, 2 | 16);
                }
            }
        }
        // Headroom over its mouth: the first steps down are walked onto from the Heart's floor.
        for (int y = top + 1; y <= top + 3; y++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.hypot(dx, dz) > com.jams.relicforge.core.blight.works.HoldStair.RADIUS) continue;
                    BlockPos q = new BlockPos(cx + dx, y, cz + dz);
                    BlockState s = level.getBlockState(q);
                    if (!s.isAir() && (natural(level, q, s) || BlightBlocks.fabric(s)) && !level.canSeeSky(q) && !Hives.nearVoid(level, q))
                        level.setBlock(q, Blocks.CAVE_AIR.defaultBlockState(), 2);
                }
            }
        }
        f.stair = STAIR;
        of(level.getServer()).setDirty();
    }

    // --- floors coming alive ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.players().isEmpty()) return;
        if (level.getGameTime() % 2 == 0) glow(level);
        machinery(level);
        if (level.getGameTime() % 20 != 7) return;
        Holds hs = of(level.getServer());
        for (Hold hold : hs.holds) {
            for (Floor f : hold.floors) {
                if (!f.built && f.origin != null && f.dim != null && f.dim.equals(level.dimension()) && !building(f)) {
                    build(level, hold, f, f.strain); // the server stopped while it grew: start again
                }
                if (!f.built || f.dim == null || !f.dim.equals(level.dimension())) continue;
                if (f.throne && hold.crucible >= 0 && f.down == null) sealDown(level, hold, f);
                HoldPlan.Floor plan = null;
                for (Player p : level.players()) {
                    if (p.isSpectator() || !p.blockPosition().closerThan(f.origin, 96)) continue;
                    f.lastSeen = level.getGameTime();
                    // Down on the floor itself (not just over it): the Hold advancement, and its guide page (rf393).
                    if (p instanceof net.minecraft.server.level.ServerPlayer sp && p.getY() < f.origin.getY() + 8 && p.blockPosition().closerThan(f.origin, 48)) {
                        com.jams.relicforge.advancement.CodeAdvancements.award(sp, "hold");
                        if (!com.jams.relicforge.blight.spine.Spine.has(sp, com.jams.relicforge.core.blight.spine.Step.HOLD)) // mid-game spine
                            com.jams.relicforge.blight.spine.Spine.reach(com.jams.relicforge.blight.spine.Spine.present(sp, sp.position()),
                                    com.jams.relicforge.core.blight.spine.Step.HOLD);
                    }
                    if (f.throne) {
                        // Its Sovereign stands once someone comes in past the threshold (once: when it falls, it's done).
                        // Creative players count too: it's how the hall gets tried out.
                        if (!f.knotCut && hold.crucible < 0 && p.blockPosition().closerThan(f.origin, 16)) {
                            if (f.sovereign == null) crownSovereign(level, hold, f);
                            else if (missing(level, f)) {
                                // Its Sovereign is gone without dying (killed by a command, swept away on Peaceful): crown again.
                                f.sovereign = null;
                                crownSovereign(level, hold, f);
                            }
                        }
                        break;
                    }
                    if (plan == null) plan = f.plan(hold);
                    for (int i = 0; i < plan.chambers().size() && i < 31; i++) {
                        if ((f.woken & (1 << i)) != 0) continue;
                        HoldPlan.Chamber c = plan.chambers().get(i);
                        BlockPos cc = f.origin.offset(c.x(), c.y(), c.z());
                        if (!p.blockPosition().closerThan(cc, c.rx() + 14)) continue;
                        f.woken |= 1 << i;
                        hs.setDirty();
                        wake(level, hold, f, c, cc);
                    }
                }
                // Its Porters haul between the rooms while someone is near (rf224), out of one room's walls and along
                // the walkways to another; not once its Knot is cut.
                if (f.index == 0 && f.works && !f.throne && !f.knotCut && level.getGameTime() % 200 == 7) {
                    boolean near = false;
                    for (Player p : level.players()) near |= !p.isSpectator() && p.blockPosition().closerThan(f.origin, 72);
                    Hives.Hive hv = near ? Hives.of(level).byId(hold.hive) : null;
                    if (hv != null) {
                        if (plan == null) plan = f.plan(hold);
                        List<HoldPlan.Chamber> cs = plan.chambers();
                        RandomSource rng = level.getRandom();
                        HoldPlan.Chamber a = cs.get(rng.nextInt(cs.size())), b = cs.get(rng.nextInt(cs.size()));
                        if (a != b && a.type() != HoldPlan.Room.OSSUARY && b.type() != HoldPlan.Room.OSSUARY)
                            Tenders.haul(level, hv, f.origin.offset(a.x(), a.y(), a.z()), f.origin.offset(b.x(), b.y(), b.z()));
                    }
                }
            }
        }
    }

    private static List<String> kinds(ServerLevel any, Hold hold) {
        List<String> out = new ArrayList<>(DEPTHS);
        if (hold.outpost()) out.addAll(List.of("relicforge:facsimile", "relicforge:facsimile", "relicforge:facsimile")); // rf234
        ServerLevel home = any.getServer().getLevel(hold.dim);
        Hives.Hive h = home == null ? null : Hives.of(home).byId(hold.hive);
        if (h != null) out.addAll(h.eaten()); // what it has eaten, alongside what lives down here
        if (hold.annex >= 0) out.addAll(Underbelly.kinds(any.getServer(), hold)); // what the Annex prints (step 6)
        return out;
    }

    /** A room wakes: its creatures stand, its cocoons split open. */
    private static void wake(ServerLevel level, Hold hold, Floor f, HoldPlan.Chamber c, BlockPos cc) {
        int strain = strainOf(hold, f);
        RandomSource rng = level.getRandom();
        List<String> kinds = kinds(level, hold);
        int n = HoldPlan.population(c.type(), strain);
        for (int i = 0; i < n; i++) {
            Entity e = EntityType.byString(kinds.get(rng.nextInt(kinds.size()))).map(t -> t.create(level)).orElse(null);
            if (!(e instanceof Mob mob) || !Blight.canTake(mob)) continue;
            BlockPos at = cc.above();
            for (int t = 0; t < 8; t++) {
                // Somewhere open (the room's centrepiece stands in the middle).
                double a = rng.nextDouble() * Math.PI * 2, r = 1.5 + rng.nextDouble() * (c.rx() - 2.5);
                BlockPos q = cc.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
                if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir() && !level.getBlockState(q.below()).isAir()) {
                    at = q;
                    break;
                }
            }
            mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rng.nextFloat() * 360, 0);
            mob.setPersistenceRequired();
            mob.getPersistentData().putBoolean(HELD, true);
            if (c.type() == HoldPlan.Room.CHOIR) mob.getPersistentData().putBoolean(CHOIR, true);
            if (!level.addFreshEntity(mob)) continue;
            if (c.type() == HoldPlan.Room.KNOT && i == 0) {
                // The Knot's Warden: grown, much harder, keeping to its Knot.
                BlightForms.crownWarden(level, mob, strain + Sovereign.WARDEN_BONUS, hold.aspect, hold.hive, f.knot != null ? f.knot : cc);
                mob.getPersistentData().putInt(BlightForms.FLOOR, f.index); // rf724: its Knot breathes wider deeper down
                // Nether expansion step 3: a rooted Hive's Hold sends one of its reserve up with it.
                if (Roots.takeWarden(level.getServer(), hold.hive)) {
                    Entity e2 = EntityType.byString(kinds.get(rng.nextInt(kinds.size()))).map(t -> t.create(level)).orElse(null);
                    if (e2 instanceof Mob second && Blight.canTake(second)) {
                        second.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rng.nextFloat() * 360, 0);
                        second.setPersistenceRequired();
                        second.getPersistentData().putBoolean(HELD, true);
                        if (level.addFreshEntity(second))
                            BlightForms.crownWarden(level, second, strain + Sovereign.WARDEN_BONUS, hold.aspect, hold.hive, f.knot != null ? f.knot : cc);
                        if (second.isAlive()) second.getPersistentData().putInt(BlightForms.FLOOR, f.index);
                    }
                }
                continue;
            }
            Blight.blight(mob, c.type() == HoldPlan.Room.KNOT ? strain + 15 : strain, hold.aspect, hold.hive);
        }
        if (c.type() == HoldPlan.Room.LARDER) {
            long now = level.getGameTime();
            int i = 0;
            for (BlockPos p : BlockPos.betweenClosed(cc.offset(-c.rx(), 0, -c.rx()), cc.offset(c.rx(), 2, c.rx()))) {
                if (level.getBlockEntity(p) instanceof BlightCocoonBlockEntity be) be.hatchAt(now + 60 + 30L * i++);
            }
        }
    }

    // --- Knots and seals -------------------------------------------------------------------------------------

    private static Floor floorAt(ServerLevel level, BlockPos pos, java.util.function.Function<Floor, BlockPos> which, Hold[] holdOut) {
        for (Hold h : of(level.getServer()).holds) {
            for (Floor f : h.floors) {
                if (level.dimension().equals(f.dim) && pos.equals(which.apply(f))) {
                    holdOut[0] = h;
                    return f;
                }
            }
        }
        return null;
    }

    /** A Knot is struck: the floor turns on whoever did it. */
    public static void knotStruck(ServerLevel level, BlockPos pos, Player player) {
        if (player.isCreative() || player.isSpectator()) return;
        Hold[] h = new Hold[1];
        Floor f = floorAt(level, pos, x -> x.knot, h);
        if (f == null) return;
        Mob source = level.getNearestEntity(Mob.class, net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat()
                        .ignoreLineOfSight().selector(e -> HiveMind.inHive(e, h[0].hive)),
                null, pos.getX(), pos.getY(), pos.getZ(), new AABB(pos).inflate(40, 16, 40));
        if (source != null) HiveMind.alert(source, Blight.get(source), player);
    }

    /** A Knot is cut: its floor's seal down and the Ossuary's doors open, and the next floor starts to grow. */
    public static void knotCut(ServerLevel level, BlockPos pos) {
        Hold[] h = new Hold[1];
        Floor f = floorAt(level, pos, x -> x.knot, h);
        if (f == null || f.knotCut) return;
        Hold hold = h[0];
        f.knotCut = true;
        of(level.getServer()).setDirty();
        Ledger.knotCut(level, hold.hive, pos);
        TornPages.knotCut(level, hold, f, pos); // mid-game E1: now and then a page lies there
        if (f.down != null) open(level, f.down);
        BlockParticleOption flake = new BlockParticleOption(ParticleTypes.BLOCK, ModBlocks.BLIGHT_CHITIN.get().defaultBlockState());
        for (BlockPos d : f.doors) {
            if (!level.getBlockState(d).is(ModBlocks.BLIGHT_SEAL.get())) continue;
            level.removeBlock(d, false);
            level.sendParticles(flake, d.getX() + 0.5, d.getY() + 0.5, d.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.05);
        }
        level.playSound(null, pos, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 2f, 0.5f);
        level.playSound(null, pos, SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 1f, 1.4f);
        darken(level, hold, f);
        boolean last = f.index >= hold.floors.size() - 1;
        boolean toThrone = !last && hold.floors.get(f.index + 1).throne;
        Component msg = Component.translatable(last ? "blight.relicforge.hold_broken" : toThrone ? "blight.relicforge.throne_opens" : "blight.relicforge.knot_cut");
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(pos, 64)) p.displayClientMessage(msg, true);
        if (!last) {
            ServerLevel home = level.getServer().getLevel(hold.dim);
            Hives.Hive hive = home == null ? null : Hives.of(home).byId(hold.hive);
            int strain = hive != null && home != null ? hive.strain(home.getGameTime()) : f.strain;
            build(level, hold, hold.floors.get(f.index + 1), growStrain(hold, hold.floors.get(f.index + 1), strain));
        }
    }

    private static void open(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.is(ModBlocks.BLIGHT_SEAL.get()) && !s.getValue(BlightSealBlock.OPEN)) {
            level.setBlock(p, s.setValue(BlightSealBlock.OPEN, true), 3);
            level.playSound(null, p, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1.5f, 0.6f);
            level.playSound(null, p, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2f, 0.7f);
            // A flare up through its gate, so the way down is seen opening from across the room (rf227).
            SceneFx.tint(level, BlightBlocks.colour(s), SceneVerb.JET, SceneLook.CHITIN, new Vec3(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5),
                    new Vec3(p.getX() + 0.5, p.getY() + 5, p.getZ() + 0.5), 0.8f, 12); // was a spiral of 40 dust motes
            SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(p.getX() + 0.5, p.getY() + 1.5, p.getZ() + 0.5), 0.225f, 10); // was END_ROD
        }
    }

    // --- the seals' gates and light (rf227) ---------------------------------------------------------------------

    /** Whether a cell is free for a seal or its gate: solid floor carrying no conduit, or open air. */
    private static boolean free(ServerLevel level, BlockPos q, boolean floor) {
        BlockState s = level.getBlockState(q);
        if (!floor) return s.isAir();
        return !s.isAir() && !(s.getBlock() instanceof com.jams.relicforge.blight.block.BlightPipeBlock) && !HiveWorks.guarded(level, q, s)
                && s.isCollisionShapeFullBlock(level, q);
    }

    /** A floor's seals stood in their gates. */
    private static void frames(ServerLevel level, Hold hold, Floor f) {
        int aspect = hold.aspect.ordinal();
        if (f.down != null) frame(level, f.down, aspect);
        if (f.up != null) frame(level, f.up, aspect);
        f.framed = true;
        of(level.getServer()).setDirty();
    }

    /**
     * The gate round a seal ({@link com.jams.relicforge.core.blight.works.SealFrame}): glyphs set into the floor
     * (never over a conduit, a seal or a Knot), pillars only where the whole column is open air, the crown only into air.
     */
    static void frame(ServerLevel level, BlockPos seal, int aspect) {
        for (com.jams.relicforge.core.blight.works.SealFrame.Cell c : com.jams.relicforge.core.blight.works.SealFrame.cells()) {
            BlockPos q = seal.offset(c.dx(), c.dy(), c.dz());
            if (c.floor()) {
                if (free(level, q, true)) level.setBlock(q, HiveWorks.block(c.part(), aspect), 2);
            } else if (c.part() == Part.PILLAR) {
                if (c.dy() != 1) continue;
                boolean clear = true;
                for (int y = 0; y < com.jams.relicforge.core.blight.works.SealFrame.PILLAR; y++) clear &= level.getBlockState(q.above(y)).isAir();
                if (!clear) continue;
                for (int y = 0; y < com.jams.relicforge.core.blight.works.SealFrame.PILLAR; y++) level.setBlock(q.above(y), HiveWorks.block(Part.PILLAR, aspect), 2);
            } else if (level.getBlockState(q).isAir()) {
                level.setBlock(q, HiveWorks.block(c.part(), aspect), 2);
            }
        }
    }

    private static DustParticleOptions dust(BlockState s, float size) {
        int c = BlightBlocks.colour(s);
        return new DustParticleOptions(new org.joml.Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), size);
    }

    /**
     * Every few ticks, the light in each gate near a player: an open way down draws a spiral of hive light down into
     * its pit, a way up sends one rising out of it, both under a shaft of white; a sealed one only smoulders.
     */
    private static void glow(ServerLevel level) {
        long t = level.getGameTime();
        for (Hold hold : of(level.getServer()).holds) {
            for (Floor f : hold.floors) {
                if (!f.built || !level.dimension().equals(f.dim)) continue;
                if (f.index == 0 && f.stair < STAIR && !f.throne && !hold.pocketOnly() && t % 20 == 0 && level.isLoaded(hold.heart)
                        && level.getNearestPlayer(hold.heart.getX() + 0.5, hold.heart.getY(), hold.heart.getZ() + 0.5, 48, false) != null)
                    stair(level, hold, f);
                if (f.index == 0 && f.works && !f.drained && !f.throne && !hold.pocketOnly() && t % 20 == 0 && !building(f)
                        && level.getNearestPlayer(f.origin.getX() + 0.5, f.origin.getY(), f.origin.getZ() + 0.5, 96, false) != null)
                    drainOld(level, hold, f);
                // a floor grown before the windows (E2) gets its window when someone comes near
                if (!f.windowed && !f.throne && f.origin != null && t % 20 == 10 && !building(f)
                        && level.getNearestPlayer(f.origin.getX() + 0.5, f.origin.getY(), f.origin.getZ() + 0.5, 64, false) != null)
                    window(level, hold, f, f.plan(hold));
                for (BlockPos seal : new BlockPos[]{f.down, f.up}) {
                    if (seal == null || level.getNearestPlayer(seal.getX() + 0.5, seal.getY(), seal.getZ() + 0.5, 40, false) == null) continue;
                    if (!f.framed) frames(level, hold, f);
                    BlockState s = level.getBlockState(seal);
                    if (!s.is(ModBlocks.BLIGHT_SEAL.get())) continue;
                    double cx = seal.getX() + 0.5, cy = seal.getY() + 1, cz = seal.getZ() + 0.5;
                    if (!s.getValue(BlightSealBlock.OPEN)) {
                        if (t % 20 == 0) SceneFx.tint(level, BlightBlocks.colour(s), SceneVerb.SEEP, SceneLook.CHITIN, new Vec3(cx, cy + 0.1, cz), 1.2f, 1); // was dust(s, 0.8f)
                        continue;
                    }
                    boolean down = s.getValue(BlightSealBlock.KIND) == BlightSealBlock.Kind.DOWN;
                    // One swirl every 6 ticks (was six dust arms every tick): wide at the crown, narrow at the pit.
                    if (t % 6 == 0) {
                        double span = com.jams.relicforge.core.blight.works.SealFrame.CROWN - 1.2;
                        SceneFx.tint(level, BlightBlocks.colour(s), SceneVerb.SWIRL, SceneLook.CHITIN, new Vec3(cx, cy + span * 0.75, cz), 0.9f, 2);
                        SceneFx.tint(level, BlightBlocks.colour(s), SceneVerb.SWIRL, SceneLook.CHITIN, new Vec3(cx, cy + span * 0.2, cz), 0.4f, 1);
                    }
                    if (t % 8 == 0) {
                        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(cx, down ? cy + 2.6 : cy, cz), new Vec3(cx, down ? cy + 2.6 : cy, cz).add(0, down ? -1 : 1, 0), 0.4f, 1); // was END_ROD
                    }
                }
            }
        }
    }

    private static final Map<java.util.UUID, Long> LAST_HINT = new HashMap<>();

    /** A player stands on a seal: what it is and how to go through (on the action bar, now and then). */
    public static void hint(ServerPlayer p, BlockState seal) {
        long now = p.serverLevel().getGameTime();
        Long last = LAST_HINT.get(p.getUUID());
        if (last != null && now - last < 60) return;
        LAST_HINT.put(p.getUUID(), now);
        boolean down = seal.getValue(BlightSealBlock.KIND) == BlightSealBlock.Kind.DOWN;
        if (seal.getValue(BlightSealBlock.KIND) == BlightSealBlock.Kind.EXIT) {
            p.displayClientMessage(Component.translatable("annex.relicforge.exit_hint"), true);
            return;
        }
        String key = !seal.getValue(BlightSealBlock.OPEN) ? "blight.relicforge.seal_shut" : down ? "blight.relicforge.seal_down" : "blight.relicforge.seal_up";
        p.displayClientMessage(Component.translatable(key), true);
    }

    /** The flash a player leaves (and arrives) in. */
    private static void flash(ServerLevel level, Vec3 at, BlockState seal, boolean down) {
        SceneFx.tint(level, BlightBlocks.colour(seal), SceneVerb.BURST, SceneLook.CHITIN, new Vec3(at.x, at.y + 1, at.z), 0.75f, 15); // was dust(seal, 1.8f)
        SceneFx.play(level, SceneVerb.SWIRL, SceneLook.CHITIN, new Vec3(at.x, at.y + 1, at.z), 0.6f, 15); // was REVERSE_PORTAL
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(at.x, at.y + 0.2, at.z), 0.45f, 5); // was END_ROD
        level.playSound(null, at.x, at.y, at.z, down ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 1.3f);
    }

    private static final Map<java.util.UUID, Long> LAST_TRAVEL = new HashMap<>();

    /** A player crouches on an open seal: down to the next floor, or back up. */
    public static void travel(ServerPlayer p, BlockPos seal, boolean down) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        Long last = LAST_TRAVEL.get(p.getUUID());
        if (last != null && now - last < 40) return;
        Hold[] h = new Hold[1];
        if (down) {
            // An outpost's gate (rf234): down to its first floor, in the pocket.
            for (Hold g : of(p.server).holds) {
                if (g.gate == null || !g.gate.equals(seal) || !g.dim.equals(level.dimension())) continue;
                Floor first = g.floors.get(0);
                if (!first.built || gone(level, g, first)) {
                    build(level, g, first, Math.max(1, first.strain));
                    p.displayClientMessage(Component.translatable("blight.relicforge.seal_growing"), true);
                    return;
                }
                LAST_TRAVEL.put(p.getUUID(), now);
                go(p, level, seal, first, Vec3.atBottomCenterOf(first.origin.offset(2, 0, 0)), true);
                p.displayClientMessage(Component.translatable("blight.relicforge.floor", 1, g.floors.size() - 1), true);
                return;
            }
        }
        Floor f = floorAt(level, seal, down ? x -> x.down : x -> x.up, h);
        if (f != null && h[0].annex >= 0 && ((!down && f.index == 0) || (down && f.throne && f.knotCut))) {
            // The Underbelly (step 6): up out of a stretch's first floor, or on down past a stretch's fallen Throne.
            if (down ? Underbelly.onward(p, h[0]) : Underbelly.back(p, h[0])) LAST_TRAVEL.put(p.getUUID(), now);
            return;
        }
        if (!down && f != null && f.index == 0 && h[0].outpost() && h[0].gate != null) {
            // Back up out of an outpost's first floor: beside its gate.
            ServerLevel home = p.server.getLevel(h[0].dim);
            if (home == null) return;
            LAST_TRAVEL.put(p.getUUID(), now);
            BlockState sealState = level.getBlockState(seal);
            flash(level, p.position(), sealState, false);
            Vec3 at = h[0].surface();
            DimensionTravel.send(p, h[0].dim, at, p.getYRot());
            flash(home, at, sealState, false);
            return;
        }
        if (f == null) {
            if (!down && Crucibles.leave(p, seal)) LAST_TRAVEL.put(p.getUUID(), now); // a Crucible's way out
            if (down && Convergences.descend(p, seal)) LAST_TRAVEL.put(p.getUUID(), now); // a Spire's way down
            else if (down && Underbelly.descend(p, seal)) LAST_TRAVEL.put(p.getUUID(), now); // a Siphon Head's (Annex step 6)
            else if (down && com.jams.relicforge.blight.annex.AnnexSites.descend(p, seal)) LAST_TRAVEL.put(p.getUUID(), now); // an Annex Spire's (step 4b)
            else if (down) RelicForge.LOGGER.warn("[Relicforge] seal at {} in {} leads nowhere (no Hold floor, Spire or Siphon Head owns it)",
                    seal.toShortString(), level.dimension().location());
            return;
        }
        Hold hold = h[0];
        if (f.throne && down) {
            // An ascended Throne's seal: down into its Crucible.
            Crucibles.Crucible c = Crucibles.of(p.server).byId(hold.crucible);
            if (c == null) return;
            if (!Crucibles.of(p.server).built(c.id)) {
                p.displayClientMessage(Component.translatable("blight.relicforge.seal_growing"), true);
                return;
            }
            LAST_TRAVEL.put(p.getUUID(), now);
            Crucibles.enter(p, c);
            return;
        }
        Floor to = hold.floors.get(down ? f.index + 1 : f.index - 1);
        if (!to.built || gone(level, hold, to)) {
            build(level, hold, to, growStrain(hold, to, f.strain));
            p.displayClientMessage(Component.translatable("blight.relicforge.seal_growing"), true);
            return;
        }
        LAST_TRAVEL.put(p.getUUID(), now);
        Vec3 at;
        if (down) {
            at = Vec3.atBottomCenterOf(to.origin.offset(2, 0, 0)); // beside the seal back up, in the entry
        } else {
            at = Vec3.atBottomCenterOf(to.down.offset(-1, 1, 0)); // beside the seal you went down
        }
        level.playSound(null, p.blockPosition(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1f, 0.6f);
        BlockState sealState = level.getBlockState(seal);
        flash(level, p.position(), sealState, down);
        if (to.dim.equals(level.dimension())) p.teleportTo(at.x, at.y, at.z);
        else DimensionTravel.send(p, to.dim, at, p.getYRot());
        ServerLevel there = p.server.getLevel(to.dim);
        if (there != null) flash(there, at, sealState, down);
        // A moment's dark while the Hold swallows you (and the next floor's chunks come in).
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 20, 0, false, false));
        if (hold.annex >= 0) {
            Underbelly.reached(p, hold, to);
            return;
        }
        p.displayClientMessage(to.throne ? Component.translatable("blight.relicforge.throne")
                : Component.translatable("blight.relicforge.floor", to.index + 1, hold.floors.size() - 1), true);
    }

    /**
     * Whether pocket floor {@code f}, marked grown, isn't there (rf551; Jams: players went through a seal into a Hold
     * that hadn't grown, and stood out in the empty pocket): its seal back up, beside where everyone arrives, isn't
     * there. Then it grows again (from {@code any}'s server), and nobody goes until it has. A floor in its Hive's world
     * is never checked.
     */
    static boolean gone(ServerLevel any, Hold hold, Floor f) {
        if (!f.built || f.origin == null || f.dim == null || (f.index == 0 && !hold.pocketOnly())) return false;
        ServerLevel level = any.getServer().getLevel(f.dim);
        if (level == null) return false;
        if (f.up != null ? level.getBlockState(f.up).is(ModBlocks.BLIGHT_SEAL.get()) : !level.getBlockState(f.origin.offset(2, -1, 0)).isAir())
            return false;
        f.built = false;
        build(level, hold, f, Math.max(1, f.strain));
        of(any.getServer()).setDirty();
        return true;
    }

    /** Sends {@code p} through a seal to {@code at} on floor {@code to}, in the flash and a moment's dark. */
    static void go(ServerPlayer p, ServerLevel level, BlockPos seal, Floor to, Vec3 at, boolean down) {
        level.playSound(null, p.blockPosition(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1f, 0.6f);
        BlockState sealState = level.getBlockState(seal);
        flash(level, p.position(), sealState, down);
        if (to.dim.equals(level.dimension())) p.teleportTo(at.x, at.y, at.z);
        else DimensionTravel.send(p, to.dim, at, p.getYRot());
        ServerLevel there = p.server.getLevel(to.dim);
        if (there != null) flash(there, at, sealState, down);
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 20, 0, false, false));
    }

    /**
     * An outpost's gate (rf234): a seal set into its room's floor a few blocks from the Heart, always open, its pillars
     * and crown round it where the room has air for them. The level's own floor under it is the one block it replaces.
     */
    static void gate(MinecraftServer server, Hold hold) {
        ServerLevel level = server.getLevel(hold.dim);
        if (level == null || (hold.gate != null && level.getBlockState(hold.gate).is(ModBlocks.BLIGHT_SEAL.get()))) return;
        com.jams.relicforge.core.blight.works.OutpostRoom.Grid g = Outposts.grid(level);
        BlockPos h = hold.heart;
        int[] d = com.jams.relicforge.core.blight.works.SealFrame.down(h.getX(), h.getY(), h.getZ(),
                (x, y, z, floor) -> floor ? g.solid(x, y, z) : g.air(x, y, z));
        hold.gate = new BlockPos(d[0], d[1], d[2]);
        int aspect = hold.aspect.ordinal();
        level.setBlock(hold.gate, ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                .setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.DOWN).setValue(BlightSealBlock.OPEN, true), 3);
        frame(level, hold.gate, aspect);
        of(server).setDirty();
    }

    /**
     * Where a player who logs in (or falls) on a pocket floor belongs: where they stood, or its entry if they fell;
     * null when they aren't on one.
     */
    public static Vec3 rescue(ServerPlayer p) {
        Vec3 crucible = Crucibles.rescue(p);
        if (crucible != null) return crucible;
        for (Hold hold : of(p.server).holds) {
            for (Floor f : hold.floors) {
                if ((f.index == 0 && !hold.pocketOnly()) || !f.built || !p.level().dimension().equals(f.dim)) continue;
                if (Math.abs(p.getX() - f.origin.getX()) > CELL / 2.0 || Math.abs(p.getZ() - f.origin.getZ()) > CELL / 2.0) continue;
                return p.getY() > f.origin.getY() - 24 ? p.position() : Vec3.atBottomCenterOf(f.origin.offset(2, 0, 0));
            }
        }
        return null;
    }

    /** For the debug command: crowns {@code mob} a Warden at {@code strain}, keeping to {@code home}. */
    public static void crownWarden(ServerLevel level, Mob mob, int strain, long hive, BlockPos home) {
        BlightForms.crownWarden(level, mob, strain, com.jams.relicforge.core.blight.Aspect.HOLLOW, hive, home);
    }

    /** For the debug command: the Hold under the nearest Hive (dug now if it hasn't), with its floors' state. */
    public static String describe(Hold hold) {
        StringBuilder sb = new StringBuilder("Hold of " + hold.floors.size() + " floors under " + hold.heart.toShortString() + ":");
        for (Floor f : hold.floors) {
            sb.append("\n  ").append(f.throne ? "Throne" : "floor " + (f.index + 1)).append(": ")
                    .append(f.built ? "grown" : building(f) ? "growing" : "not grown")
                    .append(f.knotCut ? ", Knot cut" : "")
                    .append(f.knot != null ? ", Knot at " + f.knot.toShortString() : "")
                    .append(f.dim != null && f.index > 0 ? " (pocket)" : "")
                    .append(f.throne && f.knotCut ? ", dethroned" : f.throne && f.sovereign != null ? ", Sovereign crowned" : f.throne && f.built ? ", waiting (step in)" : "");
        }
        if (hold.crucible >= 0) sb.append("\n  ascended: Crucible #").append(hold.crucible);
        if (hold.collapseAt >= 0) sb.append("\n  collapsing");
        return sb.toString();
    }

    /** For the debug command: cuts the Knot of the floor {@code p} is on (or the first uncut one). */
    public static boolean cutKnot(ServerPlayer p, Hold hold) {
        for (Floor f : hold.floors) {
            if (f.built && !f.knotCut && f.knot != null) {
                ServerLevel fl = p.server.getLevel(f.dim);
                if (fl == null) return false;
                fl.removeBlock(f.knot, false);
                if (!f.knotCut) knotCut(fl, f.knot); // the Knot was gone already
                return true;
            }
        }
        return false;
    }

    /** For the debug command: takes {@code p} to the entry of floor {@code index} (0-based), growing it if needed. */
    public static boolean visit(ServerPlayer p, Hold hold, int index) {
        if (index < 0 || index >= hold.floors.size()) return false;
        Floor f = hold.floors.get(index);
        if (!f.built || gone(p.serverLevel(), hold, f)) {
            if (!f.built) build(p.serverLevel(), hold, f, growStrain(hold, f, hold.floors.get(0).strain));
            p.displayClientMessage(Component.translatable("blight.relicforge.seal_growing"), true);
            return true;
        }
        Vec3 at = Vec3.atBottomCenterOf(f.origin.offset(2, 0, 0));
        if (f.dim.equals(p.level().dimension())) p.teleportTo(at.x, at.y, at.z);
        else DimensionTravel.send(p, f.dim, at, p.getYRot());
        return true;
    }
}
