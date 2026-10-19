package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A Mender (platelets, I4A, I11A): a string of flat discs that undoes the players' work in its district. It goes to an
 * iris door left open with no lit battery holding it and, after sitting at it {@link InsideRules#MENDER_SEAL} ticks
 * (set back by hits), seals it ({@link Inside#sealDoor}); otherwise it settles on a charged battery and drains it
 * ({@link Inside#drainBattery}). Kill it, or keep the door powered. It doesn't fight; a gold one does, a little.
 */
public class Mender extends Cell {
    private static final EntityDataAccessor<Boolean> SITTING = SynchedEntityData.defineId(Mender.class, EntityDataSerializers.BOOLEAN);
    private static final DustParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.18f, 0.61f, 1f), 1.2f);

    /** What it's at: -1 nothing, 0 its district's door, 1 + i battery i. And how long it's sat at the door. */
    private int job = -1, sat;

    public Mender(EntityType<? extends Mender> type, Level level) {
        super(type, level);
        moveControl = new FlyingMoveControl(this, 10, true);
        setNoGravity(true);
        xpReward = 5;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 18)
                .add(Attributes.ARMOR, 2)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FLYING_SPEED, 0.35)
                .add(Attributes.ATTACK_DAMAGE, 2)
                .add(Attributes.FOLLOW_RANGE, 24);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.MENDER;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(SITTING, false);
    }

    /** Settled on its work (a door or a battery). */
    public boolean sitting() {
        return entityData.get(SITTING);
    }

    @Override
    protected boolean posing() {
        return sitting();
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation nav = new FlyingPathNavigation(this, level);
        nav.setCanOpenDoors(false);
        nav.setCanFloat(true);
        nav.setCanPassDoors(true);
        return nav;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new MendGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomFlyingGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    /** A blighted Mender is about its work, not the players: it only goes for someone who hurt it. */
    @Override
    @Nullable
    protected net.minecraft.world.entity.LivingEntity pickFoe() {
        return gold() ? super.pickFoe() : null;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hit = super.hurt(source, amount);
        if (hit) sat = Math.max(0, sat - 20);
        return hit;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {}

    /** Its job's spot (where it stands round the ring nearest it) and how near counts as there. */
    @Nullable
    private Vec3 spot(int job) {
        int d = district();
        if (job == 0) {
            Feature f = RingPlan.feature(Kind.DOOR, d, 0);
            return new Vec3(Inside.nearestCopy(f.r() + 0.5 + RingPlan.BULKHEAD_THICK + 3, getX()), RingPlan.FLOOR + 3, 0.5);
        }
        if (job > 0) {
            Feature f = RingPlan.feature(Kind.BATTERY, d, job - 1);
            return new Vec3(Inside.nearestCopy(f.r() + 0.5, getX()), RingPlan.FLOOR + 9.2, f.z() + 0.5);
        }
        return null;
    }

    /** What most needs undoing in its district now: an open, unpowered door first, then the most charged battery. */
    private int pickJob(MinecraftServer server) {
        int d = district();
        if (d < 0 || d >= RingPlan.DISTRICTS) return -1;
        RingProgress g = Inside.progress(server);
        if (g.doorOpen[d] && !InsideRules.powered(g.battery(d, 0))) return 0;
        int best = -1;
        double most = 0.02;
        for (int i = 0; i < RingPlan.BATTERIES.length; i++) {
            if (g.battery(d, i) > most) {
                most = g.battery(d, i);
                best = 1 + i;
            }
        }
        return best;
    }

    /** Goes to its work and does it. */
    static class MendGoal extends Goal {
        private final Mender m;

        MendGoal(Mender m) {
            this.m = m;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (m.gold() || m.getTarget() != null || !(m.level() instanceof ServerLevel level) || !Inside.in(level)) return false;
            if (m.getRandom().nextInt(10) != 0) return false;
            m.job = m.pickJob(level.getServer());
            return m.job >= 0;
        }

        @Override
        public boolean canContinueToUse() {
            return m.job >= 0 && m.getTarget() == null && !m.gold();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            m.job = -1;
            m.sat = 0;
            m.entityData.set(SITTING, false);
        }

        @Override
        public void tick() {
            ServerLevel level = (ServerLevel) m.level();
            MinecraftServer server = level.getServer();
            if (m.tickCount % 20 == 0) {
                int now = m.pickJob(server);
                if (now != m.job) {
                    m.job = now;
                    m.sat = 0;
                    if (now < 0) return;
                }
            }
            Vec3 at = m.spot(m.job);
            if (at == null) {
                m.job = -1;
                return;
            }
            double flat = Math.hypot(at.x - m.getX(), at.z - m.getZ()), up = Math.abs(at.y - m.getY());
            boolean there = m.job == 0 ? flat < 5 && up < 4 : flat < 2.5 && up < 3;
            m.entityData.set(SITTING, there);
            if (!there) {
                if (m.getNavigation().isDone() || m.tickCount % 40 == 0) m.getNavigation().moveTo(at.x, at.y, at.z, 1.0);
                return;
            }
            m.getNavigation().stop();
            m.getMoveControl().setWantedPosition(at.x, at.y, at.z, 0.5);
            int d = m.district();
            if (m.job == 0) {
                m.sat++;
                if (m.sat % 20 == 0) {
                    level.playSound(null, m.blockPosition(), SoundEvents.SLIME_BLOCK_PLACE, SoundSource.HOSTILE, 1.0f, 0.5f + m.sat / (float) InsideRules.MENDER_SEAL);
                    level.sendParticles(BLUE, m.getX(), m.getY(), m.getZ(), 8, 1.2, 0.8, 1.2, 0);
                }
                if (m.sat >= InsideRules.MENDER_SEAL) {
                    Inside.sealDoor(server, d);
                    m.sat = 0;
                    m.job = -1;
                }
            } else {
                Inside.drainBattery(server, d, m.job - 1, InsideRules.MENDER_DRAIN);
                if (m.tickCount % 10 == 0) level.sendParticles(BLUE, m.getX(), m.getY() - 0.4, m.getZ(), 3, 0.5, 0.3, 0.5, 0);
            }
        }
    }
}
