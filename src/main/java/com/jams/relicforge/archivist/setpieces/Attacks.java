package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.fight.Ground;
import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.core.archivist.setpieces.FingerShape;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.works.Part;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Archivist fighting back (the Return reworked, Jams R4A): it <b>stares</b> down through the hole, a column of hot
 * light sweeping the ground toward someone along a line lit two beats ahead (an Ascended body standing in it shades
 * whoever is behind it, and spends its share faster); it <b>swats</b> at a giant with the finger, one beat's warning,
 * and a parry on the strike leaves the finger hanging still with its seams open double; and after each finger lost it
 * <b>leans in</b> to look: its sun-eye comes down into the hole, a column of light under the hole carries the giants
 * (and their riders) up to it, and for a few beats the nearest of its eyes are real things to strike.
 */
final class Attacks {
    private Attacks() {}

    /** The fight's clock when each giant last pressed to parry. */
    private static final Map<UUID, Long> PARRIED = new ConcurrentHashMap<>();
    /** Giants being carried up the column: when it began and from where. */
    private record Lift(long at, double fromY) {}
    private static final Map<UUID, Lift> LIFTING = new ConcurrentHashMap<>();
    /** Whether the stare on may burn the ground (its line keeps clear of homes and bases). */
    private static boolean stareBurns;

    static final int FLOOR_Y = 63;

    // ---- the swat -------------------------------------------------------------------------------------------------

    /** Every tick of a live finger: a swat coming, or the next one picked. Starts on a beat so it strikes on the next. */
    static void swatTick(ServerLevel level, ReturnData d, FingerShape.Pose now) {
        double[] tip = FingerShape.tip(now);
        if (d.swatAt == Long.MIN_VALUE) {
            if (d.clock < d.nextSwat || d.clock < d.staggerUntil || Math.floorMod(d.clock, (long) ReturnRules.BEAT) != 0) return;
            ServerPlayer target = null;
            double best = 90;
            for (ServerPlayer p : SetPieces.here(level)) {
                if (!Ascension.ascended(p)) continue;
                double dist = Math.hypot(p.getX() - tip[0], p.getZ() - tip[2]);
                if (p.getUUID().equals(d.gripper)) dist -= 30;
                if (dist < best) {
                    best = dist;
                    target = p;
                }
            }
            if (target == null) {
                d.nextSwat = d.clock + ReturnRules.BEAT * 2;
                return;
            }
            d.swatAt = d.clock;
            d.swatTarget = target.getUUID();
            d.setDirty();
            target.displayClientMessage(Component.translatable("archivist.relicforge.return.swat_warn"), true);
            target.playNotifySound(SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.5f, 0.7f);
            level.playSound(null, tip[0], tip[1], tip[2], SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 8f, 0.5f);
            Ascension.syncAll(level.getServer());
            return;
        }
        long age = d.clock - d.swatAt;
        ServerPlayer target = d.swatTarget == null ? null : level.getServer().getPlayerList().getPlayer(d.swatTarget);
        if (target == null || !Ascension.ascended(target)) {
            endSwat(level, d);
            return;
        }
        if (age < ReturnRules.SWAT_WARN) {
            if (age % 4 == 0) {
                // it draws back: the claw grinds and smokes
                level.sendParticles(ParticleTypes.LARGE_SMOKE, tip[0], tip[1] + 3, tip[2], 12, 3, 3, 3, 0.05);
                level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + ReturnRules.EYE * 0.6, target.getZ(), 10, 3, 6, 3, 0.2);
            }
            return;
        }
        if (age < ReturnRules.SWAT_WARN + 2) return; // a press just after the strike still counts
        long strike = d.swatAt + ReturnRules.SWAT_WARN;
        Long pressed = PARRIED.get(target.getUUID());
        boolean parried = pressed != null && pressed >= strike - ReturnRules.PARRY_WINDOW && pressed <= strike + 2;
        Vec3 at = target.position().add(0, ReturnRules.EYE * 0.6, 0);
        for (int i = 0; i <= 12; i++) {
            double k = i / 12.0;
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, tip[0] + (at.x - tip[0]) * k, tip[1] + (at.y - tip[1]) * k + Math.sin(k * Math.PI) * 20,
                    tip[2] + (at.z - tip[2]) * k, 1, 0, 0, 0, 0);
        }
        if (parried) {
            d.staggerUntil = d.clock + ReturnRules.STAGGER;
            d.flinchAt = d.clock;
            level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 6f, 0.6f);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 6f, 0.5f);
            level.sendParticles(ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            SetPieces.tookPart(target);
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.parried", target.getDisplayName()), true);
        } else {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 6f, 0.4f);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 4f, 0.6f);
            Vec3 away = target.position().subtract(tip[0], target.getY(), tip[2]).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
            target.hurt(level.damageSources().magic(), ReturnRules.SWAT_DAMAGE);
            if (target.getUUID().equals(d.gripper)) d.gripper = null;
            Ascension.descend(target, true);
            target.setDeltaMovement(away.x * 2, 0.6, away.z * 2);
            target.hurtMarked = true;
            target.displayClientMessage(Component.translatable("archivist.relicforge.return.swatted"), true);
        }
        endSwat(level, d);
    }

    static void endSwat(ServerLevel level, ReturnData d) {
        d.swatAt = Long.MIN_VALUE;
        d.swatTarget = null;
        d.nextSwat = d.clock + ReturnRules.SWAT_EVERY;
        d.setDirty();
        Ascension.syncAll(level.getServer());
    }

    /** A giant's right click: a parry, if a swat is coming at them. */
    static boolean parry(ServerLevel level, ReturnData d, ServerPlayer p) {
        if (d.swatAt == Long.MIN_VALUE || !p.getUUID().equals(d.swatTarget)) return false;
        PARRIED.put(p.getUUID(), d.clock);
        return true;
    }

    /** Whether the finger is hanging still from a parry. */
    static boolean staggered(ReturnData d) {
        return d.clock < d.staggerUntil;
    }

    // ---- the stare ------------------------------------------------------------------------------------------------

    /** Every tick of a live finger. */
    static void stareTick(ServerLevel level, ReturnData d) {
        if (d.stareAt == Long.MIN_VALUE) {
            if (d.clock >= d.nextStare) beginStare(level, d);
            return;
        }
        long age = d.clock - d.stareAt;
        if (age < ReturnRules.STARE_WARN) {
            if (age % 5 == 0) {
                // the lit line it will sweep along
                double len = Math.hypot(d.stareX1 - d.stareX0, d.stareZ1 - d.stareZ0);
                for (double s = 0; s <= len; s += 2) {
                    double k = s / Math.max(1, len), x = d.stareX0 + (d.stareX1 - d.stareX0) * k, z = d.stareZ0 + (d.stareZ1 - d.stareZ0) * k;
                    int y = Fingers.ground(level, (int) Math.floor(x), (int) Math.floor(z));
                    level.sendParticles(ParticleTypes.FLAME, x, y + 1.2, z, 1, 0.3, 0, 0.3, 0);
                }
            }
            if (age % 20 == 0) {
                for (ServerPlayer p : SetPieces.here(level)) level.playSound(null, p.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 1.5f, 0.5f);
            }
            return;
        }
        double k = (age - ReturnRules.STARE_WARN) / (double) ReturnRules.STARE_SWEEP;
        if (k > 1) {
            d.stareAt = Long.MIN_VALUE;
            d.nextStare = d.clock + ReturnRules.STARE_EVERY;
            d.setDirty();
            Ascension.syncAll(level.getServer());
            return;
        }
        double x = d.stareX0 + (d.stareX1 - d.stareX0) * k, z = d.stareZ0 + (d.stareZ1 - d.stareZ0) * k;
        int gy = Fingers.ground(level, (int) Math.floor(x), (int) Math.floor(z));
        double half = ReturnRules.STARE_WIDTH / 2;
        level.sendParticles(ParticleTypes.END_ROD, x, gy + 1, z, 6, half * 0.6, 0.3, half * 0.6, 0.15);
        level.sendParticles(ParticleTypes.FLAME, x, gy + 1, z, 4, half * 0.5, 0.2, half * 0.5, 0.02);
        if (age % 10 == 0) level.playSound(null, x, gy + 1, z, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 4f, 0.5f);
        List<ServerPlayer> giants = new ArrayList<>();
        for (ServerPlayer p : SetPieces.here(level)) {
            if (Ascension.ascended(p) && Math.hypot(p.getX() - x, p.getZ() - z) <= half + 1.5) giants.add(p);
        }
        for (ServerPlayer g : giants) {
            // holding the stare off with its body: its share burns faster
            ArchivistState.addShare(level.getServer(), g.getUUID(), (float) (-ReturnRules.drainPerTick() * (ReturnRules.STARE_DRAIN - 1)));
            if (age % 10 == 0) level.sendParticles(ParticleTypes.END_ROD, g.getX(), g.getY() + ReturnRules.FIGURE, g.getZ(), 20, 3, 1, 3, 0.1);
        }
        if (age % 10 == 0) {
            for (ServerPlayer p : SetPieces.here(level)) {
                if (Ascension.ascended(p) || p.isCreative() || Math.hypot(p.getX() - x, p.getZ() - z) > half) continue;
                if (p.getY() > level.getMaxBuildHeight() + 64) continue;
                if (shaded(p, giants) || !level.canSeeSky(BlockPos.containing(p.getX(), p.getEyeY() + 1, p.getZ()))) continue;
                p.hurt(level.damageSources().inFire(), ReturnRules.STARE_DAMAGE / 2);
                p.setSecondsOnFire(2);
            }
        }
        if (stareBurns && age % 2 == 0) burn(level, x, z, half);
    }

    /** Whether a giant standing in the stare shades {@code p}. */
    static boolean shaded(ServerPlayer p, List<ServerPlayer> giants) {
        for (ServerPlayer g : giants) {
            if (Math.hypot(p.getX() - g.getX(), p.getZ() - g.getZ()) <= ReturnRules.SHADOW_WIDTH / 2 && p.getY() <= g.getY() + ReturnRules.FIGURE) return true;
        }
        return false;
    }

    /** It looks down on someone: a line through them, lit for two beats before it sweeps along it. */
    static void beginStare(ServerLevel level, ReturnData d) {
        RandomSource rng = level.getRandom();
        List<ServerPlayer> small = new ArrayList<>(), any = new ArrayList<>();
        for (ServerPlayer p : SetPieces.here(level)) {
            if (p.getY() > level.getMaxBuildHeight() + 64 || Math.hypot(p.getX() - d.tipX, p.getZ() - d.tipZ) > 400) continue;
            any.add(p);
            if (!Ascension.ascended(p)) small.add(p);
        }
        List<ServerPlayer> pool = small.isEmpty() ? any : small;
        if (pool.isEmpty()) {
            d.nextStare = d.clock + 100;
            return;
        }
        ServerPlayer t = pool.get(rng.nextInt(pool.size()));
        double a = rng.nextDouble() * Math.PI * 2, half = ReturnRules.STARE_SWEEP / 2.0;
        d.stareX0 = t.getX() - Math.cos(a) * half;
        d.stareZ0 = t.getZ() - Math.sin(a) * half;
        d.stareX1 = t.getX() + Math.cos(a) * half;
        d.stareZ1 = t.getZ() + Math.sin(a) * half;
        d.stareAt = d.clock;
        d.setDirty();
        int x0 = (int) Math.floor(Math.min(d.stareX0, d.stareX1)) - 4, x1 = (int) Math.ceil(Math.max(d.stareX0, d.stareX1)) + 4;
        int z0 = (int) Math.floor(Math.min(d.stareZ0, d.stareZ1)) - 4, z1 = (int) Math.ceil(Math.max(d.stareZ0, d.stareZ1)) + 4;
        stareBurns = Ground.spare(level, new int[] {x0, z0, x1, z1}, Ground.homes(level));
        t.displayClientMessage(Component.translatable("archivist.relicforge.return.stare_warn"), true);
        for (ServerPlayer p : SetPieces.here(level)) level.playSound(null, p.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.8f, 0.5f);
        Ascension.syncAll(level.getServer());
    }

    /** The stare scorches the ground it crosses and the Blight's lattice takes some of it (spare ground only). */
    static void burn(ServerLevel level, double x, double z, double half) {
        RandomSource rng = level.getRandom();
        int aspect = Aspect.of("minecraft:overworld", 64, false).ordinal();
        BlockState lattice = HiveWorks.block(Part.COMB, aspect), scorch = Blocks.BLACKSTONE.defaultBlockState();
        for (int n = 0; n < 4; n++) {
            int bx = (int) Math.floor(x + (rng.nextDouble() * 2 - 1) * half), bz = (int) Math.floor(z + (rng.nextDouble() * 2 - 1) * half);
            int y = Fingers.ground(level, bx, bz);
            BlockPos p = new BlockPos(bx, y, bz);
            BlockState s = level.getBlockState(p);
            if (s.hasBlockEntity() || !(s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.GRAVEL))) continue;
            FightBlocks.set(level, p, rng.nextInt(10) < 3 ? lattice : scorch);
            BlockPos above = p.above();
            if (level.getBlockState(above).canBeReplaced() && !level.getBlockState(above).isAir() && level.getBlockState(above).getFluidState().isEmpty()) {
                FightBlocks.clear(level, above);
            }
        }
    }

    // ---- the lean-in ----------------------------------------------------------------------------------------------

    /** Where its eyes in reach hang while it leans: just under the sun-eye's face, round the middle of the hole. */
    static Vec3 eyeAt(ServerLevel level, int i) {
        ArchivistState s = ArchivistState.of(level.getServer());
        double a = Math.PI * 2 * i / ReturnRules.LEAN_EYES + 0.4, r = 40;
        double y = FLOOR_Y + ReturnRules.LEAN_CORE - Math.sqrt(ReturnRules.CORE * ReturnRules.CORE - r * r) - ArchivistPart.size(ArchivistPart.SOCKET).height;
        return new Vec3(s.tearX() + 0.5 + Math.cos(a) * r, y, s.tearZ() + 0.5 + Math.sin(a) * r);
    }

    /** Where the column of light lets a giant off: its eyes level with the Archivist's. */
    static double topY(ServerLevel level) {
        return eyeAt(level, 0).y - ReturnRules.EYE + 4;
    }

    static void leanBegins(ServerLevel level, ReturnData d) {
        d.leanUntil = d.clock + ReturnRules.LEAN;
        d.leanEyes = 0;
        d.setDirty();
        SetPieces.clear(level, ArchivistPart.SOCKET);
        for (int i = 0; i < ReturnRules.LEAN_EYES; i++) {
            Vec3 at = eyeAt(level, i);
            SetPieces.spawn(level, ArchivistPart.SOCKET, i, ReturnRules.LEAN_EYE_HEALTH, at.x, at.y, at.z).setVulnerable(false);
        }
        SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.lean"), false);
    }

    /** Every tick of the Fingers: the column carries giants up while it leans; nobody's left stranded up high after. */
    static void leanTick(ServerLevel level, ReturnData d) {
        boolean leaning = d.clock < d.leanUntil && d.leanUntil != Long.MIN_VALUE;
        if (!leaning) {
            if (d.clock % 20 == 0) strandCheck(level);
            return;
        }
        long age = d.clock - (d.leanUntil - ReturnRules.LEAN);
        boolean open = age >= ReturnRules.YANK / 2 && d.clock < d.leanUntil - ReturnRules.BEAT / 2;
        for (ArchivistPart e : SetPieces.parts(level, ArchivistPart.SOCKET)) e.setVulnerable(open);
        ArchivistState s = ArchivistState.of(level.getServer());
        double cx = s.tearX() + 0.5, cz = s.tearZ() + 0.5;
        if (d.clock % 10 == 0 && Ground.loaded(level, s.tearX(), s.tearZ())) {
            int gy = Fingers.ground(level, s.tearX(), s.tearZ());
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * 2 * i / 24;
                level.sendParticles(ParticleTypes.END_ROD, cx + Math.cos(a) * ReturnRules.COLUMN, gy + 1.5, cz + Math.sin(a) * ReturnRules.COLUMN, 2, 0.5, 2, 0.5, 0.05);
            }
        }
        if (!open) return;
        double top = topY(level);
        for (ServerPlayer p : SetPieces.here(level)) {
            if (!Ascension.ascended(p)) continue;
            Lift lift = LIFTING.get(p.getUUID());
            if (lift == null) {
                if (Math.hypot(p.getX() - cx, p.getZ() - cz) > ReturnRules.COLUMN || p.getY() > top - 50) continue;
                lift = new Lift(d.clock, p.getY());
                LIFTING.put(p.getUUID(), lift);
                level.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 3f, 0.6f);
                p.displayClientMessage(Component.translatable("archivist.relicforge.return.lifted"), true);
            }
            double k = (d.clock - lift.at) / 20.0;
            if (k > 1) continue; // up already, flying about under its face
            double e = k * k * (3 - 2 * k);
            double y = lift.fromY + (top - lift.fromY) * e;
            p.teleportTo(p.getX(), y, p.getZ());
            p.resetFallDistance();
            level.sendParticles(ParticleTypes.END_ROD, p.getX(), y + 10, p.getZ(), 8, 3, 10, 3, 0.1);
        }
    }

    /** The lean's over: its eyes go back up out of reach and the column lets everyone down gently. */
    static void leanEnds(ServerLevel level, ReturnData d) {
        SetPieces.clear(level, ArchivistPart.SOCKET);
        d.leanUntil = Long.MIN_VALUE;
        d.setDirty();
        LIFTING.clear();
        strandCheck(level);
    }

    /** Anyone left far over the build limit (carried up, thrown, a restart mid-lean) is let down gently near the ground. */
    static void strandCheck(ServerLevel level) {
        for (ServerPlayer p : SetPieces.here(level)) {
            if (p.getY() < level.getMaxBuildHeight() + 200 || p.isCreative() || p.isPassenger()) continue;
            int gy = Fingers.ground(level, p.getBlockX(), p.getBlockZ());
            p.teleportTo(p.getX(), Math.max(gy, level.getSeaLevel()) + 40, p.getZ());
            p.resetFallDistance();
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400, 0, false, false));
            p.displayClientMessage(Component.translatable("archivist.relicforge.return.let_down"), true);
        }
    }

    /** One of its eyes in reach was struck. */
    static void eyeStruck(ServerLevel level, ReturnData d, ArchivistPart eye) {
        d.leanEyes |= 1 << eye.index();
        d.eyesStruck++;
        d.flinchAt = d.clock;
        d.setDirty();
        level.playSound(null, eye.getX(), eye.getY(), eye.getZ(), SoundEvents.ENDER_DRAGON_HURT, SoundSource.HOSTILE, 8f, 0.4f);
        level.sendParticles(ParticleTypes.FLASH, eye.getX(), eye.getY() + 3, eye.getZ(), 1, 0, 0, 0, 0);
        for (ServerPlayer p : SetPieces.here(level)) level.playSound(null, p.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 0.8f, 0.7f);
        ArchivistState s = ArchivistState.of(level.getServer());
        if (Ground.loaded(level, s.tearX(), s.tearZ())) {
            int gy = Fingers.ground(level, s.tearX(), s.tearZ());
            Motes.drop(level, new Vec3(s.tearX() + 0.5, gy + 2, s.tearZ() + 0.5), ReturnRules.MOTES_EYE);
        }
        int left = ReturnRules.LEAN_EYES - Integer.bitCount(d.leanEyes);
        SetPieces.say(level.getServer(), Component.translatable(left > 0 ? "archivist.relicforge.return.eye_struck" : "archivist.relicforge.return.eyes_struck", left), true);
        // all struck: it reels back up out of reach early
        if (left <= 0) d.leanUntil = Math.min(d.leanUntil, d.clock + ReturnRules.BEAT);
        Ascension.syncAll(level.getServer());
    }

    static boolean leaning(ReturnData d) {
        return d.leanUntil != Long.MIN_VALUE && d.clock < d.leanUntil;
    }

    static void clear() {
        PARRIED.clear();
        LIFTING.clear();
        stareBurns = false;
    }

    static void forget(UUID id) {
        PARRIED.remove(id);
        LIFTING.remove(id);
    }
}
