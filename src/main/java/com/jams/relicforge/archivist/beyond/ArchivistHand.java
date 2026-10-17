package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.Reach;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * One of the Archivist's Blight-taken hands, reaching down into the dark between for a player it has noticed
 * ({@link Reach}). It comes down out of the dark over them, follows them until {@link Reach#LOCK}, then closes on where
 * it last had them: whoever is still under it is crushed and flung, and the debris there is torn away in its fist. Then
 * it draws back up and is gone. Its position is its palm's middle; the ground under it is where it will close.
 */
public class ArchivistHand extends Entity {
    private static final EntityDataAccessor<Integer> AGE = SynchedEntityData.defineId(ArchivistHand.class, EntityDataSerializers.INT);

    @Nullable
    private UUID mark;
    /** Where it will close: the middle of its grasp, on the ground under it. */
    private double gx, gy, gz;
    private long seed;

    public ArchivistHand(EntityType<? extends ArchivistHand> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        noCulling = true;
    }

    /** Sends it for {@code player}, from above where they stand. */
    void reachFor(ServerPlayer player) {
        mark = player.getUUID();
        seed = player.level().random.nextLong();
        gx = player.getX();
        gz = player.getZ();
        gy = ground(player.getX(), player.getY(), player.getZ());
        // fingers pointing away from the wall, as though it reached in over the rim
        setYRot((float) Math.toDegrees(Math.atan2(-gx, gz)));
        setPos(gx, gy + Reach.height(0), gz);
    }

    public int age() {
        return entityData.get(AGE);
    }

    /** Client: its age between ticks. */
    public float age(float partial) {
        return age() + partial;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(AGE, 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        int t = age() + 1;
        entityData.set(AGE, t);
        ServerPlayer p = mark == null ? null : level.getServer().getPlayerList().getPlayer(mark);
        if (mark == null || t > Reach.END) {
            discard();
            return;
        }
        if (Reach.following(t) && p != null && p.level() == level && !p.isSpectator()) {
            double dx = p.getX() - gx, dz = p.getZ() - gz, d = Math.sqrt(dx * dx + dz * dz);
            double step = Math.min(d, Reach.FOLLOW);
            if (d > 1e-6) {
                gx += dx / d * step;
                gz += dz / d * step;
            }
            gy = ground(gx, p.getY(), gz);
        }
        setPos(gx, gy + Reach.height(t), gz);
        cues(level, t);
        if (t == Reach.STRIKE) strike(level);
    }

    /** The ground under a column, looking down from a little over {@code fromY}; or just under it, out over the dark. */
    private double ground(double x, double fromY, double z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = (int) Math.floor(fromY) + 1; y > fromY - 14 && y > level().getMinBuildHeight(); y--) {
            at.set(Math.floor(x), y - 1, Math.floor(z));
            if (!level().getBlockState(at).getCollisionShape(level(), at).isEmpty()) return y;
        }
        return Math.floor(fromY);
    }

    /** What it sounds like and the shadow it casts on its mark's ground, tick by tick. */
    private void cues(ServerLevel level, int t) {
        if (t == 1) {
            level.playSound(null, gx, gy + 20, gz, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 6f, 0.45f);
            level.playSound(null, gx, gy + 20, gz, SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 2f, 0.4f);
        }
        if (t < Reach.STRIKE && t % 20 == 0) level.playSound(null, gx, gy + 6, gz, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 4f, 0.5f + t / 400f);
        if (t == Reach.LOCK) level.playSound(null, gx, gy + 4, gz, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 4f, 0.5f);
        if (t == Reach.HOLD + 2) level.playSound(null, gx, gy + 8, gz, SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 5f, 0.5f);
        if (t < Reach.STRIKE && t % 3 == 0) {
            // the ring where it will close, darkening and drawing in as it comes
            boolean locked = !Reach.following(t);
            DustParticleOptions dust = new DustParticleOptions(locked ? new Vector3f(0.18f, 0.6f, 1f) : new Vector3f(0.1f, 0.1f, 0.14f), 2.2f);
            int n = 28;
            double r = Reach.GRASP_R * (locked ? 1 - 0.25 * (t - Reach.LOCK) / (double) (Reach.STRIKE - Reach.LOCK) : 1);
            for (int i = 0; i < n; i++) {
                double a = (i + t * 0.05) / n * 2 * Math.PI;
                level.sendParticles(dust, gx + Math.cos(a) * r, gy + 0.2, gz + Math.sin(a) * r, 1, 0, 0, 0, 0);
            }
        }
        if (t > Reach.STRIKE && t < Reach.END - 20 && t % 2 == 0) {
            // dirt and stone rain out of its fist as it goes
            level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.DIRT.defaultBlockState()),
                    getX(), getY() - 2, getZ(), 6, 2.5, 0.5, 2.5, 0);
        }
    }

    /** It closes: whoever is under it is caught, and the debris under it is torn away. */
    private void strike(ServerLevel level) {
        Vec3 c = new Vec3(gx, gy, gz);
        level.playSound(null, gx, gy, gz, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 5f, 0.45f);
        level.playSound(null, gx, gy, gz, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 4f, 0.4f);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, gx, gy + 1, gz, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.SCULK_SOUL, gx, gy + 1, gz, 40, Reach.GRASP_R * 0.6, 1.2, Reach.GRASP_R * 0.6, 0.05);
        AABB box = new AABB(c, c).inflate(Reach.GRASP_R + 1, Reach.GRASP_UP + 2, Reach.GRASP_R + 1);
        for (Player p : level.getEntitiesOfClass(Player.class, box)) {
            if (p.isCreative() || p.isSpectator()) continue;
            double dx = p.getX() - gx, dy = p.getY() - gy, dz = p.getZ() - gz;
            if (!Reach.caught(dx, dy, dz)) continue;
            p.hurt(level.damageSources().indirectMagic(this, this), Reach.DAMAGE);
            double d = Math.max(0.5, Math.sqrt(dx * dx + dz * dz));
            p.setDeltaMovement(new Vec3(dx / d * Reach.FLING * 0.7, Reach.FLING, dz / d * Reach.FLING * 0.7));
            p.hurtMarked = true;
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0, false, false));
        }
        if (!tearsHere()) return;
        int r = (int) Math.ceil(Reach.TEAR_R * 1.15);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int flung = 0;
        BlockPos centre = BlockPos.containing(gx, gy, gz);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = 3; dy >= -r; dy--) {
                    if (!Reach.torn(dx, dy, dz, seed)) continue;
                    at.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    BlockState s = level.getBlockState(at);
                    if (!tearable(level, at, s)) continue;
                    if (flung < 10 && (dx * 7 + dz * 13 + dy * 5 + (int) seed) % 9 == 0) {
                        FallingBlockEntity f = FallingBlockEntity.fall(level, at.immutable(), s);
                        f.dropItem = false;
                        f.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.6, 0.9 + level.random.nextDouble() * 0.6, (level.random.nextDouble() - 0.5) * 0.6);
                        flung++;
                    } else {
                        level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
                    }
                    if ((dx + dz + dy) % 4 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 4, 0.4, 0.4, 0.4, 0.1);
                }
            }
        }
    }

    /** It never tears at the gallery round the wall or the Font (players need them to come out and to draw). */
    private boolean tearsHere() {
        if (Math.hypot(gx, gz) < BeyondMap.GALLERY_OUT + 14) return false;
        int[] f = BeyondMap.font();
        return Math.hypot(gx - f[0], gz - f[2]) > BeyondMap.FONT_R + 10;
    }

    /** Debris, and what players built on it; never the Blight's own threads, knots and anchors, or anything holding things. */
    private static boolean tearable(ServerLevel level, BlockPos at, BlockState s) {
        if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, at) < 0) return false;
        if (s.is(BeyondContent.THREAD.get()) || s.is(BeyondContent.KNOT.get()) || s.is(BeyondContent.FONT.get())) return false;
        return !s.is(ModBlocks.BLIGHT_LATTICE.get()) && !s.is(ModBlocks.BLIGHT_COMB.get()) && !s.is(ModBlocks.BLIGHT_CONDUIT.get());
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 320 * 320;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(56, 0, 56).expandTowards(0, 120, 0).expandTowards(0, -20, 0);
    }

    // a reach is a moment, not something kept: one found in a saved chunk is let go
    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        mark = null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
