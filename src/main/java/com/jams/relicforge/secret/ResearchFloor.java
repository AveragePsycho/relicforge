package com.jams.relicforge.secret;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.core.research.Finding;
import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.research.ResearchData;
import com.jams.relicforge.secret.lab.LabBlock;
import com.jams.relicforge.secret.lab.LabRegistry;
import com.jams.relicforge.secret.lab.VatBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Research Floor (secrets step 4, design "The Research Floor and Containment"): its own quiet dimension, built once
 * from {@link ResearchPlan} the first time anyone arrives, and never shuffled or broken (the building holds it still).
 * Reached by a Staff Lift in the Lobby's border walls once the world's Research seal is open; the lift on the floor
 * takes you back to the one you came by. The specimen tags in the Records room name players' latest Findings, the
 * filing cabinets hold copies of every card anyone has seen ({@link WorldSecrets#records}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ResearchFloor {
    private ResearchFloor() {}

    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, RelicForge.id("research_floor"));
    /** Where the plan's corner stands in the dimension. */
    public static final BlockPos ORIGIN = new BlockPos(-40, 63, -29);
    /** Where a player came from (dimension and position), to go back by the lift. */
    static final String FROM = "relicforge_research_from";

    static {
        DimensionTravel.register(LEVEL, p -> Vec3.atBottomCenterOf(world(ResearchPlan.PLAN.arrival)));
    }

    /** The plan's local position in the world. */
    public static BlockPos world(int[] local) {
        return ORIGIN.offset(local[0], local[1], local[2]);
    }

    public static boolean is(Level level) {
        return level.dimension() == LEVEL;
    }

    /** The id of the world's Research seal (the first big seal), or -1. */
    public static int seal(MinecraftServer server) {
        SecretWeb w = WorldSecrets.web(server);
        for (SecretWeb.Seal s : w.seals) if (s.kind() == SealKind.RESEARCH_DOOR) return s.id();
        return -1;
    }

    /** Whether the lifts go down: the Research seal is open. */
    public static boolean reachable(MinecraftServer server) {
        int s = seal(server);
        return s >= 0 && WorldSecrets.open(server, s);
    }

    // --- coming and going --------------------------------------------------------------------------

    /** {@code p} takes the Staff Lift at {@code lift} down to the floor. */
    public static void enter(ServerPlayer p, BlockPos lift) {
        ServerLevel to = p.server.getLevel(LEVEL);
        if (to == null) return;
        build(to);
        CompoundTag from = new CompoundTag();
        from.putString("Dim", p.level().dimension().location().toString());
        from.putLong("Pos", lift.asLong());
        p.getPersistentData().put(FROM, from);
        DimensionTravel.soon(p, () -> DimensionTravel.send(p, LEVEL, Vec3.atBottomCenterOf(world(ResearchPlan.PLAN.arrival)), 180), "staff lift");
        p.level().playSound(null, lift, com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.BLOCKS, 0.6f, 1.2f);
    }

    /**
     * {@code p} takes the lift back up. "A working lab" step 5: while a lens array's beam stands, the lift is charged and
     * takes everyone in the car with them, each back the way they came.
     */
    public static void leave(ServerPlayer p) {
        leaveOne(p);
        if (!is(p.level()) || !FloorWorks.liftCharged(p.serverLevel())) return;
        for (ServerPlayer o : p.serverLevel().players())
            if (o != p && !o.isSpectator() && o.distanceToSqr(p) < 9) leaveOne(o);
    }

    /** {@code p} takes the lift back up: out of the lift they came in by (or home, if that's gone). */
    private static void leaveOne(ServerPlayer p) {
        CompoundTag from = p.getPersistentData().getCompound(FROM);
        ResourceKey<Level> dim = from.contains("Dim")
                ? ResourceKey.create(Registries.DIMENSION, new net.minecraft.resources.ResourceLocation(from.getString("Dim"))) : null;
        ServerLevel back = dim == null ? null : p.server.getLevel(dim);
        if (back == null) {
            DimensionTravel.soon(p, () -> DimensionTravel.returnHome(p), "staff lift");
            return;
        }
        BlockPos lift = BlockPos.of(from.getLong("Pos"));
        BlockState st = back.getBlockState(lift);
        Direction out = st.hasProperty(StaffLiftBlock.FACING) ? st.getValue(StaffLiftBlock.FACING) : Direction.NORTH;
        Vec3 at = Vec3.atBottomCenterOf(lift.relative(out));
        DimensionTravel.soon(p, () -> DimensionTravel.send(p, dim, at, out.toYRot()), "staff lift");
    }

    // --- building ----------------------------------------------------------------------------------

    /**
     * Whether the floor has been built in this world: which version of the plan, the world secret's seed it was laid out
     * from, and how far a build in hand has got (the next chunk of {@link #order}, -1 when it's done).
     */
    static final class Built extends SavedData {
        static final int VERSION = 24;   // 24: Containment's door tells how many cells are on file (Withheld V7); 23: rigs redesigned (one hero, rolled satellites), stacked tanks; 22: the old single-block equipment rooms each hold one rig (RoomRigs); 21: room machines on the mains (lens array, loom press, small machines; a working lab step 4); 20: line machines get writs and output hoppers (a working lab step 3); 19: boilers are Kilns fed from hoppers (a working lab step 2); 18: the House mains (conduits, mains valves; a working lab step 1); 17: plant galleries sealed at bulkheads short of the edge; 16: the scale model in its own survey room; 15: districts re-grow on the shift, maze knit across (step 5); 14: production halls (alien lab step 4); 13: cohesion pass (one House palette, room thresholds); 12: the grown maze (alien lab step 2); 11: the alien lab's alloy and equipment (Jams 2026-11-02, step 1); 10: the funky pieces (step 5: rooms that fold); 9: the building's shift (Jams 2026-11-02, step 4: layouts saved, re-filed daily); 8: the unstable floor's layout (Jams 2026-11-02, step 3); 7: the runes are real House carvings (Jams); 6: runes and House Script (Jams 2026-11-02); 5: the Archive (endless filing room); 2: step 5's service lift in the testing wing door; 3: the grand floor (plan 3); 4: Jams's polish (office, gallery, doorways)
        int version;
        long seed;
        int next = -1;
        /** Whether the build in hand is over an older floor (whose leftovers are cleared). */
        boolean rebuild;
        /** The layout standing now (step 4): the secret it was laid out from, its shift, each socket's wing and rooms. */
        long layoutSeed;
        int shift;
        int[] wings;
        long[] rooms;
        /** The last day the building's shift came round (it comes round once a day, at {@link #REFILE_TIME}). */
        long day;
        /** A re-filing in hand: the sockets whose wings are moving (shuttered), and the chunks being rebuilt (of {@link #order}). */
        int moving;
        int[] dirty;
        /** The lagging door (step 5): a way into socket {@code lagFrom} still opens onto the wing now in {@code lagTo}, once. */
        int lagFrom = -1, lagTo = -1;

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putInt("Version", version);
            tag.putLong("Seed", seed);
            tag.putInt("Next", next);
            tag.putBoolean("Rebuild", rebuild);
            if (wings != null) {
                tag.putLong("LayoutSeed", layoutSeed);
                tag.putInt("Shift", shift);
                tag.putIntArray("Wings", wings);
                tag.putLongArray("Rooms", rooms);
            }
            tag.putLong("Day", day);
            tag.putInt("Moving", moving);
            if (dirty != null) tag.putIntArray("Dirty", dirty);
            tag.putInt("LagFrom", lagFrom);
            tag.putInt("LagTo", lagTo);
            return tag;
        }

        static Built load(CompoundTag tag) {
            Built b = new Built();
            b.version = tag.getInt("Version");
            b.seed = tag.getLong("Seed");
            b.next = tag.contains("Next") ? tag.getInt("Next") : -1;
            b.rebuild = tag.getBoolean("Rebuild");
            if (tag.contains("Wings")) {
                b.layoutSeed = tag.getLong("LayoutSeed");
                b.shift = tag.getInt("Shift");
                b.wings = tag.getIntArray("Wings");
                b.rooms = tag.getLongArray("Rooms");
            }
            b.day = tag.getLong("Day");
            b.moving = tag.getInt("Moving");
            b.dirty = tag.contains("Dirty") ? tag.getIntArray("Dirty") : null;
            b.lagFrom = tag.contains("LagFrom") ? tag.getInt("LagFrom") : -1;
            b.lagTo = tag.contains("LagTo") ? tag.getInt("LagTo") : -1;
            return b;
        }
    }

    static Built built(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Built::load, Built::new, "relicforge_research_floor");
    }

    // --- the plan in use -----------------------------------------------------------------------------

    private static long planSeed;
    /** What the plan in use was made from (the secret, and the saved layout if there is one). */
    private static String planKey;

    /**
     * The floor laid out from this world's secret (Jams 2026-11-02, the unstable floor): rolled again when the secret
     * rolls (a season turn), and set as ResearchPlan.PLAN for everything that reads the floor.
     */
    public static ResearchPlan plan(MinecraftServer server) {
        long seed = WorldSecrets.seed(server);
        ServerLevel level = server.getLevel(LEVEL);
        Built b = level == null ? null : built(level);
        boolean saved = b != null && b.wings != null && b.layoutSeed == seed;
        String key = saved ? seed + ":" + b.shift + ":" + java.util.Arrays.toString(b.wings) + ":" + java.util.Arrays.toString(b.rooms) : seed + ":roll";
        if (!key.equals(planKey)) {
            FloorLayout l = saved ? FloorLayout.load(seed, b.shift, b.wings, b.rooms) : null;
            use(l == null ? FloorLayout.roll(seed, 0) : l);
            planSeed = seed;
            planKey = key;
        }
        return ResearchPlan.PLAN;
    }

    private static void use(FloorLayout l) {
        ResearchPlan.PLAN = ResearchPlan.of(l);
        signsAt = null;
        order = null;
        HouseRunes.forget();
    }

    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        plan(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        planKey = null;
        ResearchPlan.PLAN = ResearchPlan.FIRST;
        signsAt = null;
        order = null;
        HouseRunes.forget();
    }

    // --- building, a few chunks a tick -----------------------------------------------------------------

    /** The plan's chunks (x, z of each, plan-local block coordinates of its corner), nearest the arrival first. */
    private static List<int[]> order;

    private static List<int[]> order(ResearchPlan plan) {
        if (order != null) return order;
        List<int[]> out = new ArrayList<>();
        int bx = Math.floorMod(ORIGIN.getX(), 16), bz = Math.floorMod(ORIGIN.getZ(), 16);
        for (int x = -bx; x < plan.xs; x += 16) for (int z = -bz; z < plan.zs; z += 16) out.add(new int[] {x, z});
        int ax = plan.arrival[0], az = plan.arrival[2];
        out.sort(java.util.Comparator.comparingInt(c -> Math.abs(c[0] + 8 - ax) + Math.abs(c[1] + 8 - az)));
        return order = out;
    }

    /** Chunks built a tick while a build is in hand; and at once, when someone is on their way down. */
    static final int PER_TICK = 2, ON_ARRIVAL = 24;

    /** Builds the floor if it isn't yet (or is an older plan), then mends or breaks the cells as Containment says. */
    public static void build(ServerLevel level) {
        build(level, ON_ARRIVAL);
    }

    static void build(ServerLevel level, int budget) {
        ResearchPlan plan = plan(level.getServer());
        Built b = built(level);
        if (b.version != Built.VERSION || b.seed != planSeed) {
            // A new floor (or a new layout of it): start over, the old one's leftovers cleared as the chunks come round.
            b.rebuild = b.version > 0;
            b.version = Built.VERSION;
            b.seed = planSeed;
            b.next = 0;
            b.moving = 0;
            b.dirty = null;
            b.lagFrom = b.lagTo = -1;
            b.layoutSeed = planSeed;
            b.shift = plan.layout.shift;
            b.wings = plan.layout.wings();
            b.rooms = plan.layout.roomSeeds();
            b.day = day(level);
            b.setDirty();
            planKey = planSeed + ":" + b.shift + ":" + java.util.Arrays.toString(b.wings) + ":" + java.util.Arrays.toString(b.rooms);
            HouseRunes.carve(level, true);
            Security.reset(level);
            step(level, b, plan, budget);
            for (ServerPlayer p : List.copyOf(level.players()))
                p.teleportTo(level, Vec3.atBottomCenterOf(world(plan.arrival)).x, world(plan.arrival).getY(), Vec3.atBottomCenterOf(world(plan.arrival)).z, 180, 0);
        } else if (b.next >= 0) step(level, b, plan, budget);
        Containment d = Containment.of(level.getServer());
        if (b.next >= 0) return;   // (the cells are seen to once it's all up)
        if (due(level, b)) {
            refile(level, b, plan);
            return;
        }
        if (d.mend) {
            d.mend = false;
            d.setDirty();
            for (ResearchPlan.Cell c : plan.cells) glass(level, c, true);
        }
        if (d.out >= 0 && d.broken) glass(level, plan.cells.get(d.out), false);
    }

    /** Builds up to {@code budget} more chunks of the floor; when the last is up, its tags, cells and carvings. */
    private static void step(ServerLevel level, Built b, ResearchPlan plan, int budget) {
        List<int[]> chunks = order(plan);
        int total = b.dirty != null ? b.dirty.length : chunks.size();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int n = 0; n < budget && b.next >= 0 && b.next < total; n++) {
            int[] c = chunks.get(b.dirty != null ? b.dirty[b.next++] : b.next++);
            String dim = level.dimension().location().toString();
            boolean reserved = com.jams.relicforge.core.withheld.Reserves.overlaps(dim, ORIGIN.getX() + c[0], ORIGIN.getZ() + c[1],
                    ORIGIN.getX() + c[0] + 15, ORIGIN.getZ() + c[1] + 15);
            for (int y = plan.bottom; y < ResearchPlan.Y; y++)
                for (int z = Math.max(0, c[1]); z < Math.min(plan.zs, c[1] + 16); z++)
                    for (int x = Math.max(0, c[0]); x < Math.min(plan.xs, c[0] + 16); x++) {
                        if (b.moving != 0 && shutter(plan, b.moving, x, y, z)) continue;   // (the shutters stay down till it's done)
                        BlockPos at = ORIGIN.offset(x, y, z);
                        if (reserved && com.jams.relicforge.core.withheld.Reserves.covers(dim, at.getX(), at.getY(), at.getZ())) continue;   // a Vault's ground
                        BlockState s = state(plan, x, y, z);
                        if (s == null && b.rebuild) s = air;   // an older plan's leftovers
                        if (s == null || s.isAir() && level.getBlockState(at).isAir()) continue;   // (most of it is air already)
                        level.setBlock(at, s, Block.UPDATE_CLIENTS);
                    }
            for (ResearchPlan.Cell cell : plan.cells) {
                if (cell.valve() == null) continue;
                if (level.getBlockEntity(world(cell.valve())) instanceof ContainmentValveBlockEntity v) v.cell = cell.index();
            }
        }
        // Whatever's built and loaded gets its words and its carvings now.
        signs(level);
        if (b.moving == 0) HouseRunes.carve(level, false);   // (a re-filing's carvings are cut fresh at its end)
        if (b.next >= total) {
            b.next = -1;
            b.rebuild = false;
            b.dirty = null;
            if (b.moving != 0) refiled(level, b, plan);
            tags(level);
        }
        b.setDirty();
    }

    // --- the building's shift (Jams 2026-11-02, step 4) -------------------------------------------------

    /** The hour of the day the building re-files itself (midnight). */
    static final long REFILE_TIME = 18000;
    /** What the shutters at a moving wing's edges are. */
    static BlockState shutter() {
        return com.jams.relicforge.secret.lab.LabRegistry.ALLOY_TRIM.get().defaultBlockState();
    }

    /** The day it is by the building's clock: a new one starts at {@link #REFILE_TIME}. */
    static long day(ServerLevel level) {
        return Math.floorDiv(level.getServer().overworld().getDayTime() - REFILE_TIME, 24000L);
    }

    /** Whether the building's shift has come round, and nothing holds it (the alarm, a Head of Security up). */
    private static boolean due(ServerLevel level, Built b) {
        if (b.wings == null || b.next >= 0) return false;
        long today = day(level);
        if (today < b.day) {   // (the clock was put back)
            b.day = today;
            b.setDirty();
        }
        return today > b.day && Security.quiet(level);
    }

    /** Whether a re-filing in hand is going on (the House's lamps burn amber). */
    public static boolean refiling(ServerLevel level) {
        return built(level).moving != 0;
    }

    /**
     * The shift: every wing nobody is in moves to a new socket or is rolled again, behind shutters; only the chunks the
     * new layout changes are rebuilt, a few a tick. Whoever is in a wing stays in it, and their wing stays where it is.
     */
    private static void refile(ServerLevel level, Built b, ResearchPlan old) {
        b.day = day(level);
        b.setDirty();
        FloorLayout was = old.layout;
        if (was == null) return;
        boolean[] keep = new boolean[8];
        for (ServerPlayer p : level.players()) {
            int x = (int) Math.floor(p.getX()) - ORIGIN.getX(), z = (int) Math.floor(p.getZ()) - ORIGIN.getZ();
            for (FloorLayout.Socket s : was.sockets)
                if (x >= s.x0() - 1 && x <= s.x0() + FloorLayout.TILE && z >= s.z0() - 1 && z <= s.z0() + FloorLayout.TILE) keep[s.index()] = true;
        }
        FloorLayout now = FloorLayout.refile(was, planSeed, was.shift + 1, keep);
        int moving = 0;
        for (int s = 0; s < 8; s++) if (was.changed(now, s)) moving |= 1 << s;
        int[] lag = lagging(was, now, keep);
        b.lagFrom = lag[0];
        b.lagTo = lag[1];
        b.shift = now.shift;
        b.wings = now.wings();
        b.rooms = now.roomSeeds();
        planKey = planSeed + ":" + b.shift + ":" + java.util.Arrays.toString(b.wings) + ":" + java.util.Arrays.toString(b.rooms);
        use(now);
        ResearchPlan plan = ResearchPlan.PLAN;
        b.dirty = dirty(old, plan, order(plan));
        b.moving = moving;
        b.next = 0;
        b.rebuild = true;
        // The lamps go amber, the chime, the shutters come down; Security stands its old docks down.
        HouseRunes.alarm(level);
        chime(level, 0.8f);
        if (moving != 0) shutters(level, plan, moving, true);
        Security.reset(level);
        if (b.dirty.length == 0) {
            b.next = -1;
            b.dirty = null;
            refiled(level, b, plan);
        }
    }

    /** The re-filing is done: the shutters go up, the carvings are cut afresh, the lamps go back to their mood. */
    private static void refiled(ServerLevel level, Built b, ResearchPlan plan) {
        int moving = b.moving;
        b.moving = 0;
        if (moving != 0) shutters(level, plan, moving, false);
        HouseRunes.carve(level, true);
        HouseRunes.alarm(level);
        signs(level);
        chime(level, 1.2f);
        b.setDirty();
    }

    /**
     * The lagging door (Jams 2026-11-02, step 5): of the fixed wings that moved, one (by the shift) leaves a way in behind
     * it, at the socket it left, if something with a door stands there now. {from, to}, or {-1, -1}.
     */
    static int[] lagging(FloorLayout was, FloorLayout now, boolean[] keep) {
        List<int[]> can = new ArrayList<>();
        for (FloorLayout.Socket s : was.sockets) {
            if (keep[s.index()] || !s.wing().fixed()) continue;
            FloorLayout.Socket there = now.socket(s.wing());
            if (there == null || there.index() == s.index() || now.sockets.get(s.index()).wing() == FloorLayout.Wing.SEALED) continue;
            can.add(new int[] {s.index(), there.index()});
        }
        if (can.isEmpty()) return new int[] {-1, -1};
        return can.get((int) Math.floorMod(now.seed * 31 + now.shift, (long) can.size()));
    }

    // --- the funky pieces' folds (Jams 2026-11-02, step 5) ---------------------------------------------

    /** Where each player on the floor was last tick (plan-local), to tell which way they stepped. */
    private static final Map<UUID, double[]> LAST = new java.util.HashMap<>();

    /** Hands on anyone who has just stepped into a fold: the plan's own, and the lagging door while it lasts. */
    static void folds(ServerLevel level) {
        ResearchPlan plan = ResearchPlan.PLAN;
        Built b = built(level);
        ResearchPlan.Fold lag = b.lagFrom >= 0 && b.next < 0 && plan.layout != null ? plan.doorFold(b.lagFrom, b.lagTo) : null;
        java.util.Set<UUID> here = new java.util.HashSet<>();
        for (ServerPlayer p : level.players()) {
            here.add(p.getUUID());
            double x = p.getX() - ORIGIN.getX(), y = p.getY() - ORIGIN.getY(), z = p.getZ() - ORIGIN.getZ();
            double[] was = LAST.put(p.getUUID(), new double[] {x, y, z});
            if (was == null || p.isSpectator()) continue;
            ResearchPlan.Fold f = plan.fold(x, y, z, was[0], was[1], was[2]);
            if (f == null && lag != null && lag.takes(x, y, z, was[0], was[1], was[2])) {
                f = lag;
                b.lagFrom = b.lagTo = -1;   // (one trip)
                b.setDirty();
            }
            if (f == null) continue;
            double[] to = f.to(x, y, z);
            LAST.put(p.getUUID(), to);
            if (p.isPassenger()) p.stopRiding();
            // (absolute positions; the relative flags only make the client keep its speed and view, as the Archive's folds)
            double tx = ORIGIN.getX() + to[0], ty = ORIGIN.getY() + to[1], tz = ORIGIN.getZ() + to[2];
            if (f.turns() == 0)
                p.connection.teleport(tx, ty, tz, p.getYRot(), p.getXRot(), java.util.EnumSet.allOf(net.minecraft.world.entity.RelativeMovement.class));
            else p.connection.teleport(tx, ty, tz, p.getYRot() + 90f * f.turns(), p.getXRot(),
                    java.util.EnumSet.of(net.minecraft.world.entity.RelativeMovement.Y_ROT, net.minecraft.world.entity.RelativeMovement.X_ROT));
        }
        LAST.keySet().retainAll(here);
    }

    private static void chime(ServerLevel level, float pitch) {
        for (ServerPlayer p : level.players())
            level.playSound(null, p.blockPosition(), com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.BLOCKS, 1.2f, pitch);
    }

    /** The chunks (indices in {@code order}) where anything differs between the two plans. */
    static int[] dirty(ResearchPlan a, ResearchPlan b, List<int[]> order) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < order.size(); i++) {
            int[] c = order.get(i);
            boolean any = false;
            for (int y = Math.min(a.bottom, b.bottom); y < ResearchPlan.Y && !any; y++)
                for (int z = Math.max(0, c[1]); z < Math.min(b.zs, c[1] + 16) && !any; z++)
                    for (int x = Math.max(0, c[0]); x < Math.min(b.xs, c[0] + 16) && !any; x++)
                        any = a.at(x, y, z) != b.at(x, y, z) || a.buried(x, y, z) != b.buried(x, y, z) || a.dir(x, y, z) != b.dir(x, y, z);
            if (any) out.add(i);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Whether a plan position is on the edge of one of the {@code moving} sockets' tiles (where the shutters come down). */
    static boolean shutter(ResearchPlan plan, int moving, int x, int y, int z) {
        if (y < plan.bottom || y > ResearchPlan.FLOOR + 4 || plan.layout == null) return false;
        for (FloorLayout.Socket s : plan.layout.sockets) {
            if ((moving & 1 << s.index()) == 0) continue;
            int x0 = s.x0(), z0 = s.z0(), x1 = x0 + FloorLayout.TILE - 1, z1 = z0 + FloorLayout.TILE - 1;
            if (x < x0 || x > x1 || z < z0 || z > z1) continue;
            if (x == x0 || x == x1 || z == z0 || z == z1) return true;
        }
        return false;
    }

    /** The shutters round the moving wings' tiles: down where there's a way through, or up again as the plan has it. */
    private static void shutters(ServerLevel level, ResearchPlan plan, int moving, boolean down) {
        for (FloorLayout.Socket s : plan.layout.sockets) {
            if ((moving & 1 << s.index()) == 0) continue;
            int x0 = s.x0(), z0 = s.z0(), x1 = x0 + FloorLayout.TILE - 1, z1 = z0 + FloorLayout.TILE - 1;
            for (int y = plan.bottom; y <= ResearchPlan.FLOOR + 4; y++)
                for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                    if (x != x0 && x != x1 && z != z0 && z != z1) continue;
                    BlockPos at = ORIGIN.offset(x, y, z);
                    BlockState now = level.getBlockState(at);
                    if (down) {
                        if (now.isAir()) level.setBlock(at, shutter(), Block.UPDATE_CLIENTS);
                    } else {
                        BlockState want = state(plan, x, y, z);
                        if (want == null) want = Blocks.AIR.defaultBlockState();
                        if (now != want) level.setBlock(at, want, Block.UPDATE_CLIENTS);
                    }
                }
        }
        if (down) for (ServerPlayer p : level.players())
            level.playSound(null, p.blockPosition(), com.jams.relicforge.secret.BuildingSounds.BOLT, SoundSource.BLOCKS, 1f, 0.5f);
    }

    /** The scale model's lamps: a spark over it for everyone on the floor, where they stand. */
    static void lamps(ServerLevel level) {
        int[] m = ResearchPlan.PLAN.model;
        if (m == null || level.players().isEmpty()) return;
        int n = ResearchPlan.MODEL;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            double fx = (p.getX() - ORIGIN.getX()) / ResearchPlan.MODEL_SCALE, fz = (p.getZ() - ORIGIN.getZ()) / ResearchPlan.MODEL_SCALE;
            if (fx < 0 || fz < 0 || fx >= n || fz >= n) continue;
            SceneFx.tint(level, 0xFFD173, SceneVerb.RISE, SceneLook.TUBE_LIGHT, new Vec3(ORIGIN.getX() + m[0] + fx, ORIGIN.getY() + m[1] + 1.15, ORIGIN.getZ() + m[2] + fz), 0.45f, 1); // was dust
        }
    }

    /** The block a plan kind stands for (null: leave it as it is). */
    /**
     * Plan 3: puts a box of the floor (plan-local {x0, y0, z0, x1, y1, z1}) back as the plan has it, where it isn't
     * (the Security hall after the Head of Security stripped it). Block entities (valves, cabinets, tags) are left be.
     */
    public static void restore(ServerLevel level, int[] box) {
        ResearchPlan plan = ResearchPlan.PLAN;
        for (int y = Math.max(0, box[1] - 1); y <= Math.min(ResearchPlan.Y - 1, box[4] + 1); y++)
            for (int z = Math.max(0, box[2]); z <= Math.min(plan.zs - 1, box[5]); z++)
                for (int x = Math.max(0, box[0]); x <= Math.min(plan.xs - 1, box[3]); x++) {
                    BlockPos at = ORIGIN.offset(x, y, z);
                    if (!level.isLoaded(at) || level.getBlockEntity(at) != null) continue;
                    BlockState s = state(plan, x, y, z);
                    if (s == null) continue;
                    BlockState now = level.getBlockState(at);
                    if (now.getBlock() == s.getBlock()) continue;   // (a lamp lit or not, bars joined: as good as)
                    level.setBlock(at, s, Block.UPDATE_CLIENTS);
                }
        signs(level);
        HouseRunes.carve(level, false);   // (cuts lost with their blocks)
    }

    static BlockState state(ResearchPlan plan, int x, int y, int z) {
        Kind k = plan.at(x, y, z);
        if (plan.buried(x, y, z)) return null;
        return switch (k) {
            case VOID -> null;
            case AIR -> Blocks.AIR.defaultBlockState();
            // The alien lab (Jams 2026-11-02, step 1): dark House alloy, raw rock overhead, light in pools.
            case FLOOR -> LabRegistry.ALLOY_FLOOR.get().defaultBlockState();
            case TRIM, BASE, STRIP -> LabRegistry.ALLOY_TRIM.get().defaultBlockState();   // (strips: lit conduits, not lamp columns)
            case WALL -> LabRegistry.ALLOY.get().defaultBlockState();
            case CEILING, ROCK -> rock(x, y, z);
            case LIGHT -> LabRegistry.LAMP.get().defaultBlockState();
            case GLASS, CELL_GLASS -> Blocks.GLASS.defaultBlockState();
            case FROSTED, SKY_GLASS -> Blocks.TINTED_GLASS.defaultBlockState();
            case FRAME, VAULT -> LabRegistry.ALLOY.get().defaultBlockState();
            case CELL_FLOOR -> Blocks.BLACK_CONCRETE.defaultBlockState();
            case HIVE -> y == ResearchPlan.FLOOR ? ModBlocks.BLIGHT_COMB.get().defaultBlockState() : ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
            case HIVE_SPECIMEN -> ModBlocks.BLIGHT_SPECIMEN.get().defaultBlockState();
            case WATER -> Blocks.WATER.defaultBlockState();
            case TANK_FLOOR -> Blocks.DARK_PRISMARINE.defaultBlockState();
            case CABINET -> ModBlocks.RECORDS_CABINET.get().defaultBlockState().setValue(RecordsCabinetBlock.FACING, open(plan, x, y, z));
            case TAG -> Blocks.WARPED_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.EAST);
            case DESK -> Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, SlabType.TOP);
            case CHAIR -> Blocks.POLISHED_DEEPSLATE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST).setValue(StairBlock.HALF, Half.BOTTOM);
            case LECTERN -> Blocks.LECTERN.defaultBlockState();
            case CART -> Blocks.AIR.defaultBlockState();   // (the lab carts are gone: Jams 2026-10-31)
            case RUG -> Blocks.BLUE_WOOL.defaultBlockState();
            case RUG_EDGE -> Blocks.GRAY_WOOL.defaultBlockState();
            case BOOKSHELF -> Blocks.BOOKSHELF.defaultBlockState();
            case SEAT_N -> Blocks.POLISHED_DEEPSLATE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH).setValue(StairBlock.HALF, Half.BOTTOM);
            case SEAT_S -> Blocks.POLISHED_DEEPSLATE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH).setValue(StairBlock.HALF, Half.BOTTOM);
            case PLANT -> Blocks.POTTED_FERN.defaultBlockState();
            case DESK_LAMP -> Blocks.LANTERN.defaultBlockState();
            // The Archive (Jams 2026-10-31): the Lobby's carpet, paper, tiles and panels.
            case ARCHIVE_FLOOR -> ModBlocks.BACKROOMS_CARPET.get().defaultBlockState();
            case ARCHIVE_CEIL -> ModBlocks.BACKROOMS_CEILING.get().defaultBlockState();
            case ARCHIVE_WALL -> ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState()
                    .setValue(com.jams.relicforge.backrooms.WallpaperBlock.AXIS, plan.at(x, y, z + 1) == Kind.AIR || plan.at(x, y, z - 1) == Kind.AIR ? Direction.Axis.X : Direction.Axis.Z)
                    .setValue(com.jams.relicforge.backrooms.WallpaperBlock.TRIM, y == ResearchPlan.FLOOR + 1 ? com.jams.relicforge.backrooms.WallpaperBlock.Trim.BASE
                            : y == 6 ? com.jams.relicforge.backrooms.WallpaperBlock.Trim.CROWN : com.jams.relicforge.backrooms.WallpaperBlock.Trim.NONE);
            case ARCHIVE_LIGHT, ARCHIVE_FLICKER -> ModBlocks.FLUORESCENT_PANEL.get().defaultBlockState()
                    .setValue(com.jams.relicforge.backrooms.FluorescentPanelBlock.FLICKERS, k == Kind.ARCHIVE_FLICKER);
            case TESTING_DOOR -> Blocks.NETHERITE_BLOCK.defaultBlockState();
            case LIFT -> ModBlocks.STAFF_LIFT.get().defaultBlockState().setValue(StaffLiftBlock.FACING, Direction.NORTH);
            case LIFT_TOP -> ModBlocks.STAFF_LIFT.get().defaultBlockState().setValue(StaffLiftBlock.FACING, Direction.NORTH)
                    .setValue(StaffLiftBlock.HALF, DoubleBlockHalf.UPPER);
            case SERVICE_LIFT -> ModBlocks.SERVICE_LIFT.get().defaultBlockState().setValue(StaffLiftBlock.FACING, Direction.SOUTH);
            case SERVICE_LIFT_TOP -> ModBlocks.SERVICE_LIFT.get().defaultBlockState().setValue(StaffLiftBlock.FACING, Direction.SOUTH)
                    .setValue(StaffLiftBlock.HALF, DoubleBlockHalf.UPPER);
            case VALVE -> ModBlocks.CONTAINMENT_VALVE.get().defaultBlockState().setValue(ContainmentValveBlock.FACING, Direction.WEST);
            // Plan 3, the grand floor.
            case PILLAR, FRIEZE -> LabRegistry.ALLOY_TRIM.get().defaultBlockState();
            case DOCK_LIGHT, ROOF_LIGHT, SCREEN_BACK, RING_LIGHT -> LabRegistry.LAMP.get().defaultBlockState();
            case INLAY -> Blocks.CYAN_TERRACOTTA.defaultBlockState();
            case GLOW_INLAY -> Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
            case GLOW_RED -> Blocks.RED_STAINED_GLASS.defaultBlockState();
            case BALCONY, SUPPORT, BEAM, CAP -> LabRegistry.ALLOY.get().defaultBlockState();
            case RAIL -> Blocks.CYAN_STAINED_GLASS_PANE.defaultBlockState();
            case STAIRS -> Blocks.POLISHED_DEEPSLATE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.from2DDataValue((plan.dir(x, y, z) + 2) % 4))
                    .setValue(StairBlock.HALF, Half.BOTTOM);
            case COLUMN_GLASS -> Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
            case BUBBLER -> Blocks.SOUL_SAND.defaultBlockState();
            case PLINTH -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case CHAIN -> Blocks.CHAIN.defaultBlockState();
            case BLAST -> Blocks.NETHERITE_BLOCK.defaultBlockState();
            case SEAM, CRADLE -> LabRegistry.ALLOY_TRIM.get().defaultBlockState();
            case HAZARD -> Blocks.ORANGE_TERRACOTTA.defaultBlockState();   // (the House's amber, not our yellow-and-black)
            case HAZARD_DARK -> Blocks.POLISHED_BLACKSTONE.defaultBlockState();
            case DOCK -> Blocks.POLISHED_BLACKSTONE.defaultBlockState();
            case PANEL -> Blocks.DEEPSLATE_TILES.defaultBlockState();
            case GRATE -> Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF, Half.TOP);
            case BARS -> Blocks.IRON_BARS.defaultBlockState();
            case SILHOUETTE -> Blocks.BLACK_CONCRETE.defaultBlockState();
            case HIVE_LIGHT -> Blocks.OCHRE_FROGLIGHT.defaultBlockState();
            case SEC_FLOOR -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case SEC_WALL -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case SCREEN -> Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
            case SCREEN_RED -> Blocks.RED_STAINED_GLASS.defaultBlockState();
            case ALARM -> Blocks.REDSTONE_LAMP.defaultBlockState();
            // Jams 2026-11-02: the building's runes and its House Script.
            // The House's carvings are cut into these (HouseRunes), not part of the block.
            case RUNE -> LabRegistry.ALLOY.get().defaultBlockState();
            case RUNE_FLOOR, RUNE_PLATE -> LabRegistry.ALLOY_FLOOR.get().defaultBlockState();
            case RUNE_RED -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case RUNE_RING -> Blocks.IRON_BLOCK.defaultBlockState();
            case HOUSE_SIGN -> {
                ResearchPlan.HouseSign sg = sign(x, y, z);
                yield sg == null ? Blocks.AIR.defaultBlockState()
                        : ModBlocks.HOUSE_SIGN.get().defaultBlockState().setValue(HouseSignBlock.FACING, Direction.from2DDataValue((sg.face() + 2) % 4));
            }
            case VAT -> LabRegistry.VAT.get().defaultBlockState().setValue(LabBlock.FACING, open(plan, x, y, z));
            case VAT_TOP -> LabRegistry.VAT.get().defaultBlockState().setValue(LabBlock.FACING, open(plan, x, y - 1, z))
                    .setValue(VatBlock.HALF, DoubleBlockHalf.UPPER);
            case LATHE -> faced(LabRegistry.LATHE.get(), plan, x, y, z);
            case LINE_VALVE -> faced(LabRegistry.LINE_VALVE.get(), plan, x, y, z);
            case MAIN_VALVE -> faced(LabRegistry.MAIN_VALVE.get(), plan, x, y, z);
            // A boiler's fuel hopper faces into the boiler beside it (step 2).
            case OUTPUT -> Blocks.HOPPER.defaultBlockState();
            case HOPPER -> Blocks.HOPPER.defaultBlockState().setValue(net.minecraft.world.level.block.HopperBlock.FACING,
                    plan.at(x, y, z + 1) == ResearchPlan.Kind.FRAME ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH);
            case LOOM -> faced(LabRegistry.LOOM.get(), plan, x, y, z);
            case ASSEMBLER -> faced(LabRegistry.CRADLE.get(), plan, x, y, z);
            case JUNCTION -> faced(LabRegistry.JUNCTION.get(), plan, x, y, z);
            case LENS -> faced(LabRegistry.LENS.get(), plan, x, y, z);
            case SAMPLES -> faced(LabRegistry.RACK.get(), plan, x, y, z);
            case CONSOLE -> faced(LabRegistry.CONSOLE.get(), plan, x, y, z);
            case TANK -> faced(LabRegistry.TANK.get(), plan, x, y, z).setValue(com.jams.relicforge.secret.lab.TankBlock.PART,   // (stacks join: Jams 2026-11-05)
                    com.jams.relicforge.secret.lab.TankBlock.Part.of(plan.at(x, y - 1, z) == Kind.TANK, plan.at(x, y + 1, z) == Kind.TANK));
            case GRINDER -> faced(LabRegistry.GRINDER.get(), plan, x, y, z);
            case CHUTE -> faced(LabRegistry.CHUTE.get(), plan, x, y, z);
            // A belt runs along its line (north-south in its model).
            case BELT -> LabRegistry.BELT.get().defaultBlockState().setValue(LabBlock.FACING,
                    plan.at(x + 1, y, z) == Kind.BELT || plan.at(x - 1, y, z) == Kind.BELT ? Direction.EAST : Direction.NORTH);
        };
    }

    /** A piece of equipment facing the open floor beside it. */
    private static BlockState faced(Block b, ResearchPlan plan, int x, int y, int z) {
        return b.defaultBlockState().setValue(LabBlock.FACING, open(plan, x, y, z));
    }

    /** The raw rock the House cut its rooms from (Jams 2026-11-02): mostly deepslate, seams of tuff and basalt. */
    public static BlockState rock(int x, int y, int z) {
        long h = (x * 3129871L) ^ (z * 116129781L) ^ (y * 0x9E3779B9L);
        h = h * h * 42317861L + h * 11L;
        int n = (int) Math.floorMod(h >> 16, 20L);
        // Seams run in bands so the rock reads as strata, not static.
        int band = Math.floorMod((x + z * 2) / 5 + y, 7);
        if (band == 0 || n == 0) return Blocks.TUFF.defaultBlockState();
        if (band == 3 && n < 12) return Blocks.SMOOTH_BASALT.defaultBlockState();
        return n < 3 ? Blocks.COBBLED_DEEPSLATE.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState();
    }

    // --- runes and House Script (Jams 2026-11-02) ------------------------------------------------------

    /** A valve left alone springs back (ContainmentValveBlock.LET_GO): its cell's ring goes calm again. */
    static void letGo(ServerLevel level) {
        long now = level.getGameTime();
        for (ResearchPlan.Cell c : ResearchPlan.PLAN.cells) {
            if (c.valve() == null) continue;
            BlockPos p = world(c.valve());
            if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof ContainmentValveBlockEntity v)) continue;
            if (v.turns > 0 && now - v.lastTurn > ContainmentValveBlock.LET_GO) {
                v.turns = 0;
                v.setChanged();
                Containment d = Containment.of(level.getServer());
                HouseRunes.ring(level, c.index(), 0);
            }
        }
    }

    private static Map<Long, ResearchPlan.HouseSign> signsAt;

    /** The plan's sign at a local position, or null. */
    static ResearchPlan.HouseSign sign(int x, int y, int z) {
        if (signsAt == null) {
            Map<Long, ResearchPlan.HouseSign> m = new java.util.HashMap<>();
            for (ResearchPlan.HouseSign sg : ResearchPlan.PLAN.signs) m.put(BlockPos.asLong(sg.x(), sg.y(), sg.z()), sg);
            signsAt = m;
        }
        return signsAt.get(BlockPos.asLong(x, y, z));
    }

    /** Writes every plan sign's words into its block (after a build or a restore put the blocks back). */
    static void signs(ServerLevel level) {
        for (ResearchPlan.HouseSign sg : ResearchPlan.PLAN.signs) {
            BlockPos p = ORIGIN.offset(sg.x(), sg.y(), sg.z());
            if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof HouseSignBlockEntity be)) continue;
            com.jams.relicforge.core.secret.Signage.Kind kind = com.jams.relicforge.core.secret.Signage.Kind.valueOf(sg.kind());
            com.jams.relicforge.core.secret.Word[] words = new com.jams.relicforge.core.secret.Word[sg.words().length];
            for (int i = 0; i < words.length; i++) words[i] = com.jams.relicforge.core.secret.Word.valueOf(sg.words()[i]);
            int arg = sg.arg();
            if (kind == com.jams.relicforge.core.secret.Signage.Kind.PLACARD) {
                arg = words[0].ordinal();
                words = com.jams.relicforge.core.secret.Signage.placardWords(words[0], sg.crossed());
            }
            be.set(kind, words, sg.text(), arg, sg.crossed());
            level.sendBlockUpdated(p, be.getBlockState(), be.getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The way a cabinet's drawers face: toward the open floor beside it. */
    private static Direction open(ResearchPlan plan, int x, int y, int z) {
        for (Direction d : new Direction[] {Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.NORTH})
            if (plan.at(x + d.getStepX(), y, z + d.getStepZ()) == Kind.AIR) return d;
        return Direction.SOUTH;
    }

    /** A cell's front: glass ({@code whole}) or shattered on the floor in front. */
    static void glass(ServerLevel level, ResearchPlan.Cell c, boolean whole) {
        HouseRunes.ring(level, c.index(), 0);
        if (c.specimen() == ResearchPlan.Specimen.FROSTED) return;
        for (int z = c.z0(); z <= c.z1(); z++)
            for (int y = ResearchPlan.FLOOR + 1; y <= c.top(); y++) {
                BlockPos p = ORIGIN.offset(c.front(), y, z);
                if (whole) level.setBlock(p, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
                else if (level.getBlockState(p).is(Blocks.GLASS)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
    }

    /** The Hive culture is out: its glass goes, loud, for whoever is on the floor. */
    static void breakCell(MinecraftServer server, int cell) {
        ServerLevel level = server.getLevel(LEVEL);
        if (level == null || built(level).version == 0) return;
        ResearchPlan.Cell c = ResearchPlan.PLAN.cells.get(cell);
        for (int z = c.z0(); z <= c.z1(); z++) for (int y = ResearchPlan.FLOOR + 2; y <= c.top(); y += 3)
            level.levelEvent(2001, ORIGIN.offset(c.front(), y, z), Block.getId(Blocks.GLASS.defaultBlockState()));
        glass(level, c, false);
        level.playSound(null, ORIGIN.offset(c.front(), ResearchPlan.FLOOR + 2, (c.z0() + c.z1()) / 2), com.jams.relicforge.secret.BuildingSounds.GLASS, SoundSource.BLOCKS, 2f, 0.5f);
    }

    /**
     * Step 7: a failing cell's glass ticks (the safety valve's slow give): a fleck of glass and a dry tick somewhere along
     * its pane, now and then a bead of ichor running down the inside. Only where someone's on the floor to see it.
     */
    static void crack(MinecraftServer server, int cell, float failing) {
        ServerLevel level = server.getLevel(LEVEL);
        if (level == null || level.players().isEmpty() || built(level).version == 0) return;
        ResearchPlan.Cell c = ResearchPlan.PLAN.cells.get(cell);
        var rng = level.getRandom();
        BlockPos at = ORIGIN.offset(c.front(), ResearchPlan.FLOOR + 1 + rng.nextInt(Math.max(1, c.top() - ResearchPlan.FLOOR)), c.z0() + rng.nextInt(c.z1() - c.z0() + 1));
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
                Blocks.GLASS.defaultBlockState()), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 2 + (int) (failing * 6), 0.1, 0.3, 0.3, 0.02);
        level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.GLASS, SoundSource.BLOCKS, 0.4f + failing * 0.6f, 0.5f + rng.nextFloat() * 0.2f);
        if (rng.nextFloat() < failing)
            SceneFx.play(level, SceneVerb.DRIP, SceneLook.SPECIMEN, new Vec3(at.getX() + 0.7, at.getY() + 0.9, at.getZ() + 0.5), 0.45f, 1); // was DRIPPING_DRIPSTONE_WATER
    }

    /** A season turn: the glass is mended where the floor is loaded, or the next time it's built. */
    static void mendCells(MinecraftServer server) {
        ServerLevel level = server.getLevel(LEVEL);
        if (level == null || built(level).version == 0) return;
        Containment d = Containment.of(server);
        d.mend = false;
        d.setDirty();
        for (ResearchPlan.Cell c : ResearchPlan.PLAN.cells) glass(level, c, true);
    }

    // --- the specimen tags -------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !is(level)) return;
        if (level.getGameTime() % 1200 == 0 && !level.players().isEmpty()) tags(level);
        // A build in hand goes on a few chunks a tick; a season turn's new layout starts one when someone's here.
        Built b = built(level);
        if (b.next >= 0 || (b.version > 0 && !level.players().isEmpty() && level.getGameTime() % 100 == 0)) build(level, PER_TICK);
        if (level.getGameTime() % 20 == 0) letGo(level);
        if (level.getGameTime() % 10 == 0) lamps(level);
        if (level.getGameTime() % 100 == 0 && !level.players().isEmpty()) HouseRunes.upkeep(level);
        archive(level);
        if (b.version > 0) folds(level);
    }

    /**
     * The Archive's folds: up a middle aisle past its turn and you're a stretch back and one aisle over, moved from the
     * level's tick the way the Lobby's folds are (rf500: never from the player's own tick), as a relative shift so the
     * client keeps its speed and view.
     */
    static void archive(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            int[] f = ResearchPlan.PLAN.archiveFold(player.getX() - ORIGIN.getX(), player.getY() - ORIGIN.getY(), player.getZ() - ORIGIN.getZ());
            if (f == null) continue;
            // Withheld Index V7: walked the wrong way enough times running, the fold leaves the plan for Cell Zero.
            if (com.jams.relicforge.withheld.refiling.CellZero.fold(player)) continue;
            if (player.isPassenger()) player.stopRiding();
            player.connection.teleport(player.getX() + f[0], player.getY(), player.getZ() + f[1], player.getYRot(), player.getXRot(),
                    java.util.EnumSet.allOf(net.minecraft.world.entity.RelativeMovement.class));
        }
    }

    /** The tags on the Records room wall: each names someone and the last thing the building noted about them. */
    static void tags(ServerLevel level) {
        ResearchData rd = ResearchData.of(level.getServer());
        List<String[]> lines = new ArrayList<>();
        for (UUID id : rd.players()) {
            Dossier d = rd.peek(id);
            if (d == null || d.findings.isEmpty()) continue;
            Finding f = d.findings.get(d.findings.size() - 1);
            String name = level.getServer().getProfileCache() == null ? "" : level.getServer().getProfileCache().get(id).map(g -> g.getName()).orElse("");
            if (name.isEmpty()) continue;
            lines.add(new String[] {"SPECIMEN", name, cut(f.verb().name().toLowerCase(java.util.Locale.ROOT) + " " + f.subject()), "day " + f.day()});
        }
        List<ResearchPlan.Tag> tags = ResearchPlan.PLAN.tags;
        for (int i = 0; i < tags.size(); i++) {
            ResearchPlan.Tag t = tags.get(i);
            BlockPos p = ORIGIN.offset(t.x(), t.y(), t.z());
            if (!(level.getBlockEntity(p) instanceof SignBlockEntity sign)) continue;
            String[] l = i < lines.size() ? lines.get(i) : new String[] {"SPECIMEN", "", "", ""};
            SignText text = new SignText();
            for (int k = 0; k < 4; k++) text = text.setMessage(k, Component.literal(l[k]));
            sign.setText(text, true);
            sign.setWaxed(true);
            sign.setChanged();
            level.sendBlockUpdated(p, sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static String cut(String s) {
        s = s.replace('_', ' ');
        return s.length() > 15 ? s.substring(0, 15) : s;
    }

    // --- held still --------------------------------------------------------------------------------

    /** Nobody breaks or builds on the Research Floor but in creative. */
    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && is(level) && !event.getPlayer().isCreative()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level level && is(level) && !(event.getEntity() instanceof Player p && p.isCreative()))
            event.setCanceled(true);
    }

    /** For the op command: where the floor's arrival is, building it if need be. */
    public static Map.Entry<ServerLevel, Vec3> arrival(MinecraftServer server) {
        ServerLevel level = server.getLevel(LEVEL);
        if (level == null) return null;
        build(level);
        return Map.entry(level, Vec3.atBottomCenterOf(world(ResearchPlan.PLAN.arrival)));
    }
}
