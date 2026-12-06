package com.jams.relicforge.interstice;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.Cured;
import com.jams.relicforge.blight.Couriers;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.blight.spine.Spine;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.interstice.Plating;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.entity.AnnexConstruct;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Blight's road in the world (Nether/End expansion 4.5, step 6; the rules are {@link Plating}'s). The front follows
 * the strongest overworld Hive's strain; segments under it near a player are built (the bundle's outer blocks turned to
 * ribbed Annex plating, two lit knots on top) and taken down again when the front pulls back or someone cuts them
 * clean. Breaking a segment's knots cuts it clean: Lattice Filings, the {@code PLATING} step, and a couple of days
 * before it can grow back. Plating broken elsewhere grows back like fibre. Clamps (small Annex Constructs) keep to the
 * knots; on Convergence days Couriers walk the Annex's own Strand. Plating never touches the rooms (rev 3).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlightRoad {
    private BlightRoad() {}

    /** Ticks between looks, how far round each player segments are built, and how many go up or down per look. */
    static final int EVERY = 40, NEAR = 96, OPS = 2;
    /** How often the front moves (and its readout goes to the Interstice's players). */
    static final int FRONT_EVERY = 1200;
    /** Clamps: how near a player their knots must be, how many round one player, the chance a look adds one, and how far
     *  from every player before they go. */
    static final int CLAMP_NEAR = 48, CLAMPS_MOST = 3, CLAMP_GONE = 160;
    static final double CLAMP_CHANCE = 0.25;
    /** Couriers on the Annex's Strand: how near it a player must be, and how far along from them one sets out. */
    static final int COURIER_NEAR = 96, COURIER_OUT_MIN = 24, COURIER_OUT_MAX = 48;

    private static double sentFront = -1;

    static final int ANNEX = Aspect.ANNEX.ordinal();

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != Level.END) return;
        long now = level.getGameTime();
        if (now % EVERY != 19 || !ServerConfig.intersticeStrands()) return;
        IntersticeData d = IntersticeData.of(level.getServer());
        if (now % FRONT_EVERY == 19 || d.frontAt() < 0) front(level, d, now);
        if (level.players().isEmpty()) return;
        int ops = OPS;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            List<long[]> near = new ArrayList<>();
            ops = tend(level, d, p, now, ops, near);
            clamps(level, d, p, near);
        }
        couriers(level, now);
    }

    // ---- the front ---------------------------------------------------------------------------------------------------

    /** The strongest overworld Hive's strain now. */
    static int worldStrain(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        long t = ow.getGameTime();
        int best = 0;
        for (Hives.Hive h : Hives.of(ow).all()) best = Math.max(best, h.strain(t));
        return best;
    }

    private static void front(ServerLevel level, IntersticeData d, long now) {
        double f = d.front();
        if (d.frontAt() >= 0 && ServerConfig.intersticePlating()) f = Plating.step(f, Plating.target(worldStrain(level.getServer())), now - d.frontAt());
        d.front(f, now);
        d.forgetCleaned(now - Plating.GRACE);
        if (Math.abs(f - sentFront) >= 0.02) {
            sentFront = f;
            for (ServerPlayer p : level.players()) IntersticePacket.sendTo(p);
        }
        // Clamps nobody is near any more go back where they came from.
        for (AnnexConstruct a : level.getEntities(ModEntities.ANNEX_CONSTRUCT.get(), a -> a.guard() != null)) {
            if (level.getNearestPlayer(a, CLAMP_GONE) == null) a.discard();
        }
    }

    // ---- building and taking down -------------------------------------------------------------------------------------

    /** Brings the segments round {@code p} into line with the front; notes the built ones within reach in {@code near}. */
    private static int tend(ServerLevel level, IntersticeData d, ServerPlayer p, long now, int ops, List<long[]> near) {
        StrandWeb web = IntersticeWorld.web(level.getSeed());
        Map<Long, Plating.Reach> reaches = Plating.reaches(web);
        boolean cured = Cured.is(level.getServer()), growing = ServerConfig.intersticePlating();
        int px = p.getBlockX(), pz = p.getBlockZ();
        for (StrandWeb.Strand s : web.strandsIn(px - NEAR, pz - NEAR, px + NEAR, pz + NEAR, 0)) {
            Plating.Reach r = reaches.get(s.id);
            if (r == null) continue;
            int pu = s.alongZ ? pz : px;
            int k0 = Plating.segAt(s, Math.max(s.uFrom(), pu - NEAR)), k1 = Plating.segAt(s, Math.min(s.uTo(), pu + NEAR));
            if (k0 < 0 || k1 < 0) continue;
            for (int k = k0; k <= k1; k++) {
                long key = Plating.key(s, k);
                boolean has = d.built().contains(key);
                boolean under = Plating.plated(s, r, k, d.front()) && !(cured && s.room == Room.OVERWORLD);
                boolean want = Plating.standing(under, d.cleanAt(key), now) && (growing || has);
                if (has && Math.abs(mid(s, k) - pu) <= CLAMP_NEAR) near.add(new long[] {s.id, k});
                if (want == has || ops <= 0 || !loaded(level, s, k)) continue;
                if (want) {
                    build(level, s, k);
                    d.built().add(key);
                } else {
                    unbuild(level, d, s, k);
                    d.built().remove(key);
                }
                d.setDirty();
                ops--;
            }
        }
        return ops;
    }

    static int mid(StrandWeb.Strand s, int k) {
        return (Plating.segFrom(s, k) + Plating.segTo(s, k)) / 2;
    }

    private static boolean loaded(ServerLevel level, StrandWeb.Strand s, int k) {
        int[] b = s.box(1);
        int u0 = Plating.segFrom(s, k), u1 = Plating.segTo(s, k);
        int x0 = s.alongZ ? b[0] : u0, x1 = s.alongZ ? b[3] : u1, z0 = s.alongZ ? u0 : b[2], z1 = s.alongZ ? u1 : b[5];
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) if (!level.hasChunk(cx, cz)) return false;
        }
        return true;
    }

    /** Whether (x, y, z) is on the outside of {@code s}'s bundle (or its binding's rim). */
    static boolean surface(StrandWeb.Strand s, int x, int y, int z) {
        int u = s.alongZ ? z : x, v = s.alongZ ? x : z;
        int[] c = s.corner(u);
        int g = s.binding(u) ? 1 : 0;
        return v == c[0] - g || v == c[0] + s.width - 1 + g || y == c[1] - g || y == c[1] + s.width - 1 + g;
    }

    /** Every outer block of segment {@code k}: (x, y, z, code). */
    static void eachSurface(StrandWeb.Strand s, int k, StrandWeb.CellSink sink) {
        int[] b = s.box(1);
        int u0 = Plating.segFrom(s, k), u1 = Plating.segTo(s, k);
        int x0 = s.alongZ ? b[0] : u0, x1 = s.alongZ ? b[3] : u1, z0 = s.alongZ ? u0 : b[2], z1 = s.alongZ ? u1 : b[5];
        s.draw(x0, z0, x1, z1, (x, y, z, code) -> {
            if (surface(s, x, y, z)) sink.cell(x, y, z, code);
        });
    }

    /** Where knot {@code u}'s lit block sits: on the bundle's top middle (past a binding), or null in the cleared ring. */
    @Nullable
    static BlockPos knot(StrandWeb.Strand s, int u) {
        if (s.binding(u)) u++;
        int[] c = s.corner(u);
        int v = c[0] + s.width / 2, y = c[1] + s.width;
        int x = s.alongZ ? v : u, z = s.alongZ ? u : v;
        return StrandWeb.cleared(x, z) ? null : new BlockPos(x, y, z);
    }

    static BlockState plate(StrandWeb.Strand s, int u) {
        if (s.binding(u)) {
            return ModBlocks.BLIGHT_PILLAR.get().defaultBlockState().setValue(BlightBlocks.ASPECT, ANNEX)
                    .setValue(RotatedPillarBlock.AXIS, s.alongZ ? Direction.Axis.Z : Direction.Axis.X);
        }
        return ModBlocks.BLIGHT_PLATING.get().defaultBlockState().setValue(BlightBlocks.ASPECT, ANNEX);
    }

    static BlockState knotBlock() {
        return ModBlocks.BLIGHT_CONDUIT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, ANNEX).setValue(BlightConduitBlock.LIT, true);
    }

    static boolean plating(BlockState st) {
        return st.is(ModBlocks.BLIGHT_PLATING.get()) || st.is(ModBlocks.BLIGHT_PILLAR.get());
    }

    /** Wraps segment {@code k} in plating: its outer fibre and binding blocks, and its knots on top. */
    static void build(ServerLevel level, StrandWeb.Strand s, int k) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        eachSurface(s, k, (x, y, z, code) -> {
            m.set(x, y, z);
            if (!Splicers.strand(level.getBlockState(m))) return;
            level.setBlock(m, plate(s, s.alongZ ? z : x), Block.UPDATE_CLIENTS);
        });
        for (int u : Plating.knots(s, k)) {
            BlockPos at = knot(s, u);
            if (at != null && level.getBlockState(at).isAir()) level.setBlock(at, knotBlock(), Block.UPDATE_CLIENTS);
        }
    }

    /** Takes segment {@code k}'s plating down: the fibre and bindings back (holes in it mended), knots gone. */
    static void unbuild(ServerLevel level, IntersticeData d, StrandWeb.Strand s, int k) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        eachSurface(s, k, (x, y, z, code) -> {
            m.set(x, y, z);
            BlockState here = level.getBlockState(m);
            if (plating(here) || here.isAir()) level.setBlock(m, IntersticeWorld.cell(code), Block.UPDATE_CLIENTS);
        });
        for (int u : Plating.knots(s, k)) {
            BlockPos at = knot(s, u);
            if (at != null && level.getBlockState(at).is(ModBlocks.BLIGHT_CONDUIT.get())) level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        int u0 = Plating.segFrom(s, k), u1 = Plating.segTo(s, k);
        if (d.cuts().removeIf(c -> {
            BlockPos p = BlockPos.of(c.pos());
            int u = s.alongZ ? p.getZ() : p.getX();
            return u >= u0 && u <= u1 && s.holds(p.getX(), p.getY(), p.getZ());
        })) d.setDirty();
    }

    // ---- cutting back ------------------------------------------------------------------------------------------------

    /** The built segment {@code pos} belongs to (its bundle, or one of its knots), as {strand, k}; or null. */
    @Nullable
    static Object[] segmentAt(ServerLevel level, IntersticeData d, BlockPos pos, boolean knot) {
        StrandWeb web = IntersticeWorld.web(level.getSeed());
        for (StrandWeb.Strand s : web.strandsIn(pos.getX() - 2, pos.getZ() - 2, pos.getX() + 2, pos.getZ() + 2, 1)) {
            int u = s.alongZ ? pos.getZ() : pos.getX();
            int k = Plating.segAt(s, u);
            if (k < 0 || !d.built().contains(Plating.key(s, k))) continue;
            if (knot) {
                for (int ku : Plating.knots(s, k)) if (pos.equals(knot(s, ku))) return new Object[] {s, k};
            } else if (s.holds(pos.getX(), pos.getY(), pos.getZ())) return new Object[] {s, k};
        }
        return null;
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.END) return;
        BlockState st = event.getState();
        boolean knot = st.is(ModBlocks.BLIGHT_CONDUIT.get());
        if (!knot && !plating(st)) return;
        IntersticeData d = IntersticeData.of(level.getServer());
        Object[] seg = segmentAt(level, d, event.getPos(), knot);
        if (seg == null) return;
        StrandWeb.Strand s = (StrandWeb.Strand) seg[0];
        int k = (Integer) seg[1];
        ServerPlayer by = event.getPlayer() instanceof ServerPlayer sp ? sp : null;
        rouse(level, event.getPos(), by);
        if (!knot) {
            // Plating broken off grows back, like the fibre under it.
            long now = level.getGameTime();
            d.cut(new IntersticeData.Cut(event.getPos().asLong(), BlockStateParser.serialize(st),
                    now + Splicers.REGROW + level.getRandom().nextInt(Splicers.REGROW_SPREAD)));
            return;
        }
        BlockPos at = event.getPos().immutable();
        Block.popResource(level, at, new ItemStack(IntersticeRegistry.LATTICE_FILINGS.get(), 1 + level.getRandom().nextInt(2)));
        level.playSound(null, at, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
        // Once the block is gone: the last knot down cuts the segment clean.
        RelicScheduler.later(1, () -> {
            IntersticeData now = IntersticeData.of(level.getServer());
            if (!now.built().contains(Plating.key(s, k))) return;
            for (int ku : Plating.knots(s, k)) {
                BlockPos kp = knot(s, ku);
                if (kp != null && level.getBlockState(kp).is(ModBlocks.BLIGHT_CONDUIT.get())) return;
            }
            clean(level, now, s, k, at, by);
        });
    }

    /** Segment {@code k} cut clean: down it comes, Filings, the {@code PLATING} step, and the grace before it regrows. */
    static void clean(ServerLevel level, IntersticeData d, StrandWeb.Strand s, int k, BlockPos at, @Nullable ServerPlayer by) {
        unbuild(level, d, s, k);
        d.built().remove(Plating.key(s, k));
        d.cleaned(Plating.key(s, k), level.getGameTime());
        RandomSource rng = level.getRandom();
        Block.popResource(level, at, new ItemStack(IntersticeRegistry.LATTICE_FILINGS.get(), 2 + rng.nextInt(3)));
        int u = mid(s, k);
        int[] c = s.corner(u);
        double cx = (s.alongZ ? c[0] : u) + s.width / 2.0, cz = (s.alongZ ? u : c[0]) + s.width / 2.0;
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(cx, c[1] + s.width, cz), (float) Math.max(0.2, Math.max(s.alongZ ? 1.5 : 18, s.alongZ ? 18 : 1.5) * 1.5), 13); // was SCULK_SOUL
        level.playSound(null, at, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.5f, 0.5f);
        level.playSound(null, at, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.2f, 0.6f);
        if (by != null) {
            Spine.reach(Spine.present(by, Vec3.atCenterOf(at)), Step.PLATING);
            NetherEndDeeds.plating(level, s, at, by);
            com.jams.relicforge.blight.LedgerErrands.platingCut(by, s.id);
        }
        bySeam(level, d, s, k);
    }

    /** How long Hives found slowly in a room after plating is cut back by its Seam, and how much more slowly. */
    static final long CALM = 3 * Plating.DAY;
    public static final double CALM_SEEDING = 0.5;

    /** A segment cut clean by its Strand's Seam: the room that Seam opens into grows Hives slowly for a few days. */
    private static void bySeam(ServerLevel level, IntersticeData d, StrandWeb.Strand s, int k) {
        if (s.room != com.jams.relicforge.core.interstice.Room.OVERWORLD && s.room != com.jams.relicforge.core.interstice.Room.PLENUM) return;
        var seam = com.jams.relicforge.core.interstice.SeamPlan.of(s);
        int[] c = s.corner(mid(s, k));
        int u = mid(s, k);
        double x = s.alongZ ? c[0] : u, z = s.alongZ ? u : c[0];
        if (Math.hypot(seam.ix() - x, seam.iz() - z) > NetherEndDeeds.BY_SEAM) return;
        d.calm(s.room.name(), level.getGameTime() + CALM);
    }

    /** Whether Hives in {@code level} found slowly now (plating cut back by its room's Seam lately). */
    public static boolean calm(ServerLevel level) {
        String room = level.dimension() == Level.OVERWORLD ? "OVERWORLD" : level.dimension() == Level.NETHER ? "PLENUM" : null;
        return room != null && IntersticeData.of(level.getServer()).calmUntil(room) > level.getGameTime();
    }

    // ---- the Ledger -----------------------------------------------------------------------------------------------------

    /** Most Plating errands the board posts a day. */
    static final int PLATING_POSTED = 2;

    /**
     * The day's Plating errands (step 7): up to {@link #PLATING_POSTED} Strands the front has plated, picked by the day
     * (the Annex's own road among them), each at its middle.
     */
    public static List<com.jams.relicforge.core.blight.ledger.Board.Offer> platingOffers(MinecraftServer server, long day) {
        List<com.jams.relicforge.core.blight.ledger.Board.Offer> out = new ArrayList<>();
        ServerLevel end = server.getLevel(Level.END);
        if (end == null || !ServerConfig.intersticeStrands() || !ServerConfig.intersticePlating()) return out;
        StrandWeb web = IntersticeWorld.web(end.getSeed());
        Map<Long, Plating.Reach> reach = Plating.reaches(web);
        double front = IntersticeData.of(server).front();
        List<StrandWeb.Strand> plated = new ArrayList<>();
        for (StrandWeb.Strand s : web.strandsAround(0, 0, StrandWeb.ANNEX_RUN + Plating.MAX_HOPS + 1)) {
            Plating.Reach r = reach.get(s.id);
            if (r != null && Plating.fraction(r.hop(), front) > 0 && plated.stream().noneMatch(o -> o.id == s.id)) plated.add(s);
        }
        plated.sort(java.util.Comparator.comparingLong(s -> com.jams.relicforge.core.random.Seeds.combine(s.id, day)));
        for (StrandWeb.Strand s : plated.subList(0, Math.min(PLATING_POSTED, plated.size()))) {
            double[] m = s.point(0.5);
            out.add(com.jams.relicforge.core.blight.ledger.Errands.plating(day, s.id, roomName(s.room), (int) m[0], (int) m[1], (int) m[2],
                    reach.get(s.id).hop()));
        }
        return out;
    }

    /** What the Ledger calls a room a Strand runs to. */
    public static String roomName(com.jams.relicforge.core.interstice.Room r) {
        return switch (r) {
            case OVERWORLD -> "the overworld";
            case ANNEX -> "the Annex";
            case PLENUM -> "the Plenum";
            default -> com.jams.relicforge.core.blight.ledger.Errands.level(r.name().toLowerCase(java.util.Locale.ROOT)).replaceFirst("^The ", "the ");
        };
    }

    /** Someone broke plating: the Clamps round it turn on them. */
    static void rouse(ServerLevel level, BlockPos at, @Nullable ServerPlayer by) {
        if (by == null || by.isCreative() || by.isSpectator()) return;
        for (AnnexConstruct a : level.getEntitiesOfClass(AnnexConstruct.class, new AABB(at).inflate(32), a -> a.guard() != null)) {
            if (a.getTarget() == null) a.setTarget(by);
        }
    }

    // ---- Clamps ------------------------------------------------------------------------------------------------------

    private static void clamps(ServerLevel level, IntersticeData d, ServerPlayer p, List<long[]> near) {
        RandomSource rng = level.getRandom();
        if (near.isEmpty() || rng.nextDouble() >= CLAMP_CHANCE) return;
        int have = level.getEntitiesOfClass(AnnexConstruct.class, p.getBoundingBox().inflate(64), a -> a.guard() != null).size();
        if (have >= CLAMPS_MOST) return;
        long[] pick = near.get(rng.nextInt(near.size()));
        StrandWeb web = IntersticeWorld.web(level.getSeed());
        StrandWeb.Strand s = null;
        for (StrandWeb.Strand t : web.strandsIn(p.getBlockX() - NEAR, p.getBlockZ() - NEAR, p.getBlockX() + NEAR, p.getBlockZ() + NEAR, 0)) {
            if (t.id == pick[0]) s = t;
        }
        if (s == null) return;
        List<Integer> ks = Plating.knots(s, (int) pick[1]);
        if (ks.isEmpty()) return;
        BlockPos kp = knot(s, ks.get(rng.nextInt(ks.size())));
        if (kp == null || kp.distSqr(p.blockPosition()) < 16 * 16) return;
        // Beside its knot, on the plated top.
        BlockPos at = s.alongZ ? kp.offset(0, 0, 2) : kp.offset(2, 0, 0);
        if (!Splicers.stands(level, at) && !(level.getBlockState(at).isAir() && plating(level.getBlockState(at.below())))) return;
        int strain = Couriers.meets(level, at, Integer.MAX_VALUE);
        AnnexConstruct a = AnnexConstruct.make(level, at, rng.nextLong(), strain);
        if (a != null) a.clamp(kp);
    }

    // ---- Couriers on the Annex's Strand -------------------------------------------------------------------------------

    /** On a Convergence day, now and then a Courier sets out along the Annex's Strand near someone in the Interstice. */
    private static void couriers(ServerLevel level, long now) {
        if (!ServerConfig.intersticePlating() || now % SpineRules.COURIER_EVERY >= EVERY) return;
        List<int[]> arcing = Couriers.arcing(level.getServer());
        if (arcing.isEmpty()) return;
        int[] c = arcing.get(level.getRandom().nextInt(arcing.size()));
        StrandWeb web = IntersticeWorld.web(level.getSeed());
        RandomSource rng = level.getRandom();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            int out = level.getEntitiesOfClass(AnnexConstruct.class, p.getBoundingBox().inflate(128), a -> a.errandOf() >= 0).size();
            if (out >= SpineRules.couriersOut(1)) continue;
            int px = p.getBlockX(), pz = p.getBlockZ();
            for (StrandWeb.Strand s : web.strandsIn(px - COURIER_NEAR, pz - COURIER_NEAR, px + COURIER_NEAR, pz + COURIER_NEAR, 0)) {
                if (s.room != Room.ANNEX) continue;
                // It comes from further out than you and walks past you toward the Knot.
                int pu = s.alongZ ? pz : px;
                boolean knotLow = Math.abs(s.u(0)) < Math.abs(s.u(1));
                int u = pu + (knotLow ? 1 : -1) * (COURIER_OUT_MIN + rng.nextInt(COURIER_OUT_MAX - COURIER_OUT_MIN + 1));
                if (u < s.uFrom() + 8 || u > s.uTo() - 8) continue;
                BlockPos at = Splicers.top(s, u);
                if (at == null || !level.isLoaded(at) || !level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()) continue;
                BlockPos to = toward(s, knotLow);
                AnnexConstruct a = AnnexConstruct.make(level, at, rng.nextLong(), Couriers.meets(level, at, c[1]));
                if (a == null) continue;
                a.courier(to, c[0]);
                level.playSound(null, at, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2f, 0.5f);
                break;
            }
        }
    }

    /** The end of {@code s} nearer the Knot: where its Couriers are headed (short of the cleared ring round it). */
    static BlockPos toward(StrandWeb.Strand s, boolean low) {
        int step = low ? 1 : -1;
        int u = low ? s.uFrom() : s.uTo();
        for (int n = 0; n < 400; n++, u += step) {
            int[] c = s.corner(u);
            int x = s.alongZ ? c[0] : u, z = s.alongZ ? u : c[0];
            if (!StrandWeb.cleared(x, z)) break;
        }
        BlockPos top = Splicers.top(s, u + step * 4);
        return top == null ? BlockPos.ZERO : top;
    }
}
