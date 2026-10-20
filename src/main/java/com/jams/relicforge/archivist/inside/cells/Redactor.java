package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.inside.Placed;
import com.jams.relicforge.core.archivist.inside.Bands;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * A Redactor (ring three, blight/archivist-inside-design.md T3A): a slab of black ink that slides along the
 * Scriptorium's band, slow and steady, through anything in its way, striking out whatever it passes. A player it passes
 * through is struck out: blinded, their HUD gone ({@link InkPacket}), for {@link #STRUCK} ticks; a gold cell it passes
 * through is hurt. Blocks players put on its pages ({@link Placed}) are erased as its slab goes over them. It patrols
 * along x about its quill rack, never further than {@link #RANGE} from it, turning back toward a foe it has gone past and
 * edging across toward them. Its rack cleansed, it crumbles ({@link ScriptoriumSpawning}).
 */
public class Redactor extends Cell {
    private static final EntityDataAccessor<Boolean> STRIKING = SynchedEntityData.defineId(Redactor.class, EntityDataSerializers.BOOLEAN);

    /** How fast it slides along the band, and edges across it, in blocks a tick. */
    static final double SPEED = 0.09, ACROSS = 0.03;
    /** How far along the band from its rack it goes before turning back. */
    static final double RANGE = 40;
    /** Its slab: half its width across the band, and from its feet to its bottom and top edges (as the model draws it). */
    static final double HALF = 1.7, BOTTOM = 0.25, TOP = 2.7;
    /** How long a player stays struck out (less from one weakened by its district's seal), and before it strikes them again. */
    public static final int STRUCK = 80, STRUCK_WEAK = 50, AGAIN = 60;
    /** How long it holds its strike pose. */
    static final int STRIKE_TICKS = 12;

    /** Which way along x it slides: 1 or -1. */
    private int dir = 1;
    private int turnWait, strikeLeft;
    /** When it last struck each entity (by id), in game ticks. */
    private final Map<Integer, Long> struck = new HashMap<>();
    /** Client side only: how fast it's sliding (0..1), eased, this tick and last. */
    private float glide, glideO;

    public Redactor(EntityType<? extends Redactor> type, Level level) {
        super(type, level);
        xpReward = 8;
        setNoGravity(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 40)
                .add(Attributes.ARMOR, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.1)
                .add(Attributes.ATTACK_DAMAGE, 3)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.REDACTOR;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(STRIKING, false);
    }

    @Override
    protected boolean posing() {
        return entityData.get(STRIKING);
    }

    @Override
    protected float poseRate() {
        return 0.45f;
    }

    /** How fast it's sliding (0..1), between ticks, for the model. */
    public float glide(float partial) {
        return glideO + (glide - glideO) * partial;
    }

    /** Which way it starts out along the band. */
    void heading(int dir) {
        this.dir = dir >= 0 ? 1 : -1;
    }

    @Override
    protected void registerGoals() {
        // it doesn't walk: it slides (customServerAiStep). Its foe only steers it
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    @Override
    public void tick() {
        // ink goes over and through whatever stands in its way
        noPhysics = true;
        super.tick();
        noPhysics = false;
        if (level().isClientSide) {
            glideO = glide;
            float moved = (float) Math.min(1, Math.hypot(getX() - xo, getZ() - zo) / SPEED);
            glide += (moved - glide) * 0.2f;
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        LivingEntity t = getTarget();
        if (turnWait > 0) turnWait--;
        // back toward its rack once it's gone far enough; back toward a foe it has gone past
        Vec3 home = ScriptoriumSpawning.rackNear(rack(), getX());
        if (home != null && (getX() - home.x) * dir > RANGE) dir = -dir;
        else if (t != null && turnWait == 0 && (t.getX() - getX()) * dir < -4 && (home == null || Math.abs(t.getX() - home.x) < RANGE)) {
            dir = -dir;
            turnWait = 60;
        }
        // across: edging toward its foe, kept on the pages
        double vz = 0;
        if (t != null) vz = Math.max(-ACROSS, Math.min(ACROSS, (t.getZ() - getZ()) * 0.1));
        double lim = ScriptoriumPlan.PAGE_HALF - HALF - 1;
        if (Math.abs(getZ() + vz - Bands.THREE_Z) > lim) vz = 0;
        double speed = SPEED * (strikeLeft > 0 ? 0.6 : 1);
        double hoverY = home != null ? home.y : getY();
        setDeltaMovement(dir * speed, (hoverY - getY()) * 0.1, vz);
        float yaw = dir > 0 ? -90f : 90f;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        if (strikeLeft > 0 && --strikeLeft == 0) entityData.set(STRIKING, false);
        if (level() instanceof ServerLevel level) {
            strikeThrough(level);
            erase(level);
        }
    }

    /** Its slab, where it is now (it always faces along x, so it spans across z). */
    private AABB slab() {
        return new AABB(getX() - 0.4, getY() + BOTTOM, getZ() - HALF, getX() + 0.4, getY() + TOP, getZ() + HALF);
    }

    private void strike() {
        strikeLeft = STRIKE_TICKS;
        entityData.set(STRIKING, true);
    }

    /** Strikes out every foe its slab passes through: a player blinded and their HUD hidden, a cell hurt. */
    private void strikeThrough(ServerLevel level) {
        long now = level.getGameTime();
        if (tickCount % 40 == 0) struck.values().removeIf(at -> now - at > AGAIN);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, slab(), this::foe)) {
            Long at = struck.get(e.getId());
            if (at != null && now - at < AGAIN) continue;
            struck.put(e.getId(), now);
            strike();
            e.hurt(damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE) * (e instanceof Cell ? 2 : 1));
            if (e instanceof ServerPlayer p) {
                int ticks = weakened() ? STRUCK_WEAK : STRUCK;
                p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0, false, false, true), this);
                InkPacket.send(p, ticks, 0);
            }
            level.sendParticles(ParticleTypes.SQUID_INK, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 20, 0.3, 0.4, 0.3, 0.05);
            level.playSound(null, e.blockPosition(), SoundEvents.SQUID_SQUIRT, SoundSource.HOSTILE, 1.0f, 0.6f);
        }
    }

    /** Erases whatever players put in its slab's way (the body's own blocks it goes through). */
    private void erase(ServerLevel level) {
        AABB s = slab();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = (int) Math.floor(s.minX); x <= (int) Math.floor(s.maxX); x++) {
            for (int z = (int) Math.floor(s.minZ); z <= (int) Math.floor(s.maxZ); z++) {
                for (int y = (int) Math.floor(s.minY); y <= (int) Math.floor(s.maxY); y++) {
                    p.set(x, y, z);
                    if (!level.isLoaded(p) || level.getBlockState(p).isAir() || !Placed.placed(level, p)) continue;
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                    level.sendParticles(ParticleTypes.SQUID_INK, x + 0.5, y + 0.5, z + 0.5, 8, 0.3, 0.3, 0.3, 0.02);
                    level.sendParticles(ParticleTypes.POOF, x + 0.5, y + 0.5, z + 0.5, 3, 0.2, 0.2, 0.2, 0.01);
                    level.playSound(null, p, SoundEvents.INK_SAC_USE, SoundSource.HOSTILE, 1.0f, 0.7f);
                    strike();
                }
            }
        }
    }

    /** It slides through whoever stands in its way: it neither shoves nor is shoved. */
    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity e) {}

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SQUID_INK, getX(), getY() + 1.2, getZ(), 50, 0.3, 0.6, HALF * 0.6, 0.05);
            level.playSound(null, blockPosition(), SoundEvents.SQUID_DEATH, SoundSource.HOSTILE, 1.4f, 0.5f);
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.BOOK_PAGE_TURN;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SQUID_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SQUID_DEATH;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Dir", dir);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        dir = t.getInt("Dir") < 0 ? -1 : 1;
        setNoGravity(true);
    }
}
