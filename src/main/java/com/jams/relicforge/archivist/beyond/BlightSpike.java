package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.blight.block.BlightThornBlock;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.Reach;
import com.jams.relicforge.core.blight.Aspect;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A Blight spike thrown down out of the sky by one of the Archivist's taken arms ({@link Reach}). It flies straight at its
 * landing, whose spot is marked on the ground while it comes; where it strikes, whoever is close is hurt and thrown, and
 * the spike stays driven into the debris, a thorned shaft pointing back up at the arm that threw it. One that finds no
 * ground falls on into the dark.
 */
public class BlightSpike extends Entity {
    private static final EntityDataAccessor<Vector3f> DIR = SynchedEntityData.defineId(BlightSpike.class, EntityDataSerializers.VECTOR3);

    /** Where it will land (marked on the ground while it comes). */
    private Vec3 landing = Vec3.ZERO;

    public BlightSpike(EntityType<? extends BlightSpike> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        noCulling = true;
    }

    /** Throws it from {@code from} at {@code to}. */
    void aim(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from).normalize();
        entityData.set(DIR, new Vector3f((float) d.x, (float) d.y, (float) d.z));
        landing = to;
        setPos(from.x, from.y, from.z);
        setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        setXRot((float) Math.toDegrees(-Math.asin(d.y)));
    }

    /** The way it flies, unit. */
    public Vec3 dir() {
        Vector3f d = entityData.get(DIR);
        return new Vec3(d.x(), d.y(), d.z());
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DIR, new Vector3f(0, -1, 0));
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 step = dir().scale(Reach.SPIKE_SPEED);
        Vec3 from = position(), to = from.add(step);
        if (!(level() instanceof ServerLevel level)) {
            setPos(to.x, to.y, to.z);
            return;
        }
        if (tickCount > 200 || getY() < BeyondMap.FALL_Y) {
            discard();
            return;
        }
        if (tickCount % 2 == 0) mark(level);
        // the first thing in its way: a player, or the ground
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(from, to).inflate(1))) {
            if (p.isSpectator() || p.isCreative()) continue;
            if (p.getBoundingBox().inflate(0.6).clip(from, to).isPresent()) {
                strike(level, p.position(), null);
                return;
            }
        }
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.BLOCK) {
            strike(level, hit.getLocation(), hit.getBlockPos());
            return;
        }
        setPos(to.x, to.y, to.z);
    }

    /** The spot it will land, darkening as it comes. */
    private void mark(ServerLevel level) {
        double left = landing.distanceTo(position()) / Reach.SPIKE_SPEED;
        float k = (float) Math.max(0, Math.min(1, 1 - left / 40));
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(0.18f * k, 0.6f * k, 1f * k + 0.1f), 1.6f);
        int n = 14;
        double r = Reach.SPIKE_HIT_R * (1.2 - 0.4 * k);
        for (int i = 0; i < n; i++) {
            double a = (i + tickCount * 0.1) / n * 2 * Math.PI;
            level.sendParticles(dust, landing.x + Math.cos(a) * r, landing.y + 0.15, landing.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    /** It lands at {@code at} (in {@code block}, or null on a player): hurts and throws whoever is close, and stays driven in. */
    private void strike(ServerLevel level, Vec3 at, BlockPos block) {
        Vec3 d = dir();
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3f, 0.7f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 3f, 0.4f);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 2, 0.6, 0.3, 0.6, 0);
        level.sendParticles(ParticleTypes.SCULK_SOUL, at.x, at.y + 0.5, at.z, 12, 0.8, 0.5, 0.8, 0.05);
        if (block != null) {
            BlockState was = level.getBlockState(block);
            if (!was.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, was), at.x, at.y + 0.3, at.z, 30, 1, 0.4, 1, 0.2);
        }
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(at, at).inflate(Reach.SPIKE_HIT_R + 1))) {
            if (p.isSpectator() || p.isCreative() || p.position().distanceTo(at) > Reach.SPIKE_HIT_R + 0.5) continue;
            p.hurt(level.damageSources().indirectMagic(this, this), Reach.SPIKE_DAMAGE);
            Vec3 away = p.position().subtract(at).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? new Vec3(d.x, 0, d.z) : away.normalize();
            p.setDeltaMovement(p.getDeltaMovement().add(away.scale(Reach.SPIKE_THROW)).add(0, 0.45, 0));
            p.hurtMarked = true;
        }
        if (block != null && stays(at)) embed(level, at, d);
        discard();
    }

    /** It is never left standing on the gallery round the wall or at the Font, which players need clear. */
    private static boolean stays(Vec3 at) {
        if (Math.hypot(at.x, at.z) < BeyondMap.GALLERY_OUT + 14) return false;
        int[] f = BeyondMap.font();
        return Math.hypot(at.x - f[0], at.z - f[2]) > BeyondMap.FONT_R + 10;
    }

    private static void embed(ServerLevel level, Vec3 at, Vec3 d) {
        int annex = Aspect.ANNEX.ordinal();
        BlockState chitin = ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
        BlockState seam = ModBlocks.BLIGHT_CONDUIT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex).setValue(BlightConduitBlock.LIT, true);
        BlockState tip = ModBlocks.BLIGHT_THORN.get().defaultBlockState().setValue(BlightThornBlock.PHASE, 2);
        for (Reach.Part part : Reach.embed(new double[] {at.x, at.y, at.z}, new double[] {d.x, d.y, d.z})) {
            BlockPos p = new BlockPos(part.x(), part.y(), part.z());
            if (p.getY() <= level.getMinBuildHeight() || p.getY() >= level.getMaxBuildHeight() - 1) continue;
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !takes(level, p, s)) continue;
            level.setBlock(p, part.kind() == 2 ? tip : part.kind() == 1 ? seam : chitin, 2);
        }
    }

    /** Debris and what players built on it; never the threads, knots, anchors or the Font, or anything holding things. */
    static boolean takes(ServerLevel level, BlockPos at, BlockState s) {
        if (s.hasBlockEntity() || s.getDestroySpeed(level, at) < 0) return false;
        if (s.is(BeyondContent.THREAD.get()) || s.is(BeyondContent.KNOT.get()) || s.is(BeyondContent.FONT.get())) return false;
        return !s.is(ModBlocks.BLIGHT_LATTICE.get()) && !s.is(ModBlocks.BLIGHT_COMB.get()) && !s.is(ModBlocks.BLIGHT_CONDUIT.get());
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 256 * 256;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 back = dir().scale(-42);
        return getBoundingBox().inflate(2).expandTowards(back);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
