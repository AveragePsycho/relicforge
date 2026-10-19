package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * A Marker (an antibody, I4A): a drifting Y of three limbs, tips lit. It floats up to a player and tags them with a
 * glowing mark ({@link Inside#mark}, {@link InsideRules#MARK}), then drifts off; every blighted cell goes for the Marked.
 * A splash of Font washes the mark off ({@code Pouring}). A gold Marker tags blighted cells instead: a sting, and they
 * glow so players can find them.
 */
public class Marker extends Cell {
    public Marker(EntityType<? extends Marker> type, Level level) {
        super(type, level);
        moveControl = new FlyingMoveControl(this, 12, true);
        setNoGravity(true);
        xpReward = 4;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 12)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FLYING_SPEED, 0.45)
                .add(Attributes.ATTACK_DAMAGE, 1)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.MARKER;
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
        goalSelector.addGoal(1, new TagGoal(this));
        goalSelector.addGoal(5, new WellGoal(this, 1.0));
        goalSelector.addGoal(6, new WaterAvoidingRandomFlyingGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    /** Prefers the not-yet-Marked: its work is tagging, and a tagged player is everyone else's. */
    @Override
    protected double noticeRange(LivingEntity e) {
        return 32;
    }

    @Override
    protected double markedPull() {
        return -12;
    }

    @Override
    public void tick() {
        super.tick();
        // drift: a slow bob, so it never quite hangs still
        if (!onGround()) setDeltaMovement(getDeltaMovement().add(0, Math.sin(tickCount * 0.08 + getId()) * 0.004, 0));
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {}

    @Override
    public boolean onClimbable() {
        return false;
    }

    /** Float to the foe's head; touch it (a tag, or a gold sting); drift off a while; again. */
    static class TagGoal extends Goal {
        private final Marker m;
        private int away;
        private Vec3 off = Vec3.ZERO;

        TagGoal(Marker m) {
            this.m = m;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return m.getTarget() != null;
        }

        @Override
        public void stop() {
            m.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity t = m.getTarget();
            if (t == null) return;
            m.getLookControl().setLookAt(t, 30, 30);
            if (away > 0) {
                away--;
                Vec3 to = t.position().add(off);
                m.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1.0);
                return;
            }
            Vec3 head = t.position().add(0, t.getBbHeight() + 0.3, 0);
            m.getMoveControl().setWantedPosition(head.x, head.y, head.z, 1.3);
            if (m.distanceToSqr(head) > 2.6 * 2.6) return;
            touch(t);
            away = 60 + m.getRandom().nextInt(40);
            double a = m.getRandom().nextDouble() * Math.PI * 2;
            off = new Vec3(Math.cos(a) * 7, 3 + m.getRandom().nextDouble() * 2, Math.sin(a) * 7);
        }

        private void touch(LivingEntity t) {
            m.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            if (m.gold()) {
                t.hurt(m.damageSources().mobAttack(m), 3);
                t.addEffect(new MobEffectInstance(MobEffects.GLOWING, InsideRules.MARK, 0, false, false, false));
            } else if (t instanceof ServerPlayer p && Inside.in(p.level())) {
                Inside.mark(p, InsideRules.MARK);
            } else {
                m.doHurtTarget(t);
            }
            m.level().playSound(null, m.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 1.0f, 1.6f);
        }
    }
}
