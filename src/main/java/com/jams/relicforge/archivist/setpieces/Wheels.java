package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.fight.Ground;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.archivist.setpieces.RingArena;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.works.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * The Wheels (Act 3, set piece 4): up into its body. Each of its rings is an arena hung high over where the sky was
 * struck ({@link RingArena}): a band of pale gold and stone with its sealed eyes travelling round it as it turns. Open
 * every eye (break the chitin sealing it) while the Blight takes the band block by block, its lattice biting whoever
 * stands on it and its creatures coming up out of it. A column of light over the tear carries anyone at their own size
 * up to the ring on; Ascended players fly. Falling off, you're slowed before the ground. {@link ReturnRules#RINGS}
 * rings, one above the other, then the Heart.
 */
final class Wheels {
    private Wheels() {}

    /** Ring blocks waiting to go in, a slice a tick, and how many a tick. */
    private static final Deque<long[]> BUILD = new ArrayDeque<>();
    private static int queuedRing = -1;
    static final int BUILD_PER_TICK = 600;
    /** How close to the tear's column the light carries you up. */
    static final double COLUMN = 3.5;

    static void start(ServerLevel level, ReturnData d) {
        d.ring = 0;
        d.eyesBroken = 0;
        d.ringY = baseY(level);
        d.setDirty();
        queuedRing = -1;
        BUILD.clear();
    }

    /** The lowest ring's floor: as high as the rings fit under the build limit. */
    static int baseY(ServerLevel level) {
        return level.getMaxBuildHeight() - 30 - (ReturnRules.RINGS - 1) * ReturnRules.RING_GAP;
    }

    static int ringY(ReturnData d) {
        return d.ringY + d.ring * ReturnRules.RING_GAP;
    }

    static void tick(ServerLevel level, ReturnData d) {
        ArchivistState s = ArchivistState.of(level.getServer());
        int cx = s.tearX(), cz = s.tearZ(), y = ringY(d);
        if (!Ground.loaded(level, cx, cz)) return; // nobody near: it waits
        if (queuedRing != d.ring) queue(level, d, cx, y, cz);
        build(level);
        column(level, d.clock, cx, y, cz, (ReturnRules.RING_IN + ReturnRules.RING_OUT) / 2.0, Component.translatable("archivist.relicforge.return.ring_on", d.ring + 1));
        eyes(level, d, cx, y, cz);
        if (d.clock % ReturnRules.BEAT == 0) creep(level, d, cx, y, cz);
        if (d.clock % 20 == 0) bite(level, cx, y, cz);
    }

    /** Puts the ring on into the build queue (only where there's air, so it's safe to queue twice). */
    static void queue(ServerLevel level, ReturnData d, int cx, int y, int cz) {
        BUILD.clear();
        for (RingArena.Voxel v : RingArena.blocks(ReturnRules.RING_IN, ReturnRules.RING_OUT)) {
            BUILD.add(new long[] {BlockPos.asLong(cx + v.dx(), y + v.dy(), cz + v.dz()), v.kind()});
        }
        queuedRing = d.ring;
        level.playSound(null, cx, y, cz, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 8f, 0.4f);
    }

    static void build(ServerLevel level) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 0; n < BUILD_PER_TICK && !BUILD.isEmpty(); n++) {
            long[] b = BUILD.poll();
            p.set(BlockPos.getX(b[0]), BlockPos.getY(b[0]), BlockPos.getZ(b[0]));
            if (!level.isLoaded(p) || !level.getBlockState(p).isAir()) continue;
            BlockState state = switch ((int) b[1]) {
                case RingArena.TRIM -> (p.getX() + p.getZ()) % 7 == 0 ? Blocks.GOLD_BLOCK.defaultBlockState() : Blocks.SMOOTH_SANDSTONE.defaultBlockState();
                case RingArena.PARAPET -> Blocks.CALCITE.defaultBlockState();
                default -> (p.getX() * 31 + p.getZ()) % 5 == 0 ? Blocks.CALCITE.defaultBlockState() : Blocks.SMOOTH_STONE.defaultBlockState();
            };
            FightBlocks.set(level, p, state);
        }
    }

    /** The column of light over the tear: up it to the ring on, then out onto its band; a fall off it is slowed. */
    static void column(ServerLevel level, long clock, int cx, int y, int cz, double land, Component arrived) {
        if (clock % 5 == 0) {
            for (int i = 0; i < 6; i++) {
                double h = level.getRandom().nextDouble() * (y - level.getSeaLevel()) + level.getSeaLevel();
                level.sendParticles(ParticleTypes.END_ROD, cx + 0.5, h, cz + 0.5, 1, 0.8, 2, 0.8, 0.02);
            }
        }
        for (ServerPlayer p : SetPieces.here(level)) {
            double dx = p.getX() - (cx + 0.5), dz = p.getZ() - (cz + 0.5), r = Math.hypot(dx, dz);
            if (r < COLUMN && p.getY() < y + 2) {
                if (p.getY() > y - 1) {
                    double a = Math.atan2(dz, dx);
                    p.teleportTo(cx + 0.5 + Math.cos(a) * land, y + 1, cz + 0.5 + Math.sin(a) * land);
                    p.displayClientMessage(arrived, true);
                } else {
                    p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 10, 6, false, false));
                    p.resetFallDistance();
                }
            } else if (r < ReturnRules.RING_OUT + 40 && p.getY() < y - 4 && p.getY() > level.getSeaLevel() && p.getDeltaMovement().y < -0.6
                    && !Ascension.ascended(p)) {
                p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
            }
        }
    }

    /** The ring's sealed eyes, travelling round it as it turns. */
    static void eyes(ServerLevel level, ReturnData d, int cx, int y, int cz) {
        long beat = d.clock / 10; // it turns smoothly, a little each half second
        float hp = ReturnRules.eyeHealth(SetPieces.online(level));
        for (int i = 0; i < ReturnRules.EYES; i++) {
            if ((d.eyesBroken & (1 << i)) != 0) continue;
            double[] at = RingArena.eye(ReturnRules.RING_IN, ReturnRules.RING_OUT, i, ReturnRules.EYES, beat, d.ring);
            int index = d.ring * 8 + i;
            ArchivistPart eye = SetPieces.part(level, ArchivistPart.EYE, index);
            double x = cx + 0.5 + at[0], z = cz + 0.5 + at[1];
            if (eye == null) {
                if (BUILD.isEmpty()) {
                    eye = SetPieces.spawn(level, ArchivistPart.EYE, index, hp, x, y + 1, z);
                    eye.setVulnerable(true);
                }
            } else if (d.clock % 10 == 0) {
                eye.teleportTo(x, y + 1, z);
            }
        }
    }

    /** The Blight takes a few more blocks of the band, and sends its creatures up out of the lattice. */
    static void creep(ServerLevel level, ReturnData d, int cx, int y, int cz) {
        RandomSource rng = level.getRandom();
        int aspect = Aspect.of("minecraft:overworld", y, false).ordinal();
        BlockState lattice = HiveWorks.block(Part.COMB, aspect);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int took = 0;
        for (int tries = 0; tries < ReturnRules.CREEP_PER_BEAT * 4 && took < ReturnRules.CREEP_PER_BEAT; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, r = ReturnRules.RING_IN + rng.nextDouble() * (ReturnRules.RING_OUT - ReturnRules.RING_IN);
            p.set(cx + (int) Math.floor(Math.cos(a) * r), y, cz + (int) Math.floor(Math.sin(a) * r));
            BlockState s = level.getBlockState(p);
            if (!s.is(Blocks.SMOOTH_STONE) && !s.is(Blocks.CALCITE)) continue;
            FightBlocks.set(level, p, lattice);
            took++;
        }
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class, ringBox(cx, y, cz), FightBlocks::marked);
        if (mobs.size() < ReturnRules.RING_MOBS + SetPieces.online(level)) {
            double a = rng.nextDouble() * Math.PI * 2, r = (ReturnRules.RING_IN + ReturnRules.RING_OUT) / 2.0;
            BlockPos at = new BlockPos(cx + (int) Math.floor(Math.cos(a) * r), y + 1, cz + (int) Math.floor(Math.sin(a) * r));
            EntityType<? extends Mob> type = switch (rng.nextInt(3)) {
                case 0 -> EntityType.SPIDER;
                case 1 -> EntityType.HUSK;
                default -> EntityType.ZOMBIE;
            };
            Mob mob = type.create(level);
            if (mob != null) {
                mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rng.nextFloat() * 360, 0);
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
                mob.setPersistenceRequired();
                FightBlocks.mark(mob);
                level.addFreshEntity(mob);
                Blight.blight(mob, 40 + d.ring * 10, Aspect.values()[aspect]);
                level.sendParticles(ParticleTypes.SCULK_SOUL, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 8, 0.4, 0.6, 0.4, 0.02);
            }
        }
    }

    static AABB ringBox(int cx, int y, int cz) {
        int r = ReturnRules.RING_OUT + 2;
        return new AABB(cx - r, y - 2, cz - r, cx + r + 1, y + 8, cz + r + 1);
    }

    /** Standing on the Blight's lattice up here hurts. */
    static void bite(ServerLevel level, int cx, int y, int cz) {
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, ringBox(cx, y, cz))) {
            if (p.isCreative() || p.isSpectator() || Ascension.ascended(p)) continue;
            BlockState under = level.getBlockState(p.blockPosition().below());
            if (under.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_COMB.get())) p.hurt(level.damageSources().magic(), ReturnRules.LATTICE_BITE);
        }
    }

    static void eyeOpened(ServerLevel level, ReturnData d, ArchivistPart eye) {
        int ring = eye.index() / 8, i = eye.index() % 8;
        if (ring != d.ring) return;
        d.eyesBroken |= 1 << i;
        d.setDirty();
        level.playSound(null, eye.getX(), eye.getY(), eye.getZ(), SoundEvents.ENDER_EYE_DEATH, SoundSource.HOSTILE, 6f, 0.5f);
        level.sendParticles(ParticleTypes.FLASH, eye.getX(), eye.getY() + 2, eye.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, eye.getX(), eye.getY() + 2, eye.getZ(), 60, 2, 2, 2, 0.15);
        int left = ReturnRules.EYES - Integer.bitCount(d.eyesBroken);
        if (left > 0) {
            SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.eye_open", left), true);
            return;
        }
        ArchivistState s = ArchivistState.of(level.getServer());
        // the ring is the Archivist's again: its creatures fall off it
        for (Mob m : level.getEntitiesOfClass(Mob.class, ringBox(s.tearX(), ringY(d), s.tearZ()), FightBlocks::marked)) m.discard();
        if (d.ring + 1 >= ReturnRules.RINGS) {
            SetPieces.won(level, d, s.tearX(), s.tearZ());
            return;
        }
        d.ring++;
        d.eyesBroken = 0;
        d.setDirty();
        SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.ring_next", d.ring + 1), false);
    }

    static float progress(ReturnData d) {
        float per = 1f / ReturnRules.RINGS;
        return d.ring * per + per * Integer.bitCount(d.eyesBroken) / (float) ReturnRules.EYES;
    }

    /** Test: the ring on opened at once. */
    static void openRing(ServerLevel level, ReturnData d) {
        for (int i = 0; i < ReturnRules.EYES; i++) {
            ArchivistPart eye = SetPieces.part(level, ArchivistPart.EYE, d.ring * 8 + i);
            if (eye != null) eye.discard();
            if (i < ReturnRules.EYES - 1) d.eyesBroken |= 1 << i;
        }
        // the last one opened properly, so the ring moves on
        ArchivistPart last = new ArchivistPart(SetPieceContent.PART.get(), level).setup(ArchivistPart.EYE, d.ring * 8 + ReturnRules.EYES - 1, 1);
        ArchivistState s = ArchivistState.of(level.getServer());
        last.moveTo(new Vec3(s.tearX(), ringY(d) + 1, s.tearZ()));
        eyeOpened(level, d, last);
    }

    static void clear() {
        BUILD.clear();
        queuedRing = -1;
    }
}
