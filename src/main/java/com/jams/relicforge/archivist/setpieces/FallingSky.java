package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.fight.Ground;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The Falling Sky (Act 3, set piece 3): the ring of taken ground round the Archivist starts coming back down as
 * meteors ({@link FallingCore}). Ascended players catch them out of the air and throw them (their blow, {@link Ascension})
 * into the blighted limbs the Rim pinned, which hang down out of the tear round where it was struck. Enough throws on a
 * limb whose anchors are cut and it is freed; a limb whose threads still hold outside waits for them to be cut. Every
 * limb freed, and the piece is won. Ground nobody catches craters where it lands.
 */
final class FallingSky {
    private FallingSky() {}

    /** How far from the tear the pinned limbs hang, and how near it ground falls. */
    static final int LIMB_OUT = 90, NEAR_TEAR = 600;

    static void start(ServerLevel level, ReturnData d) {
        java.util.Arrays.fill(d.limbHits, 0);
        d.setDirty();
    }

    /** Where limb {@code arm} hangs: round the tear, low over the ground. */
    static double[] limbAt(ServerLevel level, int arm) {
        ArchivistState s = ArchivistState.of(level.getServer());
        double a = Math.PI / 4 + arm * Math.PI / 2;
        double x = s.tearX() + Math.cos(a) * LIMB_OUT, z = s.tearZ() + Math.sin(a) * LIMB_OUT;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        double y = Ground.loaded(level, bx, bz) ? Ground.surface(level, bx, bz) + 24 : level.getSeaLevel() + 40;
        return new double[] {x, y, z};
    }

    /** For the sky: the tear, then each pinned limb as {arm, x, y, z}, so its arm hangs from its hub down to it. */
    static int[] points(ServerLevel level, ReturnData d) {
        ArchivistState s = ArchivistState.of(level.getServer());
        java.util.List<Integer> out = new java.util.ArrayList<>(java.util.List.of(s.tearX(), s.tearZ(), 0));
        for (int a = 0; a < 4; a++) {
            if (d.freed(a)) continue;
            ArchivistPart limb = SetPieces.part(level, ArchivistPart.LIMB, a);
            double[] at = limb != null ? new double[] {limb.getX(), limb.getY(), limb.getZ()} : limbAt(level, a);
            out.addAll(java.util.List.of(a, (int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2])));
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    static void tick(ServerLevel level, ReturnData d) {
        int online = SetPieces.online(level);
        boolean left = false;
        for (int a = 0; a < 4; a++) {
            if (d.freed(a)) continue;
            left = true;
            ArchivistPart limb = SetPieces.part(level, ArchivistPart.LIMB, a);
            if (limb == null && d.clock % 20 == 0) {
                double[] at = limbAt(level, a);
                if (Ground.loaded(level, (int) Math.floor(at[0]), (int) Math.floor(at[2]))) {
                    limb = SetPieces.spawn(level, ArchivistPart.LIMB, a, 1000, at[0], at[1], at[2]);
                }
            }
            if (limb != null) {
                limb.setHeld(d.limbHits[a] >= ReturnRules.limbHits(online));
                limb.setVulnerable(false); // only thrown ground moves it
                if (d.clock % 20 == 0) {
                    double[] at = limbAt(level, a);
                    if (limb.distanceToSqr(at[0], limb.getY(), at[2]) > 4) limb.teleportTo(at[0], at[1], at[2]); // something shoved it
                }
            }
            if (d.clock % 20 == 0 && d.limbHits[a] >= ReturnRules.limbHits(online) && Beyond.armLoose(level.getServer(), a)) free(level, d, a);
        }
        if (!left) {
            ArchivistState s = ArchivistState.of(level.getServer());
            SetPieces.won(level, d, s.tearX(), s.tearZ());
            return;
        }
        if (d.clock % ReturnRules.meteorEvery(online) == 0) fall(level, d);
        if (d.clock % 4 == 0) catches(level);
    }

    /** A piece of taken ground starts down over someone near the tear. */
    static void fall(ServerLevel level, ReturnData d) {
        ArchivistState s = ArchivistState.of(level.getServer());
        // only over the fight: players near where the sky was struck
        List<ServerPlayer> here = new java.util.ArrayList<>();
        for (ServerPlayer p : SetPieces.here(level)) if (Math.hypot(p.getX() - s.tearX(), p.getZ() - s.tearZ()) < NEAR_TEAR) here.add(p);
        if (here.isEmpty()) return;
        RandomSource rng = level.getRandom();
        ServerPlayer p = here.get(rng.nextInt(here.size()));
        double x = p.getX() + rng.nextGaussian() * 40, z = p.getZ() + rng.nextGaussian() * 40;
        if (!Ground.loaded(level, (int) Math.floor(x), (int) Math.floor(z))) return;
        double y = Math.max(p.getY(), level.getSeaLevel()) + ReturnRules.METEOR_HIGH;
        FallingCore c = new FallingCore(SetPieceContent.CORE.get(), level).setup(rng.nextInt());
        c.moveTo(x, y, z, rng.nextFloat() * 360, 0);
        level.addFreshEntity(c);
        level.playSound(null, x, y - 40, z, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 6f, 0.3f);
    }

    /** Ascended hands close on ground falling near them. */
    static void catches(ServerLevel level) {
        for (ServerPlayer p : SetPieces.here(level)) {
            if (!Ascension.ascended(p) || held(level, p) != null) continue;
            Vec3 hand = p.getEyePosition().add(p.getLookAngle().scale(10));
            for (Entity e : level.getEntities(SetPieceContent.CORE.get(), c -> c.holder() < 0 && !c.thrown())) {
                if (e.position().distanceTo(hand) < ReturnRules.CATCH_RANGE || e.position().distanceTo(p.getEyePosition()) < ReturnRules.CATCH_RANGE) {
                    ((FallingCore) e).catchBy(p);
                    SetPieces.tookPart(p);
                    p.displayClientMessage(Component.translatable("archivist.relicforge.return.caught"), true);
                    break;
                }
            }
        }
    }

    /** What {@code p} is carrying, if anything. */
    @Nullable
    static FallingCore held(ServerLevel level, ServerPlayer p) {
        for (Entity e : level.getEntities(SetPieceContent.CORE.get(), c -> c.holder() == p.getId())) return (FallingCore) e;
        return null;
    }

    /** Thrown ground struck a pinned limb. */
    static void limbHit(ServerLevel level, ArchivistPart limb, @Nullable ServerPlayer by, Vec3 at) {
        ReturnData d = ReturnData.of(level.getServer());
        int a = limb.index();
        if (a < 0 || a > 3 || d.freed(a)) return;
        d.limbHits[a]++;
        d.setDirty();
        if (by != null) SetPieces.tookPart(by);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 6f, 0.4f);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 2, 2, 2, 2, 0);
        int need = ReturnRules.limbHits(SetPieces.online(level));
        if (d.limbHits[a] < need) {
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.limb_hit", need - d.limbHits[a]), true);
        } else if (!Beyond.armLoose(level.getServer(), a)) {
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.pinned"), false);
        }
    }

    static void free(ServerLevel level, ReturnData d, int arm) {
        ArchivistPart limb = SetPieces.part(level, ArchivistPart.LIMB, arm);
        if (limb != null) {
            level.sendParticles(ParticleTypes.END_ROD, limb.getX(), limb.getY() + 6, limb.getZ(), 160, 5, 10, 5, 0.2);
            level.playSound(null, limb.getX(), limb.getY(), limb.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 8f, 0.5f);
            limb.discard();
        }
        d.freedMask |= 1 << arm;
        d.setDirty();
        ArchivistState.freeArm(level.getServer());
        SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.arm_freed"), false);
    }

    static float progress(ServerLevel level, ReturnData d) {
        int need = ReturnRules.limbHits(SetPieces.online(level));
        float total = 0;
        int counted = 0;
        for (int a = 0; a < 4; a++) {
            counted++;
            total += d.freed(a) ? 1 : Math.min(1, d.limbHits[a] / (float) need) * 0.9f;
        }
        return counted == 0 ? 1 : total / counted;
    }

    /** Test: every limb struck enough (they still wait on their anchors). */
    static void strikeAll(ServerLevel level, ReturnData d) {
        int need = ReturnRules.limbHits(SetPieces.online(level));
        for (int a = 0; a < 4; a++) d.limbHits[a] = Math.max(d.limbHits[a], need);
        d.setDirty();
    }
}
