package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.core.blight.works.HiveLayout;
import com.jams.relicforge.core.blight.works.HiveRegrade;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.core.blight.works.Shape;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A Hive's Works in the world (rf208; part 4, the Works, step 2; project file blight/blight-works-design.md sections 3,
 * 4 and 7). Each Hive lays out its plan ({@link HivePlan}, seeded by its id) round its Heart: the Apex over the Heart,
 * then the Siphon, then the Foundry, each on a terrace cut level into the land, joined to the Apex by conduits on
 * struts. A builder sweeps each Work's blocks bottom up a few at a time, raising each as a truss scaffold first and
 * then making it what it is; it keeps sweeping after, so what you break grows back. A Work does its job while it
 * stands mostly whole: the Siphon feeds the Hive from the ground, the Foundry prints its creatures.
 *
 * <p>Nothing is logged block by block: the plan is pure, so a Work's blocks are worked out again whenever they are
 * needed (to build, to regrow, to come down with the Hive).
 */
public final class HiveWorks {
    private HiveWorks() {}

    /**
     * The Works' shapes' version: 1 the first (rf208), 2 with the defences (rf214: Ward pylons, thorn fields on the
     * apron and terraces, mortars and ports, tether posts), 3 with bodies in the Siphon's bore and the Foundry's frame
     * (rf219), 4 with footings down to the ground (rf275). A Work laid out with an older one is raised again by the
     * builder (its ground too), not left to its Menders.
     */
    static final int SHAPES = 4;

    /** Blocks the builder may set each sweep step (every 10 ticks), and cells it may look at per Work. */
    static final int PLACE = 12, LOOK = 400;

    /** One Work's progress, saved with its Hive. */
    public static final class Work {
        final HivePlan.Kind kind;
        /** Its terrace floor's height from the Heart (the Apex's is 0). */
        final int y;
        /** The Apex: the strain its shape was drawn at. */
        int shapeStrain;
        /** Whether it has stood whole once (the next Work waits on it), and the share of it standing at the last sweep. */
        boolean stood;
        float health;
        /** When it next does its job; the Foundry: ticks left on the creature it is printing, and what it is. */
        long jobAt;
        int printing;
        String printType = "";
        /** The shapes' version it was laid out with ({@link #SHAPES}); an older one is raised again by the builder. */
        int version = SHAPES;
        /** Whether its conduit was found cut at its last sweep (rf216): it starves (no job, its defences dark) until mended. */
        boolean cut;
        /** A cut seen in the sweep under way (not saved). */
        boolean cutSeen;
        /** Where the sweep is, and its tally (not saved: a fresh sweep starts after a reload). */
        int cursor, placed, right, solid;

        Work(HivePlan.Kind kind, int y) {
            this.kind = kind;
            this.y = y;
        }

        public HivePlan.Kind kind() {
            return kind;
        }

        public boolean stood() {
            return stood;
        }

        public float health() {
            return health;
        }

        /** Whether it is doing its job: it has stood, stands mostly whole now, and its conduit isn't cut (rf216). */
        public boolean ready() {
            return stood && health >= HivePlan.READY_HEALTH && !cut;
        }

        public boolean cut() {
            return cut;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Kind", kind.name());
            t.putInt("Y", y);
            t.putInt("ShapeStrain", shapeStrain);
            t.putBoolean("Stood", stood);
            t.putFloat("Health", health);
            t.putLong("JobAt", jobAt);
            t.putInt("Printing", printing);
            t.putString("PrintType", printType);
            t.putInt("Version", version);
            t.putBoolean("Cut", cut);
            return t;
        }

        static Work load(CompoundTag t) {
            HivePlan.Kind k;
            try {
                k = HivePlan.Kind.valueOf(t.getString("Kind"));
            } catch (IllegalArgumentException e) {
                return null;
            }
            Work w = new Work(k, t.getInt("Y"));
            w.shapeStrain = t.getInt("ShapeStrain");
            w.stood = t.getBoolean("Stood");
            w.health = t.getFloat("Health");
            w.jobAt = t.getLong("JobAt");
            w.printing = t.getInt("Printing");
            w.printType = t.getString("PrintType");
            w.version = t.getInt("Version");
            w.cut = t.getBoolean("Cut");
            return w;
        }
    }

    /** A cell of a Work, from the Heart. */
    record Cell(int x, int y, int z, Part part) {}

    private static final Map<Long, HivePlan.Plan> PLANS = new HashMap<>();
    private static final Map<String, List<Cell>> CELLS = new HashMap<>();

    public static HivePlan.Plan plan(Hives.Hive h) {
        return PLANS.computeIfAbsent(h.id, HivePlan::plan);
    }

    private static String key(Hives.Hive h, Work w) {
        return h.id + ":" + w.kind + ":" + w.y + ":" + (w.kind == HivePlan.Kind.APEX ? HivePlan.apexStage(w.shapeStrain) : 0);
    }

    /**
     * A Work's cells from the Heart: its shape on its terrace and, for the outer Works, its conduit from the Apex (a
     * trench cut over it, struts under it down to the ground).
     */
    static List<Cell> cells(ServerLevel level, Hives.Hive h, Work w) {
        String k = key(h, w);
        List<Cell> got = CELLS.get(k);
        if (got != null) return got;
        HivePlan.Plan p = plan(h);
        HivePlan.Site s = p.site(w.kind);
        List<Cell> out = new ArrayList<>();
        Shape shape = HiveLayout.shape(p, w.kind, w.shapeStrain);
        for (Shape.Cell c : shape.cells()) out.add(new Cell(s.x() + c.x(), w.y + c.y(), s.z() + c.z(), c.part()));
        // Its footing (rf275): chitin down to the ground under its floor, flaring out where the land falls away.
        for (int[] c : HiveLayout.footing(shape, s.x(), w.y, s.z(), (x, y, z) -> footGround(level, h.heart, x, y, z)))
            out.add(new Cell(c[0], c[1], c[2], Part.FILL));
        if (w.kind != HivePlan.Kind.APEX) {
            List<int[]> pipe = HiveLayout.conduit(p, s, w.y);
            for (int i = 0; i < pipe.size(); i++) {
                int[] c = pipe.get(i);
                // Struts down to the ground (through any it has already set), found in the world.
                for (int y = c[1] - 1; y > c[1] - 24; y--) {
                    BlockPos q = h.heart.offset(c[0], y, c[2]);
                    if (!level.isLoaded(q)) break;
                    BlockState b = level.getBlockState(q);
                    if (!b.is(ModBlocks.BLIGHT_STRUT.get()) && !b.isAir() && !b.canBeReplaced()) break;
                    out.add(new Cell(c[0], y, c[2], Part.STRUT));
                }
                out.add(new Cell(c[0], c[1], c[2], Part.PIPE));
                // A tether post on it now and then (rf214), standing in its trench.
                boolean post = HivePlan.tether(pipe, i);
                if (post) out.add(new Cell(c[0], c[1] + 1, c[2], Part.TETHER));
                for (int y = c[1] + (post ? 2 : 1); y <= c[1] + 3; y++) out.add(new Cell(c[0], y, c[2], Part.CUT));
            }
        }
        out.sort(java.util.Comparator.comparingInt(Cell::y));
        List<Cell> fixed = List.copyOf(out);
        CELLS.put(k, fixed);
        return fixed;
    }

    private static final Map<String, List<BlockPos>> PARTS = new HashMap<>();
    private static final Map<String, List<BlockPos>> CONDUITS = new HashMap<>();
    private static final Map<Long, java.util.Set<Long>> SHELVES = new HashMap<>();

    /** A Work's conduit in the world, from the Apex out to it (rf216); none for the Apex. */
    static List<BlockPos> conduit(Hives.Hive h, Work w) {
        if (w.kind == HivePlan.Kind.APEX) return List.of();
        return CONDUITS.computeIfAbsent(key(h, w), k -> {
            HivePlan.Plan p = plan(h);
            List<BlockPos> out = new ArrayList<>();
            for (int[] c : HiveLayout.conduit(p, p.site(w.kind), w.y)) out.add(h.heart.offset(c[0], c[1], c[2]));
            return List.copyOf(out);
        });
    }

    /** Whether {@code pos} is one of the Index's shelves (rf216), where what the Hive took is kept. */
    static boolean shelf(Hives.Hive h, BlockPos pos) {
        Work w = h.works.get(HivePlan.Kind.INDEX);
        if (w == null) return false;
        java.util.Set<Long> got = SHELVES.computeIfAbsent(h.id, id -> {
            HivePlan.Plan p = plan(h);
            HivePlan.Site s = p.site(HivePlan.Kind.INDEX);
            Shape shape = HiveLayout.shape(p, HivePlan.Kind.INDEX, 0);
            java.util.Set<Long> out = new java.util.HashSet<>();
            for (Shape.Cell c : shape.cells())
                if (HivePlan.shelf(shape, c.x(), c.y(), c.z())) out.add(h.heart.offset(s.x() + c.x(), w.y + c.y(), s.z() + c.z()).asLong());
            return out;
        });
        return got.contains(pos.asLong());
    }

    /** Where Porters take what they carry while the Index stands (rf216): the middle of its court. Null without one. */
    static BlockPos indexCourt(Hives.Hive h) {
        Work w = h.works.get(HivePlan.Kind.INDEX);
        if (w == null || !w.ready()) return null;
        HivePlan.Site s = plan(h).site(HivePlan.Kind.INDEX);
        return h.heart.offset(s.x(), w.y + 1, s.z());
    }

    /**
     * Where the Hive takes creatures apart (rf219): over its Siphon's bore, or over its Refinery's tank when the Siphon
     * isn't standing; null when neither is.
     */
    static BlockPos renderSpot(Hives.Hive h) {
        HivePlan.Plan p = plan(h);
        Work w = h.works.get(HivePlan.Kind.SIPHON);
        if (w != null && w.ready()) {
            HivePlan.Site s = p.site(HivePlan.Kind.SIPHON);
            return h.heart.offset(s.x(), w.y + 4, s.z());
        }
        w = h.works.get(HivePlan.Kind.REFINERY);
        if (w != null && w.ready()) {
            HivePlan.Site s = p.site(HivePlan.Kind.REFINERY);
            return h.heart.offset(s.x(), w.y + HivePlan.TANK_TOP + 2, s.z());
        }
        return null;
    }

    /** Takes a creature apart over the Siphon's bore (rf219), seen by whoever is near: {@code who} is a player's effigy or empty. */
    static void render(ServerLevel level, Hives.Hive h, String kind, CompoundTag who) {
        BlockPos at = renderSpot(h);
        if (at == null || level.getNearestPlayer(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 96, false) == null) return;
        com.jams.relicforge.entity.BlightRendering r = com.jams.relicforge.registry.ModEntities.BLIGHT_RENDERING.get().create(level);
        if (r == null) return;
        r.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        r.setup(kind, who, h.aspect.colour);
        level.addFreshEntity(r);
    }

    /** The top of the Mast's lens (rf216), where the Hive reaches out from (its Convergence filaments); null while it isn't standing. */
    static BlockPos mastTop(Hives.Hive h) {
        Work w = h.works.get(HivePlan.Kind.MAST);
        if (w == null || !w.ready()) return null;
        HivePlan.Plan p = plan(h);
        HivePlan.Site s = p.site(HivePlan.Kind.MAST);
        return h.heart.offset(s.x(), w.y + HivePlan.mastHeight(p) + 5, s.z());
    }

    /** Whether the Hive's Mast has stood and is broken now (or starved): it can't reach out (rf216). */
    static boolean mastDown(Hives.Hive h) {
        Work w = h.works.get(HivePlan.Kind.MAST);
        return w != null && w.stood && !w.ready();
    }

    /** Whether the Hive's Index has stood and is broken now (or starved): it forgets what it has eaten (rf216). */
    static boolean indexDown(Hives.Hive h) {
        Work w = h.works.get(HivePlan.Kind.INDEX);
        return w != null && w.stood && !w.ready();
    }

    /**
     * Where a Hive's Works have a part (in the world, whether it stands or not): its turrets, mortars, ports, posts.
     * Not the parts of a Work whose conduit is cut (rf216): they are starved.
     */
    static List<BlockPos> parts(ServerLevel level, Hives.Hive h, Part part) {
        List<BlockPos> out = new ArrayList<>();
        for (Work w : h.works.values()) {
            if (w.cut) continue; // a cut conduit starves the defences on it (rf216)
            out.addAll(parts(level, h, w, part));
        }
        return out;
    }

    /** One Work's blocks of a part. */
    static List<BlockPos> parts(ServerLevel level, Hives.Hive h, Work w, Part part) {
        return PARTS.computeIfAbsent(key(h, w) + ":" + part, k -> {
            List<BlockPos> ps = new ArrayList<>();
            for (Cell c : cells(level, h, w)) if (c.part == part) ps.add(h.heart.offset(c.x, c.y, c.z));
            return List.copyOf(ps);
        });
    }

    // --- growing ------------------------------------------------------------------------------------------------

    /** Every 10 ticks: starts the next Work when it may, regrows the Apex to its strain, and sweeps a little of each. */
    static void build(ServerLevel level, Hives hs, Hives.Hive h, long now) {
        int strain = h.strain(now);
        HivePlan.Plan p = plan(h);
        for (HivePlan.Kind k : HivePlan.Kind.values()) {
            if (h.works.containsKey(k)) continue;
            if (!HivePlan.mayStart(k, kind -> h.works.containsKey(kind) && h.works.get(kind).stood, h.food)) break;
            Work w = start(level, h, p, k, strain, now);
            if (w == null) break;
            h.works.put(k, w);
            hs.setDirty();
        }
        Work apex = h.works.get(HivePlan.Kind.APEX);
        if (apex != null && HivePlan.apexStage(apex.shapeStrain) != HivePlan.apexStage(strain)) regrow(level, hs, h, apex, strain);
        for (Work w : h.works.values()) {
            if (w.version == SHAPES) continue;
            w.version = SHAPES;
            w.stood = false; // the new parts (and their ground) are the builder's
            w.cursor = 0;
            w.placed = w.right = w.solid = 0;
            hs.setDirty();
        }
        // Slower when the server is strained (BlightLoad); a Work that has stood only looks for damage, an eighth as
        // fast (its Tenders do the mending) (rf212).
        // The Refinery (rf216): twice as fast while it stands, a crawl once it has been broken.
        Work refinery = h.works.get(HivePlan.Kind.REFINERY);
        double pace = HivePlan.buildPace(refinery != null && refinery.stood, refinery != null && refinery.ready());
        int[] budget = {Math.max(1, (int) Math.round(BlightLoad.scaled(PLACE) * pace))};
        int look = BlightLoad.scaled(LOOK);
        for (Work w : h.works.values()) sweep(level, hs, h, w, budget, w.stood ? Math.max(16, look / 8) : look);
    }

    /** Lays a Work out: its terrace's height from the ground under it. Null if that ground isn't loaded yet. */
    private static Work start(ServerLevel level, Hives.Hive h, HivePlan.Plan p, HivePlan.Kind k, int strain, long now) {
        HivePlan.Site s = p.site(k);
        int reach = Shape.reach(p.order(), s.radius());
        for (int[] c : new int[][]{{-reach, -reach}, {reach, -reach}, {-reach, reach}, {reach, reach}}) {
            if (!level.isLoaded(h.heart.offset(s.x() + c[0], 0, s.z() + c[1]))) return null;
        }
        Work w = new Work(k, HiveLayout.terraceY(p, s, (x, z) -> ground(level, h.heart, x, z)));
        w.shapeStrain = strain;
        w.jobAt = now + (k == HivePlan.Kind.SIPHON ? HivePlan.SIPHON_EVERY : k == HivePlan.Kind.FOUNDRY ? HivePlan.FOUNDRY_EVERY : 0);
        level.playSound(null, h.heart.offset(s.x(), w.y, s.z()), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 2, 0.4f);
        return w;
    }

    /**
     * Where a footing stops going down at (x, z) from the Heart (rf275): the first block at or below {@code y} that is
     * neither open (air, plants, water) nor leaves, nor chitin it may already have set; unloaded ground counts as none.
     */
    static int footGround(ServerLevel level, BlockPos heart, int x, int y, int z) {
        for (int d = 0; d <= HiveLayout.FOOT_DEEP; d++) {
            BlockPos p = heart.offset(x, y - d, z);
            if (!level.isLoaded(p) || level.isOutsideBuildHeight(p)) break;
            BlockState b = level.getBlockState(p);
            if (b.isAir() || b.canBeReplaced() || b.is(BlockTags.LEAVES) || b.is(ModBlocks.BLIGHT_CHITIN.get())) continue;
            return y - d;
        }
        return y - HiveLayout.FOOT_DEEP - 1;
    }

    /** The top of the ground at (x, z) from the Heart, as a height from it: the first standing place down from above it. */
    static int ground(ServerLevel level, BlockPos heart, int x, int z) {
        for (int y = 20; y >= -20; y--) {
            BlockPos p = heart.offset(x, y, z);
            BlockState b = level.getBlockState(p);
            if (!b.getFluidState().isEmpty()) return y; // water's surface (rf212): a Work in a river stands on a dam, not under the water
            if (b.isAir() || b.canBeReplaced() || b.is(BlockTags.LEAVES) || b.is(BlockTags.LOGS)) continue;
            return y;
        }
        return -1;
    }

    /** The Apex's strain has moved it to a new shape: what the old one had that the new one hasn't comes down. */
    private static void regrow(ServerLevel level, Hives hs, Hives.Hive h, Work apex, int strain) {
        List<Cell> old = cells(level, h, apex);
        CELLS.remove(key(h, apex));
        apex.shapeStrain = strain;
        java.util.Set<Long> keep = new java.util.HashSet<>();
        // Its old footing's chitin too, where the new shape stands on none (rf482).
        for (Cell c : cells(level, h, apex)) if (c.part.built || c.part == Part.FILL) keep.add(Shape.key(c.x, c.y, c.z));
        for (Cell c : old) if ((c.part.built || c.part == Part.FILL) && !keep.contains(Shape.key(c.x, c.y, c.z))) hs.recede(h.heart.offset(c.x, c.y, c.z));
        apex.cursor = 0;
        apex.placed = apex.right = apex.solid = 0;
        apex.stood = false; // the builder raises the new shape; its Tenders mend it once it stands again
        hs.setDirty();
    }

    /**
     * Looks at up to {@code look} of a Work's cells from where its sweep is, setting what is missing (from the shared
     * {@code budget}). At the end of a sweep: it has stood if the sweep set nothing, and its health is the share of
     * its blocks that were right.
     */
    private static void sweep(ServerLevel level, Hives hs, Hives.Hive h, Work w, int[] budget, int look) {
        List<Cell> cells = cells(level, h, w);
        boolean hold = Holds.of(level.getServer()).of(h.id) != null;
        int aspect = h.aspect.ordinal();
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        BlockPos last = null;
        for (int n = 0; n < look && budget[0] > 0; n++) {
            if (w.cursor >= cells.size()) {
                boolean was = w.stood;
                if (w.placed == 0) w.stood = true;
                w.health = w.solid == 0 ? 1 : w.right / (float) w.solid;
                if (w.cut != w.cutSeen) starved(level, h, w, w.cutSeen);
                w.cut = w.cutSeen;
                w.cutSeen = false;
                w.cursor = 0;
                w.placed = w.right = w.solid = 0;
                if (w.stood && !was) stood(level, h, w);
                hs.setDirty();
                break;
            }
            Cell c = cells.get(w.cursor);
            BlockPos pos = h.heart.offset(c.x, c.y, c.z);
            if (!level.isLoaded(pos)) return;
            w.cursor++;
            if (hold && w.kind == HivePlan.Kind.APEX && Holds.inShaft(h.heart, pos)) continue; // the way down to its Hold
            if (pos.equals(h.heart)) continue;
            // rf544: never a block a player set, nor anything in a chunk players have settled (it builds round them).
            if (placed.spared(pos)) continue;
            BlockState s = level.getBlockState(pos);
            // Once a Work has stood, its ground stays as it is and its Tenders mend its blocks (rf211).
            if (w.stood && !c.part.built) continue;
            switch (c.part) {
                case CUT, AIR -> {
                    if (Hives.nearVoid(level, pos)) continue; // rf234: never cut the last blocks over the void
                    boolean clear = natural(level, pos, s) || (c.part == Part.AIR && (works(s) && !s.is(ModBlocks.BLIGHT_CHITIN.get())
                            && !s.is(ModBlocks.BLIGHT_COMB.get()) || s.is(ModBlocks.BLIGHT_VEIN.get())));
                    // Water under its terrace (inside its dam, a bore) is pumped out; above, it's left to the river (rf212).
                    if (!s.getFluidState().isEmpty() && c.y < w.y && s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        budget[0]--;
                        w.placed++;
                    } else if (clear && !s.isAir() && s.getFluidState().isEmpty()) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        budget[0]--;
                        w.placed++;
                    }
                }
                case FILL -> {
                    if (s.isAir() || s.canBeReplaced()) {
                        level.setBlock(pos, ModBlocks.BLIGHT_CHITIN.get().defaultBlockState(), 3);
                        budget[0]--;
                        w.placed++;
                    }
                }
                default -> {
                    if (guarded(level, pos, s)) continue;
                    w.solid++;
                    BlockState want = block(c.part, aspect);
                    if (same(s, want)) {
                        w.right++;
                        // A pipe laid before rf222's joins re-joins its neighbours as the builder passes.
                        if (s.getBlock() instanceof com.jams.relicforge.blight.block.BlightPipeBlock pb) {
                            BlockState j = pb.joined(level, pos, s);
                            if (j != s) level.setBlock(pos, j, 2);
                        }
                        // So does a strut laid before rf276 reached into the gantry over it.
                        if (s.getBlock() instanceof com.jams.relicforge.blight.block.BlightStrutBlock sb) {
                            BlockState j = sb.joined(level, pos, s);
                            if (j != s) level.setBlock(pos, j, 2);
                        }
                        if (w.stood) Tenders.fixed(h, pos);
                        continue;
                    }
                    if (w.stood) {
                        if (c.part == Part.PIPE) w.cutSeen = true; // its conduit is cut: it starves until it's mended (rf216)
                        Tenders.repair(h, pos, c.part);
                        continue;
                    }
                    // Some of its plating is laid as sleepers: Tenders folded in its walls from the start.
                    if (c.part == Part.PLATE && com.jams.relicforge.core.blight.works.Tender.sleeper(h.id, c.x, c.y, c.z)) {
                        want = ModBlocks.BLIGHT_SLEEPER.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                                .setValue(com.jams.relicforge.blight.block.BlightSleeperBlock.ARMS, plan(h).order());
                        if (s.is(ModBlocks.BLIGHT_TRUSS.get())) {
                            level.setBlock(pos, want, 3);
                            Tenders.addSleeper(h, pos);
                            h.sleeperTarget++;
                            budget[0]--;
                            w.placed++;
                            last = pos;
                            continue;
                        }
                    }
                    BlockState put = c.part.scaffolded() && !s.is(ModBlocks.BLIGHT_TRUSS.get())
                            ? ModBlocks.BLIGHT_TRUSS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect) : want;
                    level.setBlock(pos, Block.updateFromNeighbourShapes(put, level, pos), 3);
                    budget[0]--;
                    w.placed++;
                    last = pos;
                }
            }
        }
        if (last != null) {
            level.playSound(null, last, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.HOSTILE, 0.6f, 0.5f + level.getRandom().nextFloat() * 0.3f);
            SceneFx.tint(level, h.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(last.getX() + 0.5, last.getY() + 0.5, last.getZ() + 0.5), 0.6f, 2); // was dust(h)
        }
    }

    /** A Work's conduit has been cut, or mended (rf216): it goes dark, or lights again. */
    private static void starved(ServerLevel level, Hives.Hive h, Work w, boolean cut) {
        HivePlan.Site s = plan(h).site(w.kind);
        BlockPos at = h.heart.offset(s.x(), w.y + 3, s.z());
        level.playSound(null, at, cut ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2.5f, 0.5f);
    }

    /** A Work has stood whole for the first time. */
    private static void stood(ServerLevel level, Hives.Hive h, Work w) {
        HivePlan.Site s = plan(h).site(w.kind);
        level.playSound(null, h.heart.offset(s.x(), w.y + 4, s.z()), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 3, 0.4f);
    }

    /** The block a Part is, in the Hive's aspect. */
    public static BlockState block(Part p, int aspect) {
        return switch (p) {
            case CHITIN, FILL -> ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
            case PLATE -> ModBlocks.BLIGHT_PLATING.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case PILLAR -> pillar(Direction.Axis.Y, aspect);
            case PILLAR_X -> pillar(Direction.Axis.X, aspect);
            case PILLAR_Z -> pillar(Direction.Axis.Z, aspect);
            case GLYPH -> ModBlocks.BLIGHT_GLYPH.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case GRILLE -> ModBlocks.BLIGHT_GRILLE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case VENT -> ModBlocks.BLIGHT_VENT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case TRUSS -> ModBlocks.BLIGHT_TRUSS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case COMB -> ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case PIPE -> ModBlocks.BLIGHT_PIPE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case MEMBRANE -> ModBlocks.BLIGHT_MEMBRANE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case LENS -> ModBlocks.BLIGHT_LENS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case LENS_DOWN -> ModBlocks.BLIGHT_LENS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                    .setValue(com.jams.relicforge.blight.block.BlightLensBlock.HANGING, true);
            case ROTOR -> ModBlocks.BLIGHT_ROTOR.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                    .setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
            case STRUT -> ModBlocks.BLIGHT_STRUT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
            case STRUT_X -> ModBlocks.BLIGHT_STRUT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            case STRUT_Z -> ModBlocks.BLIGHT_STRUT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
            case GANTRY -> ModBlocks.BLIGHT_GANTRY.get().defaultBlockState().setValue(BlockStateProperties.HALF, Half.BOTTOM);
            case GANTRY_TOP -> ModBlocks.BLIGHT_GANTRY.get().defaultBlockState().setValue(BlockStateProperties.HALF, Half.TOP);
            case WARD -> ModBlocks.BLIGHT_WARD.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case TURRET -> ModBlocks.BLIGHT_TURRET.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case MORTAR -> ModBlocks.BLIGHT_MORTAR.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case PORT -> ModBlocks.BLIGHT_PORT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case THORN -> ModBlocks.BLIGHT_THORN.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case TETHER -> ModBlocks.BLIGHT_TETHER.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case SPECIMEN -> ModBlocks.BLIGHT_SPECIMEN.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case BODY -> ModBlocks.BLIGHT_BODY.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case CUT, AIR -> Blocks.AIR.defaultBlockState();
        };
    }

    private static BlockState pillar(Direction.Axis axis, int aspect) {
        return ModBlocks.BLIGHT_PILLAR.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect).setValue(BlockStateProperties.AXIS, axis);
    }

    /** Whether a block already is what a cell wants (its connections and colour aside). */
    static boolean same(BlockState s, BlockState want) {
        if (s.is(ModBlocks.BLIGHT_SLEEPER.get()) && (want.is(ModBlocks.BLIGHT_PLATING.get()) || want.is(ModBlocks.BLIGHT_GLYPH.get())
                || want.is(ModBlocks.BLIGHT_CHITIN.get()))) return true; // a Tender folded into the wall
        if (!s.is(want.getBlock())) return false;
        if (want.hasProperty(BlockStateProperties.AXIS) && s.getValue(BlockStateProperties.AXIS) != want.getValue(BlockStateProperties.AXIS)) return false;
        if (want.hasProperty(com.jams.relicforge.blight.block.BlightLensBlock.HANGING)
                && s.getValue(com.jams.relicforge.blight.block.BlightLensBlock.HANGING) != want.getValue(com.jams.relicforge.blight.block.BlightLensBlock.HANGING)) return false;
        return !want.hasProperty(BlockStateProperties.HALF) || s.getValue(BlockStateProperties.HALF) == want.getValue(BlockStateProperties.HALF);
    }

    /** What the builder never touches: the Heart, seals, knots, cocoons, anything with a block entity, the unbreakable. */
    static boolean guarded(ServerLevel level, BlockPos pos, BlockState s) {
        return s.is(ModBlocks.BLIGHT_HEART.get()) || s.is(ModBlocks.BLIGHT_SEAL.get()) || s.is(ModBlocks.BLIGHT_KNOT.get())
                || s.is(ModBlocks.BLIGHT_COCOON.get()) || s.is(ModBlocks.BLIGHT_SHIELD.get())
                || (level.getBlockEntity(pos) != null && !s.is(ModBlocks.BLIGHT_ROTOR.get()) && !s.is(ModBlocks.BLIGHT_WARD.get()) && !s.is(ModBlocks.BLIGHT_TURRET.get())
                    && !s.is(ModBlocks.BLIGHT_SPECIMEN.get()) && !s.is(ModBlocks.BLIGHT_BODY.get()))
                || s.getDestroySpeed(level, pos) < 0;
    }

    /** Natural ground a terrace or a trench may cut away: rock, earth, sand, plants, trees, snow. Never anything built. */
    static boolean natural(ServerLevel level, BlockPos pos, BlockState s) {
        if (level.getBlockEntity(pos) != null) return false;
        return s.canBeReplaced() || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.DIRT)
                || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.END_STONE) || s.is(Blocks.CLAY)
                || s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COPPER_ORES) || s.is(Blocks.CALCITE)
                || s.is(Blocks.TUFF) || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.SNOW_BLOCK) || s.is(BlockTags.ICE)
                || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.DRIPSTONE_BLOCK)
                || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.MUD);
    }

    /** Whether a block is one the Works are built of (what comes down with the Hive). */
    static boolean works(BlockState s) {
        return BlightBlocks.fabric(s) || s.is(ModBlocks.BLIGHT_STRUT.get()) || s.is(ModBlocks.BLIGHT_GANTRY.get())
                || s.is(ModBlocks.BLIGHT_PIPE.get()) || s.is(ModBlocks.BLIGHT_MEMBRANE.get()) || s.is(ModBlocks.BLIGHT_LENS.get())
                || s.is(ModBlocks.BLIGHT_ROTOR.get()) || s.is(ModBlocks.BLIGHT_SLEEPER.get()) || s.is(ModBlocks.BLIGHT_SPECIMEN.get()) || s.is(ModBlocks.BLIGHT_BODY.get()) || s.is(ModBlocks.BLIGHT_VENT.get()) || defence(s);
    }

    /** Whether a block is one of the defences (rf214). */
    static boolean defence(BlockState s) {
        return s.is(ModBlocks.BLIGHT_WARD.get()) || s.is(ModBlocks.BLIGHT_TURRET.get()) || s.is(ModBlocks.BLIGHT_MORTAR.get())
                || s.is(ModBlocks.BLIGHT_PORT.get()) || s.is(ModBlocks.BLIGHT_THORN.get()) || s.is(ModBlocks.BLIGHT_TETHER.get());
    }

    /** Whether the block at {@code pos} is already what {@code part} wants there. */
    static boolean right(ServerLevel level, BlockPos pos, Part part, int aspect) {
        return same(level.getBlockState(pos), block(part, aspect));
    }

    /** A Mender sets a block of a Work: the truss scaffold first ({@code scaffold}), then the block itself. */
    static void set(ServerLevel level, BlockPos pos, Part part, int aspect, boolean scaffold) {
        BlockState put = scaffold ? ModBlocks.BLIGHT_TRUSS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect) : block(part, aspect);
        level.setBlock(pos, Block.updateFromNeighbourShapes(put, level, pos), 3);
    }

    /** Whether a Work of the Hive has stood and stands mostly whole (its job runs). */
    public static boolean ready(Hives.Hive h, HivePlan.Kind k) {
        Work w = h.works.get(k);
        return w != null && w.ready();
    }

    /** Places under a Work's overhangs where a Seer can cling and watch (gantries, upper plating), a few per Work. */
    static List<BlockPos> posts(ServerLevel level, Hives.Hive h) {
        List<BlockPos> out = new ArrayList<>();
        for (Work w : h.works.values()) {
            List<BlockPos> mine = new ArrayList<>();
            for (Cell c : cells(level, h, w)) {
                if (!(c.part == Part.GANTRY || c.part == Part.GANTRY_TOP || (c.part == Part.PLATE && c.y - w.y >= 6))) continue;
                BlockPos below = h.heart.offset(c.x, c.y - 1, c.z);
                if (!level.isLoaded(below) || !level.getBlockState(below).isAir() || !level.getBlockState(below.below()).isAir()) continue;
                mine.add(below.immutable());
            }
            mine.sort(java.util.Comparator.comparingLong(p -> Long.rotateLeft(p.asLong() * 0x9E3779B97F4A7C15L, 17)));
            out.addAll(mine.subList(0, Math.min(4, mine.size())));
        }
        return out;
    }

    /** A random wall of the Hive's Works that is plain plating now (where a new sleeper can go), or null. */
    static BlockPos wall(ServerLevel level, Hives.Hive h, net.minecraft.util.RandomSource rng) {
        List<Work> ws = new ArrayList<>(h.works.values());
        if (ws.isEmpty()) return null;
        for (int tries = 0; tries < 24; tries++) {
            List<Cell> cs = cells(level, h, ws.get(rng.nextInt(ws.size())));
            Cell c = cs.get(rng.nextInt(cs.size()));
            if (c.part != Part.PLATE) continue;
            BlockPos p = h.heart.offset(c.x, c.y, c.z);
            if (level.isLoaded(p) && level.getBlockState(p).is(ModBlocks.BLIGHT_PLATING.get())) return p;
        }
        return null;
    }

    static DustParticleOptions dust(Hives.Hive h) {
        int c = h.aspect.colour;
        return new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 1.2f);
    }

    // --- their jobs -------------------------------------------------------------------------------------------

    /** Every 40 ticks: the Siphon draws from the ground and feeds the Hive; the Foundry prints its creatures. */
    static void jobs(ServerLevel level, Hives hs, Hives.Hive h, long now, int strain) {
        HivePlan.Plan p = plan(h);
        Work siphon = h.works.get(HivePlan.Kind.SIPHON);
        if (siphon != null && siphon.ready()) {
            HivePlan.Site s = p.site(HivePlan.Kind.SIPHON);
            BlockPos bore = h.heart.offset(s.x(), siphon.y - HivePlan.BORE_DEPTH, s.z());
            BlockState from = level.getBlockState(bore.below(2));
            if (from.isAir()) from = Blocks.STONE.defaultBlockState();
            // The ground it renders, rising up the bore.
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, from), bore.getX() + 0.5, bore.getY() + 3, bore.getZ() + 0.5,
                    10, 0.7, 3, 0.7, 0.05);
            SceneFx.tint(level, h.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(bore.getX() + 0.5, bore.getY() + HivePlan.BORE_DEPTH + 13, bore.getZ() + 0.5), 0.45f, 1); // was dust(h)
            if (now >= siphon.jobAt) {
                siphon.jobAt = now + HivePlan.SIPHON_EVERY;
                // A taken mineshaft is more of its tunnels (rf221): one more each.
                h.food += 1 + Takeovers.done(h, com.jams.relicforge.core.blight.works.Takeover.Kind.MINESHAFT);
                hs.setDirty();
                level.playSound(null, bore.above(HivePlan.BORE_DEPTH), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 2, 0.5f);
            }
        }
        Work foundry = h.works.get(HivePlan.Kind.FOUNDRY);
        if (foundry != null && foundry.ready()) print(level, hs, h, p, foundry, now, strain);
        // rf216: the later Works' jobs are standing (the builder's pace, the territory, the Index's memory); here
        // they show they are at work.
        Work refinery = h.works.get(HivePlan.Kind.REFINERY);
        if (refinery != null && refinery.ready()) {
            HivePlan.Site s = p.site(HivePlan.Kind.REFINERY);
            BlockPos c = h.heart.offset(s.x(), refinery.y, s.z());
            // Matter turning in the tank, flakes rising off its cap.
            BlockState matter = (now / 40) % 3 == 0 ? ModBlocks.BLIGHT_CHITIN.get().defaultBlockState() : Blocks.STONE.defaultBlockState();
            for (int i = 0; i < 6; i++) {
                double a = now * 0.08 + i * Math.PI / 3, rr = 1.6;
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, matter), c.getX() + 0.5 + Math.cos(a) * rr,
                        c.getY() + 3 + i, c.getZ() + 0.5 + Math.sin(a) * rr, 2, 0.1, 0.2, 0.1, 0);
            }
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(c.getX() + 0.5, c.getY() + HivePlan.TANK_TOP + 2.5, c.getZ() + 0.5), 2.25f, 4); // was WHITE_ASH
            SceneFx.tint(level, h.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(c.getX() + 0.5, c.getY() + HivePlan.TANK_TOP + 3, c.getZ() + 0.5), 1.8f, 1); // was dust(h)
        }
        Work mast = h.works.get(HivePlan.Kind.MAST);
        if (mast != null && mast.ready()) {
            HivePlan.Site s = p.site(HivePlan.Kind.MAST);
            int top = HivePlan.mastHeight(p);
            BlockPos c = h.heart.offset(s.x(), mast.y, s.z());
            // The light climbing it, the beat carried up and out.
            double up = (now % 80) / 80.0 * top;
            SceneFx.tint(level, h.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(c.getX() + 0.5, c.getY() + 2 + up, c.getZ() + 0.5), 1.35f, 3); // was dust(h)
            SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(c.getX() + 0.5, c.getY() + top + 6, c.getZ() + 0.5), 0.6f, 1); // was END_ROD
        }
        Work index = h.works.get(HivePlan.Kind.INDEX);
        if (index != null && index.stood && now % 200 == 0) specimens(level, h);
        if (now % 200 == 100) bodies(level, h);
        if (index != null && index.ready() && !h.hoard.isEmpty()) {
            BlockPos c = indexCourt(h);
            if (c != null) SceneFx.tint(level, h.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(c.getX() + 0.5, c.getY() + 3.5, c.getZ() + 0.5), 0.45f, 1); // was dust(h)
        }
    }

    /**
     * Fills the Index's cases (rf217): the players who died in its territory first, then one of each kind it has eaten,
     * newest first; the rest stand empty. A broken Index has forgotten them all.
     */
    private static void specimens(ServerLevel level, Hives.Hive h) {
        List<BlockPos> cases = parts(level, h, Part.SPECIMEN);
        List<String> kinds = h.remembered();
        List<CompoundTag> effigies = HiveWorks.indexDown(h) ? List.of() : new ArrayList<>(h.effigies);
        int k = 0;
        for (BlockPos c : cases) {
            if (!level.isLoaded(c) || !(level.getBlockEntity(c) instanceof com.jams.relicforge.blight.block.BlightSpecimenBlockEntity be)) continue;
            if (k < effigies.size()) {
                CompoundTag e = effigies.get(k);
                List<net.minecraft.world.item.ItemStack> armour = new ArrayList<>();
                for (net.minecraft.nbt.Tag t : e.getList("Armour", net.minecraft.nbt.Tag.TAG_COMPOUND))
                    armour.add(net.minecraft.world.item.ItemStack.of((CompoundTag) t));
                be.holdPlayer(e.getString("Name"), e.getUUID("Id"), armour, h.aspect.colour);
            } else {
                int i = k - effigies.size();
                be.hold(i < kinds.size() ? kinds.get(i) : "", h.aspect.colour);
            }
            k++;
        }
    }

    /**
     * Fills the bodies in its walls (rf219): each one of what it has eaten (by its place, so they differ along a wall;
     * zombies, villagers and horses while it remembers nothing), facing out of the wall into the open.
     */
    private static void bodies(ServerLevel level, Hives.Hive h) {
        List<String> kinds = h.remembered();
        if (kinds.isEmpty()) kinds = List.of("minecraft:zombie", "minecraft:villager", "minecraft:horse");
        for (Work w : h.works.values()) {
            if (!w.stood) continue;
            HivePlan.Site s = plan(h).site(w.kind);
            BlockPos mid = h.heart.offset(s.x(), w.y, s.z());
            for (BlockPos c : parts(level, h, w, Part.BODY)) {
                if (!level.isLoaded(c) || !(level.getBlockEntity(c) instanceof com.jams.relicforge.blight.block.BlightSpecimenBlockEntity be)) continue;
                Direction face = null;
                double best = -1e9;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (!level.getBlockState(c.relative(d)).isAir()) continue;
                    double toward = (mid.getX() - c.getX()) * d.getStepX() + (mid.getZ() - c.getZ()) * d.getStepZ();
                    if (toward > best) {
                        best = toward;
                        face = d;
                    }
                }
                if (face == null) continue;
                String kind = kinds.get(Math.floorMod((int) (c.asLong() ^ (c.asLong() >>> 21)), kinds.size()));
                be.body(kind, h.aspect.colour, face, h.id);
            }
        }
    }

    /** A Hive has noticed someone (rf217): its Foundry starts printing something their size, if it is idle. */
    static void studyPrint(ServerLevel level, Hives.Hive h) {
        Work w = h.works.get(HivePlan.Kind.FOUNDRY);
        if (w == null || !w.ready() || w.printing > 0) return;
        String type = "minecraft:zombie";
        for (String k : h.remembered()) {
            var t = EntityType.byString(k).orElse(null);
            if (t != null && t.getHeight() >= 1.5f && t.getHeight() <= 2.3f && t.getWidth() <= 0.9f) {
                type = k;
                break;
            }
        }
        w.printType = type;
        w.printing = HivePlan.PRINT_TICKS;
        Hives.of(level).setDirty();
    }

    private static void print(ServerLevel level, Hives hs, Hives.Hive h, HivePlan.Plan p, Work w, long now, int strain) {
        HivePlan.Site s = p.site(HivePlan.Kind.FOUNDRY);
        int[] b = HivePlan.printBed();
        BlockPos bed = h.heart.offset(s.x() + b[0], w.y + b[1], s.z() + b[2]);
        if (w.printing > 0) {
            // It builds the creature up layer by layer on the bed.
            w.printing = Math.max(0, w.printing - 40);
            double up = 2.0 * (HivePlan.PRINT_TICKS - w.printing) / HivePlan.PRINT_TICKS;
            SceneFx.tint(level, h.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(bed.getX() + 0.5, bed.getY() + up, bed.getZ() + 0.5), 0.675f, 8); // was dust(h)
            SceneFx.play(level, SceneVerb.FLICKER, SceneLook.CHITIN, new Vec3(bed.getX() + 0.5, bed.getY() + 8.5, bed.getZ() + 0.5), 0.3f, 2); // was ELECTRIC_SPARK
            level.playSound(null, bed, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 1, 0.6f);
            if (w.printing == 0 && w.printType.startsWith(COPY)) {
                printCopy(level, h, bed, w.printType.substring(COPY.length()));
                w.printType = "";
            } else if (w.printing == 0) {
                Entity e = EntityType.byString(w.printType).map(t -> t.create(level)).orElse(null);
                if (e instanceof Mob mob && !Blight.inert(mob)) {
                    mob.moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
                    if (level.addFreshEntity(mob)) {
                        Blight.blight(mob, strain, h.aspect, h.id);
                        level.playSound(null, bed, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.5f, 0.6f);
                    }
                }
                w.printType = "";
            }
            hs.setDirty();
            return;
        }
        if (now < w.jobAt) return;
        w.jobAt = now + HivePlan.FOUNDRY_EVERY;
        hs.setDirty();
        int mine = level.getEntitiesOfClass(Mob.class, new AABB(bed).inflate(48, 24, 48), m -> {
            Blight.State st = Blight.get(m);
            return st != null && st.hive() == h.id && !(m instanceof com.jams.relicforge.entity.BlightTender);
        }).size();
        // A taken village's bays print too (rf221): two more each.
        int cap = HivePlan.printCap(strain) + 2 * Takeovers.done(h, com.jams.relicforge.core.blight.works.Takeover.Kind.VILLAGE);
        if (mine >= Math.max(2, Math.round(cap * (1 - 0.25f * BlightLoad.tier())))) return; // fewer when strained (rf212)
        if (BlightCrowd.crowded(level, bed)) return; // rf546: nor while the place (any Hive's) has enough
        // Now and then, someone who died here (rf219): a copy of them, if it has none walking yet.
        CompoundTag fallen = uncopied(level, h);
        if (fallen != null && level.getRandom().nextInt(3) == 0) {
            w.printType = COPY + fallen.getUUID("Id");
            w.printing = HivePlan.PRINT_TICKS;
            level.playSound(null, bed, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2, 0.4f);
            return;
        }
        List<String> eaten = h.eaten();
        String type = eaten.isEmpty() ? List.of("minecraft:zombie", "minecraft:spider", "minecraft:skeleton").get(level.getRandom().nextInt(3))
                : eaten.get(level.getRandom().nextInt(eaten.size()));
        w.printType = type;
        w.printing = HivePlan.PRINT_TICKS;
        level.playSound(null, bed, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2, 0.5f);
    }

    /** A Foundry print that is a copy of a fallen player (rf219): "copy:" and their id. */
    static final String COPY = "copy:";

    /** A fallen player with a route and no copy of them walking in the territory, or null. */
    private static CompoundTag uncopied(ServerLevel level, Hives.Hive h) {
        int r = h.radius() + 32;
        List<com.jams.relicforge.entity.BlightCopy> walking = level.getEntitiesOfClass(com.jams.relicforge.entity.BlightCopy.class,
                new AABB(h.heart).inflate(r, 64, r));
        for (CompoundTag e : h.effigies) {
            if (!e.hasUUID("Id") || e.getLongArray("Route").length == 0) continue;
            java.util.UUID id = e.getUUID("Id");
            if (walking.stream().noneMatch(c -> c.who().equals(id))) return e;
        }
        return null;
    }

    private static void printCopy(ServerLevel level, Hives.Hive h, BlockPos bed, String id) {
        for (CompoundTag e : h.effigies) {
            if (!e.hasUUID("Id") || !e.getUUID("Id").toString().equals(id)) continue;
            com.jams.relicforge.entity.BlightCopy c = com.jams.relicforge.registry.ModEntities.BLIGHT_COPY.get().create(level);
            if (c == null) return;
            c.moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            c.setup(e, h.id, h.aspect.colour);
            if (level.addFreshEntity(c)) level.playSound(null, bed, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.5f, 0.5f);
            return;
        }
    }

    // --- coming down ------------------------------------------------------------------------------------------

    /**
     * The Hive is dead: its Works come down with its veins, top first, and the chitin it filled in under them (its
     * footings and skirts, rf482) last, all but what {@code others} (where living Hives' Works stand) holds.
     */
    static void collapse(ServerLevel level, Hives hs, Hives.Hive h, it.unimi.dsi.fastutil.longs.LongSet others) {
        // The queue is taken newest first: fills go in first so they come down last, each lot lowest first so the top goes first.
        List<BlockPos> fills = new ArrayList<>(), built = new ArrayList<>();
        for (Work w : h.works.values()) {
            for (Cell c : cells(level, h, w)) {
                if (!c.part.built && c.part != Part.FILL) continue;
                BlockPos p = h.heart.offset(c.x, c.y, c.z);
                if (others.contains(p.asLong())) continue;
                (c.part.built ? built : fills).add(p);
            }
        }
        java.util.Comparator<BlockPos> up = java.util.Comparator.comparingInt(BlockPos::getY);
        fills.sort(up);
        built.sort(up);
        for (BlockPos p : fills) hs.recede(p);
        for (BlockPos p : built) hs.recede(p);
        if (!h.chambered && !Outposts.is(level)) regrade(level, hs, h, others);
        forget(h);
    }

    /** How far down the edge's ground is looked for under the Works' lowest cell (blocks). */
    private static final int EDGE_DEEP = 24;

    /**
     * The ground the Hive dug heals over once its Works are down (rf539): every column it cut, bored, trenched or set
     * a block in fills back up to the land round it ({@link HiveRegrade}), topped with what that land is topped with,
     * its earth under that and its rock under the earth; the Siphon's bore fills with a seam of ore. Only air, plants
     * and water are filled, never a block a player set or one where a living Hive stands; nothing above the healed
     * ground is touched. Cave Hives (their chamber goes back to rock) and Backrooms outposts are left as they are.
     */
    static void regrade(ServerLevel level, Hives hs, Hives.Hive h, it.unimi.dsi.fastutil.longs.LongSet others) {
        // The columns it dug, each with the lowest cell it dug there (from the Heart), and how high its Works stand.
        Map<Long, Integer> low = new HashMap<>();
        int top = 0, bottom = 0;
        for (Work w : h.works.values()) {
            for (Cell c : cells(level, h, w)) {
                top = Math.max(top, c.y);
                bottom = Math.min(bottom, c.y);
                if (c.part == Part.FILL) continue;
                low.merge(HiveRegrade.column(h.heart.getX() + c.x, h.heart.getZ() + c.z), c.y, Math::min);
            }
        }
        if (low.isEmpty()) return;
        // The Siphon's bore, and the band it runs through (from the Heart).
        java.util.Set<Long> bore = new java.util.HashSet<>();
        int boreLow = 0, boreTop = 0;
        Work siphon = h.works.get(HivePlan.Kind.SIPHON);
        if (siphon != null) {
            HivePlan.Plan p = plan(h);
            HivePlan.Site s = p.site(HivePlan.Kind.SIPHON);
            for (Shape.Cell c : HiveLayout.shape(p, HivePlan.Kind.SIPHON, 0).cells())
                if (c.y() == -HivePlan.BORE_DEPTH && c.part() != Part.FILL)
                    bore.add(HiveRegrade.column(h.heart.getX() + s.x() + c.x(), h.heart.getZ() + s.z() + c.z()));
            boreLow = siphon.y - HivePlan.BORE_DEPTH - 1;
            boreTop = siphon.y;
        }
        // The land round them: its ground's top and what it is made of, looked at with the Works taken away.
        Map<Long, Integer> edge = new HashMap<>();
        Map<Long, BlockState[]> ground = new HashMap<>();
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        int from = h.heart.getY() + top + 1, to = Math.max(level.getMinBuildHeight(), h.heart.getY() + bottom - EDGE_DEEP);
        for (long col : low.keySet()) {
            int x = HiveRegrade.x(col), z = HiveRegrade.z(col);
            for (long n : new long[]{HiveRegrade.column(x + 1, z), HiveRegrade.column(x - 1, z), HiveRegrade.column(x, z + 1), HiveRegrade.column(x, z - 1)}) {
                if (low.containsKey(n) || edge.containsKey(n)) continue;
                BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(HiveRegrade.x(n), Math.min(from, level.getMaxBuildHeight() - 1), HiveRegrade.z(n));
                if (!level.isLoaded(q)) continue;
                for (; q.getY() >= to; q.move(Direction.DOWN)) {
                    BlockState b = level.getBlockState(q);
                    if (b.isAir() || b.canBeReplaced() || b.is(BlockTags.LEAVES) || b.is(BlockTags.LOGS) || works(b) || Hives.leftover(b)
                            || !b.getFluidState().isEmpty() || placed.placed(q)) continue;
                    edge.put(n, q.getY() - h.heart.getY());
                    ground.put(n, new BlockState[]{b, level.getBlockState(q.below()), level.getBlockState(q.below(4))});
                    break;
                }
            }
        }
        Map<Long, Integer> heights = HiveRegrade.heights(low.keySet(), edge);
        if (heights.isEmpty()) return;
        long[] edges = edge.keySet().stream().mapToLong(Long::longValue).toArray();
        boolean nether = level.dimension() == net.minecraft.world.level.Level.NETHER;
        net.minecraft.util.RandomSource rng = net.minecraft.util.RandomSource.create(h.id);
        List<Hives.Regrade> out = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : heights.entrySet()) {
            long col = e.getKey();
            int x = HiveRegrade.x(col), z = HiveRegrade.z(col), heal = e.getValue();
            boolean seam = bore.contains(col);
            int lowest = seam ? Math.min(low.get(col), boreLow) : low.get(col);
            if (heal < lowest) continue;
            // Topped like the nearest land round it.
            long near = edges[0];
            double best = Double.MAX_VALUE;
            for (long n : edges) {
                double d = (double) (HiveRegrade.x(n) - x) * (HiveRegrade.x(n) - x) + (double) (HiveRegrade.z(n) - z) * (HiveRegrade.z(n) - z);
                if (d < best) {
                    best = d;
                    near = n;
                }
            }
            BlockState[] like = ground.get(near);
            for (int y = lowest; y <= heal; y++) {
                BlockPos pos = h.heart.offset(x - h.heart.getX(), y, z - h.heart.getZ());
                if (others.contains(pos.asLong()) || Hives.nearVoid(level, pos) || Holds.inShaft(h.heart, pos)) continue;
                BlockState rock = rock(level, pos);
                BlockState b;
                if (seam && y >= boreLow && y <= Math.min(boreTop, heal)) b = ore(HiveRegrade.ore(rng.nextDouble(), nether), pos, nether, rock);
                else {
                    int depth = heal - y;
                    BlockState want = depth == 0 ? like[0] : depth <= 3 ? like[1] : like[2];
                    b = earth(want) ? want.getBlock().defaultBlockState() : depth == 0 && earth(like[1]) ? like[1].getBlock().defaultBlockState() : rock;
                    // Grass buried under more ground is earth.
                    if (depth > 0 && (b.is(Blocks.GRASS_BLOCK) || b.is(Blocks.MYCELIUM) || b.is(Blocks.PODZOL))) b = Blocks.DIRT.defaultBlockState();
                }
                out.add(new Hives.Regrade(pos, b));
            }
        }
        out.sort(java.util.Comparator.comparingInt(r -> r.pos().getY()));
        for (Hives.Regrade r : out) hs.regrade(r);
    }

    /**
     * A dead Hold's first floor comes down (rf550): every one of {@code cells} heals over to the land round them
     * ({@link com.jams.relicforge.core.blight.works.HoldRuin}), as {@link #regrade} heals a Hive's own ground: ground
     * (topped like the nearest land round it) under the land's top, air over it. Air only ever takes the Blight's own
     * blocks; ground goes only into air, plants, water or the Blight's blocks; never a block a player set or one in
     * {@code others}. Returns the blocks queued.
     */
    static int ruin(ServerLevel level, Hives hs, List<BlockPos> cells, it.unimi.dsi.fastutil.longs.LongSet others) {
        if (cells.isEmpty()) return 0;
        java.util.Set<Long> cols = new java.util.HashSet<>();
        int top = Integer.MIN_VALUE, bottom = Integer.MAX_VALUE;
        for (BlockPos p : cells) {
            cols.add(HiveRegrade.column(p.getX(), p.getZ()));
            top = Math.max(top, p.getY());
            bottom = Math.min(bottom, p.getY());
        }
        // The land round it: its ground's top and what it is made of, looked at with the Blight's blocks taken away.
        Map<Long, Integer> edge = new HashMap<>();
        Map<Long, BlockState[]> ground = new HashMap<>();
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        int from = Math.min(top + 1, level.getMaxBuildHeight() - 1), to = Math.max(level.getMinBuildHeight(), bottom - EDGE_DEEP);
        for (long col : cols) {
            int x = HiveRegrade.x(col), z = HiveRegrade.z(col);
            for (long n : new long[]{HiveRegrade.column(x + 1, z), HiveRegrade.column(x - 1, z), HiveRegrade.column(x, z + 1), HiveRegrade.column(x, z - 1)}) {
                if (cols.contains(n) || edge.containsKey(n)) continue;
                BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(HiveRegrade.x(n), from, HiveRegrade.z(n));
                if (!level.isLoaded(q)) continue;
                for (; q.getY() >= to; q.move(Direction.DOWN)) {
                    BlockState b = level.getBlockState(q);
                    if (b.isAir() || b.canBeReplaced() || b.is(BlockTags.LEAVES) || b.is(BlockTags.LOGS) || works(b) || Hives.leftover(b)
                            || Hives.blightMade(b) || !b.getFluidState().isEmpty() || placed.placed(q)) continue;
                    edge.put(n, q.getY());
                    ground.put(n, new BlockState[]{b, level.getBlockState(q.below()), level.getBlockState(q.below(4))});
                    break;
                }
            }
        }
        List<int[]> at = new ArrayList<>(cells.size());
        for (BlockPos p : cells) at.add(new int[]{p.getX(), p.getY(), p.getZ()});
        int[] depth = com.jams.relicforge.core.blight.works.HoldRuin.depths(at, edge);
        long[] edges = edge.keySet().stream().mapToLong(Long::longValue).toArray();
        Map<Long, BlockState[]> like = new HashMap<>(); // per column: the nearest land round it
        int sea = level.getSeaLevel();
        boolean wet = level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
        List<Hives.Regrade> out = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            BlockPos pos = cells.get(i);
            if (others.contains(pos.asLong()) || Hives.nearVoid(level, pos)) continue;
            if (depth[i] == com.jams.relicforge.core.blight.works.HoldRuin.AIR) {
                // Under the sea's line with water beside it, air would only fill with the sea: rock there instead.
                boolean flood = wet && pos.getY() < sea && Direction.Plane.HORIZONTAL.stream().anyMatch(dir -> !level.getFluidState(pos.relative(dir)).isEmpty());
                out.add(new Hives.Regrade(pos, flood ? rock(level, pos) : Blocks.AIR.defaultBlockState()));
                continue;
            }
            long col = HiveRegrade.column(pos.getX(), pos.getZ());
            BlockState[] l = like.computeIfAbsent(col, c -> {
                long near = edges[0];
                double best = Double.MAX_VALUE;
                for (long n : edges) {
                    double d = (double) (HiveRegrade.x(n) - HiveRegrade.x(c)) * (HiveRegrade.x(n) - HiveRegrade.x(c))
                            + (double) (HiveRegrade.z(n) - HiveRegrade.z(c)) * (HiveRegrade.z(n) - HiveRegrade.z(c));
                    if (d < best) {
                        best = d;
                        near = n;
                    }
                }
                return ground.get(near);
            });
            BlockState rock = rock(level, pos);
            int d = depth[i];
            BlockState want = d == 0 ? l[0] : d <= 3 ? l[1] : l[2];
            BlockState b = earth(want) ? want.getBlock().defaultBlockState() : d == 0 && earth(l[1]) ? l[1].getBlock().defaultBlockState() : rock;
            if (d > 0 && (b.is(Blocks.GRASS_BLOCK) || b.is(Blocks.MYCELIUM) || b.is(Blocks.PODZOL))) b = Blocks.DIRT.defaultBlockState();
            out.add(new Hives.Regrade(pos, b));
        }
        out.sort(java.util.Comparator.comparingInt(r -> r.pos().getY()));
        for (Hives.Regrade r : out) hs.regrade(r);
        return out.size();
    }

    /** Ground the healed land may be made of: earth and rock, never ore or anything built. */
    private static boolean earth(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.END_STONE) || s.is(Blocks.CLAY)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE)
                || s.is(BlockTags.NYLIUM) || s.is(Blocks.SOUL_SAND) || s.is(Blocks.SOUL_SOIL) || s.is(Blocks.PACKED_ICE);
    }

    /** The rock deep under the healed land: the dimension's own. */
    private static BlockState rock(ServerLevel level, BlockPos p) {
        if (level.dimension() == net.minecraft.world.level.Level.NETHER) return Blocks.NETHERRACK.defaultBlockState();
        if (level.dimension() == net.minecraft.world.level.Level.END) return Blocks.END_STONE.defaultBlockState();
        return (p.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
    }

    /** One block of a dead Siphon's ore seam. */
    private static BlockState ore(HiveRegrade.Ore o, BlockPos p, boolean nether, BlockState rock) {
        boolean deep = p.getY() < 0;
        Block b = switch (o) {
            case ROCK -> rock.getBlock();
            case COAL -> deep ? Blocks.DEEPSLATE_COAL_ORE : Blocks.COAL_ORE;
            case IRON -> deep ? Blocks.DEEPSLATE_IRON_ORE : Blocks.IRON_ORE;
            case COPPER -> deep ? Blocks.DEEPSLATE_COPPER_ORE : Blocks.COPPER_ORE;
            case GOLD -> nether ? Blocks.NETHER_GOLD_ORE : deep ? Blocks.DEEPSLATE_GOLD_ORE : Blocks.GOLD_ORE;
            case REDSTONE -> deep ? Blocks.DEEPSLATE_REDSTONE_ORE : Blocks.REDSTONE_ORE;
            case LAPIS -> deep ? Blocks.DEEPSLATE_LAPIS_ORE : Blocks.LAPIS_ORE;
            case DIAMOND -> deep ? Blocks.DEEPSLATE_DIAMOND_ORE : Blocks.DIAMOND_ORE;
            case EMERALD -> deep ? Blocks.DEEPSLATE_EMERALD_ORE : Blocks.EMERALD_ORE;
            case QUARTZ -> Blocks.NETHER_QUARTZ_ORE;
            case ANCIENT_DEBRIS -> Blocks.ANCIENT_DEBRIS;
        };
        return b.defaultBlockState();
    }

    /** Every cell of the Works of the living Hives near {@code dead} (rf482): what its collapse must leave standing. */
    static it.unimi.dsi.fastutil.longs.LongOpenHashSet othersCells(ServerLevel level, Hives hs, Hives.Hive dead) {
        it.unimi.dsi.fastutil.longs.LongOpenHashSet out = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (Hives.Hive o : hs.all()) {
            if (o == dead || !o.heart.closerThan(dead.heart, 256)) continue;
            for (Work w : o.works.values()) {
                for (Cell c : cells(level, o, w)) if (c.part.built || c.part == Part.FILL) out.add(BlockPos.asLong(o.heart.getX() + c.x, o.heart.getY() + c.y, o.heart.getZ() + c.z));
            }
        }
        return out;
    }

    static void forget(Hives.Hive h) {
        PLANS.remove(h.id);
        CELLS.keySet().removeIf(k -> k.startsWith(h.id + ":"));
        PARTS.keySet().removeIf(k -> k.startsWith(h.id + ":"));
        CONDUITS.keySet().removeIf(k -> k.startsWith(h.id + ":"));
        SHELVES.remove(h.id);
        Echoes.forget(h);
    }

    /** Debug (rf216): feeds the Hive enough for every Work. */
    public static void feedForAll(ServerLevel level, Hives.Hive h) {
        h.food = Math.max(h.food, HivePlan.MAST_FOOD);
        Hives.of(level).setDirty();
    }

    /** Debug: builds every Work the Hive may have now, at once. */
    public static int finish(ServerLevel level, Hives.Hive h) {
        Hives hs = Hives.of(level);
        long now = level.getGameTime();
        int set = 0;
        for (int round = 0; round < HivePlan.Kind.values().length + 1; round++) {
            build(level, hs, h, now);
            for (Work w : h.works.values()) {
                w.cursor = 0;
                w.placed = w.right = w.solid = 0;
                // Two passes: scaffold, then the blocks themselves; a third to see it stands.
                for (int pass = 0; pass < 3; pass++) {
                    int[] budget = {Integer.MAX_VALUE};
                    sweep(level, hs, h, w, budget, Integer.MAX_VALUE);
                    set += Integer.MAX_VALUE - budget[0];
                }
            }
        }
        return set;
    }
}
