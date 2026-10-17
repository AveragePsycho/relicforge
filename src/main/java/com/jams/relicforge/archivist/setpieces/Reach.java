package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.fight.Ground;
import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.core.archivist.setpieces.ArmPath;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.archivist.setpieces.SetPiece;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.works.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Reach (Act 3, set piece 1): a blighted arm comes down near someone and drags a trench toward where they live.
 * Someone Ascended catches its wrist and holds it ({@link ReturnRules#HOLD_RANGE}); while it's held, the others, at
 * their own size, run up the arm (real blocks, swaying on the beat, {@link ArmPath}) and break the thread-seams where
 * its threads plug in. Seams broken and that limb's anchors already cut beyond the wall, and it goes still: the
 * lattice sloughs off and the arm is its own again. Seams broken with an anchor still holding, and the arm stays
 * pinned until someone cuts it outside. {@link ReturnRules#REACH_ARMS} arms are fought this way, one at a time.
 */
final class Reach {
    private Reach() {}

    /** How long (ticks) the seams stay open after the wrist is let go. */
    static final long GRIP_LINGERS = 300;
    private static long lastHeld = Long.MIN_VALUE;

    static void start(ServerLevel level, ReturnData d) {
        d.arm = -1;
        d.setDirty();
        next(level, d);
    }

    /** Picks the next blighted arm (one whose threads are cut first) and brings it down near someone. */
    static void next(ServerLevel level, ReturnData d) {
        int pick = -1;
        for (int a = 0; a < 4 && pick < 0; a++) if (!d.freed(a) && Beyond.armLoose(level.getServer(), a)) pick = a;
        for (int a = 0; a < 4 && pick < 0; a++) if (!d.freed(a)) pick = a;
        if (pick < 0) {
            SetPieces.won(level, d, d.wristX, d.wristZ);
            return;
        }
        List<ServerPlayer> here = SetPieces.here(level);
        if (here.isEmpty()) return; // tried again next second
        RandomSource rng = level.getRandom();
        ServerPlayer near = here.get(rng.nextInt(here.size()));
        List<BlockPos> homes = Ground.homes(level);
        for (int tries = 0; tries < 16; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, r = ReturnRules.REACH_NEAR + rng.nextDouble() * (ReturnRules.REACH_FAR - ReturnRules.REACH_NEAR);
            int x = (int) Math.floor(near.getX() + Math.cos(a) * r), z = (int) Math.floor(near.getZ() + Math.sin(a) * r);
            if (!Ground.loaded(level, x, z) || !Ground.inside(x, z, 32) || !Ground.spare(level, new int[] {x - 16, z - 16, x + 16, z + 16}, homes)) continue;
            int y = Ground.surface(level, x, z);
            BlockPos home = near.getRespawnPosition() != null && level.dimension().equals(near.getRespawnDimension()) ? near.getRespawnPosition() : near.blockPosition();
            d.arm = pick;
            d.wristX = x;
            d.wristY = y;
            d.wristZ = z;
            d.targetX = home.getX();
            d.targetZ = home.getZ();
            d.dragged = 0;
            d.seamsBroken = 0;
            d.pinned = false;
            lastHeld = Long.MIN_VALUE;
            d.setDirty();
            level.playSound(null, x, y, z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 8f, 0.4f);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x + 0.5, y + 1, z + 0.5, 4, 3, 1, 3, 0);
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.reach_down", x, z), false);
            return;
        }
    }

    static void tick(ServerLevel level, ReturnData d) {
        if (d.arm < 0) {
            if (d.clock % 20 == 0) next(level, d);
            return;
        }
        BlockPos wrist = new BlockPos(d.wristX, d.wristY, d.wristZ);
        if (!level.isLoaded(wrist)) return; // nobody near it: it waits
        ArchivistPart w = SetPieces.part(level, ArchivistPart.WRIST, d.arm);
        if (w == null) w = SetPieces.spawn(level, ArchivistPart.WRIST, d.arm, 1000, d.wristX + 0.5, d.wristY + 1, d.wristZ + 0.5);
        boolean gripped = holder(level, w) != null;
        if (gripped) lastHeld = d.clock;
        // the grip lingers a while after it's let go, so one player alone can hold, come down and climb
        boolean held = d.pinned || (lastHeld != Long.MIN_VALUE && d.clock - lastHeld < GRIP_LINGERS);
        w.setHeld(gripped || d.pinned);
        long beat = d.clock / ReturnRules.BEAT;
        if (beat != d.builtBeat || d.builtX != d.wristX || d.builtZ != d.wristZ) build(level, d, beat);
        seams(level, d, beat, held);
        if (d.pinned) {
            // seams broken, waiting on its anchors outside
            if (d.clock % 20 == 0 && Beyond.armLoose(level.getServer(), d.arm)) free(level, d);
            return;
        }
        if (!gripped && d.clock % ReturnRules.DRAG_EVERY == 0) drag(level, d, w);
        if (held && d.clock % 40 == 0) {
            level.playSound(null, w.getX(), w.getY(), w.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 3f, 0.3f);
        }
    }

    /** Whoever Ascended is holding the wrist, or null. */
    static ServerPlayer holder(ServerLevel level, ArchivistPart w) {
        for (ServerPlayer p : SetPieces.here(level)) {
            if (Ascension.ascended(p) && Math.hypot(p.getX() - w.getX(), p.getZ() - w.getZ()) < ReturnRules.HOLD_RANGE) {
                if (w.tickCount % 100 == 0) SetPieces.tookPart(p);
                return p;
            }
        }
        return null;
    }

    /** The wrist drags a block on toward home, gouging a trench, unless it's close to someone's home or base. */
    static void drag(ServerLevel level, ReturnData d, ArchivistPart w) {
        double dx = d.targetX - d.wristX, dz = d.targetZ - d.wristZ, len = Math.hypot(dx, dz);
        List<BlockPos> homes = Ground.homes(level);
        boolean close = false;
        for (BlockPos h : homes) if (Math.hypot(h.getX() - d.wristX, h.getZ() - d.wristZ) < ReturnRules.HOME_CLEAR) close = true;
        int nx = d.wristX + (len < 1 ? 0 : (int) Math.round(dx / len)), nz = d.wristZ + (len < 1 ? 0 : (int) Math.round(dz / len));
        if (close || len < ReturnRules.HOME_CLEAR || d.dragged >= ReturnRules.DRAG_MAX || !Ground.loaded(level, nx, nz)
                || !Ground.spare(level, new int[] {nx - 3, nz - 3, nx + 3, nz + 3}, List.of())) {
            pound(level, w);
            return;
        }
        d.wristX = nx;
        d.wristZ = nz;
        d.wristY = Ground.surface(level, nx, nz);
        d.dragged++;
        d.setDirty();
        trench(level, nx, d.wristY, nz);
        w.teleportTo(nx + 0.5, d.wristY - 1, nz + 0.5);
        if (d.dragged % 4 == 0) level.playSound(null, nx, d.wristY, nz, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 4f, 0.4f);
    }

    /** A trench five wide and three deep under the wrist, written down for the Godbox. */
    static void trench(ServerLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx * dx + dz * dz > 6) continue;
                for (int dy = -3; dy <= 4; dy++) {
                    p.set(x + dx, y + dy, z + dz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, p) < 0) continue;
                    if (dy <= 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 3, 0.5, 0.5, 0.5, 0.1);
                    FightBlocks.clear(level, p);
                }
            }
        }
    }

    /** Stopped short of a home: it beats the ground there, throwing everyone near off their feet. */
    static void pound(ServerLevel level, ArchivistPart w) {
        if (w.tickCount % ReturnRules.BEAT != 0) return;
        level.playSound(null, w.getX(), w.getY(), w.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 5f, 0.4f);
        level.sendParticles(ParticleTypes.EXPLOSION, w.getX(), w.getY(), w.getZ(), 6, 4, 0.5, 4, 0);
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(w.blockPosition()).inflate(14))) {
            if (p.isCreative() || p.isSpectator() || Ascension.ascended(p)) continue;
            Vec3 away = p.position().subtract(w.position()).multiply(1, 0, 1).normalize().scale(1.2);
            p.push(away.x, 0.6, away.z);
            p.hurtMarked = true;
            p.hurt(level.damageSources().magic(), 4);
        }
    }

    // ---- the arm itself -------------------------------------------------------------------------------------------

    static int rise(ServerLevel level, int groundY) {
        return Math.max(20, Math.min(100, level.getMaxBuildHeight() - 6 - groundY));
    }

    /** Rebuilds the arm for this beat: blocks no longer in it go (only if still the arm's), new ones go in only where there is air. */
    static void build(ServerLevel level, ReturnData d, long beat) {
        ArchivistState s = ArchivistState.of(level.getServer());
        int rise = rise(level, d.wristY);
        List<ArmPath.Voxel> now = ArmPath.blocks(d.wristX, d.wristY, d.wristZ, s.tearX(), s.tearZ(), rise, beat);
        int aspect = Aspect.of("minecraft:overworld", d.wristY, false).ordinal();
        BlockState shell = HiveWorks.block(Part.PLATE, aspect), lit = HiveWorks.block(Part.COMB, aspect);
        Set<Long> want = new HashSet<>();
        for (ArmPath.Voxel v : now) want.add(BlockPos.asLong(v.x(), v.y(), v.z()));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        List<Long> kept = new java.util.ArrayList<>();
        for (long l : d.armPlaced) {
            p.set(BlockPos.getX(l), BlockPos.getY(l), BlockPos.getZ(l));
            if (want.contains(l)) {
                kept.add(l);
                continue;
            }
            if (level.isLoaded(p) && armBlock(level.getBlockState(p))) FightBlocks.clear(level, p);
        }
        Set<Long> have = new HashSet<>(kept);
        for (ArmPath.Voxel v : now) {
            long l = BlockPos.asLong(v.x(), v.y(), v.z());
            if (have.contains(l)) continue;
            p.set(v.x(), v.y(), v.z());
            if (!level.isLoaded(p) || !level.getBlockState(p).isAir()) continue;
            FightBlocks.set(level, p, v.kind() == ArmPath.LIT ? lit : shell);
            kept.add(l);
        }
        d.armPlaced.clear();
        d.armPlaced.addAll(kept);
        d.builtX = d.wristX;
        d.builtY = d.wristY;
        d.builtZ = d.wristZ;
        d.builtRise = rise;
        d.builtBeat = beat;
        d.setDirty();
        if (beat % 2 == 0) level.playSound(null, d.wristX, d.wristY + rise / 2.0, d.wristZ, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 6f, 0.5f);
    }

    static boolean armBlock(BlockState s) {
        return s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_PLATING.get()) || s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_COMB.get());
    }

    /** Takes the arm's blocks away again (the arm freed, or the Return ended). */
    static void unbuild(ServerLevel level, ReturnData d) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (long l : d.armPlaced) {
            p.set(BlockPos.getX(l), BlockPos.getY(l), BlockPos.getZ(l));
            if (level.isLoaded(p) && armBlock(level.getBlockState(p))) {
                if (level.getRandom().nextInt(6) == 0) level.sendParticles(ParticleTypes.ASH, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 4, 0.4, 0.4, 0.4, 0.02);
                FightBlocks.clear(level, p);
            }
        }
        d.armPlaced.clear();
        d.builtBeat = Long.MIN_VALUE;
        d.setDirty();
    }

    /** The seams ride the arm; they can only be hurt while the wrist is held. */
    static void seams(ServerLevel level, ReturnData d, long beat, boolean held) {
        ArchivistState s = ArchivistState.of(level.getServer());
        int rise = rise(level, d.wristY);
        for (int i = 0; i < ReturnRules.SEAMS; i++) {
            if ((d.seamsBroken & (1 << i)) != 0) continue;
            double[] at = ArmPath.seam(d.wristX, d.wristY, d.wristZ, s.tearX(), s.tearZ(), rise, i, beat);
            int index = d.arm * 8 + i;
            ArchivistPart seam = SetPieces.part(level, ArchivistPart.SEAM, index);
            if (seam == null) {
                if (!level.isLoaded(BlockPos.containing(at[0], at[1], at[2]))) continue;
                seam = SetPieces.spawn(level, ArchivistPart.SEAM, index, ReturnRules.seamHealth(SetPieces.online(level)), at[0], at[1], at[2]);
            } else if (seam.distanceToSqr(at[0], at[1], at[2]) > 0.25) {
                seam.teleportTo(at[0], at[1], at[2]);
            }
            seam.setVulnerable(held);
        }
    }

    static void seamBroken(ServerLevel level, ReturnData d, ArchivistPart seam) {
        if (d.arm < 0 || seam.index() / 8 != d.arm) return;
        d.seamsBroken |= 1 << (seam.index() % 8);
        d.setDirty();
        level.playSound(null, seam.getX(), seam.getY(), seam.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 5f, 0.5f);
        level.sendParticles(ParticleTypes.SONIC_BOOM, seam.getX(), seam.getY() + 1, seam.getZ(), 1, 0, 0, 0, 0);
        int left = ReturnRules.SEAMS - Integer.bitCount(d.seamsBroken & 7);
        if (left > 0) {
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.seam", left), true);
            return;
        }
        if (Beyond.armLoose(level.getServer(), d.arm)) free(level, d);
        else {
            d.pinned = true;
            d.setDirty();
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.pinned"), false);
        }
    }

    /** Its threads cut on both sides of the wall: the arm goes still, the lattice sloughs off it, and it's its own again. */
    static void free(ServerLevel level, ReturnData d) {
        ArchivistPart w = SetPieces.part(level, ArchivistPart.WRIST, d.arm);
        if (w != null) {
            level.sendParticles(ParticleTypes.END_ROD, w.getX(), w.getY() + 3, w.getZ(), 120, 4, 6, 4, 0.2);
            w.discard();
        }
        level.playSound(null, d.wristX, d.wristY, d.wristZ, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 8f, 0.5f);
        unbuild(level, d);
        d.freedMask |= 1 << d.arm;
        ArchivistState.freeArm(level.getServer());
        SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.arm_freed"), false);
        d.arm = -1;
        d.setDirty();
        if (d.freedCount() >= ReturnRules.REACH_ARMS) SetPieces.won(level, d, d.wristX, d.wristZ);
        else next(level, d);
    }

    static float progress(ReturnData d) {
        float perArm = 1f / ReturnRules.REACH_ARMS;
        float done = Math.min(ReturnRules.REACH_ARMS, d.freedCount()) * perArm;
        if (d.arm >= 0) done += perArm * Integer.bitCount(d.seamsBroken & 7) / (ReturnRules.SEAMS + 1f);
        return done;
    }

    /** Test: the arm on is freed now. */
    static void winArm(ServerLevel level, ReturnData d) {
        if (d.arm < 0) return;
        SetPieces.clear(level, ArchivistPart.SEAM);
        free(level, d);
    }

    static boolean on(ReturnData d) {
        return d.piece == SetPiece.REACH;
    }
}
