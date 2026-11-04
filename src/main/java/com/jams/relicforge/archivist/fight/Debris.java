package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.core.archivist.fight.Pace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The dome's debris (Act 1): for minutes after it bursts, and a little after every later blow, shards of screen and
 * lumps of the concrete band rain burning onto the Grounds round everyone, and crater where they land, the craters' floors left glowing. Real damage,
 * logged in the journal; nobody's home is hit.
 */
public final class Debris {
    private Debris() {}

    /** Chance per tick, per player, of a shard at full rain. */
    static final double RATE = 0.05;
    /** How far from someone shards fall, and how high they start. */
    static final int NEAR = 24, FAR = 200, HIGH = 340;

    static void tick(ServerLevel level, FightData d) {
        float k = Pace.debris(d.clock, d.strikes, d.lastStrike);
        if (k <= 0) return;
        RandomSource rng = level.getRandom();
        List<BlockPos> homes = null;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || rng.nextDouble() > RATE * k) continue;
            if (homes == null) homes = Ground.homes(level);
            double a = rng.nextDouble() * Math.PI * 2, r = NEAR + rng.nextDouble() * (FAR - NEAR);
            double x = p.getX() + Math.cos(a) * r, z = p.getZ() + Math.sin(a) * r;
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            // only where entities tick: a shard over a lazy chunk would hang in the sky
            if (!level.isPositionEntityTicking(new BlockPos(bx, level.getSeaLevel(), bz))) continue;
            if (!Ground.inside(bx, bz, 0) || !Ground.spare(level, new int[]{bx - 6, bz - 6, bx + 6, bz + 6}, homes)) continue;
            drop(level, x, z, rng);
        }
    }

    /** A shard starts falling over (x, z). */
    public static void drop(ServerLevel level, double x, double z, RandomSource rng) {
        FallingShard s = FightRegistry.SHARD.get().create(level);
        if (s == null) return;
        int kind = rng.nextFloat() < 0.7f ? FallingShard.SCREEN : FallingShard.CONCRETE;
        float size = 0.8f + rng.nextFloat() * (kind == FallingShard.SCREEN ? 1.8f : 1.2f);
        s.setup(kind, size, new Vec3((rng.nextDouble() - 0.5) * 0.6, -0.4 - rng.nextDouble(), (rng.nextDouble() - 0.5) * 0.6));
        s.moveTo(x, HIGH + rng.nextInt(60), z, rng.nextFloat() * 360, 0);
        level.addFreshEntity(FightBlocks.mark(s));
    }

    /**
     * A piece of the dome lands: a crater {@code radius} across, the ground round it scorched and burning, everyone near
     * thrown and hurt. Every block into the journal.
     */
    public static void impact(ServerLevel level, BlockPos at, int radius, int kind) {
        RandomSource rng = level.getRandom();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -radius; dy <= 1; dy++) {
                    double d = (dx * dx + dz * dz) / (double) (radius * radius) + (dy * dy) / (double) (radius * radius * 0.5);
                    if (d > 1 + rng.nextDouble() * 0.25) continue;
                    p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, p) < 0) continue;
                    FightBlocks.clear(level, p);
                }
            }
        }
        // the rim scorched
        int rim = radius + 2;
        for (int dx = -rim; dx <= rim; dx++) {
            for (int dz = -rim; dz <= rim; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d < radius - 1 || d > rim || rng.nextFloat() > 0.45f) continue;
                int x = at.getX() + dx, z = at.getZ() + dz;
                if (!Ground.loaded(level, x, z)) continue;
                p.set(x, Ground.top(level, x, z), z);
                BlockState s = level.getBlockState(p);
                if (s.hasBlockEntity() || s.getDestroySpeed(level, p) < 0) continue;
                if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.PODZOL)) FightBlocks.set(level, p, Blocks.COARSE_DIRT.defaultBlockState());
                else if (s.is(Blocks.SAND)) FightBlocks.set(level, p, Blocks.GLASS.defaultBlockState());
            }
        }
        // the crater's floor still glowing (no real fire: a burning forest would get away from the journal)
        for (int i = 0; i < radius * 2; i++) {
            int x = at.getX() + rng.nextInt(radius * 2 - 1) - radius + 1, z = at.getZ() + rng.nextInt(radius * 2 - 1) - radius + 1;
            for (int y = at.getY(); y > at.getY() - radius - 3; y--) {
                p.set(x, y, z);
                BlockState s = level.getBlockState(p);
                if (s.isAir()) continue;
                if (!s.hasBlockEntity() && s.getDestroySpeed(level, p) >= 0 && s.isCollisionShapeFullBlock(level, p)) FightBlocks.set(level, p, Blocks.MAGMA_BLOCK.defaultBlockState());
                break;
            }
        }
        // what it was made of, scattered
        if (kind == FallingShard.CONCRETE) {
            for (int i = 0; i < radius; i++) {
                p.set(at.getX() + rng.nextInt(radius * 2 + 1) - radius, at.getY() - radius + 1, at.getZ() + rng.nextInt(radius * 2 + 1) - radius);
                if (level.getBlockState(p).isAir()) FightBlocks.set(level, p, Blocks.GRAY_CONCRETE.defaultBlockState());
            }
        } else {
            for (int i = 0; i < radius; i++) {
                p.set(at.getX() + rng.nextInt(radius * 2 + 1) - radius, at.getY() - radius + 1, at.getZ() + rng.nextInt(radius * 2 + 1) - radius);
                if (level.getBlockState(p).isAir()) FightBlocks.set(level, p, Blocks.TINTED_GLASS.defaultBlockState());
            }
        }
        Vec3 c = Vec3.atCenterOf(at);
        level.playSound(null, at, ArchivistSounds.BURST, SoundSource.HOSTILE, 4 + radius, 0.6f + rng.nextFloat() * 0.2f);
        level.playSound(null, at, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 3, 0.5f);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LAVA, c.x, c.y + 1, c.z, 12, radius * 0.5, 0.5, radius * 0.5, 0.2);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(radius + 3))) {
            double dist = e.position().distanceTo(c);
            if (dist > radius + 3) continue;
            float hurt = (float) (10 * (1 - dist / (radius + 4)));
            e.hurt(level.damageSources().explosion(null, null), Math.max(1, hurt));
            Vec3 push = e.position().subtract(c).normalize().scale(0.8);
            e.push(push.x, 0.5, push.z);
            e.hurtMarked = true;
        }
    }
}
