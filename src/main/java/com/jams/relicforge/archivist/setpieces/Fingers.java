package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.fight.Ground;
import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.core.archivist.setpieces.FingerShape;
import com.jams.relicforge.core.archivist.setpieces.ReturnClient;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.archivist.setpieces.SetPiece;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Fingers (the Return reworked, Jams R2A/R3A, 2026-10-18; replaces the Reach): one of the blighted arms comes in
 * through the hole and points a single finger down into the world, its claw gouging the ground ({@link FingerShape},
 * real blocks, matched to the hand the sky draws over the build limit). It bucks on the beat (its back tilts a step),
 * flicks every few beats (whoever's on the claw is thrown off unless they crouch; its knuckles light the beat before),
 * and lurches on through spare ground toward someone's home. An Ascended player can grab its tip and wrestle it
 * (a press on every beat pins it still; {@link ReturnRules#MISSES} misses and it tears free). Small players climb its
 * back to the middle joint and cut the thread-seams there; all cut, everything below falls and crumbles, the arm yanks
 * the stump back up through the hole, the Archivist screams and leans in to look ({@link Attacks}), and the next finger
 * comes down somewhere else. Fingers needed: {@link ReturnRules#fingers}.
 *
 * <p>The finger moves on the beat but a few ticks after it ({@link ReturnRules#ON_BEAT} + 1), once the wrestler's
 * window has closed, so a press just after the heartbeat still holds it. Its blocks are rebuilt by difference, a few
 * thousand a tick, sets before clears so nobody standing on it drops through; anyone a new block lands in is lifted on
 * top of it.
 */
final class Fingers {
    private Fingers() {}

    static final int LANDING = 0, LIVE = 1, YANK = 2, LEAN = 3;

    /** Blocks still to set ({pos, kind}) and to clear for the pose being built ({@link #working}); not saved, rebuilt from the pose. */
    private static final ArrayDeque<long[]> SETS = new ArrayDeque<>();
    private static final ArrayDeque<Long> CLEARS = new ArrayDeque<>();
    @Nullable
    private static double[] working;
    private static int clearRate = ReturnRules.BUILD_PER_TICK;

    static void start(ServerLevel level, ReturnData d) {
        unbuild(level, d);
        d.needed = ReturnRules.fingers(SetPieces.online(level));
        d.severed = 0;
        d.eyesStruck = 0;
        d.arm = -1;
        d.fState = -1;
        d.setDirty();
        next(level, d);
    }

    // ---- a finger comes down ----------------------------------------------------------------------------------------

    /** The next finger: from the next blighted arm in turn, on the side of the tear toward someone's home. */
    static void next(ServerLevel level, ReturnData d) {
        List<ServerPlayer> here = SetPieces.here(level);
        if (here.isEmpty()) return; // tried again next second
        ArchivistState s = ArchivistState.of(level.getServer());
        List<Integer> arms = new ArrayList<>();
        for (int a = 0; a < 4; a++) if (!d.freed(a)) arms.add(a);
        int arm = arms.isEmpty() ? d.severed % 4 : arms.get(d.severed % arms.size());
        RandomSource rng = level.getRandom();
        ServerPlayer near = here.get(rng.nextInt(here.size()));
        BlockPos home = near.getRespawnPosition() != null && level.dimension().equals(near.getRespawnDimension()) ? near.getRespawnPosition() : near.blockPosition();
        List<BlockPos> homes = Ground.homes(level);
        double toward = Math.atan2(home.getZ() - s.tearZ(), home.getX() - s.tearX());
        for (int tries = 0; tries < 24; tries++) {
            double a = toward + (rng.nextDouble() - 0.5) * (tries < 12 ? 1.4 : Math.PI * 2);
            double r = ReturnRules.LAND_NEAR + rng.nextDouble() * (ReturnRules.LAND_FAR - ReturnRules.LAND_NEAR);
            int x = (int) Math.floor(s.tearX() + Math.cos(a) * r), z = (int) Math.floor(s.tearZ() + Math.sin(a) * r);
            if (!Ground.loaded(level, x, z) || !Ground.inside(x, z, 32) || !Ground.spare(level, new int[] {x - 16, z - 16, x + 16, z + 16}, homes)) continue;
            d.arm = arm;
            d.tipX = x + 0.5;
            d.tipZ = z + 0.5;
            d.groundY = ground(level, x, z);
            // the tip leads outward, away from the hole, its base back toward it under the hand
            d.yaw = a;
            d.targetX = home.getX();
            d.targetZ = home.getZ();
            d.dragged = 0;
            d.seamsBroken = 0;
            d.buck = 0;
            d.gripper = null;
            d.misses = 0;
            d.staggerUntil = 0;
            d.swatAt = Long.MIN_VALUE;
            d.stareAt = Long.MIN_VALUE;
            d.nextSwat = d.clock + ReturnRules.SWAT_EVERY;
            d.nextStare = d.clock + ReturnRules.STARE_EVERY / 2;
            state(d, LANDING);
            trench(level, x, d.groundY, z);
            level.playSound(null, x, d.groundY, z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 10f, 0.4f);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x + 0.5, d.groundY + 1, z + 0.5, 4, 3, 1, 3, 0);
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.finger_down", x, z, d.needed - d.severed), false);
            Ascension.syncAll(level.getServer());
            return;
        }
    }

    static void state(ReturnData d, int state) {
        d.fState = state;
        d.fStateAt = d.clock;
        d.setDirty();
    }

    /** The finger as it stands now. */
    static FingerShape.Pose pose(ReturnData d) {
        return FingerShape.Pose.resting(d.tipX, d.groundY, d.tipZ, d.yaw, ReturnRules.SINK).with(d.buck, 0);
    }

    @Nullable
    static FingerShape.Pose builtPose(ReturnData d) {
        double[] b = d.built;
        return b.length == 5 ? new FingerShape.Pose(b[0], b[1], b[2], b[3], b[4], 0) : null;
    }

    static double[] key(FingerShape.Pose p) {
        return new double[] {p.kx(), p.ky(), p.kz(), p.yaw(), p.buck()};
    }

    // ---- every tick -----------------------------------------------------------------------------------------------

    static void tick(ServerLevel level, ReturnData d) {
        if (d.fState < 0 || d.arm < 0) {
            if (d.clock % 20 == 0) next(level, d);
            return;
        }
        // nobody near it: it waits (though once it's severed, the yank and the lean run on wherever everyone is)
        if (d.fState <= LIVE && !Ground.loaded(level, (int) Math.floor(d.tipX), (int) Math.floor(d.tipZ))) return;
        long age = d.clock - d.fStateAt;
        switch (d.fState) {
            case LANDING -> {
                if (build(level, d, pose(d), ReturnRules.LAND_PER_TICK)) {
                    state(d, LIVE);
                    d.nextFlick = d.clock / ReturnRules.BEAT + ReturnRules.FLICK_EVERY;
                    level.playSound(null, d.tipX, d.groundY, d.tipZ, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 8f, 0.3f);
                    Ascension.syncAll(level.getServer());
                }
            }
            case LIVE -> live(level, d);
            case YANK -> {
                take(level, d);
                if (age >= ReturnRules.YANK) {
                    state(d, LEAN);
                    Ascension.syncAll(level.getServer());
                }
            }
            case LEAN -> {
                take(level, d);
                if (d.clock >= d.leanUntil) {
                    Attacks.leanEnds(level, d);
                    d.arm = -1;
                    d.fState = -1;
                    d.setDirty();
                    if (d.severed >= d.needed) won(level, d);
                    else next(level, d);
                    Ascension.syncAll(level.getServer());
                }
            }
            default -> {}
        }
    }

    static void live(ServerLevel level, ReturnData d) {
        FingerShape.Pose want = pose(d);
        double[] was = d.built;
        build(level, d, want, ReturnRules.BUILD_PER_TICK);
        if (d.built != was) Ascension.syncAll(level.getServer()); // the sky's hand follows the blocks
        FingerShape.Pose now = builtPose(d);
        if (now == null) now = want;
        boolean stagger = d.clock < d.staggerUntil;
        seams(level, d, now, stagger);
        int phase = (int) Math.floorMod(d.clock, (long) ReturnRules.BEAT);
        long beat = Math.floorDiv(d.clock, ReturnRules.BEAT);
        if (phase == 0) {
            // the heartbeat everyone times their presses to
            double[] mid = FingerShape.spine(now, FingerShape.PROX);
            level.playSound(null, mid[0], mid[1], mid[2], SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 12f, 0.5f);
            double[] tip = FingerShape.tip(now);
            level.playSound(null, tip[0], tip[1], tip[2], SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 6f, 0.6f);
            if (beat + 1 == d.nextFlick && !pinned(d, beat + 1) && !stagger) warnFlick(level, d, now);
        }
        if (phase == ReturnRules.ON_BEAT + 1) onBeat(level, d, beat, now, stagger);
        Attacks.swatTick(level, d, now);
    }

    /** The beat, acted on once the wrestler's window for it has closed. */
    static void onBeat(ServerLevel level, ReturnData d, long beat, FingerShape.Pose now, boolean stagger) {
        if (d.gripper != null) {
            ServerPlayer g = level.getServer().getPlayerList().getPlayer(d.gripper);
            double[] tip = FingerShape.tip(now);
            if (g == null || !Ascension.ascended(g) || Math.hypot(g.getX() - tip[0], g.getZ() - tip[2]) > ReturnRules.GRIP_RANGE * 1.6) {
                d.gripper = null;
            } else if (d.gripBeat != beat) {
                d.misses++;
                g.displayClientMessage(Component.translatable("archivist.relicforge.return.grip_miss", ReturnRules.MISSES - d.misses), true);
                if (d.misses >= ReturnRules.MISSES) tearFree(level, d, g);
            }
            d.setDirty();
        }
        boolean pinned = pinned(d, beat);
        if (pinned) {
            double[] tip = FingerShape.tip(now);
            level.playSound(null, tip[0], tip[1], tip[2], SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 4f, 0.3f);
            level.sendParticles(ParticleTypes.END_ROD, tip[0], tip[1] + 4, tip[2], 20, 3, 4, 3, 0.05);
            if (beat >= d.nextFlick) d.nextFlick = beat + ReturnRules.FLICK_EVERY;
            return;
        }
        if (stagger) return;
        if (beat >= d.nextFlick) {
            flick(level, d, now);
            d.nextFlick = beat + ReturnRules.FLICK_EVERY;
        }
        if (beat % ReturnRules.BUCK_EVERY == 0) {
            double b = FingerShape.buck(beat, ReturnRules.BUCK);
            if (b != d.buck) {
                d.buck = b;
                d.setDirty();
            }
        }
        if (beat % ReturnRules.LURCH_EVERY == 0) lurch(level, d);
    }

    /** Whether someone Ascended is holding it still for {@code beat}. */
    static boolean pinned(ReturnData d, long beat) {
        return d.gripper != null && d.gripBeat == beat;
    }

    static boolean pinnedNow(ReturnData d) {
        return pinned(d, ReturnRules.beatOf(d.clock)) || pinned(d, Math.floorDiv(d.clock, ReturnRules.BEAT));
    }

    // ---- moving it ------------------------------------------------------------------------------------------------

    /** It drags its claw on toward home through spare ground, a few blocks a lurch, unless it's close to a home. */
    static void lurch(ServerLevel level, ReturnData d) {
        List<BlockPos> homes = Ground.homes(level);
        double fx = Math.cos(d.yaw), fz = Math.sin(d.yaw);
        for (int step = 0; step < ReturnRules.LURCH; step++) {
            double nx = d.tipX + fx, nz = d.tipZ + fz;
            int bx = (int) Math.floor(nx), bz = (int) Math.floor(nz);
            boolean close = false;
            for (BlockPos h : homes) if (Math.hypot(h.getX() - nx, h.getZ() - nz) < ReturnRules.HOME_CLEAR) close = true;
            if (close || Math.hypot(d.targetX - nx, d.targetZ - nz) < ReturnRules.HOME_CLEAR || d.dragged >= ReturnRules.DRAG_MAX
                    || !Ground.loaded(level, bx, bz) || !Ground.inside(bx, bz, 24) || !Ground.spare(level, new int[] {bx - 4, bz - 4, bx + 4, bz + 4}, List.of())) {
                pound(level, d);
                return;
            }
            d.tipX = nx;
            d.tipZ = nz;
            d.dragged++;
            int g = ground(level, bx, bz);
            if (Math.abs(g - d.groundY) > 4) d.groundY = g;
            trench(level, bx, d.groundY, bz);
        }
        d.setDirty();
        level.playSound(null, d.tipX, d.groundY, d.tipZ, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 6f, 0.4f);
        Ascension.syncAll(level.getServer());
    }

    /** A trench round the claw, written down for the Godbox (spare ground only, checked before). */
    static void trench(ServerLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz > 10) continue;
                for (int dy = -ReturnRules.SINK - 1; dy <= 5; dy++) {
                    p.set(x + dx, y + dy, z + dz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, p) < 0 || fingerBlock(s)) continue;
                    if (dy <= 0 && level.getRandom().nextInt(3) == 0)
                        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 3, 0.5, 0.5, 0.5, 0.1);
                    FightBlocks.clear(level, p);
                }
            }
        }
    }

    /** Stopped short of a home: it beats the ground there, throwing everyone near off their feet. */
    static void pound(ServerLevel level, ReturnData d) {
        level.playSound(null, d.tipX, d.groundY, d.tipZ, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 6f, 0.4f);
        level.sendParticles(ParticleTypes.EXPLOSION, d.tipX, d.groundY + 1, d.tipZ, 8, 5, 0.5, 5, 0);
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(d.tipX, d.groundY, d.tipZ, d.tipX, d.groundY, d.tipZ).inflate(16, 8, 16))) {
            if (p.isCreative() || p.isSpectator() || Ascension.ascended(p)) continue;
            Vec3 away = new Vec3(p.getX() - d.tipX, 0, p.getZ() - d.tipZ).normalize().scale(1.2);
            p.push(away.x, 0.6, away.z);
            p.hurtMarked = true;
            p.hurt(level.damageSources().magic(), 4);
        }
    }

    /** The beat before a flick: its knuckles light and grind, and everyone on its claw is told to hold on. */
    static void warnFlick(ServerLevel level, ReturnData d, FingerShape.Pose now) {
        for (double u : new double[] {FingerShape.PROX, FingerShape.PROX + FingerShape.MID}) ring(level, now, u, ParticleTypes.FLAME, 40);
        double[] j = FingerShape.spine(now, FingerShape.PROX + FingerShape.MID);
        level.playSound(null, j[0], j[1], j[2], SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 8f, 0.6f);
        for (ServerPlayer p : on(level, now, FingerShape.PROX + FingerShape.MID - 6, 4)) p.displayClientMessage(Component.translatable("archivist.relicforge.return.flick_warn"), true);
        Ascension.syncAll(level.getServer());
    }

    /** The claw snaps up: whoever's standing on it and not crouched is thrown off. */
    static void flick(ServerLevel level, ReturnData d, FingerShape.Pose now) {
        double[] j = FingerShape.spine(now, FingerShape.PROX + FingerShape.MID);
        level.playSound(null, j[0], j[1], j[2], SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 8f, 0.4f);
        level.playSound(null, j[0], j[1], j[2], SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 8f, 0.5f);
        double[] side = FingerShape.side(now);
        for (ServerPlayer p : on(level, now, FingerShape.PROX + FingerShape.MID, 4)) {
            if (p.isShiftKeyDown()) {
                p.displayClientMessage(Component.translatable("archivist.relicforge.return.flick_held"), true);
                continue;
            }
            double s = level.getRandom().nextBoolean() ? 1 : -1;
            p.setDeltaMovement(side[0] * s * ReturnRules.FLICK_OUT, ReturnRules.FLICK_UP, side[2] * s * ReturnRules.FLICK_OUT);
            p.hurtMarked = true;
        }
        ring(level, now, FingerShape.PROX + FingerShape.MID, ParticleTypes.EXPLOSION, 6);
        flinchSky(level, d);
    }

    static void flinchSky(ServerLevel level, ReturnData d) {
        Ascension.syncAll(level.getServer());
    }

    /** A ring of particles round the finger {@code u} along. */
    static void ring(ServerLevel level, FingerShape.Pose p, double u, net.minecraft.core.particles.ParticleOptions kind, int n) {
        double[] c = FingerShape.spine(p, u), s = FingerShape.side(p), b = FingerShape.back(p);
        double r = FingerShape.width(u) / 2 + 0.6;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            double x = c[0] + (s[0] * Math.cos(a) + b[0] * Math.sin(a) * FingerShape.FLAT) * r;
            double y = c[1] + (s[1] * Math.cos(a) + b[1] * Math.sin(a) * FingerShape.FLAT) * r;
            double z = c[2] + (s[2] * Math.cos(a) + b[2] * Math.sin(a) * FingerShape.FLAT) * r;
            level.sendParticles(kind, x, y, z, 1, 0.1, 0.1, 0.1, 0.01);
        }
    }

    /** Players standing on (or clinging to) the finger from {@code from} along to the tip. */
    static List<ServerPlayer> on(ServerLevel level, FingerShape.Pose p, double from, double slack) {
        List<ServerPlayer> out = new ArrayList<>();
        double[] d = FingerShape.down(p), s = FingerShape.side(p), b = FingerShape.back(p);
        for (ServerPlayer pl : SetPieces.here(level)) {
            if (Ascension.ascended(pl)) continue;
            double ox = pl.getX() - p.kx(), oy = pl.getY() - p.ky(), oz = pl.getZ() - p.kz();
            double u = ox * d[0] + oy * d[1] + oz * d[2];
            if (u < from || u > FingerShape.LENGTH + 4) continue;
            double[] c = FingerShape.spine(p, Math.min(u, FingerShape.LENGTH));
            double cx = pl.getX() - c[0], cy = pl.getY() - c[1], cz = pl.getZ() - c[2];
            double across = cx * s[0] + cy * s[1] + cz * s[2], up = cx * b[0] + cy * b[1] + cz * b[2];
            double r = FingerShape.width(Math.min(u, FingerShape.LENGTH)) / 2 + slack;
            if (Math.abs(across) <= r && up >= -r * FingerShape.FLAT && up <= r * FingerShape.FLAT + 3) out.add(pl);
        }
        return out;
    }

    // ---- the wrestle ----------------------------------------------------------------------------------------------

    /** An Ascended player's right click near the tip: grab it, or press to hold it on the beat. True if it was for this. */
    static boolean press(ServerLevel level, ReturnData d, ServerPlayer p) {
        if (d.fState != LIVE) return false;
        FingerShape.Pose now = builtPose(d);
        if (now == null) return false;
        double[] tip = FingerShape.tip(now);
        boolean near = Math.hypot(p.getX() - tip[0], p.getZ() - tip[2]) <= ReturnRules.GRIP_RANGE && p.getY() < tip[1] + 60;
        boolean mine = p.getUUID().equals(d.gripper);
        if (!mine && !near) return false;
        if (!mine) {
            if (d.gripper != null) return false; // someone else has it
            d.gripper = p.getUUID();
            d.misses = 0;
            d.gripBeat = ReturnRules.onBeat(d.clock) ? ReturnRules.beatOf(d.clock) : Long.MIN_VALUE;
            d.setDirty();
            SetPieces.tookPart(p);
            level.playSound(null, tip[0], tip[1], tip[2], SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 4f, 0.5f);
            p.displayClientMessage(Component.translatable("archivist.relicforge.return.grip"), true);
            return true;
        }
        if (ReturnRules.onBeat(d.clock)) {
            long b = ReturnRules.beatOf(d.clock);
            if (d.gripBeat != b) {
                d.gripBeat = b;
                level.playSound(null, p.getX(), p.getY() + ReturnRules.EYE, p.getZ(), SoundEvents.NOTE_BLOCK_BASEDRUM.get(), SoundSource.PLAYERS, 3f, 0.6f);
            }
        } else {
            d.misses++;
            p.displayClientMessage(Component.translatable("archivist.relicforge.return.grip_miss", Math.max(0, ReturnRules.MISSES - d.misses)), true);
            if (d.misses >= ReturnRules.MISSES) tearFree(level, d, p);
        }
        d.setDirty();
        return true;
    }

    /** Too many beats missed: it tears free of the giant, knocking them back, and lurches on at once. */
    static void tearFree(ServerLevel level, ReturnData d, ServerPlayer g) {
        d.gripper = null;
        d.misses = 0;
        d.gripBeat = Long.MIN_VALUE;
        d.setDirty();
        FingerShape.Pose now = builtPose(d);
        Vec3 from = now == null ? g.position() : new Vec3(FingerShape.tip(now)[0], g.getY(), FingerShape.tip(now)[2]);
        Vec3 away = g.position().subtract(from).multiply(1, 0, 1);
        away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
        g.setDeltaMovement(away.x * 2.5, 0.8, away.z * 2.5);
        g.hurtMarked = true;
        g.hurt(level.damageSources().magic(), 8);
        level.playSound(null, g.getX(), g.getY(), g.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 4f, 0.5f);
        g.displayClientMessage(Component.translatable("archivist.relicforge.return.tore_free"), true);
        lurch(level, d);
    }

    // ---- its seams ------------------------------------------------------------------------------------------------

    /** The seams across its middle joint, riding its back; open to any blade while it's down. */
    static void seams(ServerLevel level, ReturnData d, FingerShape.Pose now, boolean stagger) {
        for (int i = 0; i < FingerShape.SEAMS; i++) {
            if ((d.seamsBroken & (1 << i)) != 0) continue;
            double[] at = FingerShape.seam(now, i);
            int index = d.severed * 8 + i;
            ArchivistPart seam = SetPieces.part(level, ArchivistPart.SEAM, index);
            if (seam == null) {
                if (!level.isLoaded(BlockPos.containing(at[0], at[1], at[2]))) continue;
                seam = SetPieces.spawn(level, ArchivistPart.SEAM, index, ReturnRules.seamHealth(SetPieces.online(level)), at[0], at[1] - 0.6, at[2]);
            } else if (seam.distanceToSqr(at[0], at[1] - 0.6, at[2]) > 0.25) {
                seam.teleportTo(at[0], at[1] - 0.6, at[2]);
            }
            seam.setVulnerable(true);
            seam.setHeld(stagger);
        }
    }

    static void seamBroken(ServerLevel level, ReturnData d, ArchivistPart seam) {
        if (d.fState != LIVE || seam.index() / 8 != d.severed) return;
        d.seamsBroken |= 1 << (seam.index() % 8);
        d.flinchAt = d.clock;
        d.setDirty();
        level.playSound(null, seam.getX(), seam.getY(), seam.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 6f, 0.5f);
        level.sendParticles(ParticleTypes.SONIC_BOOM, seam.getX(), seam.getY() + 1, seam.getZ(), 1, 0, 0, 0, 0);
        Motes.drop(level, seam.position().add(0, 1.5, 0), ReturnRules.MOTES_SEAM);
        int left = FingerShape.SEAMS - Integer.bitCount(d.seamsBroken & 7);
        if (left > 0) {
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.seam", left), true);
            Ascension.syncAll(level.getServer());
            return;
        }
        ServerPlayer cutter = seam.getLastHurtByMob() instanceof ServerPlayer sp ? sp : null;
        sever(level, d, cutter);
    }

    // ---- severed --------------------------------------------------------------------------------------------------

    /**
     * Its seams all cut: the middle joint parts, everything below it falls and crumbles, the hand yanks the stump back up
     * through the hole, it screams, its eye snaps to whoever cut it and it leans in to look.
     */
    static void sever(ServerLevel level, ReturnData d, @Nullable ServerPlayer cutter) {
        FingerShape.Pose now = builtPose(d);
        if (now == null) now = pose(d);
        SetPieces.clear(level, ArchivistPart.SEAM);
        d.severed++;
        d.seamsBroken = 0;
        d.gripper = null;
        d.swatAt = Long.MIN_VALUE;
        d.stareAt = Long.MIN_VALUE;
        d.flinchAt = d.clock;
        double[] cut = FingerShape.spine(now, FingerShape.PROX);
        if (cutter != null) {
            SetPieces.tookPart(cutter);
            com.jams.relicforge.advancement.CodeAdvancements.award(cutter, "beyond/finger");
            d.lookX = cutter.getX();
            d.lookY = cutter.getY();
            d.lookZ = cutter.getZ();
        } else {
            d.lookX = cut[0];
            d.lookY = cut[1];
            d.lookZ = cut[2];
        }
        d.lookUntil = d.clock + ReturnRules.LEAN;
        state(d, YANK);
        // the stump and the falling part come down in their own order (the work queue, below)
        SETS.clear();
        CLEARS.clear();
        working = null;
        List<Long> lower = new ArrayList<>(), stump = new ArrayList<>();
        double[] dn = FingerShape.down(now);
        for (long l : d.placed) {
            double u = (BlockPos.getX(l) + 0.5 - now.kx()) * dn[0] + (BlockPos.getY(l) + 0.5 - now.ky()) * dn[1] + (BlockPos.getZ(l) + 0.5 - now.kz()) * dn[2];
            (u >= FingerShape.PROX ? lower : stump).add(l);
        }
        Collections.shuffle(lower, new java.util.Random(level.getRandom().nextLong()));
        stump.sort((a, b) -> Integer.compare(BlockPos.getY(a), BlockPos.getY(b)));
        CLEARS.addAll(lower);
        CLEARS.addAll(stump);
        clearRate = Math.max(200, CLEARS.size() / Math.max(1, ReturnRules.YANK - 15));
        // whoever was on the falling part is let down gently
        for (ServerPlayer p : on(level, now, 0, 6)) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
        for (ServerPlayer p : SetPieces.here(level)) {
            level.playSound(null, p.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 1.2f, 0.4f);
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 1f, 0.5f);
        }
        level.sendParticles(ParticleTypes.SONIC_BOOM, cut[0], cut[1], cut[2], 6, 6, 4, 6, 0);
        level.sendParticles(ParticleTypes.END_ROD, cut[0], cut[1], cut[2], 200, 8, 6, 8, 0.4);
        int gy = ground(level, (int) Math.floor(cut[0]), (int) Math.floor(cut[2]));
        Motes.drop(level, new Vec3(cut[0], gy + 2, cut[2]), ReturnRules.MOTES_SEVER);
        // every second finger lost, a blighted arm whose threads are already cut beyond the wall comes free
        if (d.severed % 2 == 0) {
            int a = d.arm >= 0 && !d.freed(d.arm) && Beyond.armLoose(level.getServer(), d.arm) ? d.arm : -1;
            for (int i = 0; i < 4 && a < 0; i++) if (!d.freed(i) && Beyond.armLoose(level.getServer(), i)) a = i;
            if (a >= 0) freeArm(level, d, a);
        }
        SetPieces.say(level.getServer(), Component.translatable(d.severed >= d.needed ? "archivist.relicforge.return.severed_last" : "archivist.relicforge.return.severed",
                d.needed - d.severed), false);
        Attacks.leanBegins(level, d);
        Ascension.syncAll(level.getServer());
    }

    static void freeArm(ServerLevel level, ReturnData d, int arm) {
        d.freedMask |= 1 << arm;
        ArchivistState.freeArm(level.getServer());
        d.setDirty();
        SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.arm_freed"), false);
    }

    /** The Fingers won: every arm whose threads are cut comes free with them. */
    static void won(ServerLevel level, ReturnData d) {
        for (int a = 0; a < 4; a++) if (!d.freed(a) && Beyond.armLoose(level.getServer(), a)) freeArm(level, d, a);
        unbuild(level, d);
        SetPieces.won(level, d, d.tipX, d.tipZ);
    }

    /** While it yanks back and leans: the severed finger's blocks come away (and any left after a restart). */
    static void take(ServerLevel level, ReturnData d) {
        if (CLEARS.isEmpty() && !d.placed.isEmpty()) {
            CLEARS.addAll(d.placed);
            clearRate = ReturnRules.BUILD_PER_TICK;
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 0; n < clearRate && !CLEARS.isEmpty(); n++) {
            long l = CLEARS.poll();
            d.placed.remove(l);
            p.set(BlockPos.getX(l), BlockPos.getY(l), BlockPos.getZ(l));
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (!fingerBlock(s)) continue;
            if (level.getRandom().nextInt(14) == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 6, 0.6, 0.6, 0.6, 0.1);
            if (level.getRandom().nextInt(40) == 0) level.sendParticles(ParticleTypes.ASH, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 8, 1, 1, 1, 0.02);
            FightBlocks.clear(level, p);
        }
        if (d.placed.isEmpty()) d.built = new double[0];
        d.setDirty();
    }

    // ---- its blocks -----------------------------------------------------------------------------------------------

    /**
     * Builds toward {@code want}, at most {@code perTick} blocks this tick: blocks it doesn't have yet go in (only into
     * air, top first), then blocks it no longer has come out (only if still its own). True once it stands at
     * {@code want}.
     */
    static boolean build(ServerLevel level, ReturnData d, FingerShape.Pose want, int perTick) {
        double[] k = key(want);
        if (same(d.built, k) && working == null) return true;
        if (working == null || !same(working, k)) plan(level, d, want);
        int aspect = Aspect.of("minecraft:overworld", d.groundY, false).ordinal();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int done = 0;
        boolean set = false;
        while (done < perTick && !SETS.isEmpty()) {
            long[] v = SETS.poll();
            p.set(BlockPos.getX(v[0]), BlockPos.getY(v[0]), BlockPos.getZ(v[0]));
            done++;
            if (!level.isLoaded(p) || !level.getBlockState(p).isAir()) continue;
            FightBlocks.set(level, p, block((int) v[1], aspect));
            d.placed.add(v[0]);
            set = true;
        }
        while (done < perTick && SETS.isEmpty() && !CLEARS.isEmpty()) {
            long l = CLEARS.poll();
            d.placed.remove(l);
            p.set(BlockPos.getX(l), BlockPos.getY(l), BlockPos.getZ(l));
            done++;
            if (level.isLoaded(p) && fingerBlock(level.getBlockState(p))) FightBlocks.clear(level, p);
        }
        if (set) lift(level, want);
        d.setDirty();
        if (SETS.isEmpty() && CLEARS.isEmpty()) {
            d.built = k;
            working = null;
            return true;
        }
        return false;
    }

    /** The difference between what it has and {@code want}, queued. */
    static void plan(ServerLevel level, ReturnData d, FingerShape.Pose want) {
        SETS.clear();
        CLEARS.clear();
        Map<Long, Integer> wanted = new HashMap<>();
        for (FingerShape.Voxel v : FingerShape.blocks(want, 0, FingerShape.LENGTH, level.getMaxBuildHeight() - 1)) {
            wanted.put(BlockPos.asLong(v.x(), v.y(), v.z()), v.kind());
        }
        List<long[]> sets = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : wanted.entrySet()) if (!d.placed.contains(e.getKey())) sets.add(new long[] {e.getKey(), e.getValue()});
        // top first: it comes down out of the sky
        sets.sort((a, b) -> Integer.compare(BlockPos.getY(b[0]), BlockPos.getY(a[0])));
        SETS.addAll(sets);
        for (long l : d.placed) if (!wanted.containsKey(l)) CLEARS.add(l);
        working = key(want);
    }

    static boolean same(double[] a, double[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > 1e-6) return false;
        return true;
    }

    /** Anyone a new block landed in stands on top of it instead. */
    static void lift(ServerLevel level, FingerShape.Pose p) {
        double[] a = FingerShape.spine(p, 0), b = FingerShape.tip(p);
        AABB box = new AABB(a[0], a[1], a[2], b[0], b[1], b[2]).inflate(FingerShape.W_PROX / 2 + 6 + Math.abs(p.buck()));
        for (Player pl : level.getEntitiesOfClass(Player.class, box, x -> !x.isSpectator())) {
            if (level.noCollision(pl, pl.getBoundingBox())) continue;
            for (int up = 1; up <= 10; up++) {
                AABB moved = pl.getBoundingBox().move(0, up, 0);
                if (level.noCollision(pl, moved)) {
                    pl.teleportTo(pl.getX(), pl.getY() + up, pl.getZ());
                    break;
                }
            }
        }
    }

    static BlockState block(int kind, int aspect) {
        return switch (kind) {
            case FingerShape.BAND, FingerShape.CLAW_K -> HiveWorks.block(Part.CHITIN, aspect);
            case FingerShape.KNUCKLE -> HiveWorks.block(Part.GLYPH, aspect);
            case FingerShape.LATTICE, FingerShape.SEAM -> HiveWorks.block(Part.COMB, aspect);
            default -> HiveWorks.block(Part.PLATE, aspect);
        };
    }

    static boolean fingerBlock(BlockState s) {
        return s.is(ModBlocks.BLIGHT_PLATING.get()) || s.is(ModBlocks.BLIGHT_COMB.get()) || s.is(ModBlocks.BLIGHT_CHITIN.get()) || s.is(ModBlocks.BLIGHT_GLYPH.get());
    }

    /** Takes the finger's blocks away at once (the Return ended, or a jump to another piece). */
    static void unbuild(ServerLevel level, ReturnData d) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (long l : d.placed) {
            p.set(BlockPos.getX(l), BlockPos.getY(l), BlockPos.getZ(l));
            if (level.isLoaded(p) && fingerBlock(level.getBlockState(p))) FightBlocks.clear(level, p);
        }
        d.placed.clear();
        d.built = new double[0];
        SETS.clear();
        CLEARS.clear();
        working = null;
        d.setDirty();
    }

    /** The top of the ground in a column, under plants, trees, water and the finger's own blocks. */
    static int ground(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
        int floor = level.getMinBuildHeight() + 1;
        while (p.getY() > floor) {
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !fingerBlock(s) && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.canBeReplaced() && s.getFluidState().isEmpty()) break;
            p.move(0, -1, 0);
        }
        return p.getY();
    }

    static float progress(ReturnData d) {
        if (d.needed <= 0) return 0;
        if (d.severed >= d.needed) return 1;
        float done = d.severed + Integer.bitCount(d.seamsBroken & 7) / (FingerShape.SEAMS + 1f) + 0.12f * d.eyesStruck;
        return Math.min(0.97f, done / d.needed);
    }

    /** Test: the finger on is severed now. */
    static void severNow(ServerLevel level, ReturnData d, @Nullable ServerPlayer by) {
        if (d.fState == LIVE || d.fState == LANDING) sever(level, d, by);
        else if (d.fState == YANK || d.fState == LEAN) {
            // already severed: the lean's cut short, the next finger comes
            state(d, LEAN);
            d.leanUntil = d.clock;
        }
    }

    static boolean on(ReturnData d) {
        return d.piece == SetPiece.FINGERS;
    }

    /** What the client needs to draw the finger's hand in the sky, the stare and the lean, and time the beat ({@link ReturnClient}). */
    static int[] points(ServerLevel level, ReturnData d) {
        int[] p = new int[ReturnClient.F_LEN];
        java.util.Arrays.fill(p, -1);
        FingerShape.Pose now = builtPose(d);
        if (now == null || d.fState == LANDING) now = pose(d);
        int fix = ReturnClient.FIX;
        p[ReturnClient.F_STATE] = d.arm < 0 ? -1 : d.fState;
        p[ReturnClient.F_ARM] = d.arm;
        p[ReturnClient.F_KX] = (int) Math.round(now.kx() * fix);
        p[ReturnClient.F_KY] = (int) Math.round(now.ky() * fix);
        p[ReturnClient.F_KZ] = (int) Math.round(now.kz() * fix);
        p[ReturnClient.F_YAW] = (int) Math.round(now.yaw() * ReturnClient.YAW_FIX);
        p[ReturnClient.F_BUCK] = (int) Math.round(now.buck() * fix);
        p[ReturnClient.F_AGE] = (int) Math.min(Integer.MAX_VALUE, d.clock - d.fStateAt);
        p[ReturnClient.F_BEAT] = (int) Math.floorMod(d.clock, (long) ReturnRules.BEAT);
        int flags = 0;
        long beat = Math.floorDiv(d.clock, ReturnRules.BEAT);
        if (pinnedNow(d)) flags |= ReturnClient.PINNED;
        if (Attacks.staggered(d)) flags |= ReturnClient.STAGGERED;
        if (d.fState == LIVE && beat + 1 >= d.nextFlick) flags |= ReturnClient.FLICK_WARN;
        if (d.swatAt != Long.MIN_VALUE) flags |= ReturnClient.SWATTING;
        if (Attacks.leaning(d)) flags |= ReturnClient.LEANING;
        p[ReturnClient.F_FLAGS] = flags;
        if (d.stareAt != Long.MIN_VALUE) {
            long age = d.clock - d.stareAt;
            p[ReturnClient.F_STARE] = age < ReturnRules.STARE_WARN ? 1 : 2;
            p[ReturnClient.F_STARE_AGE] = (int) age;
            p[ReturnClient.F_SX0] = (int) Math.round(d.stareX0 * fix);
            p[ReturnClient.F_SZ0] = (int) Math.round(d.stareZ0 * fix);
            p[ReturnClient.F_SX1] = (int) Math.round(d.stareX1 * fix);
            p[ReturnClient.F_SZ1] = (int) Math.round(d.stareZ1 * fix);
        } else {
            p[ReturnClient.F_STARE] = 0;
        }
        if (d.lookUntil != Long.MIN_VALUE && d.clock < d.lookUntil) {
            p[ReturnClient.F_LOOK_X] = (int) Math.round(d.lookX * fix);
            p[ReturnClient.F_LOOK_Y] = (int) Math.round(d.lookY * fix);
            p[ReturnClient.F_LOOK_Z] = (int) Math.round(d.lookZ * fix);
            p[ReturnClient.F_LOOK_AGE] = (int) (d.clock - (d.lookUntil - ReturnRules.LEAN));
        }
        if (Attacks.leaning(d)) p[ReturnClient.F_LEAN_AGE] = (int) (d.clock - (d.leanUntil - ReturnRules.LEAN));
        if (d.flinchAt != Long.MIN_VALUE && d.clock - d.flinchAt < 200) p[ReturnClient.F_FLINCH_AGE] = (int) (d.clock - d.flinchAt);
        ServerPlayer swat = d.swatTarget == null ? null : level.getServer().getPlayerList().getPlayer(d.swatTarget);
        if (swat != null && d.swatAt != Long.MIN_VALUE) {
            p[ReturnClient.F_SWAT_ID] = swat.getId();
            p[ReturnClient.F_SWAT_AGE] = (int) (d.clock - d.swatAt);
        }
        ServerPlayer grip = d.gripper == null ? null : level.getServer().getPlayerList().getPlayer(d.gripper);
        if (grip != null) p[ReturnClient.F_GRIP_ID] = grip.getId();
        p[ReturnClient.F_GROUND] = d.groundY;
        return p;
    }

    static void clear() {
        SETS.clear();
        CLEARS.clear();
        working = null;
    }
}
