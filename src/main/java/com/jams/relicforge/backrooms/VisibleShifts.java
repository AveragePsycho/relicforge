package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ShiftPacket;
import com.jams.relicforge.realm.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Backrooms moving in front of you (secrets design, "A Backrooms that shuffles in your face", S18 A). Every few
 * minutes, while a player is calm, a region beside the one they stand in rebuilds itself in sight, in about four seconds:
 *
 * <ol>
 *   <li><b>Warning</b> ({@link #WARN} ticks): the hum drops, the panels between the player and the region go out in a
 *       wave, ceiling dust falls along the lines that will move.</li>
 *   <li><b>The move</b> ({@link #MOVE} ticks): what's leaving sinks into the floor or lifts into the ceiling, what's
 *       coming rises out of the floor or lowers from the ceiling, a wave rolling toward the player. The real blocks are
 *       air meanwhile; the client draws the ghosts ({@code client.backrooms.ShiftClient}).</li>
 *   <li><b>Settle</b>: a clunk, the region moves on for real ({@link BackroomsShuffle#moveOnNow}), the lights come back.</li>
 * </ol>
 *
 * The room moves, not you: a region with anyone in it (or within {@link #CLEAR} blocks of it) never shifts, so nobody is
 * walled in; if someone steps in during the warning the shift is called off. Builds and living Department Heads still
 * pin their regions. Only blocks on the watcher's storey move in sight (at most {@link #MOST}); the rest of the region
 * just changes at the settle, behind floors and ceilings. The quiet out-of-sight shuffle carries on as before.
 *
 * <p>Secrets step 2 (S19 A, "the Backrooms deals"): now and then what comes in is meant for the watcher. In the Lobby a
 * copy of one of their haunts ({@link Deal#MIMIC}) or a Department Head's Unfinished Room ({@link Deal#LAIR}) is dealt to
 * the region's next epoch, on their storey, so they watch it assemble; in the other levels the director leans toward the
 * neighbour whose next layout holds a lair. A lair whose Head has died folds away in sight once everyone has stepped out
 * ({@link #foldAway}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class VisibleShifts {
    private VisibleShifts() {}

    /** Ticks of warning, then of moving. */
    public static final int WARN = 20, MOVE = 40;
    /** The longest a block waits for the wave to reach it, and how long its own move takes. */
    public static final int WAVE = 14, TRAVEL = MOVE - WAVE;
    /** Ticks between one player's shifts: somewhere between these (S18 A, "every few minutes when it's calm"). */
    static final int GAP_MIN = 2400, GAP_MAX = 6000;
    /** Ticks after a failed try before the next. */
    static final int RETRY = 200;
    /** Ticks since a mob last hurt a player before they count as calm. */
    static final int CALM = 300;
    /** Nobody may stand within this many blocks of a shifting region. */
    static final int CLEAR = 2;
    /** Most blocks one shift moves in sight; how far from the watcher they may be. */
    static final int MOST = 3000, SIGHT = 40;
    /** Who hears and sees a shift: players this close to the region's middle. */
    static final int AUDIENCE = 96;
    /**
     * Audit 2026-11-04 finding 10: the director's shifts are budgeted, at most {@link #PER_LEVEL} under way in one level
     * and {@link #PER_MINUTE} started across the server in any minute; a player past the budget is tried again later.
     * Steering at a plaque and a lair folding away aren't counted against it.
     */
    static final int PER_LEVEL = 2, PER_MINUTE = 4;
    /** Server ticks the director's shifts started at, the last minute's. */
    private static final java.util.ArrayDeque<Integer> STARTED = new java.util.ArrayDeque<>();

    /** A block moving: where, what leaves and what comes, which way and how far (+ up, - down), and its wave delay. */
    public record Moving(BlockPos pos, BlockState to, int travel, int delay) {}

    /** A shift under way in one level. */
    static final class Shift {
        final long region;
        final int x0, z0, x1, z1, floor, ceiling;
        final long start;
        final List<Moving> moves;
        /** Lit panels outside the region put out by the warning, lit again at the settle; with their wave delay. */
        final List<BlockPos> lamps = new ArrayList<>();
        final List<Integer> lampDelay = new ArrayList<>();
        boolean moved;

        Shift(long region, int x0, int z0, int x1, int z1, int floor, int ceiling, long start, List<Moving> moves) {
            this.region = region;
            this.x0 = x0;
            this.z0 = z0;
            this.x1 = x1;
            this.z1 = z1;
            this.floor = floor;
            this.ceiling = ceiling;
            this.start = start;
            this.moves = moves;
        }

        double midX() {
            return (x0 + x1 + 1) / 2.0;
        }

        double midZ() {
            return (z0 + z1 + 1) / 2.0;
        }
    }

    /** What a shift deals its watcher, besides the room just moving on. */
    public enum Deal { NONE, MIMIC, LAIR }

    /** Odds a director's shift deals a lair, else a copy (S19 A: lairs rare, copies now and then). */
    static final double LAIR_DEAL = 0.15, MIMIC_DEAL = 0.30;
    /** Ticks between dealt lairs in one level. */
    static final long LAIR_GAP = 36000;
    /** No lair is dealt while an open one is this many regions from the watcher. */
    static final int LAIR_RINGS = 2;
    /** A Crew-mate in the level farther than this from the watcher: no lair (the Crew isn't split by one). */
    static final double CREW_NEAR = 48;
    /** Ticks a closed lair waits to fold away before the director gives up and leaves it to the quiet shuffle. */
    static final long FOLD_WAIT = 100, FOLD_GIVE_UP = 6000;

    private static final Map<String, List<Shift>> ACTIVE = new HashMap<>();
    /** When each level last had a lair dealt (game time). */
    private static final Map<String, Long> LAST_LAIR = new HashMap<>();
    /** S20 (rf657): lairs dealt in sight, by level (region and epoch keys), so their doors shut behind whoever goes in. Not saved. */
    private static final Map<String, java.util.Set<Long>> DEALT_LAIRS = new HashMap<>();

    /** Whether the lair at a region and epoch of {@code level} was dealt in sight (S20: its doors shut behind you). */
    public static boolean dealtLair(ServerLevel level, int rx, int rz, int epoch) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        java.util.Set<Long> s = d == null ? null : DEALT_LAIRS.get(d.id());
        return s != null && s.contains(BossLairs.key(rx, rz, epoch));
    }
    /** Closed lairs waiting to fold away, by level: region key to {when closed, the lair's epoch}. */
    private static final Map<String, Map<Long, long[]>> FOLDS = new HashMap<>();
    /** When each player's next shift is due (game time). */
    private static final Map<UUID, Long> NEXT = new HashMap<>();

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && BackroomsLevels.of(level) != null) {
            ACTIVE.remove(BackroomsLevels.of(level).id());
            FOLDS.remove(BackroomsLevels.of(level).id());
        }
    }

    /** Whether shifts happen in this level at all: every Backrooms level but the Abyss (water doesn't sink into floors). */
    static boolean shifts(ServerLevel level) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        return d != null && d != BackroomsLevels.ABYSS;
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !shifts(level)) return;
        String id = BackroomsLevels.of(level).id();
        List<Shift> active = ACTIVE.get(id);
        long now = level.getGameTime();
        if (active != null) {
            active.removeIf(s -> step(level, s, now));
            if (active.isEmpty()) ACTIVE.remove(id);
        }
        if (now % 20 != 0 || !ServerConfig.VISIBLE_SHIFTS.get()) return;
        folds(level, id, now);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            Long due = NEXT.get(p.getUUID());
            if (due == null || due > now + GAP_MAX) {
                NEXT.put(p.getUUID(), now + GAP_MIN / 2 + level.getRandom().nextInt(GAP_MAX - GAP_MIN / 2));
                continue;
            }
            if (now < due) continue;
            int tick = level.getServer().getTickCount();
            while (!STARTED.isEmpty() && tick - STARTED.peekFirst() > 1200) STARTED.pollFirst();
            List<Shift> under = ACTIVE.get(id);
            if (STARTED.size() >= PER_MINUTE || (under != null && under.size() >= PER_LEVEL)) {
                NEXT.put(p.getUUID(), now + RETRY);
                continue;
            }
            boolean done = calm(level, p) && begin(level, p, false) != null;
            if (done) STARTED.addLast(tick);
            NEXT.put(p.getUUID(), now + (done ? GAP_MIN + level.getRandom().nextInt(GAP_MAX - GAP_MIN) : RETRY));
        }
    }

    /** Not being hurt, not in a lair, nothing already moving near them. */
    static boolean calm(ServerLevel level, ServerPlayer p) {
        if (p.tickCount - p.getLastHurtByMobTimestamp() < CALM && p.getLastHurtByMobTimestamp() > 0) return false;
        int x = p.getBlockX(), z = p.getBlockZ();
        if (BossLairs.pins(level, x - 8, z - 8, x + 8, z + 8)) return false;
        List<Shift> active = ACTIVE.get(BackroomsLevels.of(level).id());
        if (active != null) for (Shift s : active) if (Math.abs(s.midX() - x) < 80 && Math.abs(s.midZ() - z) < 80) return false;
        return true;
    }

    /**
     * Starts a shift beside {@code p}: the neighbouring region they face best (any neighbour when {@code force}). Null
     * if there's none that may move (someone in it, built in, a lair, not loaded, or nothing in it would change).
     */
    public static String begin(ServerLevel level, ServerPlayer p, boolean force) {
        return begin(level, p, force, force ? Deal.NONE : roll(level, p));
    }

    /** {@link #begin}, dealing {@code deal} to {@code p} if it can (the op command picks one). */
    public static String begin(ServerLevel level, ServerPlayer p, boolean force, Deal deal) {
        BackroomsShuffle.State s = BackroomsShuffle.state(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (s == null || plan == null || !shifts(level)) return null;
        int span = plan.span(), h = plan.height();
        int prx = plan.regionOf(p.getBlockX()), prz = plan.regionOf(p.getBlockZ());
        Vec3 look = p.getLookAngle();
        double lx = look.x, lz = look.z, ll = Math.sqrt(lx * lx + lz * lz);
        if (ll < 1e-3) { lx = 1; lz = 0; ll = 1; }
        long best = 0, lairBest = 0;
        double bestDot = force ? -2 : 0.2, lairDot = bestDot;
        boolean found = false, lairFound = false;
        // Outside the Lobby a lair can't be dealt, only found: the neighbour whose next layout holds one.
        boolean seekLair = deal == Deal.LAIR && !Backrooms.lobby(level);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int rx = prx + dx, rz = prz + dz;
                long k = BackroomsShuffle.key(rx, rz);
                int x0 = rx * span, z0 = rz * span, x1 = x0 + span, z1 = z0 + span;
                if (!free(level, x0, z0, x1, z1) || BackroomsShuffle.pinned(level, plan, k) || !loaded(s, x0, z0, x1, z1)) continue;
                double cx = (x0 + x1) / 2.0 - p.getX(), cz = (z0 + z1) / 2.0 - p.getZ(), cl = Math.sqrt(cx * cx + cz * cz);
                double dot = (cx * lx + cz * lz) / (cl * ll);
                if (dot > bestDot) { bestDot = dot; best = k; found = true; }
                if (seekLair && dot > lairDot && plan.lairArena(rx, rz, BackroomsShuffle.movedOn(s, k).epoch(rx, rz)) != null) {
                    lairDot = dot;
                    lairBest = k;
                    lairFound = true;
                }
            }
        }
        if (!found) return null;
        if (seekLair) {
            if (lairFound) best = lairBest;
            else deal = Deal.NONE;
        }
        return start(level, p, best, deal);
    }

    /** What a director's shift deals {@code p}: a lair (rarely, see {@link #lairMay}), a copy (Lobby only), or nothing. */
    static Deal roll(ServerLevel level, ServerPlayer p) {
        RandomSource r = level.getRandom();
        if (r.nextDouble() < LAIR_DEAL && lairMay(level, p)) return Deal.LAIR;
        if (Backrooms.lobby(level) && r.nextDouble() < MIMIC_DEAL) return Deal.MIMIC;
        return Deal.NONE;
    }

    /** Whether a lair may be dealt to {@code p}: a fight can happen, none dealt lately, none open near, the Crew together. */
    static boolean lairMay(ServerLevel level, ServerPlayer p) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || p.isCreative()) return false;
        Long last = LAST_LAIR.get(BackroomsLevels.of(level).id());
        if (last != null && level.getGameTime() - last < LAIR_GAP) return false;
        for (ServerPlayer m : com.jams.relicforge.party.Crews.mates(p))
            if (m.level() == level && !m.isSpectator() && m.distanceTo(p) > CREW_NEAR) return false;
        BossLairs.Found open = BossLairs.nearest(level, p.getBlockX(), p.getBlockZ(), LAIR_RINGS);
        return open == null || open.closed();
    }

    /** Ticks of Overtime one turn of the plaque costs the one who turns it (S21 A: slow, paid in Overtime). */
    public static final long STEER_COST = 1200;

    /**
     * Steering (S21 A): {@code p} works a region plaque, and the region beyond its doorway shifts in sight, its code one
     * step on. Costs them {@link #STEER_COST} of Overtime. False (and nothing paid) if it can't move now: someone in or
     * beside it, built in, a lair, not loaded, already moving, or nothing would change.
     */
    public static boolean steer(ServerLevel level, ServerPlayer p, int rx, int rz) {
        BackroomsShuffle.State s = BackroomsShuffle.state(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (s == null || plan == null || !shifts(level)) return false;
        long k = BackroomsShuffle.key(rx, rz);
        List<Shift> active = ACTIVE.get(BackroomsLevels.of(level).id());
        if (active != null) for (Shift sh : active) if (sh.region == k) return false;
        int span = plan.span(), x0 = rx * span, z0 = rz * span;
        if (!free(level, x0, z0, x0 + span, z0 + span) || BackroomsShuffle.pinned(level, plan, k) || !loaded(s, x0, z0, x0 + span, z0 + span)) return false;
        if (start(level, p, k, Deal.NONE) == null) return false;
        if (!p.isCreative()) OvertimeClock.set(p, OvertimeClock.ticks(p) + STEER_COST);
        return true;
    }

    /**
     * Starts region {@code k} shifting in {@code p}'s sight, dealing {@code deal} to its next epoch first; what moves, or
     * null if nothing would. Checks done.
     */
    private static String start(ServerLevel level, ServerPlayer p, long k, Deal deal) {
        BackroomsShuffle.State s = BackroomsShuffle.state(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        int span = plan.span(), h = plan.height();
        long best = k;
        int rx = BackroomsShuffle.rx(best), rz = BackroomsShuffle.rz(best);
        // The deal goes in before the diff, so what rises in sight is what was dealt. In the Lobby it's a promise to the
        // region's next epoch; elsewhere the lair was already in it (begin picked that neighbour).
        boolean dealt = false;
        if (deal != Deal.NONE) {
            dealt = !Backrooms.lobby(level) || BackroomsMimics.deal(level, p, rx, rz, BackroomsShuffle.movedOn(s, best).epoch(rx, rz), deal == Deal.LAIR);
            if (dealt && deal == Deal.LAIR) {
                LAST_LAIR.put(BackroomsLevels.of(level).id(), level.getGameTime());
                java.util.Set<Long> keys = DEALT_LAIRS.computeIfAbsent(BackroomsLevels.of(level).id(), x -> new java.util.HashSet<>());
                if (keys.size() > 256) keys.clear();
                keys.add(BossLairs.key(rx, rz, BackroomsShuffle.movedOn(s, best).epoch(rx, rz)));
            }
        }
        int x0 = rx * span, z0 = rz * span, x1 = x0 + span, z1 = z0 + span;
        // The watcher's storey: the floor under their feet and the ceiling over their head, in their own column.
        int floor = p.getBlockY() - 1, ceiling = p.getBlockY() + 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        while (floor > 0 && !solid(level, m.set(p.getBlockX(), floor, p.getBlockZ()))) floor--;
        while (ceiling < h - 1 && !solid(level, m.set(p.getBlockX(), ceiling, p.getBlockZ()))) ceiling++;
        List<Moving> moves = diff(level, s, plan, best, x0, z0, x1, z1, floor, ceiling, p);
        if (moves.isEmpty()) return null;
        long now = level.getGameTime();
        Shift shift = new Shift(best, x0, z0, x1, z1, floor, ceiling, now, moves);
        lamps(level, shift, p);
        ACTIVE.computeIfAbsent(BackroomsLevels.of(level).id(), id -> new ArrayList<>()).add(shift);
        // Warning: dust over the lines that will move, the hum dropping.
        int[] dust = dustColumns(moves);
        for (ServerPlayer w : audience(level, shift))
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> w), ShiftPacket.warn(x0, z0, x1, z1, floor, ceiling, dust));
        level.playSound(null, shift.midX(), floor + 2, shift.midZ(), com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.AMBIENT, 2.5f, 0.45f);
        return "region " + rx + ", " + rz + ": " + moves.size() + " blocks move in sight"
                + (dealt ? ", dealing " + (deal == Deal.LAIR ? "a lair" : "a copy") : "");
    }

    /**
     * A lair's Head has died ({@link BossLairs#closed}): the Unfinished Room folds away in front of whoever is near once
     * everyone has stepped out of it, instead of waiting for the quiet shuffle.
     */
    static void foldAway(ServerLevel level, int rx, int rz, int epoch) {
        if (!shifts(level)) return;
        FOLDS.computeIfAbsent(BackroomsLevels.of(level).id(), id -> new HashMap<>())
                .put(BackroomsShuffle.key(rx, rz), new long[] {level.getGameTime(), epoch});
    }

    /** Folds the closed lairs that can go now: empty, loaded, someone near to see it. */
    private static void folds(ServerLevel level, String id, long now) {
        Map<Long, long[]> waiting = FOLDS.get(id);
        if (waiting == null) return;
        BackroomsShuffle.State s = BackroomsShuffle.state(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (s == null || plan == null) return;
        int span = plan.span();
        waiting.entrySet().removeIf(e -> {
            long k = e.getKey(), at = e.getValue()[0];
            int rx = BackroomsShuffle.rx(k), rz = BackroomsShuffle.rz(k);
            if (now - at > FOLD_GIVE_UP || s.epochs.epoch(rx, rz) != (int) e.getValue()[1]) return true;
            if (now - at < FOLD_WAIT) return false;
            int x0 = rx * span, z0 = rz * span;
            if (!free(level, x0, z0, x0 + span, z0 + span) || BackroomsShuffle.pinned(level, plan, k) || !loaded(s, x0, z0, x0 + span, z0 + span))
                return false;
            List<Shift> active = ACTIVE.get(id);
            if (active != null) for (Shift sh : active) if (sh.region == k) return false;
            ServerPlayer watcher = null;
            double bestD = (double) SIGHT * SIGHT;
            for (ServerPlayer o : level.players()) {
                if (o.isSpectator()) continue;
                double dx = Math.max(0, Math.max(x0 - o.getX(), o.getX() - x0 - span)), dz = Math.max(0, Math.max(z0 - o.getZ(), o.getZ() - z0 - span));
                if (dx * dx + dz * dz < bestD) { bestD = dx * dx + dz * dz; watcher = o; }
            }
            return watcher != null && start(level, watcher, k, Deal.NONE) != null;
        });
        if (waiting.isEmpty()) FOLDS.remove(id);
    }

    /** Nobody (but spectators) in the box or within {@link #CLEAR} of it. */
    static boolean free(ServerLevel level, int x0, int z0, int x1, int z1) {
        for (ServerPlayer o : level.players()) {
            if (o.isSpectator()) continue;
            if (o.getX() >= x0 - CLEAR && o.getX() < x1 + 1 + CLEAR && o.getZ() >= z0 - CLEAR && o.getZ() < z1 + 1 + CLEAR) return false;
        }
        return true;
    }

    private static boolean loaded(BackroomsShuffle.State s, int x0, int z0, int x1, int z1) {
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) if (!s.loaded.contains(ChunkPos.asLong(cx, cz))) return false;
        return true;
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    /**
     * What changes in sight when region {@code region} moves on: blocks on the storey between {@code floor} and
     * {@code ceiling} (not the floor and ceiling themselves), within {@link #SIGHT} of the watcher, nearest first up to
     * {@link #MOST}. Each goes toward whichever of floor and ceiling is nearer, the wave reaching the far side first.
     */
    static List<Moving> diff(ServerLevel level, BackroomsShuffle.State s, LevelPlan plan, long region,
                             int x0, int z0, int x1, int z1, int floor, int ceiling, ServerPlayer watcher) {
        Epochs next = BackroomsShuffle.movedOn(s, region);
        int h = plan.height();
        PlacedBlocks placed = PlacedBlocks.get(level);
        List<Moving> out = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int lo = Math.max(0, floor + 1), hi = Math.min(h - 1, ceiling - 1);
        if (hi < lo) return out;
        double far = 1;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                int bx = cx << 4, bz = cz << 4;
                int[] tiles = new int[256 * h];
                plan.fill(bx, bz, 16, 16, next, (x, y, z, t) -> {
                    if (y >= 0 && y < h) tiles[(x - bx) + 16 * ((z - bz) + 16 * y)] = t;
                });
                for (int dz = 0; dz < 16; dz++) {
                    for (int dx = 0; dx < 16; dx++) {
                        int x = bx + dx, z = bz + dz;
                        if (x < x0 || x > x1 || z < z0 || z > z1) continue;
                        double ex = x + 0.5 - watcher.getX(), ez = z + 0.5 - watcher.getZ();
                        double d = Math.sqrt(ex * ex + ez * ez);
                        if (d > SIGHT) continue;
                        for (int y = lo; y <= hi; y++) {
                            pos.set(x, y, z);
                            BlockState want = BackroomsPalette.state(tiles[dx + 16 * (dz + 16 * y)]);
                            BlockState have = level.getBlockState(pos);
                            if (have == want || placed.placed(pos) || BackroomsShuffle.keeps(level, plan, pos, have)) continue;
                            int up = ceiling - y, down = y - floor;
                            out.add(new Moving(pos.immutable(), want, up < down ? up : -down, (int) Math.round(d * 1000)));
                            far = Math.max(far, d);
                        }
                    }
                }
            }
        }
        out.sort(Comparator.comparingInt(Moving::delay));
        if (out.size() > MOST) out = new ArrayList<>(out.subList(0, MOST));
        // The wave: the far side of the region moves first and it rolls toward the watcher.
        List<Moving> waved = new ArrayList<>(out.size());
        for (Moving mv : out) {
            double d = mv.delay() / 1000.0;
            waved.add(new Moving(mv.pos(), mv.to(), mv.travel(), (int) Math.round(WAVE * (1 - d / far))));
        }
        return waved;
    }

    /** A few of the moving columns, for the warning's dust. */
    private static int[] dustColumns(List<Moving> moves) {
        int n = Math.min(48, moves.size());
        int[] out = new int[n * 2];
        for (int i = 0; i < n; i++) {
            Moving mv = moves.get((int) ((long) i * moves.size() / n));
            out[i * 2] = mv.pos().getX();
            out[i * 2 + 1] = mv.pos().getZ();
        }
        return out;
    }

    /** The lit panels between the watcher and the region (and in it) go out in a wave toward it. */
    private static void lamps(ServerLevel level, Shift shift, ServerPlayer watcher) {
        int px = watcher.getBlockX(), pz = watcher.getBlockZ();
        int ax = Math.min(px, shift.x0) - 4, az = Math.min(pz, shift.z0) - 4;
        int bx = Math.max(px, shift.x1) + 4, bz = Math.max(pz, shift.z1) + 4;
        if ((long) (bx - ax) * (bz - az) > 128 * 128) return;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        double far = Math.max(1, Math.hypot(shift.midX() - px, shift.midZ() - pz) + 24);
        for (int x = ax; x <= bx; x++) {
            for (int z = az; z <= bz; z++) {
                for (int y = shift.ceiling - 1; y <= shift.ceiling + 1; y++) {
                    BlockState st = level.getBlockState(m.set(x, y, z));
                    if (!(st.getBlock() instanceof FluorescentPanelBlock) || !st.getValue(FluorescentPanelBlock.LIT)) continue;
                    // only those on the line out to the region: nearer the region than the watcher is, or in it
                    double toRegion = Math.hypot(shift.midX() - x, shift.midZ() - z), toWatcher = Math.hypot(px - x, pz - z);
                    if (toRegion > Math.hypot(shift.midX() - px, shift.midZ() - pz) + 6) continue;
                    shift.lamps.add(m.immutable());
                    shift.lampDelay.add((int) Math.round(WARN * 0.8 * Math.min(1, toWatcher / far)));
                }
            }
        }
    }

    /** Players who see and hear a shift. */
    static List<ServerPlayer> audience(ServerLevel level, Shift s) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players())
            if (Math.abs(p.getX() - s.midX()) < AUDIENCE && Math.abs(p.getZ() - s.midZ()) < AUDIENCE) out.add(p);
        return out;
    }

    /** One tick of a shift; true when it's over. */
    static boolean step(ServerLevel level, Shift s, long now) {
        long age = now - s.start;
        if (age < WARN) {
            for (int i = 0; i < s.lamps.size(); i++) if (s.lampDelay.get(i) == age) lamp(level, s.lamps.get(i), false);
            return false;
        }
        BackroomsShuffle.State state = BackroomsShuffle.state(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (state == null || plan == null) return true;
        if (!s.moved) {
            s.moved = true;
            // Someone stepped in during the warning: the room holds still after all.
            if (!free(level, s.x0, s.z0, s.x1, s.z1) || BackroomsShuffle.pinned(level, plan, s.region)) {
                relight(level, s);
                return true;
            }
            List<Moving> moves = new ArrayList<>();
            List<BlockState> from = new ArrayList<>();
            for (Moving mv : s.moves) {
                BlockState have = level.getBlockState(mv.pos());
                if (have == mv.to() || BackroomsShuffle.keeps(level, plan, mv.pos(), have)) continue;
                moves.add(mv);
                from.add(have);
            }
            for (ServerPlayer w : audience(level, s))
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> w), ShiftPacket.move(moves, from));
            BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            for (Moving mv : moves) level.setBlock(mv.pos(), air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            level.playSound(null, s.midX(), s.floor + 2, s.midZ(), com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.AMBIENT, 2.0f, 0.4f);
            level.playSound(null, s.midX(), s.floor + 2, s.midZ(), com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.AMBIENT, 1.6f, 0.35f);
            return false;
        }
        if (age == WARN + MOVE / 2)
            level.playSound(null, s.midX(), s.floor + 2, s.midZ(), com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.AMBIENT, 1.4f, 0.3f);
        if (age < WARN + MOVE) return false;
        // Settle: the region moves on for real, and everything stands where the ghosts came to rest.
        BackroomsShuffle.moveOnNow(level, state, plan, s.region);
        relight(level, s);
        level.playSound(null, s.midX(), s.floor + 2, s.midZ(), com.jams.relicforge.secret.BuildingSounds.SETTLE, SoundSource.AMBIENT, 0.7f, 0.45f);
        level.playSound(null, s.midX(), s.floor + 2, s.midZ(), LevelDoors.sound(level, false), SoundSource.AMBIENT, 1.5f, BackroomsLevels.is(level) ? 0.85f : 0.5f);
        return true;
    }

    private static void relight(ServerLevel level, Shift s) {
        for (BlockPos p : s.lamps) lamp(level, p, true);
    }

    private static void lamp(ServerLevel level, BlockPos p, boolean lit) {
        BlockState st = level.getBlockState(p);
        if (st.getBlock() instanceof FluorescentPanelBlock && st.getValue(FluorescentPanelBlock.LIT) != lit)
            level.setBlock(p, st.setValue(FluorescentPanelBlock.LIT, lit), Block.UPDATE_CLIENTS);
    }
}
