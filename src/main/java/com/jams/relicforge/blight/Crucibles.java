package com.jams.relicforge.blight;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.blight.block.BlightLatticeBlock;
import com.jams.relicforge.blight.block.BlightSealBlock;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonLattice;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.entity.BlightHegemon;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Crucibles (part 3, section 7): a Hegemon's hall, grown in the pocket from {@link CruciblePlan}. Someone comes in and
 * its Hegemon rises; 60 s on, the entry seals; if everyone in it falls, it resets to full with the same genome. While
 * it fights, it builds lattice round itself ({@link HegemonLattice}: columns, ramps and bridges to its high cores, ribs
 * up the walls), every block logged so it can be taken down again, and never into a player's space, over the entry
 * or so as to cut off every way to its cores. It breaks its own lattice as it moves through it. Its conduits regrow
 * its plates and cages while they stand. Kept on the overworld's data.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Crucibles extends SavedData {
    private static final String NAME = RelicForge.MODID + "_blight_crucibles";
    /** Whether Hegemons appear on their own (game rule {@code relicforgeBlightHegemons}, on). */
    public static final net.minecraft.world.level.GameRules.Key<net.minecraft.world.level.GameRules.BooleanValue> NATURAL =
            net.minecraft.world.level.GameRules.register("relicforgeBlightHegemons", net.minecraft.world.level.GameRules.Category.MOBS,
                    net.minecraft.world.level.GameRules.BooleanValue.create(true));

    /** Where a Crucible came from (step 6): the debug command, an old Hold, a Convergence, or the Underbelly. */
    public enum Source { DEBUG, ASCENSION, CONVERGENCE, UNDERBELLY, ANNEX }
    /** The debug command's Crucibles: their own row of pocket cells, two below the Holds' (a Hold's own is one below its Throne). */
    static final int ROW_Z = Holds.POCKET_Z + Holds.CELL * 2;
    /** Blocks of hall placed a tick while one grows. */
    private static final int BUDGET = 6000;
    /** Slices of x a tick at most (a hall grown again over itself places little, but still looks at every block). */
    private static final int SLICES = 12;
    /** The most of a tick growing a hall may take (rf304), whatever its budget. */
    private static final long TICK_NANOS = 3_000_000L;
    /** Lattice blocks placed or taken down a tick, across every Hegemon (section 12). */
    public static final int LATTICE_BUDGET = 400;
    /** Lattice blocks a tick one piece extrudes (a set piece's go up faster), and comes down by. */
    private static final int EXTRUDE = 10, EXTRUDE_FAST = 60, UNBUILD = 16;
    /** Ticks into the fight before the entry seals (section 12). */
    public static final int SEAL_AFTER = 1200;
    /** Ticks with nobody left standing in it before it resets. */
    public static final int WIPE_AFTER = 100;
    /** Ticks between a conduit's regrowths (6 s). */
    public static final int CONDUIT_EVERY = 120;
    /** Ticks between the Hegemon's building (quicker in phase 3). */
    private static final int BUILD_EVERY = 240, BUILD_EVERY_LATE = 160;
    /** Ticks a block waits on a player in its way before it's given up. */
    private static final int HOLD_OFF = 200;

    /** A piece standing (or going up, or coming down). */
    static final class Standing {
        final HegemonLattice.Piece piece;
        final LongArrayList placed = new LongArrayList();
        int next;
        int waited;
        boolean fast, force, down, setPiece;
        /** When it comes down by itself (-1: with the phase, or when something else takes it). */
        long until = -1;
        /** Its lit heart, once it stands (rf263): break it and the piece comes down early. */
        BlockPos heart;
        /** A Foundry's Lancet is out. */
        boolean printed;
        LongArrayList order;

        Standing(HegemonLattice.Piece piece) {
            this.piece = piece;
        }

        boolean building() {
            return !down && next < piece.blocks().size();
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Kind", piece.kind().name());
            t.putIntArray("Top", piece.top());
            t.putLongArray("Placed", placed.toLongArray());
            t.putBoolean("SetPiece", setPiece);
            t.putLong("Until", until);
            if (heart != null) t.putLong("Heart", heart.asLong());
            t.putBoolean("Printed", printed);
            return t;
        }

        static Standing load(CompoundTag t) {
            HegemonLattice.Kind kind;
            try {
                kind = HegemonLattice.Kind.valueOf(t.getString("Kind"));
            } catch (IllegalArgumentException e) {
                kind = HegemonLattice.Kind.COLUMN;
            }
            int[] top = t.getIntArray("Top");
            Standing s = new Standing(new HegemonLattice.Piece(kind, List.of(), top.length == 3 ? top : new int[3]));
            for (long p : t.getLongArray("Placed")) s.placed.add(p);
            s.setPiece = t.getBoolean("SetPiece");
            s.until = t.contains("Until") ? t.getLong("Until") : -1;
            if (t.contains("Heart")) s.heart = BlockPos.of(t.getLong("Heart"));
            s.printed = t.getBoolean("Printed");
            s.next = s.piece.blocks().size(); // its plan isn't kept: what stands is all of it
            return s;
        }
    }

    public static final class Crucible {
        public final int id;
        final long seed;
        final int strain;
        final Locomotion loco;
        final Aspect aspect;
        final long hive;
        ResourceKey<Level> dim;
        BlockPos origin;
        /** Where its seal leads back to. */
        ResourceKey<Level> backDim;
        BlockPos back;
        boolean built, beaten, sealed;
        UUID hegemon;
        long fightStart = -1, emptySince = -1, nextBuild;
        int missing;
        boolean[] cut;
        Source source = Source.DEBUG;
        /** Where it is in the world, for the spawn rules (a Hold's Heart, a Spire's foot); null for none. */
        ResourceKey<Level> anchorDim;
        BlockPos anchor;
        /** Strain its Hives have fed it, added to its Hegemon when it rises (a Convergence's). */
        int fed;
        final List<Standing> pieces = new ArrayList<>();
        final LongOpenHashSet log = new LongOpenHashSet();
        /**
         * Which hall it was grown as: 1 before rf263, 2 with its undercroft, rooms, lenses and valves (an old one
         * standing idle is grown again).
         */
        int version = 1;
        /** Per conduit (rf263): when its next Mender comes (-1: none due), Menders killed, cut for good. */
        long[] mendAt;
        byte[] tries;
        boolean[] kept;
        /** The Menders out now, per conduit (not kept: one unloaded comes again). */
        UUID[] menders;
        /** Floor a Tessellate dropped (rf263), and when it closes again. */
        final LongArrayList holes = new LongArrayList();
        long holesBack = -1;
        private CruciblePlan.Plan plan;

        Crucible(int id, long seed, int strain, Locomotion loco, Aspect aspect, long hive) {
            this.id = id;
            this.seed = seed;
            this.strain = strain;
            this.loco = loco;
            this.aspect = aspect;
            this.hive = hive;
        }

        public CruciblePlan.Plan plan() {
            if (plan == null) plan = CruciblePlan.plan(strain, seed);
            return plan;
        }

        public BlockPos origin() {
            return origin;
        }

        /** The middle of its floor, where its Hegemon stands. */
        public BlockPos centre() {
            return origin.offset(plan().cx(), 0, plan().cz());
        }

        public boolean conduitLit(int k) {
            return cut == null || k >= cut.length || !cut[k];
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Id", id);
            t.putLong("Seed", seed);
            t.putInt("Strain", strain);
            if (loco != null) t.putString("Class", loco.name());
            t.putString("Aspect", aspect.id());
            t.putLong("Hive", hive);
            if (dim != null) t.putString("Dim", dim.location().toString());
            if (origin != null) t.putLong("Origin", origin.asLong());
            if (backDim != null) t.putString("BackDim", backDim.location().toString());
            if (back != null) t.putLong("Back", back.asLong());
            t.putBoolean("Built", built);
            t.putBoolean("Beaten", beaten);
            t.putBoolean("Sealed", sealed);
            if (hegemon != null) t.putUUID("Hegemon", hegemon);
            t.putLong("FightStart", fightStart);
            t.putString("Source", source.name());
            if (anchorDim != null) t.putString("AnchorDim", anchorDim.location().toString());
            if (anchor != null) t.putLong("Anchor", anchor.asLong());
            t.putInt("Fed", fed);
            if (cut != null) {
                byte[] b = new byte[cut.length];
                for (int i = 0; i < cut.length; i++) b[i] = (byte) (cut[i] ? 1 : 0);
                t.putByteArray("Cut", b);
            }
            ListTag l = new ListTag();
            for (Standing s : pieces) l.add(s.save());
            t.put("Pieces", l);
            t.putInt("Version", version);
            if (mendAt != null) t.putLongArray("MendAt", mendAt);
            if (tries != null) t.putByteArray("Tries", tries);
            if (kept != null) {
                byte[] b = new byte[kept.length];
                for (int i = 0; i < kept.length; i++) b[i] = (byte) (kept[i] ? 1 : 0);
                t.putByteArray("Kept", b);
            }
            if (!holes.isEmpty()) t.putLongArray("Holes", holes.toLongArray());
            t.putLong("HolesBack", holesBack);
            return t;
        }

        static Crucible load(CompoundTag t) {
            Locomotion loco = null;
            if (t.contains("Class")) {
                try {
                    loco = Locomotion.valueOf(t.getString("Class"));
                } catch (IllegalArgumentException ignored) {
                }
            }
            Crucible c = new Crucible(t.getInt("Id"), t.getLong("Seed"), t.getInt("Strain"), loco, Aspect.byId(t.getString("Aspect")), t.getLong("Hive"));
            if (t.contains("Dim")) c.dim = key(t.getString("Dim"));
            if (t.contains("Origin")) c.origin = BlockPos.of(t.getLong("Origin"));
            if (t.contains("BackDim")) c.backDim = key(t.getString("BackDim"));
            if (t.contains("Back")) c.back = BlockPos.of(t.getLong("Back"));
            c.built = t.getBoolean("Built");
            c.beaten = t.getBoolean("Beaten");
            c.sealed = t.getBoolean("Sealed");
            if (t.hasUUID("Hegemon")) c.hegemon = t.getUUID("Hegemon");
            c.fightStart = t.contains("FightStart") ? t.getLong("FightStart") : -1;
            try {
                if (t.contains("Source")) c.source = Source.valueOf(t.getString("Source"));
            } catch (IllegalArgumentException ignored) {
            }
            if (t.contains("AnchorDim")) c.anchorDim = key(t.getString("AnchorDim"));
            if (t.contains("Anchor")) c.anchor = BlockPos.of(t.getLong("Anchor"));
            c.fed = t.getInt("Fed");
            if (t.contains("Cut")) {
                byte[] b = t.getByteArray("Cut");
                c.cut = new boolean[b.length];
                for (int i = 0; i < b.length; i++) c.cut[i] = b[i] != 0;
            }
            for (Tag p : t.getList("Pieces", Tag.TAG_COMPOUND)) {
                Standing s = Standing.load((CompoundTag) p);
                c.pieces.add(s);
                c.log.addAll(s.placed);
            }
            c.version = t.contains("Version") ? t.getInt("Version") : 1;
            if (t.contains("MendAt")) c.mendAt = t.getLongArray("MendAt");
            if (t.contains("Tries")) c.tries = t.getByteArray("Tries");
            if (t.contains("Kept")) {
                byte[] b = t.getByteArray("Kept");
                c.kept = new boolean[b.length];
                for (int i = 0; i < b.length; i++) c.kept[i] = b[i] != 0;
            }
            for (long h : t.getLongArray("Holes")) c.holes.add(h);
            c.holesBack = t.contains("HolesBack") ? t.getLong("HolesBack") : -1;
            return c;
        }
    }

    private static ResourceKey<Level> key(String id) {
        return ResourceKey.create(Registries.DIMENSION, new ResourceLocation(id));
    }

    private final List<Crucible> crucibles = new ArrayList<>();
    private int nextId;
    /** Sovereigns dethroned in this world: none, and no Hegemon appears on its own. */
    private int dethrones;

    public static Crucibles of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Crucibles::load, Crucibles::new, NAME);
    }

    private static Crucibles load(CompoundTag t) {
        Crucibles cs = new Crucibles();
        for (Tag c : t.getList("Crucibles", Tag.TAG_COMPOUND)) cs.crucibles.add(Crucible.load((CompoundTag) c));
        cs.nextId = t.getInt("NextId");
        cs.dethrones = t.getInt("Dethrones");
        return cs;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        ListTag l = new ListTag();
        for (Crucible c : crucibles) l.add(c.save());
        t.put("Crucibles", l);
        t.putInt("NextId", nextId);
        t.putInt("Dethrones", dethrones);
        return t;
    }

    public List<Crucible> all() {
        return List.copyOf(crucibles);
    }

    /** A Sovereign was dethroned: the world has seen one now. */
    public static void dethroned(MinecraftServer server) {
        Crucibles cs = of(server);
        cs.dethrones++;
        cs.setDirty();
    }

    /**
     * Whether a Hegemon may appear on its own at {@code at} in {@code level} (section 9): the game rule on, not on
     * Peaceful, a Sovereign dethroned somewhere in the world already, far enough from world spawn (in the overworld)
     * and from every live Hegemon in that dimension.
     */
    public static boolean allowed(ServerLevel level, BlockPos at) {
        Crucibles cs = of(level.getServer());
        double fromSpawn = Double.POSITIVE_INFINITY;
        if (level.dimension().equals(Level.OVERWORLD)) {
            BlockPos sp = level.getSharedSpawnPos();
            fromSpawn = Math.hypot(at.getX() - sp.getX(), at.getZ() - sp.getZ());
        }
        double nearest = Double.POSITIVE_INFINITY;
        for (Crucible c : cs.crucibles) {
            if (c.beaten || c.anchor == null || !level.dimension().equals(c.anchorDim)) continue;
            nearest = Math.min(nearest, Math.hypot(at.getX() - c.anchor.getX(), at.getZ() - c.anchor.getZ()));
        }
        return com.jams.relicforge.core.blight.hegemon.HegemonSpawn.allowed(level.getGameRules().getBoolean(NATURAL),
                level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL, cs.dethrones > 0, fromSpawn, nearest);
    }

    /**
     * A Crucible appears (step 6): at {@code origin} in the pocket, its Hegemon from {@code seed} at {@code strain}
     * in {@code aspect}, any class; its seal back leads to {@code back} in {@code backDim}. It grows a slice a tick.
     */
    public static Crucible spawn(MinecraftServer server, Source source, long seed, int strain, Aspect aspect, long hive,
                                 BlockPos origin, ResourceKey<Level> anchorDim, BlockPos anchor, ResourceKey<Level> backDim, BlockPos back) {
        ServerLevel pocket = server.getLevel(ModDimensions.POCKET);
        if (pocket == null) return null;
        Crucibles cs = of(server);
        Crucible c = new Crucible(cs.nextId++, seed, Math.max(Hegemon.MIN_STRAIN, strain), null, aspect, hive);
        c.source = source;
        c.version = 2;
        c.dim = pocket.dimension();
        c.origin = origin != null ? origin : new BlockPos(c.id * Holds.CELL + Holds.CELL / 2, Holds.POCKET_Y, ROW_Z);
        c.anchorDim = anchorDim;
        c.anchor = anchor;
        c.backDim = backDim;
        c.back = back;
        cs.crucibles.add(c);
        cs.setDirty();
        JOBS.add(new Job(pocket, c));
        return c;
    }

    /**
     * The Underbelly's hook (step 6; built as the Annex's, part 5 step 6, {@link Underbelly}): its every 10th floor
     * ({@link com.jams.relicforge.core.blight.hegemon.HegemonSpawn#underbellyCrucible}) calls this for its Crucible,
     * at {@code origin} in the pocket, its Hegemon taking the aspect of the floors above ({@code above}, nearest
     * first); its seal back leads to {@code back}.
     */
    public static Crucible underbelly(MinecraftServer server, long seed, int strain, List<Aspect> above, BlockPos origin,
                                      ResourceKey<Level> backDim, BlockPos back) {
        return underbelly(server, seed, strain, above, origin, backDim, back, 0);
    }

    /** As above, its creatures answering to {@code hive} (an Annex Underbelly stretch's, step 6). */
    public static Crucible underbelly(MinecraftServer server, long seed, int strain, List<Aspect> above, BlockPos origin,
                                      ResourceKey<Level> backDim, BlockPos back, long hive) {
        return spawn(server, Source.UNDERBELLY, seed, strain, com.jams.relicforge.core.blight.hegemon.HegemonSpawn.underbellyAspect(above),
                hive, origin, null, null, backDim, back);
    }

    /** Where Crucible {@code id}'s seal back now leads (its way in has gone or moved). */
    public static void retarget(MinecraftServer server, int id, ResourceKey<Level> dim, BlockPos back) {
        Crucible c = of(server).byId(id);
        if (c == null) return;
        c.backDim = dim;
        c.back = back;
        of(server).setDirty();
    }

    /**
     * Its way in is gone (its Hold fell with its Hive): an unwoken, empty one goes with it; one being fought (or
     * beaten, or with someone in it) stays, its seal leading up to {@code back}.
     */
    public static void abandon(MinecraftServer server, int id, ResourceKey<Level> dim, BlockPos back) {
        Crucibles cs = of(server);
        Crucible c = cs.byId(id);
        if (c == null) return;
        ServerLevel level = c.dim == null ? null : server.getLevel(c.dim);
        boolean anyone = c.built && level != null && !inside(level, c).isEmpty();
        if (c.hegemon == null && !c.beaten && !anyone) {
            cs.crucibles.remove(c);
            JOBS.removeIf(j -> j.c == c);
        } else {
            c.backDim = dim;
            c.back = back;
            c.source = Source.DEBUG; // nothing left above it to bring down
        }
        cs.setDirty();
    }

    /** A Convergence's Hives feed its Crucible: {@code strain} more for its Hegemon, up to the most. */
    public static void feed(MinecraftServer server, int id, int strain) {
        Crucible c = of(server).byId(id);
        if (c == null || c.hegemon != null || c.beaten) return;
        int was = c.fed;
        c.fed = Math.min(com.jams.relicforge.core.blight.hegemon.HegemonSpawn.FED_MOST, c.fed + strain);
        if (c.fed != was) of(server).setDirty();
    }

    public boolean built(int id) {
        Crucible c = byId(id);
        return c != null && c.built;
    }

    public Crucible byId(int id) {
        for (Crucible c : crucibles) if (c.id == id) return c;
        return null;
    }

    // --- growing one --------------------------------------------------------------------------------------------

    /** A hall growing: a column of x at a time, then its fittings. */
    private static final class Job {
        final ServerLevel level;
        final Crucible c;
        int x;
        final List<ServerPlayer> waiting = new ArrayList<>();

        Job(ServerLevel level, Crucible c) {
            this.level = level;
            this.c = c;
            // From the far wall of its rooms (rf263), west of the entry.
            this.x = Math.min(c.plan().cx() - c.plan().radius() - CruciblePlan.WALL - 1, CruciblePlan.ROOM_X0 - 3);
        }
    }

    private static final List<Job> JOBS = new ArrayList<>();

    /**
     * For the debug command: a new Crucible at {@code strain} (its Hegemon from {@code seed}, of class {@code loco} or
     * any), grown in its own pocket cell; {@code p} is taken to its entry once it has grown, and its seal leads back to
     * where they stand.
     */
    public static Crucible create(ServerPlayer p, long seed, int strain, Locomotion loco) {
        ServerLevel pocket = p.server.getLevel(ModDimensions.POCKET);
        if (pocket == null) return null;
        Crucibles cs = of(p.server);
        Aspect aspect = Aspect.of(p.level().dimension().location().toString(), p.getY(), p.isInWater());
        Hives.Hive h = p.level() instanceof ServerLevel sl ? Hives.of(sl).nearest(p.blockPosition()) : null;
        Crucible c = new Crucible(cs.nextId++, seed, Math.max(Hegemon.MIN_STRAIN, strain), loco, aspect, h != null ? h.id : 0);
        c.version = 2;
        c.dim = pocket.dimension();
        c.origin = new BlockPos(c.id * Holds.CELL + Holds.CELL / 2, Holds.POCKET_Y, ROW_Z);
        c.backDim = p.level().dimension();
        c.back = p.blockPosition();
        cs.crucibles.add(c);
        cs.setDirty();
        Job j = new Job(pocket, c);
        j.waiting.add(p);
        JOBS.add(j);
        return c;
    }

    /** Grows a slice of the hall a tick; once it's all there, its seal and conduits, and whoever waits goes in. */
    private static void grow(Job j) {
        CruciblePlan.Plan plan = j.c.plan();
        int aspect = j.c.aspect.ordinal();
        BlockState comb = ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState lattice = ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState half = lattice.setValue(BlightLatticeBlock.HALF, true);
        BlockState lens = ModBlocks.BLIGHT_LENS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState membrane = ModBlocks.BLIGHT_MEMBRANE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos o = j.c.origin;
        int r = Math.max(plan.radius() + CruciblePlan.WALL + 1, CruciblePlan.ROOM_Z + 3);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int placed = 0, slices = 0;
        relighting = true; // growing over an old hall's conduits isn't a cut
        try {
            // rf304: as hard as the server can bear (BlightLoad), and never more than a few milliseconds of a tick.
            int budget = BlightLoad.scaled(BUDGET), most = Math.max(1, BlightLoad.scaled(SLICES));
            long deadline = System.nanoTime() + TICK_NANOS;
            while (placed < budget && slices++ < most && j.x <= plan.cx() + r && (slices == 1 || System.nanoTime() < deadline)) {
                for (int z = plan.cz() - r; z <= plan.cz() + r; z++) {
                    for (int y = -CruciblePlan.UNDER; y < Math.max(plan.height(), CruciblePlan.GALLERY_TOP + 1) + CruciblePlan.WALL + 1; y++) {
                        CruciblePlan.Block b = plan.block(j.x, y, z);
                        if (b == CruciblePlan.Block.NONE) continue;
                        BlockState s = switch (b) {
                            case SHELL -> BlightBlocks.finish(plan.finish(j.x, y, z), aspect);
                            case COMB -> comb;
                            case LATTICE -> lattice;
                            case HALF -> half;
                            case LENS -> lens;
                            case MEMBRANE -> membrane;
                            default -> air;
                        };
                        at.set(o.getX() + j.x, o.getY() + y, o.getZ() + z);
                        if (j.level.getBlockState(at) == s) continue;
                        j.level.setBlock(at, s, 2);
                        placed++;
                    }
                }
                j.x++;
            }
        } finally {
            relighting = false;
        }
        if (j.x <= plan.cx() + r) return;
        furnish(j.level, j.c);
        j.c.built = true;
        of(j.level.getServer()).setDirty();
        for (ServerPlayer p : j.waiting) if (p.isAlive() && !p.hasDisconnected()) enter(p, j.c);
    }

    /** What the hall's block at (x, y, z) from its origin is, as grown (null where it has none). */
    static BlockState grown(Crucible c, int x, int y, int z) {
        CruciblePlan.Plan plan = c.plan();
        int aspect = c.aspect.ordinal();
        return switch (plan.block(x, y, z)) {
            case NONE -> null;
            case SHELL -> BlightBlocks.finish(plan.finish(x, y, z), aspect);
            case COMB -> ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case LATTICE -> ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case HALF -> ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect).setValue(BlightLatticeBlock.HALF, true);
            case LENS -> ModBlocks.BLIGHT_LENS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case MEMBRANE -> ModBlocks.BLIGHT_MEMBRANE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case AIR -> Blocks.AIR.defaultBlockState();
        };
    }

    /** Its fittings: the seal back out at the entry, its conduits lit. */
    private static void furnish(ServerLevel level, Crucible c) {
        int aspect = c.aspect.ordinal();
        level.setBlock(c.origin.below(), ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                .setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.UP).setValue(BlightSealBlock.OPEN, true), 3);
        c.cut = new boolean[c.plan().conduits().size()];
        if (c.version >= 2) stair(level, c);
        relight(level, c);
    }

    /** The stair from the antechamber up to the gallery (rf263), as a Hold's. */
    private static void stair(ServerLevel level, Crucible c) {
        int aspect = c.aspect.ordinal();
        BlockState stairs = ModBlocks.BLIGHT_CHITIN_STAIRS.get().defaultBlockState();
        for (com.jams.relicforge.core.blight.works.HoldStair.Cell s : com.jams.relicforge.core.blight.works.HoldStair.cells(CruciblePlan.GALLERY_Y - 1, 0)) {
            BlockPos q = c.origin.offset(CruciblePlan.STAIR_X + s.dx(), s.y(), CruciblePlan.STAIR_Z + s.dz());
            BlockState b = switch (s.kind()) {
                case PILLAR -> HiveWorks.block(com.jams.relicforge.core.blight.works.Part.PILLAR, aspect);
                case GLYPH -> HiveWorks.block(com.jams.relicforge.core.blight.works.Part.GLYPH, aspect);
                case STEP -> stairs.setValue(net.minecraft.world.level.block.StairBlock.FACING, net.minecraft.core.Direction.fromDelta(s.fx(), 0, s.fz()));
                case LANDING -> ModBlocks.BLIGHT_CHITIN_SLAB.get().defaultBlockState();
            };
            level.setBlock(q, b, 2 | 16); // known shape: the steps stay straight (rf330)
        }
    }

    /** Set while it relights its own conduits, so swapping a valve in isn't taken for a cut. */
    static boolean relighting;

    /** Every conduit lit again (and any missing block of one put back), its valve a Knot (rf263). */
    private static void relight(ServerLevel level, Crucible c) {
        for (int k = 0; k < c.plan().conduits().size(); k++) relight(level, c, k);
        int n = c.plan().conduits().size();
        c.mendAt = new long[n];
        java.util.Arrays.fill(c.mendAt, -1);
        c.tries = new byte[n];
        c.kept = new boolean[n];
        CrucibleWorks.menders(level, c, true);
    }

    /** Conduit {@code k} lit again. */
    static void relight(ServerLevel level, Crucible c, int k) {
        BlockState lit = ModBlocks.BLIGHT_CONDUIT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, c.aspect.ordinal());
        BlockState knot = ModBlocks.BLIGHT_KNOT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, c.aspect.ordinal());
        CruciblePlan.Conduit con = c.plan().conduits().get(k);
        int[] valve = c.version >= 2 ? con.valve() : null;
        relighting = true;
        try {
            for (int[] cell : con.cells()) level.setBlock(c.origin.offset(cell[0], 0, cell[1]), cell == valve ? knot : lit, 2);
        } finally {
            relighting = false;
        }
        if (c.cut != null && k < c.cut.length) c.cut[k] = false;
        if (c.mendAt != null && k < c.mendAt.length) c.mendAt[k] = -1;
    }

    /** Takes {@code p} in at the entry. */
    public static void enter(ServerPlayer p, Crucible c) {
        ServerLevel level = p.server.getLevel(c.dim);
        if (level == null) return;
        Vec3 at = Vec3.atBottomCenterOf(c.origin.offset(2, 0, 0));
        if (p.level().dimension().equals(c.dim)) p.teleportTo(at.x, at.y, at.z);
        else DimensionTravel.send(p, c.dim, at, -90);
        p.displayClientMessage(Component.translatable("blight.relicforge.crucible"), true);
    }

    /** A player crouched on an open seal: if it's a Crucible's, out they go to where it leads. */
    static boolean leave(ServerPlayer p, BlockPos seal) {
        for (Crucible c : of(p.server).crucibles) {
            if (!c.built || !p.level().dimension().equals(c.dim) || !seal.equals(c.origin.below())) continue;
            if (c.sealed) return false;
            ResourceKey<Level> dim = c.backDim != null ? c.backDim : Level.OVERWORLD;
            BlockPos back = c.back != null ? c.back : p.server.overworld().getSharedSpawnPos();
            p.level().playSound(null, p.blockPosition(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1f, 0.6f);
            DimensionTravel.send(p, dim, Vec3.atBottomCenterOf(back), p.getYRot());
            return true;
        }
        return false;
    }

    /** Where a player who logs in (or falls) in a Crucible belongs: where they stood, or its entry if they fell. */
    static Vec3 rescue(ServerPlayer p) {
        for (Crucible c : of(p.server).crucibles) {
            if (!c.built || !p.level().dimension().equals(c.dim)) continue;
            if (Math.abs(p.getX() - c.origin.getX() - c.plan().cx()) > Holds.CELL / 2.0 || Math.abs(p.getZ() - c.origin.getZ()) > Holds.CELL / 2.0) continue;
            return p.getY() > c.origin.getY() - 24 ? p.position() : Vec3.atBottomCenterOf(c.origin.offset(2, 0, 0));
        }
        return null;
    }

    /** For the debug command: what's in them. */
    public static String describe(MinecraftServer server) {
        StringBuilder sb = new StringBuilder();
        for (Crucible c : of(server).crucibles) {
            sb.append("\n  #").append(c.id).append(": strain ").append(c.strain).append(", seed ").append(c.seed)
                    .append(c.loco != null ? ", " + c.loco.name().toLowerCase(java.util.Locale.ROOT) : "")
                    .append(c.source != Source.DEBUG ? ", " + c.source.name().toLowerCase(java.util.Locale.ROOT) : "")
                    .append(c.fed > 0 ? ", fed " + c.fed : "")
                    .append(c.built ? "" : ", growing").append(c.beaten ? ", beaten" : c.hegemon != null ? ", fighting" : "")
                    .append(c.sealed ? ", sealed" : "").append(", ").append(c.pieces.size()).append(" pieces");
        }
        String conv = Convergences.describe(server);
        return (sb.isEmpty() ? "No Crucibles" : "Crucibles:" + sb) + (conv.isEmpty() ? "" : "\n" + conv);
    }

    /** For the debug command: back into Crucible {@code id} (a beaten one wakes again). */
    public static boolean visit(ServerPlayer p, int id) {
        Crucible c = of(p.server).byId(id);
        if (c == null || !c.built) return false;
        if (c.beaten) {
            c.beaten = false;
            ServerLevel level = p.server.getLevel(c.dim);
            if (level != null) relight(level, c);
        }
        enter(p, c);
        return true;
    }

    // --- the fight ------------------------------------------------------------------------------------------------

    /** Whether {@code e} stands in Crucible {@code id} (in the pocket dimension). */
    public static boolean holds(MinecraftServer server, int id, Entity e) {
        Crucible c = of(server).byId(id);
        return c != null && e.level().dimension().equals(com.jams.relicforge.dimension.ModDimensions.POCKET) && in(c, e);
    }

    static boolean in(Crucible c, Entity e) {
        CruciblePlan.Plan plan = c.plan();
        double x = e.getX() - c.origin.getX(), z = e.getZ() - c.origin.getZ(), y = e.getY() - c.origin.getY();
        return plan.hexDistance(x, z) <= plan.radius() + 1 && y > -CruciblePlan.UNDER - 1 && y < plan.height() + 4; // the undercroft too (rf263)
    }

    static List<ServerPlayer> inside(ServerLevel level, Crucible c) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.isAlive() && in(c, p)) out.add(p);
        return out;
    }

    private static void fight(ServerLevel level, Crucible c, long now) {
        List<ServerPlayer> inside = inside(level, c);
        if (c.hegemon == null) {
            if (c.beaten) return;
            // Crouched at the threshold, unseen, a player may watch what it will be (a Ledger Witness, rf228).
            com.jams.relicforge.core.blight.hegemon.HegemonGenome seen = null;
            for (ServerPlayer p : inside) {
                if (p.isShiftKeyDown() && p.position().distanceTo(Vec3.atBottomCenterOf(c.origin)) <= 6) {
                    if (seen == null) seen = HegemonGen.generate(c.seed, c.strain + c.fed, c.aspect, c.loco);
                    Ledger.watch(level, c, p, seen);
                } else {
                    Ledger.unwatch(p);
                }
            }
            // Or from the gallery behind its glass (rf263), crouched or not.
            for (ServerPlayer p : CrucibleWorks.gallery(level, c)) {
                if (seen == null) seen = HegemonGen.generate(c.seed, c.strain + c.fed, c.aspect, c.loco);
                Ledger.watch(level, c, p, seen);
            }
            // It rises once someone has come in past the threshold.
            for (ServerPlayer p : inside) {
                if (p.position().distanceTo(Vec3.atBottomCenterOf(c.origin)) > 6) {
                    rise(level, c, now);
                    break;
                }
            }
            return;
        }
        Entity e = level.getEntity(c.hegemon);
        if (e == null || !e.isAlive()) {
            // Gone without dying (a command, unloaded with nobody here): it resets.
            if (++c.missing >= 60) wipe(level, c);
            return;
        }
        c.missing = 0;
        if (!c.sealed && c.fightStart >= 0 && now - c.fightStart >= SEAL_AFTER) seal(level, c, true);
        if (inside.isEmpty()) {
            if (c.emptySince < 0) c.emptySince = now;
            else if (now - c.emptySince >= WIPE_AFTER) wipe(level, c);
        } else {
            c.emptySince = -1;
        }
    }

    /** Its Hegemon rises in the middle, facing the entry. */
    private static void rise(ServerLevel level, Crucible c, long now) {
        HegemonGenome g = HegemonGen.generate(c.seed, c.strain + c.fed, c.aspect, c.loco);
        BlightHegemon h = ModEntities.BLIGHT_HEGEMON.get().create(level);
        if (h == null) return;
        BlockPos centre = c.centre();
        h.moveTo(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5, 90, 0);
        h.setup(g, c.hive, centre, (int) (c.plan().radius() * 0.86) - 4); // inside the hexagon's flat sides
        h.setCrucible(c.id);
        if (!level.addFreshEntity(h)) return;
        c.hegemon = h.getUUID();
        c.fightStart = now;
        c.emptySince = -1;
        c.nextBuild = now + 100;
        c.missing = 0;
        of(level.getServer()).setDirty();
        level.playSound(null, centre, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 5f, 0.4f);
        Component msg = Component.translatable("blight.relicforge.hegemon_rises", h.getDisplayName());
        for (ServerPlayer p : inside(level, c)) p.displayClientMessage(msg, true);
    }

    /** Its entry seals (or opens again). */
    private static void seal(ServerLevel level, Crucible c, boolean shut) {
        c.sealed = shut;
        of(level.getServer()).setDirty();
        BlockPos s = c.origin.below();
        BlockState st = level.getBlockState(s);
        if (st.is(ModBlocks.BLIGHT_SEAL.get())) level.setBlock(s, st.setValue(BlightSealBlock.OPEN, !shut), 3);
        level.playSound(null, s, shut ? SoundEvents.SCULK_CATALYST_BLOOM : SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.BLOCKS, 2f, 0.5f);
        if (shut) {
            Component msg = Component.translatable("blight.relicforge.crucible_sealed");
            for (ServerPlayer p : inside(level, c)) p.displayClientMessage(msg, true);
        }
    }

    /** Everyone fell (or it went missing): it resets to full, the same genome, its lattice gone, its conduits lit. */
    private static void wipe(ServerLevel level, Crucible c) {
        Entity e = c.hegemon == null ? null : level.getEntity(c.hegemon);
        if (e != null) e.discard();
        clearLattice(level, c);
        CrucibleWorks.wiped(level, c);
        relight(level, c);
        if (c.sealed) seal(level, c, false);
        c.hegemon = null;
        c.fightStart = -1;
        c.emptySince = -1;
        c.missing = 0;
        of(level.getServer()).setDirty();
    }

    /** Its Hegemon is dead: its lattice comes down, the entry opens, it stays beaten. */
    public static void won(ServerLevel level, BlightHegemon h) {
        Crucible c = of(level.getServer()).byId(h.crucible());
        if (c == null || !h.getUUID().equals(c.hegemon)) return;
        Ledger.unmade(level, c, h);
        HegemonRewards.paid(level, c, h);
        // Transcendent (4A): a fresh deed for everyone in the hall, of the Annex under an empty Throne (with a Throne
        // Sliver each), else of the Hive.
        List<ServerPlayer> fought = inside(level, c);
        boolean throne = c.source == Source.UNDERBELLY;
        com.jams.relicforge.transcend.Deeds.present(fought, throne ? com.jams.relicforge.core.rank.EmpyreanArray.House.ANNEX
                : com.jams.relicforge.core.rank.EmpyreanArray.House.HIVE);
        if (throne) {
            for (ServerPlayer p : fought) com.jams.relicforge.party.CrewLoot.dropFor(p, h,
                    new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.THRONE_SLIVER.get()));
        }
        // rf418: a Hegemon unmade in the Annex counts toward the Archivist finale's gate.
        if (level.dimension() == com.jams.relicforge.blight.annex.Breaches.ANNEX)
            com.jams.relicforge.archivist.ArchivistState.annexHegemonUnmade(level.getServer());
        c.beaten = true;
        c.hegemon = null;
        c.fightStart = -1;
        for (Standing s : c.pieces) s.down = true;
        CrucibleWorks.won(level, c);
        if (c.sealed) seal(level, c, false);
        of(level.getServer()).setDirty();
        // What it came from goes with it.
        switch (c.source) {
            case ASCENSION -> Holds.unmade(level.getServer(), c.hive, c.id);
            case CONVERGENCE -> Convergences.unmade(level.getServer(), c.id);
            case ANNEX -> com.jams.relicforge.blight.annex.AnnexSites.crucibleWon(level.getServer(), c.id);
            case UNDERBELLY -> Underbelly.crucibleWon(level.getServer(), c.id);
            default -> {}
        }
    }

    /** Every logged lattice block gone at once. */
    private static void clearLattice(ServerLevel level, Crucible c) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (long p : c.log) {
            at.set(p);
            if (level.getBlockState(at).is(ModBlocks.BLIGHT_LATTICE.get())) level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
        }
        for (Standing s : c.pieces) if (s.heart != null) CrucibleWorks.unheart(level, c, s);
        c.log.clear();
        c.pieces.clear();
    }

    // --- what the Hegemon does in it ------------------------------------------------------------------------------

    /** The Crucible {@code h} fights in, or null. */
    public static Crucible of(ServerLevel level, BlightHegemon h) {
        if (h.crucible() < 0) return null;
        Crucible c = of(level.getServer()).byId(h.crucible());
        return c != null && h.getUUID().equals(c.hegemon) ? c : null;
    }

    /**
     * Its Hegemon's turn in it, each tick: it breaks the lattice its body moves through, its conduits regrow it, and
     * now and then it builds. A Hegemon whose Crucible has reset without it (it was unloaded) is gone.
     */
    public static void tend(ServerLevel level, BlightHegemon h, long now) {
        if (h.crucible() < 0) return;
        Crucible c = of(level.getServer()).byId(h.crucible());
        if (c == null || !h.getUUID().equals(c.hegemon)) {
            h.discard();
            return;
        }
        if (now % 2 == 0 && !c.log.isEmpty() && !h.rewriting()) breakThrough(level, c, h.partBoxes());
        if (now % CONDUIT_EVERY == 0) feed(level, c, h);
        if (now % 10 == 0) flow(level, c, h);
        CrucibleWorks.tick(level, c, h, now);
        for (Standing s : c.pieces) {
            if (!s.down && s.until >= 0 && now >= s.until) start(s, c);
        }
        if (now < c.nextBuild || h.rewriting()) return;
        boolean busy = false;
        for (Standing s : c.pieces) busy |= s.building() || s.down;
        if (busy) return;
        c.nextBuild = now + (h.phase() >= 3 ? BUILD_EVERY_LATE : BUILD_EVERY);
        build(level, c, h, now);
    }

    /** It plans its next pieces, keeps the rules, and starts them going up (taking its oldest down past the cap). */
    private static void build(ServerLevel level, Crucible c, BlightHegemon h, long now) {
        CruciblePlan.Plan plan = c.plan();
        BlockPos o = c.origin;
        List<V3> cores = new ArrayList<>();
        HegemonGenome g = h.genome();
        boolean[] alive = h.alive();
        for (int i = 0; i < g.parts().size(); i++) {
            HegemonPart p = g.parts().get(i);
            if (alive[i] && p.kind() == HegemonPart.Kind.CORE && !p.has(HegemonPart.BUDDED)) {
                Vec3 w = h.partPoint(i, 0);
                cores.add(new V3(w.x - o.getX(), w.y - o.getY(), w.z - o.getZ()));
            }
        }
        V3 body = new V3(h.getX() - o.getX(), 0, h.getZ() - o.getZ());
        List<HegemonLattice.Piece> standing = new ArrayList<>();
        for (Standing s : c.pieces) if (!s.down) standing.add(s.piece);
        SeededRandom rng = new SeededRandom(Seeds.combine(c.seed, now));
        boolean beam = false;
        for (com.jams.relicforge.core.blight.hegemon.HegemonMoves.Option op : com.jams.relicforge.core.blight.hegemon.HegemonMoves.options(g, alive)) {
            beam |= op.move() == com.jams.relicforge.core.blight.hegemon.HegemonMoves.Move.BEAM;
        }
        // Every piece has a job now (rf263, Jams's answer 66C), and some are built in answer to where you stand.
        List<HegemonLattice.Piece> next = com.jams.relicforge.core.blight.hegemon.CrucibleJobs.next(plan, rng, cores, body,
                Hegemon.span(c.strain) * 0.45, standing, CrucibleWorks.players(level, c, h), beam, h.phase());
        if (next.isEmpty()) return;
        // Never every way to its cores shut.
        Set<Long> blocked = new HashSet<>();
        for (Standing s : c.pieces) {
            if (s.down) continue;
            for (long p : s.placed) {
                BlockPos b = BlockPos.of(p);
                if (b.getY() - o.getY() == 1 || b.getY() - o.getY() == 0) blocked.add(HegemonLattice.cell(b.getX() - o.getX(), b.getZ() - o.getZ()));
            }
        }
        for (HegemonLattice.Piece p : next) for (int[] b : p.blocks()) if (HegemonLattice.blocksFloor(b)) blocked.add(HegemonLattice.cell(b[0], b[2]));
        if (!HegemonLattice.routes(plan, blocked, HegemonLattice.around((int) Math.round(body.x()), (int) Math.round(body.z()), 5))) return;
        for (HegemonLattice.Piece p : next) {
            Standing s = new Standing(p);
            int life = com.jams.relicforge.core.blight.hegemon.CrucibleJobs.life(p.kind());
            if (life > 0) s.until = now + life + p.blocks().size() / EXTRUDE * 2L; // its time starts once it stands
            if (p.kind() == HegemonLattice.Kind.WALL || p.kind() == HegemonLattice.Kind.COVER) s.fast = true; // an answer comes quickly
            c.pieces.add(s);
        }
        int up = 0;
        for (Standing s : c.pieces) if (!s.down) up++;
        for (Standing s : c.pieces) {
            if (up <= HegemonLattice.MAX_STANDING) break;
            if (s.down || s.setPiece) continue;
            start(s, c);
            up--;
        }
        level.playSound(null, h.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 3f, 0.4f);
        of(level.getServer()).setDirty();
    }

    /**
     * Raises a set piece's lattice now (quickly). {@code force}: it doesn't wait for players in its way (a Blueprint's
     * lines strike whoever is still in them instead). {@code until}: when it comes down by itself (-1: with the phase).
     */
    public static void raise(ServerLevel level, BlightHegemon h, HegemonLattice.Piece piece, boolean force, long until) {
        Crucible c = of(level, h);
        if (c == null || piece.blocks().isEmpty()) return;
        Standing s = new Standing(piece);
        s.fast = true;
        s.force = force;
        s.setPiece = true;
        s.until = until;
        c.pieces.add(s);
        of(level.getServer()).setDirty();
    }

    /** A new phase: the set pieces' lattice that stays for a phase comes down. */
    public static void phaseChanged(ServerLevel level, BlightHegemon h) {
        Crucible c = of(level, h);
        if (c == null) return;
        for (Standing s : c.pieces) if (s.setPiece && s.until < 0 && !s.down) start(s, c);
    }

    static void start(Standing s, Crucible c) {
        s.down = true;
        LongArrayList order = new LongArrayList(s.placed);
        order.sort((a, b) -> Integer.compare(BlockPos.getY(b), BlockPos.getY(a))); // top first
        s.order = order;
    }

    /** Where lattice is spun from toward {@code at}: its nearest standing Loom, else its nearest core. */
    private static Vec3 source(BlightHegemon h, Vec3 at) {
        HegemonGenome g = h.genome();
        if (g == null) return h.position();
        boolean[] alive = h.alive();
        Vec3 best = null, bestCore = null;
        double bd = Double.MAX_VALUE, bc = Double.MAX_VALUE;
        for (int i = 0; i < g.parts().size(); i++) {
            if (!alive[i]) continue;
            HegemonPart.Kind k = g.parts().get(i).kind();
            if (k != HegemonPart.Kind.LOOM && k != HegemonPart.Kind.CORE) continue;
            Vec3 w = h.partPoint(i, 0);
            double d = w.distanceToSqr(at);
            if (k == HegemonPart.Kind.LOOM && d < bd) {
                bd = d;
                best = w;
            }
            if (k == HegemonPart.Kind.CORE && d < bc) {
                bc = d;
                bestCore = w;
            }
        }
        return best != null ? best : bestCore != null ? bestCore : h.position();
    }

    private static DustParticleOptions dust(Aspect a, float size) {
        int c = a.colour;
        return new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), size);
    }

    /** Its lattice going up and coming down, within the budget shared by every Hegemon. */
    private static void work(MinecraftServer server) {
        int budget = LATTICE_BUDGET;
        Crucibles cs = of(server);
        boolean any = false;
        for (Crucible c : cs.crucibles) {
            if (c.pieces.isEmpty() || budget <= 0) continue;
            ServerLevel level = server.getLevel(c.dim);
            if (level == null) continue;
            BlightHegemon h = c.hegemon != null && level.getEntity(c.hegemon) instanceof BlightHegemon bh ? bh : null;
            for (var it = c.pieces.iterator(); it.hasNext() && budget > 0; ) {
                Standing s = it.next();
                any = true;
                if (s.down) {
                    if (s.heart != null) CrucibleWorks.unheart(level, c, s);
                    budget -= unbuild(level, c, s, Math.min(budget, UNBUILD));
                    if (s.order == null || s.order.isEmpty()) it.remove();
                } else if (s.building()) {
                    if (h == null) {
                        s.next = s.piece.blocks().size(); // nobody to build it
                        continue;
                    }
                    budget -= extrude(level, c, h, s, Math.min(budget, s.fast ? EXTRUDE_FAST : EXTRUDE));
                }
            }
        }
        if (any) cs.setDirty(); // its log must never be lost: lattice can't be broken by hand
    }

    private static int extrude(ServerLevel level, Crucible c, BlightHegemon h, Standing s, int most) {
        BlockState lattice = ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, c.aspect.ordinal());
        BlockPos o = c.origin;
        int done = 0;
        List<ServerPlayer> players = level.players();
        if (s.piece.blocks().isEmpty()) return 1;
        while (done < most && s.next < s.piece.blocks().size()) {
            int[] b = s.piece.blocks().get(s.next);
            BlockPos at = o.offset(b[0], b[1], b[2]);
            if (!level.getBlockState(at).isAir()) {
                s.next++; // something stands there already (never over the hall's own blocks)
                continue;
            }
            AABB box = new AABB(at).inflate(1);
            ServerPlayer inWay = null;
            for (ServerPlayer p : players) if (!p.isSpectator() && p.getBoundingBox().intersects(box)) inWay = p;
            if (inWay != null) {
                if (s.force) {
                    // A Blueprint fills in: whoever is still in its lines is struck, and the block isn't placed.
                    if (h != null && inWay.getBoundingBox().intersects(new AABB(at))) {
                        inWay.hurt(h.damageSources().mobAttack(h), (float) (com.jams.relicforge.core.blight.Sovereign.strikeDamage(c.strain) * 0.6));
                    }
                    s.next++;
                    continue;
                }
                // A player holds it off; it waits (and gives up on that block in the end).
                if (++s.waited > HOLD_OFF) {
                    s.waited = 0;
                    s.next++;
                }
                break;
            }
            level.setBlock(at, lattice.setValue(BlightLatticeBlock.HALF, b[3] == 1), 2);
            long key = at.asLong();
            s.placed.add(key);
            c.log.add(key);
            s.next++;
            s.waited = 0; // a hold-off is per block: short ones mustn't add up to a skipped block (rf262)
            done++;
            if (done % 3 == 1) thread(level, c, source(h, Vec3.atCenterOf(at)), Vec3.atCenterOf(at));
        }
        if (!s.building() && s.heart == null && s.piece.kind().hasHeart()) CrucibleWorks.heart(level, c, s);
        if (done > 0 && level.getGameTime() % 4 == 0) {
            int[] b = s.piece.blocks().get(Math.max(0, s.next - 1));
            level.playSound(null, o.offset(b[0], b[1], b[2]), SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.HOSTILE, 1.2f, 0.5f);
        }
        return Math.max(1, done);
    }

    /** A thread of light spun from {@code from} to the block going up at {@code to}. */
    private static void thread(ServerLevel level, Crucible c, Vec3 from, Vec3 to) {
        SceneFx.tint(level, c.aspect.colour, SceneVerb.TRAIL, SceneLook.CHITIN, from, to, 0.2f, 2); // was a line of dust
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, to, 0.45f, 1); // was END_ROD
    }

    private static int unbuild(ServerLevel level, Crucible c, Standing s, int most) {
        if (s.order == null) start(s, c);
        int done = 0;
        DustParticleOptions d = dust(c.aspect, 1.3f);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        while (done < most && !s.order.isEmpty()) {
            long p = s.order.removeLong(0);
            c.log.remove(p);
            at.set(p);
            if (!level.getBlockState(at).is(ModBlocks.BLIGHT_LATTICE.get())) continue;
            level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
            done++;
            // It comes apart along its seams, flakes rising.
            if (done % 2 == 0) {
                SceneFx.tint(level, c.aspect.colour, SceneVerb.BURST, SceneLook.CHITIN, new Vec3(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5), 0.45f, 1); // was d
                SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(at.getX() + 0.5, at.getY() + 0.7, at.getZ() + 0.5), 0.3f, 1); // was END_ROD
            }
        }
        if (done > 0 && level.getGameTime() % 5 == 0) level.playSound(null, at, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 1f, 0.5f);
        s.placed.clear();
        s.placed.addAll(s.order);
        return Math.max(1, done);
    }

    /** It breaks its own lattice where its body moves through it (never the walls, the floor or the seals: they aren't logged). */
    private static void breakThrough(ServerLevel level, Crucible c, List<AABB> boxes) {
        if (boxes.isEmpty()) return;
        AABB all = boxes.get(0);
        for (AABB b : boxes) all = all.minmax(b);
        List<Long> hit = new ArrayList<>();
        for (long p : c.log) {
            int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
            if (x + 1 < all.minX || x > all.maxX || y + 1 < all.minY || y > all.maxY || z + 1 < all.minZ || z > all.maxZ) continue;
            AABB blk = new AABB(x, y, z, x + 1, y + 1, z + 1);
            for (AABB b : boxes) {
                if (b.intersects(blk)) {
                    hit.add(p);
                    break;
                }
            }
        }
        if (hit.isEmpty()) return;
        DustParticleOptions d = dust(c.aspect, 1.4f);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (long p : hit) {
            c.log.remove(p);
            for (Standing s : c.pieces) {
                if (s.placed.rem(p) && s.order != null) s.order.rem(p);
            }
            at.set(p);
            if (!level.getBlockState(at).is(ModBlocks.BLIGHT_LATTICE.get())) continue;
            level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
            SceneFx.tint(level, c.aspect.colour, SceneVerb.BURST, SceneLook.CHITIN, new Vec3(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5), 0.525f, 1); // was d
        }
        level.playSound(null, at, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.5f, 0.5f);
    }

    // --- conduits ---------------------------------------------------------------------------------------------------

    /** Each lit conduit regrows a broken plate or cage bar on the core it feeds. */
    private static void feed(ServerLevel level, Crucible c, BlightHegemon h) {
        List<Integer> cores = h.coreParts();
        if (cores.isEmpty()) return;
        List<CruciblePlan.Conduit> conduits = c.plan().conduits();
        for (int k = 0; k < conduits.size(); k++) {
            if (!c.conduitLit(k)) continue;
            int core = cores.get(k % cores.size());
            int part = h.regrowPart(core);
            if (part < 0) continue;
            Vec3 at = h.partPoint(part, 0);
            int[] in = conduits.get(k).inner();
            thread(level, c, Vec3.atCenterOf(c.origin.offset(in[0], 0, in[1])), at);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 2f, 0.6f);
        }
    }

    /** Light running along the lit conduits toward it. */
    private static void flow(ServerLevel level, Crucible c, BlightHegemon h) {
        DustParticleOptions d = dust(c.aspect, 0.9f);
        long t = level.getGameTime() / 10;
        List<CruciblePlan.Conduit> conduits = c.plan().conduits();
        for (int k = 0; k < conduits.size(); k++) {
            if (!c.conduitLit(k)) continue;
            List<int[]> cells = conduits.get(k).cells();
            for (int i = (int) (t % 6); i < cells.size(); i += 6) {
                int[] cell = cells.get(i);
                SceneFx.tint(level, c.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(c.origin.getX() + cell[0] + 0.5, c.origin.getY() + 0.45, c.origin.getZ() + cell[1] + 0.5), 0.2f, 1); // was d
            }
        }
    }

    /** A conduit block was broken: its whole run goes dark. */
    public static void conduitCut(ServerLevel level, BlockPos pos) {
        if (relighting) return;
        Crucibles cs = of(level.getServer());
        for (Crucible c : cs.crucibles) {
            if (!c.built || !level.dimension().equals(c.dim)) continue;
            List<CruciblePlan.Conduit> conduits = c.plan().conduits();
            for (int k = 0; k < conduits.size(); k++) {
                for (int[] cell : conduits.get(k).cells()) {
                    if (!c.origin.offset(cell[0], 0, cell[1]).equals(pos)) continue;
                    if (!c.conduitLit(k)) return;
                    if (c.cut == null) c.cut = new boolean[conduits.size()];
                    c.cut[k] = true;
                    cs.setDirty();
                    for (int[] other : conduits.get(k).cells()) {
                        BlockPos at = c.origin.offset(other[0], 0, other[1]);
                        BlockState s = level.getBlockState(at);
                        if (s.is(ModBlocks.BLIGHT_CONDUIT.get())) level.setBlock(at, s.setValue(BlightConduitBlock.LIT, false), 2);
                    }
                    level.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 3f, 0.6f);
                    Component msg = Component.translatable("blight.relicforge.conduit_cut");
                    for (ServerPlayer p : inside(level, c)) p.displayClientMessage(msg, true);
                    CrucibleWorks.cut(level, c, k);
                    if (c.hegemon != null && level.getEntity(c.hegemon) instanceof BlightHegemon h) HegemonSetPieces.conduitCut(h);
                    return;
                }
            }
        }
    }

    // --- ticking ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server == null) return;
        if (!JOBS.isEmpty()) {
            Job j = JOBS.get(0);
            grow(j);
            if (j.c.built) JOBS.remove(0);
        }
        Crucibles cs = of(server);
        if (cs.crucibles.isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (Crucible c : List.copyOf(cs.crucibles)) {
            if (!c.built || c.dim == null) {
                if (!c.built && c.dim != null && JOBS.stream().noneMatch(j -> j.c == c)) {
                    ServerLevel level = server.getLevel(c.dim);
                    if (level != null) JOBS.add(new Job(level, c)); // the server stopped while it grew
                }
                continue;
            }
            ServerLevel level = server.getLevel(c.dim);
            if (level == null) continue;
            if (c.version < 2 && c.hegemon == null && now % 100 == 0 && inside(level, c).isEmpty() && level.isLoaded(c.origin)) {
                // A hall from before rf263, standing idle: grown again with its undercroft, rooms, lenses and valves.
                clearLattice(level, c);
                c.version = 2;
                c.built = false;
                cs.setDirty();
                JOBS.add(new Job(level, c));
                continue;
            }
            if (now % 5 == 0) fight(level, c, now);
        }
        work(server);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        JOBS.clear();
    }
}
