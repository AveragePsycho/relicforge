package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A Scribe (a B cell, I4A, I5A): a round cell in plates that stands by its spawner and writes antibodies against
 * whatever has been hurting the cells. While a blighted Scribe lives within {@link CellEvents#SCRIBE_REACH} of a hurt
 * blighted cell, the ring learns that damage ({@code Inside.learn}); kill the Scribes and it stops learning. It keeps to
 * its spawner and only fights what comes right up to it.
 */
public class Scribe extends Cell {
    private static final EntityDataAccessor<Boolean> WRITING = SynchedEntityData.defineId(Scribe.class, EntityDataSerializers.BOOLEAN);

    /** How far it keeps from its spawner. */
    static final int LEASH = 7;
    private int writing;

    public Scribe(EntityType<? extends Scribe> type, Level level) {
        super(type, level);
        xpReward = 8;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 40)
                .add(Attributes.ARMOR, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.ATTACK_DAMAGE, 3)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
                .add(Attributes.FOLLOW_RANGE, 16);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.SCRIBE;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(WRITING, false);
    }

    /** Writing what it's just learned (its glyphs flare). */
    public boolean writing() {
        return entityData.get(WRITING);
    }

    @Override
    protected boolean posing() {
        return writing();
    }

    void wrote() {
        if (writing <= 0) level().playSound(null, blockPosition(), ArchivistSounds.PAGES, SoundSource.HOSTILE, 1.0f, 0.6f);
        writing = 30;
        entityData.set(WRITING, true);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    /** Only what comes right up to it. */
    @Override
    protected double noticeRange(LivingEntity e) {
        return 5;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (writing > 0 && --writing == 0) entityData.set(WRITING, false);
        if (tickCount % 20 == 0) {
            Vec3 home = home();
            if (home != null) restrictTo(BlockPos.containing(home), LEASH);
            // never drawn far off by a fight
            LivingEntity t = getTarget();
            if (home != null && t != null && t.distanceToSqr(home) > (LEASH + 6) * (LEASH + 6)) setTarget(null);
        }
    }
}
