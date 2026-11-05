package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.network.LiftDialPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Off-Plan floors in game (secrets design, step 5; the floors themselves are {@link OffPlanLevel}). A service lift
 * with no buttons, only a dial in the House Script: one in a few of the Lobby's border walls ({@link StaffLifts}) and
 * one in the Research Floor's testing wing door. They're dead (a knock) until the world's Off-Plan seal is open.
 *
 * <p><b>Trips.</b> Everyone standing at the lift when it goes rides together, and the floor they get is theirs: a fresh
 * slot of the Off-Plan dimension (S15-S16, "a second group gets its own copy"). Each floor has the lift you came in by
 * (back up, to wherever the trip started) and one on, at the far side; on a boss floor (every fifth) the far one stays
 * shut until the boss is down, then takes you up: the trip ends there.
 *
 * <p><b>Checkpoints</b> (S16 A): a Crew's (or a lone player's) deepest boss floor. The dial offers B1 and the floor
 * after it. A newcomer riding with their Crew gets the Crew's; rewards there scale to them as mob scaling already does,
 * and their own first clears are Findings ({@code Milestones.offPlan}). Seasons: fate WORLD; a turn clears the
 * checkpoints (floors reroll with the new secret anyway), the slots already drawn stay as they are.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class OffPlan extends SavedData {
    /** Where a player's trip started (dimension and lift), to go back up to. Never wiped (the way home). */
    static final String FROM = "relicforge_offplan_from";
    /** Riders: everyone within this many blocks of the lift when it goes. */
    static final double RIDE = 4.5;

    /** Strange side OP2e: each Clockwork piece's shifts, for the chunk generator's threads. */
    static final Map<Long, Integer> CLOCK = new ConcurrentHashMap<>();

    static long clockKey(int slot, int index) {
        return ((long) slot << 8) | (index & 0xFF);
    }

    static {
        OffPlanLevel.SHIFTS = (slot, index) -> CLOCK.getOrDefault(clockKey(slot, index), 0);
    }

    /** One more shift of piece {@code index} on floor {@code slot}; how many now. */
    public static int shift(MinecraftServer server, int slot, int index) {
        OffPlan d = of(server);
        Slot s = d.slots.get(slot);
        if (s == null) return 0;
        int n = s.shifts.merge(index, 1, Integer::sum);
        CLOCK.put(clockKey(slot, index), n);
        d.setDirty();
        return n;
    }

    /** What each slot holds, for the chunk generator's threads. */
    static final Map<Integer, OffPlanLevel.SlotInfo> SLOTS = new ConcurrentHashMap<>();

    int nextSlot;
    final Map<Integer, Slot> slots = new HashMap<>();
    /** Deepest boss floor cleared, by Crew ("crew:id") or lone player ("player:uuid"). */
    final Map<String, Integer> checkpoints = new HashMap<>();

    /** A slot's trip: its floor's depth and secret, and how its boss stands (0 not yet, 1 out, 2 down). */
    static final class Slot {
        int depth;
        long secret;
        int boss;
        /** The floor roll's version ({@link OffPlanLevel#VERSION}; 1 for slots saved before the strange side). */
        int version = OffPlanLevel.VERSION;
        @Nullable UUID bossId;
        /** Ticks the boss has been missing while someone stood in its arena. */
        int missing;
        /** Strange side SB9: pieces of the Tenant's furniture carried out (all of them: it has left the floor). */
        int evicted;
        /** Strange side OP2e: how many times each piece (by index) of a Clockwork floor has shifted. */
        final Map<Integer, Integer> shifts = new HashMap<>();
    }

    public static ResourceKey<Level> level() {
        return BackroomsLevels.OFF_PLAN.key();
    }

    public static OffPlan of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(OffPlan::load, OffPlan::new, "relicforge_off_plan");
    }

    /** What a slot holds (the generator's question; null: nothing, drawn solid). */
    @Nullable
    public static OffPlanLevel.SlotInfo slotInfo(int slot) {
        return SLOTS.get(slot);
    }

    /** Strange side step 3: whether {@code pos} in {@code level} is on an Off-Plan floor Misfiled or deeper (B10 on). */
    public static boolean misfiledAt(Level level, net.minecraft.core.BlockPos pos) {
        if (!level.dimension().equals(level())) return false;
        OffPlanLevel.SlotInfo info = slotInfo(OffPlanLevel.slotOf(pos.getX(), pos.getZ()));
        return info != null && info.depth() >= OffPlanLevel.MISFILED;
    }

    /** Strange side step 5: the Off-Plan floor under block column (x, z) of {@code level}, or null (not Off-Plan, no floor). */
    @Nullable
    public static OffPlanLevel.Floor floorAt(Level level, double x, double z) {
        if (!level.dimension().equals(level())) return null;
        OffPlanLevel plan = plan();
        return plan == null ? null : plan.floor(OffPlanLevel.slotOf((int) Math.floor(x), (int) Math.floor(z)));
    }

    /** Strange side SB9: how many pieces of the Tenant's furniture have been carried off floor {@code slot}. */
    public static int evicted(MinecraftServer server, int slot) {
        Slot s = of(server).slots.get(slot);
        return s == null ? 0 : s.evicted;
    }

    /** One more piece of it carried out; how many now. */
    public static int evict(MinecraftServer server, int slot) {
        OffPlan d = of(server);
        Slot s = d.slots.get(slot);
        if (s == null) return 0;
        s.evicted++;
        d.setDirty();
        return s.evicted;
    }

    /** The Off-Plan's layout (null before the server has one). */
    @Nullable
    public static OffPlanLevel layout() {
        return plan();
    }

    @Nullable
    static OffPlanLevel plan() {
        return BackroomsLevels.plan(BackroomsLevels.OFF_PLAN.id()) instanceof OffPlanLevel l ? l : null;
    }

    // --- the seal -------------------------------------------------------------------------------------

    /** The id of the world's Off-Plan seal, or -1. */
    public static int seal(MinecraftServer server) {
        for (SecretWeb.Seal s : WorldSecrets.web(server).seals) if (s.kind() == SealKind.OFF_PLAN_DOOR) return s.id();
        return -1;
    }

    /** Whether the service lifts run: the Off-Plan seal is open. */
    public static boolean reachable(MinecraftServer server) {
        int s = seal(server);
        return s >= 0 && WorldSecrets.open(server, s);
    }

    // --- the lifts -------------------------------------------------------------------------------------

    /** Someone pressed a service lift (its lower half at {@code lower}). */
    static void use(ServerPlayer p, BlockPos lower) {
        ServerLevel level = p.serverLevel();
        if (level.dimension() == level()) {
            int slot = OffPlanLevel.slotOf(lower.getX(), lower.getZ());
            OffPlanLevel plan = plan();
            OffPlanLevel.Floor f = plan == null ? null : plan.floor(slot);
            if (f == null) {
                leave(p);
                return;
            }
            int[] o = OffPlanLevel.origin(slot);
            boolean exit = lower.getX() == o[0] + f.exit[0] && lower.getZ() == o[1] + f.exit[2];
            if (!exit) {
                leave(p);
                return;
            }
            Slot s = of(p.server).slots.get(slot);
            if (f.boss) {
                if (s != null && s.boss == 2) leave(p);
                else knock(level, lower);
                return;
            }
            int next = f.depth + 1;
            // Strange side OP2g: a Wrong Lift floor's far lift goes back up one ride in three. Its tell: the car groans.
            if (f.mutations.contains(OffPlanLevel.Mutation.WRONG_LIFT) && f.depth > 1 && level.getRandom().nextInt(3) == 0) {
                next = Math.max(1, f.depth - 1 - level.getRandom().nextInt(4));
                level.playSound(null, lower, com.jams.relicforge.secret.BuildingSounds.SETTLE, SoundSource.BLOCKS, 0.25f, 0.5f);
            }
            ride(p.server, next, riders(p, lower), null);
            return;
        }
        if (!reachable(p.server)) {
            // Step 6: the shut lift is the Off-Plan seal's site: its House Script panel.
            Seals.panel(p, lower, com.jams.relicforge.core.secret.SealRules.Site.SERVICE_LIFT);
            return;
        }
        dial(p, lower);
    }

    static void knock(ServerLevel level, BlockPos at) {
        level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.BOLT, SoundSource.BLOCKS, 0.5f, 0.6f);
    }

    /** The dial: B1, and the floor after the deepest boss floor this player's Crew has cleared. In the House Script. */
    static void dial(ServerPlayer p, BlockPos lower) {
        List<Integer> depths = new ArrayList<>(List.of(1));
        int cp = rideCheckpoint(p, lower);
        if (cp > 0) depths.add(cp + 1);
        SecretWeb w = WorldSecrets.web(p.server);
        List<int[]> glyphs = new ArrayList<>();
        for (int d : depths) glyphs.add(w.script.write(number(d)));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new LiftDialPacket(lower, depths, glyphs));
        p.serverLevel().playSound(null, lower, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4f, 0.7f);
    }

    /** "Down" and the depth's digits: how a floor is written on the dial. */
    static Word[] number(int depth) {
        String s = Integer.toString(depth);
        Word[] out = new Word[s.length() + 1];
        out[0] = Word.DOWN;
        for (int i = 0; i < s.length(); i++) out[i + 1] = Word.digit(s.charAt(i) - '0');
        return out;
    }

    /** The dial was turned to {@code depth} at the lift at {@code lower}. */
    public static void chose(ServerPlayer p, BlockPos lower, int depth) {
        ServerLevel level = p.serverLevel();
        if (p.distanceToSqr(Vec3.atCenterOf(lower)) > 6 * 6 || !level.getBlockState(lower).is(ModBlocks.SERVICE_LIFT.get())) return;
        if (level.dimension() == level() || !reachable(p.server)) return;
        int cp = rideCheckpoint(p, lower);
        if (depth != 1 && (cp <= 0 || depth != cp + 1)) return;
        CompoundTag from = new CompoundTag();
        from.putString("Dim", level.dimension().location().toString());
        from.putLong("Pos", lower.asLong());
        ride(p.server, depth, riders(p, lower), from);
    }

    /** Everyone at the lift: the presser and whoever stands with them. */
    static List<ServerPlayer> riders(ServerPlayer p, BlockPos lower) {
        List<ServerPlayer> out = new ArrayList<>();
        out.add(p);
        for (ServerPlayer o : p.serverLevel().players()) {
            if (o != p && !o.isSpectator() && o.isAlive() && o.distanceToSqr(Vec3.atBottomCenterOf(lower)) <= RIDE * RIDE) out.add(o);
        }
        return out;
    }

    /**
     * A trip down to {@code depth}: a fresh slot, its lifts set in, everyone riding sent to its arrival. {@code from} is
     * where the trip started (null: keep each rider's, they're going on down).
     */
    public static int ride(MinecraftServer server, int depth, List<ServerPlayer> riders, @Nullable CompoundTag from) {
        ServerLevel to = server.getLevel(level());
        OffPlanLevel plan = plan();
        if (to == null || plan == null) return -1;
        OffPlan d = of(server);
        int slot = d.nextSlot++;
        Slot s = new Slot();
        s.depth = Math.max(1, depth);
        s.secret = WorldSecrets.seed(server);
        d.slots.put(slot, s);
        SLOTS.put(slot, new OffPlanLevel.SlotInfo(s.depth, s.secret, s.version));
        d.setDirty();
        OffPlanLevel.Floor f = plan.floor(slot);
        if (f == null) return -1;
        int[] o = OffPlanLevel.origin(slot);
        lift(to, at(o, f.entry), Direction.NORTH);
        lift(to, at(o, f.exit), Direction.SOUTH);
        // Withheld Index V8: the drawer's floor has the Unfiled Drawer slid out of its south wall.
        com.jams.relicforge.withheld.extrude.UnfiledDrawer.ride(to, slot, f, o);
        Vec3 arrive = Vec3.atBottomCenterOf(at(o, f.arrival));
        for (ServerPlayer p : riders) {
            if (from != null) p.getPersistentData().put(FROM, from.copy());
            p.level().playSound(null, p.blockPosition(), com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.BLOCKS, 0.5f, 0.8f);
            DimensionTravel.soon(p, () -> DimensionTravel.send(p, level(), arrive, 0), "service lift");
        }
        return slot;
    }

    static BlockPos at(int[] origin, int[] local) {
        return new BlockPos(origin[0] + local[0], local[1], origin[1] + local[2]);
    }

    /** Sets a service lift into the floor's outer wall (generating its chunk first). */
    static void lift(ServerLevel level, BlockPos lower, Direction face) {
        level.getChunk(lower.getX() >> 4, lower.getZ() >> 4);
        BlockState lift = ModBlocks.SERVICE_LIFT.get().defaultBlockState().setValue(StaffLiftBlock.FACING, face);
        level.setBlock(lower, lift, Block.UPDATE_CLIENTS);
        level.setBlock(lower.above(), lift.setValue(StaffLiftBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
    }

    /** Back up: out of the lift the trip started from (or home, if that's gone). */
    public static void leave(ServerPlayer p) {
        CompoundTag from = p.getPersistentData().getCompound(FROM);
        ResourceKey<Level> dim = from.contains("Dim")
                ? ResourceKey.create(Registries.DIMENSION, new net.minecraft.resources.ResourceLocation(from.getString("Dim"))) : null;
        ServerLevel back = dim == null ? null : p.server.getLevel(dim);
        p.level().playSound(null, p.blockPosition(), com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.BLOCKS, 0.5f, 1.2f);
        if (back == null) {
            DimensionTravel.soon(p, () -> DimensionTravel.returnHome(p), "service lift");
            return;
        }
        BlockPos lift = BlockPos.of(from.getLong("Pos"));
        BlockState st = back.getBlockState(lift);
        Direction out = st.hasProperty(StaffLiftBlock.FACING) ? st.getValue(StaffLiftBlock.FACING) : Direction.NORTH;
        Vec3 at = Vec3.atBottomCenterOf(lift.relative(out));
        DimensionTravel.soon(p, () -> DimensionTravel.send(p, dim, at, out.toYRot()), "service lift");
    }

    // --- checkpoints ---------------------------------------------------------------------------------------

    static String key(ServerPlayer p) {
        Crews.Crew c = Crews.of(p);
        return c != null ? "crew:" + c.id : "player:" + p.getUUID();
    }

    /** The deepest boss floor this player's Crew (or they alone) has cleared, or 0. */
    public static int checkpoint(ServerPlayer p) {
        OffPlan d = of(p.server);
        return Math.max(d.checkpoints.getOrDefault(key(p), 0), d.checkpoints.getOrDefault("player:" + p.getUUID(), 0));
    }

    /**
     * Strange side OP4 (X10 A): the deepest checkpoint held by anyone riding, so a veteran can take a newcomer straight
     * down. The newcomer earns their own only by being on a boss floor when its Head falls.
     */
    static int rideCheckpoint(ServerPlayer p, BlockPos lower) {
        int cp = 0;
        for (ServerPlayer r : riders(p, lower)) cp = Math.max(cp, checkpoint(r));
        return cp;
    }

    /** Season turn: back to B1 for everyone; the floors reroll with the new secret. */
    public static void seasonReset(MinecraftServer server) {
        OffPlan d = of(server);
        d.checkpoints.clear();
        d.setDirty();
    }

    // --- boss floors -----------------------------------------------------------------------------------------

    /** Who was last told their floor is quiet (strange side OP2f). */
    static final Set<UUID> QUIET = new HashSet<>();

    /** A rejoining client starts loud again, so the server forgets what it told them. */
    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        QUIET.remove(event.getEntity().getUUID());
    }

    /** Tells each player whether the floor they're on is a Quiet floor, when that changes (leaving counts). */
    static void quiet(ServerLevel level, OffPlanLevel plan) {
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            boolean q = false;
            if (p.level() == level) {
                OffPlanLevel.Floor f = plan.floor(OffPlanLevel.slotOf(p.getBlockX(), p.getBlockZ()));
                q = f != null && f.mutations.contains(OffPlanLevel.Mutation.QUIET);
            }
            if (q == QUIET.contains(p.getUUID())) continue;
            if (q) QUIET.add(p.getUUID());
            else QUIET.remove(p.getUUID());
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new com.jams.relicforge.network.QuietFloorPacket(q));
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != level()) return;
        if (level.getGameTime() % 20 != 0) return;
        OffPlanLevel plan = plan();
        if (plan == null) return;
        quiet(level, plan);
        if (level.players().isEmpty()) return;
        OffPlan d = of(level.getServer());
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            int slot = OffPlanLevel.slotOf(p.getBlockX(), p.getBlockZ());
            Slot s = d.slots.get(slot);
            OffPlanLevel.Floor f = plan.floor(slot);
            if (s == null || f == null || !f.boss || f.arena == null || s.boss == 2) continue;
            int[] o = OffPlanLevel.origin(slot);
            int[] a = f.arena;
            boolean inside = p.getX() >= o[0] + a[0] && p.getX() < o[0] + a[3] + 1 && p.getZ() >= o[1] + a[2] && p.getZ() < o[1] + a[5] + 1
                    && p.getY() >= a[1] && p.getY() <= a[4] + 1;
            if (!inside) continue;
            if (s.boss == 1) {
                Entity e = s.bossId == null ? null : level.getEntity(s.bossId);
                if (e != null && e.isAlive()) {
                    s.missing = 0;
                    continue;
                }
                // Gone (it loads after the blocks do): only called again once it's been missing ten seconds on end.
                if (++s.missing < 10) continue;
            }
            summon(level, slot, s, f, o, p);
            d.setDirty();
        }
    }

    /**
     * The floor's boss, at the far side of its arena from {@code p}: an Acting Head, its own level the lair's, covering
     * the floor's other levels (core.backrooms.boss.ActingHead).
     */
    static void summon(ServerLevel level, int slot, Slot s, OffPlanLevel.Floor f, int[] o, ServerPlayer p) {
        BossSheet sheet = BossSheet.of(f.bossSource);
        if (sheet == null) sheet = BossSheet.LOBBY;
        int[] a = f.arena;
        int[] world = {o[0] + a[0], a[1], o[1] + a[2], o[0] + a[3], a[4], o[1] + a[5]};
        Vec3 at = spot(level, world, p);
        long seed = Seeds.combine(f.seed, Seeds.ofString("boss"));
        com.jams.relicforge.core.backrooms.boss.ActingHead.Roll acting =
                com.jams.relicforge.core.backrooms.boss.ActingHead.roll(seed, sheet.level(), f.sources);
        // Strange side SB0: a version 2 slot's Misfiled floors and deeper may hold a stranger one.
        if (s.version >= 2) acting = com.jams.relicforge.core.backrooms.boss.ActingHead.strange(acting, seed, f.depth);
        // Strange side step 4b: a version 2 slot's deeper boss floors may hold a strange boss instead.
        com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind kind = s.version >= 2
                ? com.jams.relicforge.core.backrooms.boss.StrangeBosses.pick(seed, f.depth) : null;
        if (kind == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN) {
            // The Head they last beat, as it was (no Acting roll: its own room's moves, played back).
            BossSheet was = BossSheet.of(com.jams.relicforge.core.backrooms.boss.StrangeBosses.rerunOf(
                    p.getPersistentData().getString(com.jams.relicforge.core.backrooms.boss.StrangeBosses.LAST_HEAD), sheet.level()));
            if (was != null) sheet = was;
            acting = null;
        }
        DepartmentHead h = kind != null ? DepartmentHead.summonStrange(level, at, sheet, seed, world, p, acting, f.depth, kind)
                : DepartmentHead.summon(level, at, sheet, seed, world, null, p, acting, f.depth);
        if (h == null) return;
        s.boss = 1;
        s.bossId = h.getUUID();
        s.missing = 0;
    }

    /** Somewhere to stand in the arena, across from where {@code p} is: two blocks of air over something solid. */
    static Vec3 spot(ServerLevel level, int[] a, ServerPlayer p) {
        double cx = (a[0] + a[3] + 1) / 2.0, cz = (a[2] + a[5] + 1) / 2.0;
        double dx = cx - p.getX(), dz = cz - p.getZ();
        double len = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz));
        for (double t : new double[] {0.6, 0.4, 0.2, 0}) {
            double x = cx + dx / len * (a[3] - a[0]) * t * 0.5, z = cz + dz / len * (a[5] - a[2]) * t * 0.5;
            for (int y = a[1] + 1; y < a[4] - 1; y++) {
                BlockPos b = BlockPos.containing(x, y, z);
                if (level.getBlockState(b).isAir() && level.getBlockState(b.above()).isAir() && !level.getBlockState(b.below()).isAir())
                    return Vec3.atBottomCenterOf(b);
            }
        }
        return new Vec3(cx, a[1] + 1, cz);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof DepartmentHead h) || !(h.level() instanceof ServerLevel level) || level.dimension() != level()) return;
        OffPlan d = of(level.getServer());
        int slot = -1;
        for (Map.Entry<Integer, Slot> e : d.slots.entrySet()) if (h.getUUID().equals(e.getValue().bossId)) slot = e.getKey();
        Slot s = d.slots.get(slot);
        OffPlanLevel plan = plan();
        OffPlanLevel.Floor f = plan == null ? null : plan.floor(slot);
        if (s == null || f == null) return;
        s.boss = 2;
        // Everyone on the floor: their Crew's checkpoint, and a Finding for their own first clear of it.
        int[] o = OffPlanLevel.origin(slot);
        List<ServerPlayer> there = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (OffPlanLevel.slotOf(p.getBlockX(), p.getBlockZ()) == slot && !p.isSpectator()) there.add(p);
        for (ServerPlayer p : there) {
            d.checkpoints.merge(key(p), f.depth, Math::max);
            d.checkpoints.merge("player:" + p.getUUID(), f.depth, Math::max);
            com.jams.relicforge.research.Milestones.offPlan(p, f.depth, there.size());
        }
        d.setDirty();
        // The far lift wakes: a bell from its end of the floor.
        level.playSound(null, at(o, f.exit), com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.BLOCKS, 2f, 0.6f);
    }

    // --- saving ---------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Next", nextSlot);
        ListTag list = new ListTag();
        for (Map.Entry<Integer, Slot> e : slots.entrySet()) {
            CompoundTag t = new CompoundTag();
            Slot s = e.getValue();
            t.putInt("Slot", e.getKey());
            t.putInt("Depth", s.depth);
            t.putLong("Secret", s.secret);
            t.putInt("Boss", s.boss);
            t.putInt("Version", s.version);
            if (s.bossId != null) t.putUUID("BossId", s.bossId);
            if (s.evicted > 0) t.putInt("Evicted", s.evicted);
            if (!s.shifts.isEmpty()) {
                CompoundTag sh = new CompoundTag();
                s.shifts.forEach((i, n) -> sh.putInt(Integer.toString(i), n));
                t.put("Shifts", sh);
            }
            list.add(t);
        }
        tag.put("Slots", list);
        CompoundTag cps = new CompoundTag();
        checkpoints.forEach(cps::putInt);
        tag.put("Checkpoints", cps);
        return tag;
    }

    static OffPlan load(CompoundTag tag) {
        OffPlan d = new OffPlan();
        d.nextSlot = tag.getInt("Next");
        for (Tag t : tag.getList("Slots", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Slot s = new Slot();
            s.depth = c.getInt("Depth");
            s.secret = c.getLong("Secret");
            s.boss = c.getInt("Boss");
            s.version = c.contains("Version") ? c.getInt("Version") : 1;
            if (c.hasUUID("BossId")) s.bossId = c.getUUID("BossId");
            s.evicted = c.getInt("Evicted");
            CompoundTag sh = c.getCompound("Shifts");
            for (String k : sh.getAllKeys()) {
                try {
                    s.shifts.put(Integer.parseInt(k), sh.getInt(k));
                    CLOCK.put(clockKey(c.getInt("Slot"), Integer.parseInt(k)), sh.getInt(k));
                } catch (NumberFormatException ignored) {
                }
            }
            d.slots.put(c.getInt("Slot"), s);
            SLOTS.put(c.getInt("Slot"), new OffPlanLevel.SlotInfo(s.depth, s.secret, s.version));
        }
        CompoundTag cps = tag.getCompound("Checkpoints");
        for (String k : cps.getAllKeys()) d.checkpoints.put(k, cps.getInt(k));
        return d;
    }

    /** Loaded with the server, so the generator knows every slot before any Off-Plan chunk is asked for. */
    @SubscribeEvent
    public static void onServerStarting(net.minecraftforge.event.server.ServerStartingEvent event) {
        SLOTS.clear();
        CLOCK.clear();
        of(event.getServer());
    }
}
