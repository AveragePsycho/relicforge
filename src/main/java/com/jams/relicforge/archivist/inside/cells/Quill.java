package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * A Quill (ring three, blight/archivist-inside-design.md T3A): a great feather quill that flies, fast. It circles high
 * over its foe (over its rack while it has none), then stoops out of the glare straight at them; the nib that reaches
 * them pins them with an ink stroke (rooted for {@link #PIN} ticks: slowed to nothing, and a player's own keys held by
 * {@link InkPacket}) and leaves a pool of ink ({@link InkPool}) on the page where they stand that slows anyone in it. A
 * stoop that misses and strikes the page leaves its pool there. Then it climbs back up and circles again. Its rack
 * cleansed, it crumbles ({@link ScriptoriumSpawning}).
 */
public class Quill extends Cell {
    private static final EntityDataAccessor<Boolean> DIVING = SynchedEntityData.defineId(Quill.class, EntityDataSerializers.BOOLEAN);

    /** Circling: how high over its foe (or its rack), how wide, how fast it flies round. */
    static final double HIGH = 12, HIGH_HOME = 14, WIDE = 9, CIRCLE_SPEED = 0.55;
    /** The stoop: how fast, how long at most, how near counts as a hit. Then the climb back up. */
    static final double DIVE_SPEED = 1.15, HIT = 1.4;
    static final int DIVE_TICKS = 45, CLIMB_TICKS = 30;
    /** How long it circles before stooping (and a random share more). */
    static final int CIRCLE_TICKS = 70, CIRCLE_MORE = 50;
    /** How long its stroke pins someone (less from one weakened by its district's seal). */
    public static final int PIN = 22, PIN_WEAK = 12;

    private static final int CIRCLE = 0, DIVE = 1, CLIMB = 2;
    private int state = CIRCLE, left = CIRCLE_TICKS;
    /** Where round its circle it is. */
    private double round;

    public Quill(EntityType<? extends Quill> type, Level level) {
        super(type, level);
        xpReward = 5;
        setNoGravity(true);
        round = random.nextDouble() * Math.PI * 2;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 14)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FLYING_SPEED, 0.6)
                .add(Attributes.ATTACK_DAMAGE, 4)
                .add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.QUILL;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DIVING, false);
    }

    /** Its stoop (the model's {@code dive}). */
    @Override
    protected boolean posing() {
        return entityData.get(DIVING);
    }

    @Override
    protected float poseRate() {
        return 0.3f;
    }

    /** It sees its foes from high up. */
    @Override
    protected double noticeRange(LivingEntity e) {
        return marked(e) ? 48 : 32;
    }

    @Override
    protected void registerGoals() {
        // it flies by hand (customServerAiStep): circling, stooping, climbing
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        LivingEntity t = getTarget();
        if (state == DIVE && t == null) climb();
        switch (state) {
            case DIVE -> dive(t);
            case CLIMB -> {
                Vec3 v = getDeltaMovement();
                fly(position().add(v.x * 4, 3, v.z * 4), CIRCLE_SPEED * 1.2, 0.2);
                if (--left <= 0) {
                    state = CIRCLE;
                    left = CIRCLE_TICKS + random.nextInt(CIRCLE_MORE);
                }
            }
            default -> circle(t);
        }
    }

    /** Round and round high over its foe, or its rack; then, its foe in sight below, the stoop. */
    private void circle(@Nullable LivingEntity t) {
        Vec3 c;
        if (t != null) c = t.position().add(0, HIGH, 0);
        else {
            Vec3 home = ScriptoriumSpawning.rackNear(rack(), getX());
            c = home != null ? home.add(0, HIGH_HOME, 0) : position();
        }
        round += CIRCLE_SPEED / WIDE;
        fly(c.add(Math.cos(round) * WIDE, Math.sin(round * 0.7) * 1.2, Math.sin(round) * WIDE), CIRCLE_SPEED, 0.12);
        if (left > 0) left--;
        if (t != null && left <= 0 && getY() > t.getY() + HIGH * 0.5 && hasLineOfSight(t)) {
            state = DIVE;
            left = DIVE_TICKS;
            entityData.set(DIVING, true);
            level().playSound(null, blockPosition(), SoundEvents.PHANTOM_SWOOP, SoundSource.HOSTILE, 1.4f, 1.3f);
        }
    }

    /** Stooping on {@code t}: a hit pins them and pools ink at their feet; striking the page pools it there. */
    private void dive(LivingEntity t) {
        Vec3 aim = t.position().add(0, t.getBbHeight() * 0.5, 0);
        fly(aim, DIVE_SPEED, 0.3);
        if (level() instanceof ServerLevel level && tickCount % 2 == 0)
            level.sendParticles(ParticleTypes.SQUID_INK, getX(), getY() + 0.4, getZ(), 2, 0.1, 0.1, 0.1, 0);
        if (distanceToSqr(aim) < HIT * HIT || getBoundingBox().inflate(0.3).intersects(t.getBoundingBox())) {
            pin(t);
            climb();
            return;
        }
        if (verticalCollision || horizontalCollision) {
            if (level() instanceof ServerLevel level) {
                BlockPos below = floorUnder(level, position(), 3);
                if (below != null) InkPool.pour(level, new Vec3(getX(), below.getY() + 1, getZ()), gold());
            }
            climb();
            return;
        }
        if (--left <= 0) climb();
    }

    private void climb() {
        state = CLIMB;
        left = CLIMB_TICKS;
        entityData.set(DIVING, false);
    }

    /** Its stroke: a blow, its foe held where they stand, and a pool of ink under them. */
    private void pin(LivingEntity t) {
        if (!(level() instanceof ServerLevel level)) return;
        swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (!doHurtTarget(t)) return;
        int ticks = weakened() ? PIN_WEAK : PIN;
        t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 127, false, false, true), this);
        t.setDeltaMovement(0, Math.min(0, t.getDeltaMovement().y), 0);
        t.hurtMarked = true;
        if (t instanceof ServerPlayer p) InkPacket.send(p, 0, ticks);
        BlockPos below = floorUnder(level, t.position(), 4);
        if (below != null) InkPool.pour(level, new Vec3(t.getX(), below.getY() + 1, t.getZ()), gold());
        level.sendParticles(ParticleTypes.SQUID_INK, t.getX(), t.getY() + t.getBbHeight() * 0.5, t.getZ(), 24, 0.3, 0.5, 0.3, 0.08);
        level.playSound(null, t.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 1.2f, 1.4f);
        level.playSound(null, t.blockPosition(), SoundEvents.INK_SAC_USE, SoundSource.HOSTILE, 1.0f, 0.8f);
    }

    /** The solid block at or under {@code at}, within {@code depth}; null over the drop. */
    @Nullable
    private static BlockPos floorUnder(ServerLevel level, Vec3 at, int depth) {
        BlockPos.MutableBlockPos p = BlockPos.containing(at.x, at.y + 0.2, at.z).mutable();
        for (int i = 0; i <= depth; i++, p.move(0, -1, 0)) {
            if (p.getY() < ScriptoriumPlan.STAND - 2) return null;
            if (level.getBlockState(p).isSolid()) return p.immutable();
        }
        return null;
    }

    /** Flies toward {@code to} at {@code speed}, turning by {@code turn} (0..1) a tick, and faces the way it goes. */
    private void fly(Vec3 to, double speed, double turn) {
        Vec3 go = to.subtract(position());
        double len = go.length();
        Vec3 want = len < 1e-3 ? Vec3.ZERO : go.scale(Math.min(speed, len) / len);
        Vec3 v = getDeltaMovement().lerp(want, turn);
        setDeltaMovement(v);
        if (v.horizontalDistanceSqr() > 1e-4) {
            float yaw = (float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90f;
            setYRot(yaw);
            yBodyRot = yaw;
            yHeadRot = yaw;
        }
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {}

    @Override
    public boolean onClimbable() {
        return false;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SQUID_INK, getX(), getY() + 0.4, getZ(), 24, 0.4, 0.3, 0.4, 0.05);
            level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 0.4, getZ(), 20, 0.6, 0.3, 0.6, 0.02);
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.PHANTOM_FLAP;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PHANTOM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.BOOK_PUT;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("State", state == DIVE ? CLIMB : state);
        t.putInt("Left", left);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        state = t.getInt("State");
        left = t.getInt("Left");
        setNoGravity(true);
    }
}
