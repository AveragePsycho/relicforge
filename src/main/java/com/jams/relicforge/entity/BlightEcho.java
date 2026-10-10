package com.jams.relicforge.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;

import java.util.EnumSet;

/**
 * An echo of a villager in a village the Hive took over (rf221; the Works design section 6 "Echoes"): a lattice
 * silhouette keeping the routine of someone who lived there. At dawn it walks from where its bed was to where its
 * workstation was, at midday it gathers by the bell, at dusk it walks home. Nobody is home. It can't be hurt, doesn't
 * push or get pushed, and isn't saved: the Hive keeps its village's echoes walking while someone is near (Takeovers).
 */
public class BlightEcho extends PathfinderMob {
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> COLOUR =
            net.minecraft.network.syncher.SynchedEntityData.defineId(BlightEcho.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    private BlockPos home = BlockPos.ZERO, work = BlockPos.ZERO, bell = BlockPos.ZERO;
    public long place, hive;

    public BlightEcho(EntityType<? extends BlightEcho> type, Level level) {
        super(type, level);
        setInvulnerable(true);
        setSilent(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.45);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(COLOUR, 0x46F0C8);
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    public void setup(long hive, long place, BlockPos home, BlockPos work, BlockPos bell, int colour) {
        this.hive = hive;
        entityData.set(COLOUR, colour);
        this.place = place;
        this.home = home;
        this.work = work;
        this.bell = bell;
    }

    /** Where its routine has it now, by the time of day. */
    public BlockPos goal() {
        long t = level().getDayTime() % 24000;
        if (t >= 2000 && t < 6000) return work;
        if (t >= 6000 && t < 7000) return bell.equals(BlockPos.ZERO) ? work : bell;
        if (t >= 7000 && t < 11000) return work;
        return home;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new Routine());
    }

    private final class Routine extends Goal {
        Routine() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return !home.equals(BlockPos.ZERO);
        }

        @Override
        public void tick() {
            BlockPos to = goal();
            if (distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5) < 4) {
                getNavigation().stop();
                return;
            }
            if (getNavigation().isDone() || tickCount % 60 == 0) getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.6);
        }
    }

    @Override
    public void tick() {
        super.tick();
        // Its Hive dead, it's gone.
        if (tickCount % 200 == 0 && level() instanceof net.minecraft.server.level.ServerLevel sl
                && com.jams.relicforge.blight.Hives.of(sl).byId(hive) == null) discard();
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(net.minecraft.world.entity.Entity e) {}

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {}
}
