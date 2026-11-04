package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.archivist.ArchivistSounds;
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
 * A Blight spike thrown by one of the Archivist's taken arms ({@link Reach}): up off the arm, over the dome's roof and
 * down on its mark ({@link Reach#arc}). High in the sky it is drawn by the sky ({@code BeyondSky}), a streak of the
 * Blight's light, while the thing itself waits under the world's roof over its mark; once its arc comes down that far it
 * flies on in the world, slowing to {@link Reach#SPIKE_SPEED}. Its landing is marked on the ground the whole way; where
 * it strikes, whoever is close is hurt and thrown, and it stays driven into the debris, a thorned shaft pointing back
 * up the way it came. One that finds no ground falls on into the dark.
 */
public class BlightSpike extends Entity {
    private static final EntityDataAccessor<Vector3f> FROM = SynchedEntityData.defineId(BlightSpike.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> PULL = SynchedEntityData.defineId(BlightSpike.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> TO = SynchedEntityData.defineId(BlightSpike.class, EntityDataSerializers.VECTOR3);

    /** How far along its arc it is, and was a tick ago. */
    private double t, was;

    public BlightSpike(EntityType<? extends BlightSpike> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        noCulling = true;
    }

    /** Throws it from {@code from} (its arm, high over the dome) at {@code to}; it waits under the roof over its mark. */
    void aim(Vec3 from, Vec3 to) {
        double[] f = {from.x, from.y, from.z}, m = {to.x, to.y, to.z}, c = Reach.pull(f, m);
        entityData.set(FROM, new Vector3f((float) f[0], (float) f[1], (float) f[2]));
        entityData.set(PULL, new Vector3f((float) c[0], (float) c[1], (float) c[2]));
        entityData.set(TO, new Vector3f((float) m[0], (float) m[1], (float) m[2]));
        double[] in = Reach.arc(f, c, m, Reach.under(f, c, m, roof()));
        setPos(in[0], in[1], in[2]);
    }

    private int roof() {
        return level().getMaxBuildHeight();
    }

    private static double[] v(Vector3f v) {
        return new double[] {v.x(), v.y(), v.z()};
    }

    public double[] from() {
        return v(entityData.get(FROM));
    }

    public double[] pull() {
        return v(entityData.get(PULL));
    }

    public double[] to() {
        return v(entityData.get(TO));
    }

    /** Where along its arc it comes into the world. */
    public double under() {
        return Reach.under(from(), pull(), to(), roof());
    }

    /** Still up in the sky (drawn by the sky, not as a thing in the world). */
    public boolean inSky() {
        return t < under();
    }

    /** How far along its arc it is, between ticks. */
    public double along(float partial) {
        return was + (t - was) * partial;
    }

    /** The way it flies, unit. */
    public Vec3 dir() {
        double[] h = Reach.heading(from(), pull(), to(), t);
        Vec3 d = new Vec3(h[0], h[1], h[2]);
        return d.lengthSqr() < 1e-12 ? new Vec3(0, -1, 0) : d.normalize();
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(FROM, new Vector3f(0, 1000, 0));
        entityData.define(PULL, new Vector3f(0, 1000, 0));
        entityData.define(TO, new Vector3f(0, 0, 0));
    }

    @Override
    public void tick() {
        super.tick();
        double[] a = from(), c = pull(), b = to();
        double in = Reach.under(a, c, b, roof());
        was = t;
        t = Reach.step(a, c, b, t, roof());
        boolean down = t >= in;
        Vec3 from = position();
        double[] p = Reach.arc(a, c, b, t);
        // past its mark (it was over the dark, or the ground went) it falls on the way it was going
        Vec3 to = !down ? from : was >= 1 ? from.add(dir().scale(Reach.SPIKE_SPEED)) : new Vec3(p[0], p[1], p[2]);
        if (!(level() instanceof ServerLevel level)) {
            setPos(to.x, to.y, to.z);
            return;
        }
        if (tickCount > 400 || getY() < BeyondMap.FALL_Y) {
            discard();
            return;
        }
        if (tickCount % 2 == 0) mark(level, in);
        if (!down) return;
        if (was < in) level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_RIPTIDE_3, SoundSource.HOSTILE, 4f, 0.5f);
        // the first thing in its way: a player, or the ground
        for (Player pl : level.getEntitiesOfClass(Player.class, new AABB(from, to).inflate(1))) {
            if (pl.isSpectator() || pl.isCreative()) continue;
            if (pl.getBoundingBox().inflate(0.6).clip(from, to).isPresent()) {
                strike(level, pl.position(), null);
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
    private void mark(ServerLevel level, double in) {
        double[] b = to();
        float k = (float) Math.max(0, Math.min(1, t < in ? 0.4 * t / Math.max(1e-6, in) : 0.4 + 0.6 * (t - in) / Math.max(1e-6, 1 - in)));
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(0.18f * k, 0.6f * k, 1f * k + 0.1f), 1.6f);
        int n = 14;
        double r = Reach.SPIKE_HIT_R * (1.2 - 0.4 * k);
        for (int i = 0; i < n; i++) {
            double a = (i + tickCount * 0.1) / n * 2 * Math.PI;
            level.sendParticles(dust, b[0] + Math.cos(a) * r, b[1] + 0.15, b[2] + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    /** It lands at {@code at} (in {@code block}, or null on a player): hurts and throws whoever is close, and stays driven in. */
    private void strike(ServerLevel level, Vec3 at, BlockPos block) {
        Vec3 d = dir();
        level.playSound(null, at.x, at.y, at.z, ArchivistSounds.BURST, SoundSource.HOSTILE, 3f, 0.7f);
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
        Vec3 back = dir().scale(-12);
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
