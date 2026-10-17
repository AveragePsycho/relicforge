package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.fight.Debris;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.fight.Ground;
import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.dome.Pillar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * The Rim (Act 3, set piece 2): it tries to lift the dome itself off. Ascended players hold the rim at the two stair
 * Pillars (rf334) nearest where the sky was struck, while the rest kill what climbs the wall beside them, lattice
 * spreading up the face behind each climber. The hold meter fills while a Pillar is held (faster with both, and with
 * every freed arm helping), slips while nobody holds, and every climber on the wall drags it back. Full, and its own
 * freed arms close the peel round the blighted ones, pinning them for the Falling Sky. With the wall turned off in the
 * server's settings, the two holds stand either side of the tear instead.
 */
final class Rim {
    private Rim() {}

    static void start(ServerLevel level, ReturnData d) {
        d.meter = 0;
        d.climbersSent = 0;
        ArchivistState s = ArchivistState.of(level.getServer());
        int[][] sites = sites(s.tearX(), s.tearZ());
        for (int i = 0; i < 2; i++) {
            d.pillarX[i] = sites[i][0];
            d.pillarZ[i] = sites[i][1];
        }
        d.setDirty();
        SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.rim_where",
                d.pillarX[0], d.pillarZ[0], d.pillarX[1], d.pillarZ[1]), false);
    }

    /** The two holds: the stair Pillars nearest round the wall to where the sky was struck, or either side of the tear. */
    static int[][] sites(int tearX, int tearZ) {
        if (!Dome.wall()) return new int[][] {{tearX - 160, tearZ}, {tearX + 160, tearZ}};
        int radius = Dome.radius();
        double want = Math.atan2(tearZ + 0.5, tearX + 0.5);
        long half = (long) Math.floor(Math.PI * radius);
        List<double[]> found = new ArrayList<>();
        for (long slot = Math.floorDiv(-half, Pillar.EVERY); slot <= Math.floorDiv(half, Pillar.EVERY); slot++) {
            int st = Pillar.start((int) slot, radius);
            if (st == Integer.MIN_VALUE) continue;
            double a = (st + Pillar.WIDE / 2.0) / radius;
            double off = Math.abs(Math.atan2(Math.sin(a - want), Math.cos(a - want)));
            found.add(new double[] {off, a});
        }
        found.sort((x, y) -> Double.compare(x[0], y[0]));
        int[][] out = new int[2][];
        for (int i = 0; i < 2; i++) {
            // a wall with fewer than two Pillars: the missing hold stands a little way along the wall instead
            double a = i < found.size() ? found.get(i)[1] : want + (i == 0 ? -0.02 : 0.02);
            out[i] = new int[] {(int) Math.floor(Math.cos(a) * radius), (int) Math.floor(Math.sin(a) * radius)};
        }
        return out;
    }

    static void tick(ServerLevel level, ReturnData d) {
        if (d.clock % 20 != 0) {
            climb(level, d);
            return;
        }
        climb(level, d);
        int held = 0;
        for (int i = 0; i < 2; i++) {
            for (ServerPlayer p : SetPieces.here(level)) {
                if (Ascension.ascended(p) && Math.hypot(p.getX() - d.pillarX[i], p.getZ() - d.pillarZ[i]) < ReturnRules.PILLAR_RANGE) {
                    held++;
                    if (d.clock % 100 == 0) SetPieces.tookPart(p);
                    break;
                }
            }
        }
        List<ArchivistPart> climbers = SetPieces.parts(level, ArchivistPart.CLIMBER);
        d.meter = ReturnRules.rimStep(d.meter, held, d.freedCount(), climbers.size());
        d.setDirty();
        RandomSource rng = level.getRandom();
        if (held == 0 && d.clock % ReturnRules.BEAT == 0) {
            // the rim heaves: the wall sheds its face onto the apron
            for (int i = 0; i < 2; i++) {
                if (Ground.loaded(level, d.pillarX[i], d.pillarZ[i])) {
                    Debris.drop(level, d.pillarX[i] * 0.995 + rng.nextGaussian() * 30, d.pillarZ[i] * 0.995 + rng.nextGaussian() * 30, rng);
                }
            }
        }
        if (d.clock % ReturnRules.CLIMBER_EVERY == 0 && climbers.size() < ReturnRules.climberCap(SetPieces.online(level))) {
            for (int i = 0; i < 2; i++) sendClimber(level, d, i, rng);
        }
        if (d.meter >= 1) {
            SetPieces.clear(level, ArchivistPart.CLIMBER);
            SetPieces.won(level, d, (d.pillarX[0] + d.pillarX[1]) / 2.0, (d.pillarZ[0] + d.pillarZ[1]) / 2.0);
        }
    }

    /** A climber at the wall's foot beside a hold, a little way along. */
    static void sendClimber(ServerLevel level, ReturnData d, int site, RandomSource rng) {
        double a = Math.atan2(d.pillarZ[site] + 0.5, d.pillarX[site] + 0.5);
        double r = Dome.wall() ? Dome.radius() - 1.5 : Math.hypot(d.pillarX[site], d.pillarZ[site]);
        double along = (rng.nextBoolean() ? 1 : -1) * (Pillar.WIDE + 4 + rng.nextInt(40));
        double aa = Dome.wall() ? a + along / r : a;
        double x = Math.cos(aa) * r + (Dome.wall() ? 0 : along), z = Math.sin(aa) * r;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!Ground.loaded(level, bx, bz)) return;
        int y = Ground.surface(level, bx, bz) + 1;
        ArchivistPart c = SetPieces.spawn(level, ArchivistPart.CLIMBER, d.climbersSent++, ReturnRules.climberHealth(SetPieces.online(level)), x, y, z);
        c.setVulnerable(true);
        d.setDirty();
        level.playSound(null, x, y, z, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 4f, 0.5f);
    }

    /** Each climber goes up a block now and then, leaving lattice on the wall behind it; one at the top heaves on the rim. */
    static void climb(ServerLevel level, ReturnData d) {
        if (d.clock % ReturnRules.CLIMB_EVERY != 0) return;
        int top = level.getMaxBuildHeight() - 20;
        for (ArchivistPart c : SetPieces.parts(level, ArchivistPart.CLIMBER)) {
            if (c.held()) continue; // at the top already
            BlockPos at = c.blockPosition();
            if (at.getY() >= top) {
                c.setHeld(true);
                d.meter = Math.max(0, d.meter - ReturnRules.RIM_CLIMBER_TOP);
                d.setDirty();
                level.playSound(null, at, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 8f, 0.4f);
                SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.climber_top"), true);
                continue;
            }
            BlockState s = level.getBlockState(at);
            int aspect = Aspect.of("minecraft:overworld", at.getY(), false).ordinal();
            if (s.isAir()) FightBlocks.set(level, at, HiveWorks.block((at.getY() & 3) == 0 ? Part.COMB : Part.PILLAR, aspect));
            c.teleportTo(c.getX(), c.getY() + 1, c.getZ());
            if (level.getRandom().nextInt(4) == 0) level.sendParticles(ParticleTypes.SCULK_SOUL, c.getX(), c.getY(), c.getZ(), 2, 0.6, 0.3, 0.6, 0.01);
        }
    }

    static void climberKilled(ServerLevel level, ReturnData d, ArchivistPart c) {
        level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 3f, 0.8f);
        level.sendParticles(ParticleTypes.EXPLOSION, c.getX(), c.getY() + 1, c.getZ(), 3, 1, 1, 1, 0);
    }
}
