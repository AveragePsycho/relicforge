package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.inside.cells.Censor;
import com.jams.relicforge.archivist.inside.cells.StacksSpawning;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan.Parts;
import com.jams.relicforge.core.archivist.inside.StacksState;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.core.archivist.inside.layout.StacksLayout;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Ring two's ground at work (blight/archivist-inside-design.md G3A, G4A), beside {@link Stacks}: the book lift that
 * carries whoever stands on it between the nave and the upper stacks; falling stacks that topple across the way on a
 * timer or as someone passes (a hit, and books lying in the way until they're stood back up); the reshelving section
 * sliding to its next arrangement each time the Page-turn passes it; reading rooms where noise (sprinting, fighting)
 * wakes Censors; catalogue locks that open when the margin notes are poured into in the order they flash (a wrong one
 * puts them all out); and the marked shelf in the upper stacks that, pulled, bridges the nave for a while. What it
 * changes lives in {@link InsideState#stacksGround} and is drawn by {@link StacksPlan} (restamped as it changes).
 */
final class StacksGround {
    private StacksGround() {}

    /** Ticks stood on the lift before it moves; ticks it takes between the nave and the upper stacks. */
    static final int LIFT_STAND = 20, LIFT_RIDE = 70;
    /** Falling stacks: how often each falls with someone near (staggered), the creak before, how long they lie, the rest after. */
    static final int FALL_EVERY = 20 * 45, FALL_WARN = 24, FALL_LIE = 20 * 20, FALL_REST = 20 * 8;
    static final float FALL_HIT = 6;
    /** A pulled shelf: how long it bridges the gap, and the warning before it slides back. */
    static final int PULL_FOR = 20 * 30, PULL_WARN = 20 * 5;
    /** Reading rooms: noise (half-seconds of it) that wakes them, how soon they wake again, Censors at most about the room. */
    static final int NOISE_WAKES = 2, HUSH_EVERY = 20 * 30, HUSH_CAP = 3;
    /** Font a margin note takes; ticks between pours into notes. */
    static final double MARK_COST = InsideRules.POUR;
    static final int MARK_COOL = 10;
    /** How near (blocks) a player must be for the stacks to fall by the clock, or to see a margin note's flash. */
    static final double NEAR = 48;

    private record Ride(long start, double x, double z, double y0, double y1) {}

    private static final Map<UUID, Integer> ON_LIFT = new HashMap<>();
    private static final Map<UUID, Ride> RIDING = new HashMap<>();
    /** Falling stacks creaking: (d, group) -> the ring time they fall. */
    private static final Map<Integer, Long> CREAKING = new HashMap<>();
    /** What the blocks last showed: falling stacks down, shelves pulled (by key), each district's arrangement. */
    private static final Map<Integer, Boolean> SHOWN_FALL = new HashMap<>(), SHOWN_PULL = new HashMap<>();
    private static final int[] SHOWN_SHELVES = new int[StacksPlan.DISTRICTS];
    private static final Set<Integer> PULL_WARNED = new HashSet<>();
    private static final Map<UUID, Integer> NOISE = new HashMap<>();
    private static final Set<UUID> READING = new HashSet<>();
    private static final long[] HUSHED = new long[StacksPlan.DISTRICTS];
    private static final Map<UUID, Integer> MARK_AT = new HashMap<>();

    static void clear() {
        ON_LIFT.clear();
        RIDING.clear();
        CREAKING.clear();
        SHOWN_FALL.clear();
        SHOWN_PULL.clear();
        java.util.Arrays.fill(SHOWN_SHELVES, -1);
        PULL_WARNED.clear();
        NOISE.clear();
        READING.clear();
        java.util.Arrays.fill(HUSHED, Long.MIN_VALUE / 2);
        MARK_AT.clear();
    }

    static {
        clear();
    }

    /** Where someone stands on ring two: district, along, across, floor. */
    record Pos(int d, int l, int zl, int floor) {
        static Pos of(double x, double y, double z) {
            int r = StacksPlan.wrap((int) Math.floor(x));
            return new Pos(StacksPlan.district(r), StacksPlan.local(r), (int) Math.floor(z) - Bands.TWO_Z, StacksPlan.floorAt(y));
        }

        Ground ground() {
            return StacksPlan.layout(d).ground(floor, l, zl);
        }
    }

    /** The world x of district d's block l nearest world x {@code near}. */
    static double x(int d, double l, double near) {
        return Stacks.nearestCopy(StacksPlan.start(d) + l, near);
    }

    /** Redraws a box of district d, in its own coordinates (zl across from the band's middle), on every copy. */
    static void restamp(ServerLevel level, int d, int l0, int zl0, int l1, int zl1, int y0, int y1) {
        int x = StacksPlan.start(d);
        InsideWork.restamp(level, Bands.TWO_LEN, x + l0, Bands.TWO_Z + zl0, x + l1, Bands.TWO_Z + zl1, y0, y1);
    }

    // ---- ticking ----------------------------------------------------------------------------------------------------

    static void tick(ServerLevel level, InsideState s, List<ServerPlayer> two) {
        rides(level);
        lifts(level, two);
        stacks(level, s, two);
    }

    /** Every ten ticks: what changed is redrawn; reading rooms listen; margin notes flash their order; shelves slip. */
    static void slow(ServerLevel level, InsideState s, List<ServerPlayer> two) {
        StacksState g = s.stacksGround;
        StacksPlan.View v = s.view().stacks();
        long t = s.time;
        for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
            Parts P = StacksPlan.parts(d);
            // falling stacks stood back up (or fallen without us: a command)
            for (int i = 0; i < P.groups.size(); i++) {
                int key = d * StacksState.GROUPS + i;
                boolean now = g.fallen(d, i, t);
                Boolean was = SHOWN_FALL.put(key, now);
                if (was != null && was != now) {
                    if (!now) standBack(level, d, P.groups.get(i), two);
                    restampGroup(level, d, P.groups.get(i));
                }
            }
            // pulled shelves: a warning before one slides back, and redrawn as it goes
            for (int b = 0; b < P.bridges.size(); b++) {
                int key = d * StacksState.BRIDGES + b;
                long until = g.pulledUntil(d, b);
                if (until > t && until - t <= PULL_WARN && PULL_WARNED.add(key)) {
                    for (ServerPlayer p : two) {
                        Pos q = Pos.of(p.getX(), p.getY(), p.getZ());
                        if (q.d != d || q.floor < 2) continue;
                        p.displayClientMessage(Component.translatable("message.relicforge.inside.shelf_slipping"), true);
                        level.playSound(null, p.blockPosition(), SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 1.5f, 0.5f);
                    }
                }
                boolean now = g.pulled(d, b, t);
                Boolean was = SHOWN_PULL.put(key, now);
                if (was != null && was != now) {
                    if (!now) PULL_WARNED.remove(key);
                    restampBridge(level, d, P, b);
                }
            }
            // the reshelving section slides on once the Page has passed it
            int k = v.reshelved(d);
            if (SHOWN_SHELVES[d] != -1 && SHOWN_SHELVES[d] != k) reshelve(level, d, P, two);
            SHOWN_SHELVES[d] = k;
            // a catalogue lock's margin notes flash the order they want
            if (P.locks && !g.lockOpen[d] && !P.marks.isEmpty()) {
                int phase = (int) (t / 10 % (P.order.length + 5));
                if (phase < P.order.length) {
                    int[] m = P.marks.get(P.order[phase]);
                    for (ServerPlayer p : two) {
                        double mx = x(d, m[0] + 0.5, p.getX());
                        if (Math.abs(mx - p.getX()) > NEAR || p.getY() > StacksPlan.G1) continue;
                        InsideCues.markHint(p, mx, RingPlan.FLOOR + 3, Bands.TWO_Z + m[1] + 0.5, phase + 1, P.rank(P.order[phase]) < g.marks[d]);
                    }
                }
            }
        }
        reading(level, s, two);
    }

    // ---- the book lift ------------------------------------------------------------------------------------------------

    /** Standing on a book lift's platform (the nave's or the upper stacks'): after a moment it carries you to the other. */
    static void lifts(ServerLevel level, List<ServerPlayer> two) {
        for (ServerPlayer p : two) {
            UUID id = p.getUUID();
            if (RIDING.containsKey(id) || p.isSpectator()) continue;
            Pos q = Pos.of(p.getX(), p.getY(), p.getZ());
            Parts P = StacksPlan.parts(q.d);
            boolean on = P.liftL >= 0 && (q.floor == 0 || q.floor == 3) && Math.abs(q.l - P.liftL) <= 1
                    && (q.zl >= 0) == (P.liftZ >= 0) && Math.abs(Math.abs(q.zl + 0.5) - Math.abs(P.liftZ + 0.5)) <= 1
                    && p.getY() - StacksPlan.levelY(q.floor) - 1 < 0.7 && p.onGround();
            if (!on) {
                ON_LIFT.remove(id);
                continue;
            }
            int stood = ON_LIFT.merge(id, 1, Integer::sum);
            double cx = x(q.d, P.liftL + 0.5, p.getX()), cz = Bands.TWO_Z + P.liftZ + 0.5;
            if (stood == 1) {
                p.displayClientMessage(Component.translatable(q.floor == 0 ? "message.relicforge.inside.lift_up" : "message.relicforge.inside.lift_down"), true);
                level.playSound(null, p.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.2f, 0.6f);
            }
            if (stood % 5 == 1) InsideCues.bookLift(level, cx, StacksPlan.levelY(q.floor) + 1.05, cz, StacksPlan.H3, stood / (float) LIFT_STAND, q.floor == 0);
            if (stood < LIFT_STAND) continue;
            ON_LIFT.remove(id);
            double y0 = p.getY(), y1 = q.floor == 0 ? StacksPlan.G3 + 1 : RingPlan.FLOOR + 1;
            RIDING.put(id, new Ride(p.server.getTickCount(), cx, cz, y0, y1));
            level.playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.4f, 1.6f);
            level.playSound(null, p.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.4f, 0.5f);
        }
    }

    /** Riders carried up or down the shaft, a little each tick (never through the upper stacks' deck until the end). */
    static void rides(ServerLevel level) {
        MinecraftServer server = level.getServer();
        Iterator<Map.Entry<UUID, Ride>> it = RIDING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Ride> e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Ride r = e.getValue();
            if (p == null || p.level() != level || !p.isAlive()) {
                it.remove();
                continue;
            }
            double f = Math.min(1, (server.getTickCount() - r.start) / (double) LIFT_RIDE);
            double ease = f * f * (3 - 2 * f);
            double y = r.y0 + (r.y1 - r.y0) * ease;
            if (f < 1) y = Math.min(y, StacksPlan.G3 - 2.0);
            p.teleportTo(level, r.x, y, r.z, p.getYRot(), p.getXRot());
            p.setDeltaMovement(Vec3.ZERO);
            p.resetFallDistance();
            InsideCues.liftRider(level, p);
            if (f >= 1) {
                it.remove();
                level.playSound(null, p.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.2f, 0.8f);
                InsideCues.bookLift(level, r.x, r.y1 + 0.05, r.z, 0, 1, false);
            }
        }
    }

    /** Whether {@code p} is riding a book lift now. */
    static boolean riding(ServerPlayer p) {
        return RIDING.containsKey(p.getUUID());
    }

    // ---- falling stacks -----------------------------------------------------------------------------------------------

    static void stacks(ServerLevel level, InsideState s, List<ServerPlayer> two) {
        if (two.isEmpty()) return;
        long t = s.time;
        StacksState g = s.stacksGround;
        for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
            Parts P = StacksPlan.parts(d);
            for (int i = 0; i < P.groups.size(); i++) {
                int key = d * StacksState.GROUPS + i;
                int[] G = P.groups.get(i);
                Long at = CREAKING.get(key);
                if (at != null) {
                    if (t >= at) {
                        CREAKING.remove(key);
                        fall(level, s, d, i, two);
                    }
                    continue;
                }
                if (g.fallen(d, i, t) || t < g.fallenUntil(d, i) + FALL_REST) continue;
                boolean near = false, under = false;
                for (ServerPlayer p : two) {
                    if (p.isSpectator()) continue;
                    double gx = x(d, (G[0] + G[1]) * 0.5 + 0.5, p.getX());
                    if (Math.abs(gx - p.getX()) < NEAR && p.getY() < StacksPlan.G1) near = true;
                    Pos q = Pos.of(p.getX(), p.getY(), p.getZ());
                    if (q.d == d && q.floor == 0 && q.l >= G[0] - 1 && q.l <= G[1] + 1 && q.zl >= G[2] - 1 && q.zl <= G[3] + 1) under = true;
                }
                boolean clock = near && Math.floorMod(t + (long) (d * 131 + i * 977), (long) FALL_EVERY) == 0;
                if (!under && !clock) continue;
                CREAKING.put(key, t + FALL_WARN);
                double gx = StacksPlan.start(d) + (G[0] + G[1]) * 0.5 + 0.5, gz = Bands.TWO_Z + (G[4] == 1 ? 0 : G[6] == 0 ? -StacksPlan.NAVE + 0.5 : StacksPlan.NAVE - 0.5);
                for (ServerPlayer p : two) {
                    double px = Stacks.nearestCopy(gx, p.getX());
                    if (Math.abs(px - p.getX()) > NEAR) continue;
                    InsideCues.stackCreak(p, px, RingPlan.FLOOR + (G[4] == 1 ? 10 : 7), gz, (G[1] - G[0] + 1) * 0.5f);
                    level.playSound(null, BlockPos.containing(px, RingPlan.FLOOR + 6, gz), SoundEvents.CHISELED_BOOKSHELF_HIT, SoundSource.BLOCKS, 2f, 0.4f);
                    level.playSound(null, BlockPos.containing(px, RingPlan.FLOOR + 6, gz), SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 1.6f, 0.5f);
                }
            }
        }
    }

    /** Falling stacks (d, i) come down: whoever is under them is hit, and the books lie in the way a while. */
    static void fall(ServerLevel level, InsideState s, int d, int i, List<ServerPlayer> two) {
        Parts P = StacksPlan.parts(d);
        int[] G = P.groups.get(i);
        long t = s.time;
        s.stacksGround.fall(d, i, t + FALL_LIE);
        SHOWN_FALL.put(d * StacksState.GROUPS + i, true);
        restampGroup(level, d, G);
        boolean gap = G[4] == 1;
        for (ServerPlayer p : two) {
            if (p.isSpectator()) continue;
            Pos q = Pos.of(p.getX(), p.getY(), p.getZ());
            if (q.d != d || q.floor != 0 || q.l < G[0] || q.l > G[1] || q.zl < G[2] || q.zl > G[3]) continue;
            p.hurt(level.damageSources().fallingBlock(null), FALL_HIT);
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 1, false, true, true));
            if (gap) {
                // out of the gap's heap, back the way they came
                double by = q.l <= G[5] ? G[0] - 1.5 - q.l : G[1] + 2.5 - q.l;
                p.teleportTo(level, p.getX() + by, RingPlan.FLOOR + 1, p.getZ(), p.getYRot(), p.getXRot());
            } else {
                p.teleportTo(level, p.getX(), RingPlan.FLOOR + 2, p.getZ(), p.getYRot(), p.getXRot());
            }
            p.displayClientMessage(Component.translatable("message.relicforge.inside.stacks_fell_on"), true);
        }
        double gx = StacksPlan.start(d) + G[0];
        for (ServerPlayer p : two) {
            double px = Stacks.nearestCopy(gx, p.getX());
            if (Math.abs(px - p.getX()) > NEAR * 2) continue;
            InsideCues.stackFall(p, new Vec3(px, RingPlan.FLOOR + 1, Bands.TWO_Z + G[2]), new Vec3(px + G[1] - G[0] + 1, RingPlan.FLOOR + (gap ? 3 : 2), Bands.TWO_Z + G[3] + 1));
        }
        BlockPos at = BlockPos.containing(gx + (G[1] - G[0]) * 0.5, RingPlan.FLOOR + 2, Bands.TWO_Z + (G[2] + G[3]) * 0.5);
        for (ServerPlayer p : two) {
            if (Math.abs(Stacks.nearestCopy(gx, p.getX()) - p.getX()) > NEAR * 2) continue;
            BlockPos here = BlockPos.containing(Stacks.nearestCopy(at.getX(), p.getX()), at.getY(), at.getZ());
            level.playSound(null, here, SoundEvents.CHISELED_BOOKSHELF_BREAK, SoundSource.BLOCKS, 3f, 0.5f);
            level.playSound(null, here, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 3f, 0.4f);
            level.playSound(null, here, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2f, 0.6f);
        }
    }

    /** Stacks standing back up: anyone in the leaning stack's row steps out toward the nave's middle first. */
    static void standBack(ServerLevel level, int d, int[] G, List<ServerPlayer> two) {
        if (G[4] == 1) return;
        int towerZ = G[6] == 0 ? -StacksPlan.NAVE : StacksPlan.NAVE - 1;
        for (ServerPlayer p : two) {
            Pos q = Pos.of(p.getX(), p.getY(), p.getZ());
            if (q.d != d || q.floor != 0 || q.l < G[0] || q.l > G[1] || q.zl != towerZ) continue;
            p.teleportTo(level, p.getX(), RingPlan.FLOOR + 1, p.getZ() + (G[6] == 0 ? 2 : -2), p.getYRot(), p.getXRot());
        }
    }

    static void restampGroup(ServerLevel level, int d, int[] G) {
        restamp(level, d, G[0] - 1, G[2] - 1, G[1] + 1, G[3] + 1, RingPlan.FLOOR, RingPlan.FLOOR + StacksPlan.SHELF_H);
    }

    // ---- reshelving -----------------------------------------------------------------------------------------------

    /** The section's shelves slide to their next arrangement: redrawn, and anyone a shelf would close on is set in a cell's middle. */
    static void reshelve(ServerLevel level, int d, Parts P, List<ServerPlayer> two) {
        if (P.reW <= 0) return;
        int C = StacksLayout.CELL, l0 = StacksLayout.LB + C * P.reI0, l1 = StacksLayout.LB + C * (P.reI0 + P.reW);
        int za = StacksLayout.zOf(P.reSide, StacksPlan.NAVE), zb = StacksLayout.zOf(P.reSide, Bands.TWO_HALF - 1);
        restamp(level, d, l0, Math.min(za, zb), l1, Math.max(za, zb), RingPlan.FLOOR, RingPlan.FLOOR + StacksPlan.SHELF_H);
        for (ServerPlayer p : two) {
            Pos q = Pos.of(p.getX(), p.getY(), p.getZ());
            if (q.d != d || q.floor != 0 || !P.inReshelf(q.l, q.zl)) continue;
            int rl = q.l - StacksLayout.LB, ru = (q.zl >= 0 ? q.zl : -q.zl - 1) - StacksLayout.BASE[0];
            if (rl % C != 0 && ru % C != 0) continue;
            // on a line a shelf may now stand on: into the cell's middle
            int ml = StacksLayout.LB + (rl / C) * C + 2, mz = StacksLayout.zOf(P.reSide, StacksLayout.BASE[0] + (ru / C) * C + 2);
            p.teleportTo(level, x(d, ml + 0.5, p.getX()), RingPlan.FLOOR + 1, Bands.TWO_Z + mz + 0.5, p.getYRot(), p.getXRot());
        }
        double cx = StacksPlan.start(d) + (l0 + l1) * 0.5;
        for (ServerPlayer p : two) {
            double px = Stacks.nearestCopy(cx, p.getX());
            if (Math.abs(px - p.getX()) > NEAR * 2) continue;
            InsideCues.reshelve(p, new Vec3(px - (l1 - l0) * 0.5, RingPlan.FLOOR + 1, Bands.TWO_Z + Math.min(za, zb)),
                    new Vec3(px + (l1 - l0) * 0.5, RingPlan.FLOOR + StacksPlan.SHELF_H, Bands.TWO_Z + Math.max(za, zb) + 1));
            if (Math.abs(px - p.getX()) < NEAR) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.reshelved"), true);
                level.playSound(null, p.blockPosition(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.BLOCKS, 2f, 0.4f);
                level.playSound(null, p.blockPosition(), SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.2f, 0.5f);
            }
        }
    }

    // ---- reading rooms ------------------------------------------------------------------------------------------------

    /** Noise in a reading room (sprinting, fighting) wakes Censors there, now and then. */
    static void reading(ServerLevel level, InsideState s, List<ServerPlayer> two) {
        long t = s.time;
        for (ServerPlayer p : two) {
            UUID id = p.getUUID();
            Pos q = Pos.of(p.getX(), p.getY(), p.getZ());
            if (p.isSpectator() || q.floor != 2 || q.ground() != Ground.READING) {
                READING.remove(id);
                NOISE.remove(id);
                continue;
            }
            if (READING.add(id)) p.displayClientMessage(Component.translatable("message.relicforge.inside.reading_room"), true);
            boolean loud = p.isSprinting() || p.tickCount - p.getLastHurtMobTimestamp() < 20 || p.hurtTime > 0;
            int n = loud ? NOISE.merge(id, 1, Integer::sum) : Math.max(0, NOISE.getOrDefault(id, 0) - 1);
            NOISE.put(id, n);
            if (n < NOISE_WAKES || t - HUSHED[q.d] < HUSH_EVERY) continue;
            HUSHED[q.d] = t;
            NOISE.put(id, 0);
            int have = level.getEntitiesOfClass(Censor.class, new AABB(p.blockPosition()).inflate(24)).size();
            int woke = 0;
            for (int k = 0; k < 2 && have + woke < HUSH_CAP; k++) {
                double a = level.random.nextDouble() * Math.PI * 2;
                if (StacksSpawning.wakeCensor(level, q.d, p.getX() + Math.cos(a) * 4, p.getY() + 3, p.getZ() + Math.sin(a) * 4) != null) woke++;
            }
            InsideCues.readingWake(level, p.position().add(0, 1, 0), 6);
            level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2.5f, 0.3f);
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 2f, 0.6f);
            for (ServerPlayer o : two) {
                Pos oq = Pos.of(o.getX(), o.getY(), o.getZ());
                if (oq.d == q.d && oq.floor == 2) o.displayClientMessage(Component.translatable("message.relicforge.inside.reading_woke"), true);
            }
        }
    }

    // ---- using the ground: margin notes, marked shelves ---------------------------------------------------------------

    /** {@code p} uses block {@code pos} on ring two: a margin note poured into, or a marked shelf pulled. True if it was one. */
    static boolean use(ServerPlayer p, BlockPos pos) {
        Pos q = Pos.of(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        Parts P = StacksPlan.parts(q.d);
        int m = P.markAt(q.l, q.zl);
        if (m >= 0 && pos.getY() >= RingPlan.FLOOR + 1 && pos.getY() <= RingPlan.FLOOR + 4) {
            mark(p, q.d, P, m, pos);
            return true;
        }
        int pm = P.pullAt(q.l, q.zl);
        if (pm >= 0 && pos.getY() > StacksPlan.G3 && pos.getY() <= StacksPlan.G3 + 3) {
            pull(p, q.d, P, P.pulls.get(pm)[2], pos);
            return true;
        }
        return false;
    }

    /** Pouring into margin note {@code m}: the next in the order lights (all of them open the locks); a wrong one puts them out. */
    static void mark(ServerPlayer p, int d, Parts P, int m, BlockPos pos) {
        MinecraftServer server = p.server;
        int now = server.getTickCount();
        Integer last = MARK_AT.get(p.getUUID());
        if (last != null && now - last < MARK_COOL && now >= last) return;
        MARK_AT.put(p.getUUID(), now);
        InsideState s = InsideState.of(server);
        StacksState g = s.stacksGround;
        ServerLevel level = p.serverLevel();
        if (g.lockOpen[d]) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.catalogue_open_already"), true);
            return;
        }
        int rank = P.rank(m);
        if (rank < g.marks[d]) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.mark_lit_already"), true);
            return;
        }
        if (Beyond.share(server, p.getUUID()) < MARK_COST - 1e-6) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.no_font"), true);
            return;
        }
        Beyond.spendShare(p, MARK_COST);
        Pouring.beam(level, p, pos);
        if (rank == g.marks[d]) {
            g.marks[d]++;
            restampMarks(level, d, P);
            if (g.marks[d] >= P.marks.size()) {
                g.lockOpen[d] = true;
                s.setDirty();
                restampLocks(level, d, P);
                InsideCues.pourBurst(level, Vec3.atCenterOf(pos), InsideCues.INDEX, 2);
                level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2f, 1.3f);
                level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_PICKUP_ENCHANTED, SoundSource.BLOCKS, 2f, 0.6f);
                for (ServerPlayer o : Inside.onRing(server, 2)) o.displayClientMessage(Component.translatable("message.relicforge.inside.catalogue_open", d + 1), false);
            } else {
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2f, 0.8f + 0.25f * g.marks[d]);
                p.displayClientMessage(Component.translatable("message.relicforge.inside.mark_lit", g.marks[d], P.marks.size()), true);
            }
        } else {
            boolean any = g.marks[d] > 0;
            g.marks[d] = 0;
            if (any) restampMarks(level, d, P);
            level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 2f, 0.4f);
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 2f, 0.5f);
            p.displayClientMessage(Component.translatable("message.relicforge.inside.mark_wrong"), true);
        }
    }

    static void restampMarks(ServerLevel level, int d, Parts P) {
        for (int[] mk : P.marks) restamp(level, d, mk[0], mk[1], mk[0], mk[1], RingPlan.FLOOR + 1, RingPlan.FLOOR + 4);
    }

    static void restampLocks(ServerLevel level, int d, Parts P) {
        for (com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle o : P.L.obstacles) {
            if (o.floor() != 0 || !o.type().contains("catalogue lock")) continue;
            restamp(level, d, o.l0() - 2, o.z0() - 2, o.l1() + 1, o.z1() + 1, RingPlan.FLOOR, RingPlan.FLOOR + StacksPlan.SHELF_H);
        }
        restampMarks(level, d, P);
    }

    /** Pulling marked shelf {@code b}'s handle: the shelf slides out across the gap, bridging the upper stacks a while. */
    static void pull(ServerPlayer p, int d, Parts P, int b, BlockPos pos) {
        InsideState s = InsideState.of(p.server);
        StacksState g = s.stacksGround;
        ServerLevel level = p.serverLevel();
        long t = s.time;
        if (g.pulled(d, b, t)) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.shelf_out", (g.pulledUntil(d, b) - t) / 20), true);
            return;
        }
        g.pull(d, b, t + PULL_FOR);
        SHOWN_PULL.put(d * StacksState.BRIDGES + b, true);
        PULL_WARNED.remove(d * StacksState.BRIDGES + b);
        restampBridge(level, d, P, b);
        int lw = P.bridges.get(b);
        double bx = x(d, lw + 2.5, p.getX());
        InsideCues.shelfPull(level, new Vec3(bx, StacksPlan.G3 + 1.1, Bands.TWO_Z - 6), new Vec3(bx, StacksPlan.G3 + 1.1, Bands.TWO_Z + 6));
        level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 2f, 0.5f);
        level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1.4f, 0.5f);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.shelf_pulled", PULL_FOR / 20), true);
    }

    static void restampBridge(ServerLevel level, int d, Parts P, int b) {
        int lw = P.bridges.get(b);
        restamp(level, d, lw, -8, lw + 4, 8, StacksPlan.G3, StacksPlan.G3 + 4);
    }

    // ---- tests --------------------------------------------------------------------------------------------------------

    /** Test: every falling stack in district d comes down now. */
    static void fallAll(ServerLevel level, InsideState s, int d) {
        List<ServerPlayer> two = Inside.onRing(level.getServer(), 2);
        for (int i = 0; i < StacksPlan.fallGroups(d); i++) fall(level, s, d, i, two);
    }

    /** Test: district d's reshelving section moves on one arrangement. */
    static void reshelveNow(ServerLevel level, InsideState s, int d) {
        s.stacksGround.reshelveBump[d]++;
        reshelve(level, d, StacksPlan.parts(d), Inside.onRing(level.getServer(), 2));
        SHOWN_SHELVES[d] = s.view().stacks().reshelved(d);
    }

    /** Test: district d's catalogue locks open. */
    static void unlock(ServerLevel level, InsideState s, int d) {
        s.stacksGround.lockOpen[d] = true;
        s.stacksGround.marks[d] = StacksPlan.parts(d).marks.size();
        s.setDirty();
        restampLocks(level, d, StacksPlan.parts(d));
    }

    /** Test: every marked shelf in district d pulled. */
    static void pullAll(ServerLevel level, InsideState s, int d) {
        Parts P = StacksPlan.parts(d);
        for (int b = 0; b < P.bridges.size(); b++) {
            s.stacksGround.pull(d, b, s.time + PULL_FOR);
            SHOWN_PULL.put(d * StacksState.BRIDGES + b, true);
            restampBridge(level, d, P, b);
        }
    }

    // ---- the test command: /relicforge archivist inside two ground ... -------------------------------------------------

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("ground")
                .executes(StacksGround::where)
                .then(districtArg("booklift", (c, d) -> {
                    Parts P = StacksPlan.parts(d);
                    return P.liftL < 0 ? 0 : tp(c.getSource().getPlayerOrException(), d, 0, P.liftL, P.liftZ);
                }))
                .then(districtArg("reading", (c, d) -> {
                    for (DistrictLayout.Obstacle o : StacksPlan.layout(d).obstacles) {
                        if (o.floor() == 2 && o.type().startsWith("reading")) return tp(c.getSource().getPlayerOrException(), d, 2, (o.l0() + o.l1()) / 2, (o.z0() + o.z1()) / 2);
                    }
                    c.getSource().sendFailure(Component.literal("District " + (d + 1) + " has no reading room"));
                    return 0;
                }))
                .then(districtArg("index", (c, d) -> {
                    DistrictLayout.Spot s = StacksPlan.layout(d).spot(DistrictLayout.Thing.INDEX, 0);
                    return tp(c.getSource().getPlayerOrException(), d, 0, s.l() + 1, s.z());
                }))
                .then(districtArg("fall", (c, d) -> act(c, level -> fallAll(level, InsideState.of(level.getServer()), d))))
                .then(districtArg("reshelve", (c, d) -> act(c, level -> reshelveNow(level, InsideState.of(level.getServer()), d))))
                .then(districtArg("lock", (c, d) -> act(c, level -> unlock(level, InsideState.of(level.getServer()), d))))
                .then(districtArg("pull", (c, d) -> act(c, level -> pullAll(level, InsideState.of(level.getServer()), d))));
    }

    private interface DistrictCommand {
        int run(CommandContext<CommandSourceStack> c, int d) throws CommandSyntaxException;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> districtArg(String name, DistrictCommand run) {
        return Commands.literal(name).then(Commands.argument("district", IntegerArgumentType.integer(1, StacksPlan.DISTRICTS))
                .executes(c -> run.run(c, IntegerArgumentType.getInteger(c, "district") - 1)));
    }

    private static int act(CommandContext<CommandSourceStack> c, Consumer<ServerLevel> what) {
        ServerLevel level = Inside.level(c.getSource().getServer());
        if (level == null) {
            c.getSource().sendFailure(Component.literal("The inside of the Archivist isn't loaded"));
            return 0;
        }
        what.accept(level);
        return where(c);
    }

    /** Onto district d's floor f at block (l, zl). */
    private static int tp(ServerPlayer p, int d, int f, int l, int zl) {
        double x = StacksPlan.start(d) + l + 0.5, z = Bands.TWO_Z + zl + 0.5;
        if (!Inside.in(p.level()) && !Inside.send(p, x, z, -90f)) return 0;
        ServerLevel level = Inside.level(p.server);
        if (level == null) return 0;
        p.teleportTo(level, x, StacksPlan.levelY(f) + 1, z, -90f, 0);
        p.resetFallDistance();
        return 1;
    }

    /** Where the speaker stands on ring two, and what its ground is doing in each district. */
    private static int where(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        InsideState s = InsideState.of(server);
        StringBuilder b = new StringBuilder("Ring two's ground");
        if (c.getSource().getEntity() instanceof ServerPlayer p && Inside.in(p.level()) && Bands.ring(p.getZ()) == 2) {
            Pos q = Pos.of(p.getX(), p.getY(), p.getZ());
            b.append(": district ").append(q.d + 1).append(", ").append(q.l).append(" in, ").append(q.zl).append(" across, ")
                    .append(StacksLayout.FLOOR_NAMES[q.floor]).append(" (").append(q.ground().name().toLowerCase(java.util.Locale.ROOT)).append(')');
            for (DistrictLayout.Segment sg : StacksPlan.layout(q.d).segments) {
                if (sg.lane() == DistrictLayout.Lane.MAIN && q.l >= sg.l0() && q.l < sg.l1()) b.append(", hall: ").append(sg.type());
            }
        }
        StacksPlan.View v = s.view().stacks();
        for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
            Parts P = StacksPlan.parts(d);
            int down = 0;
            for (int i = 0; i < P.groups.size(); i++) if (v.fallen(d, i)) down++;
            b.append("\n  district ").append(d + 1).append(": stacks down ").append(down).append('/').append(P.groups.size());
            if (P.reW > 0) b.append(", reshelved ").append(v.reshelved(d));
            if (P.locks) b.append(", notes ").append(v.marks(d)).append('/').append(P.marks.size()).append(v.lockOpen(d) ? " (open)" : "");
            for (int k = 0; k < P.bridges.size(); k++) b.append(", shelf ").append(v.pulled(d, k) ? "pulled" : "in");
            b.append(P.liftL >= 0 ? ", book lift" : "");
        }
        c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
        return 1;
    }
}
