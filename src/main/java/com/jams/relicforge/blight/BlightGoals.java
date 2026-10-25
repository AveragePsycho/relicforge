package com.jams.relicforge.blight;

import com.jams.relicforge.core.blight.Behaviour;
import com.jams.relicforge.core.blight.Mutation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;

/** The hostility shim's goals: any blighted creature hunts what isn't its Hive, and one with no attack gets one. */
final class BlightGoals {
    private BlightGoals() {}

    /**
     * Picks prey: the nearest player it can see (or, crowned, sense through walls), otherwise the nearest creature
     * that isn't of its Hive. Other Hives count: two Hives meeting fight.
     */
    static final class Hunt extends TargetGoal {
        private LivingEntity found;

        Hunt(Mob mob) {
            super(mob, false);
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null || mob.getRandom().nextInt(reducedTickDelay(10)) != 0) return false;
            Blight.State s = Blight.get(mob);
            if (s == null || HiveMind.frozen(mob) || BlightCrowd.lulled(mob)) return false;
            boolean crowned = BlightBehaviour.mutations(mob).contains(Mutation.CROWN);
            double range = crowned ? Math.max(Behaviour.HUNT_RANGE, Behaviour.senseRange(s.strain())) : Behaviour.HUNT_RANGE;
            // Blightward hides you until it's close; Hive Taint draws it from farther.
            double r0 = range;
            TargetingConditions players = TargetingConditions.forCombat().range(range * com.jams.relicforge.core.alchemy.BlightBrews.TAINT_SENSE * com.jams.relicforge.core.rank.Grafts.MARK_SENSE)
                    .selector(e -> e.distanceTo(mob) <= r0 * BlightBrewEffects.sense(e) || e == mob.getLastHurtByMob());
            if (crowned) players = players.ignoreLineOfSight();
            Player p = mob.level().getNearestPlayer(players, mob);
            if (p != null) {
                found = p;
                return true;
            }
            TargetingConditions creatures = TargetingConditions.forCombat().range(Behaviour.HUNT_RANGE * 0.75)
                    .selector(e -> !(e instanceof ArmorStand) && !HiveMind.kin(e));
            found = mob.level().getNearestEntity(mob.level().getEntitiesOfClass(LivingEntity.class,
                            mob.getBoundingBox().inflate(Behaviour.HUNT_RANGE * 0.75, 4, Behaviour.HUNT_RANGE * 0.75), e -> e != mob),
                    creatures, mob, mob.getX(), mob.getEyeY(), mob.getZ());
            return found != null;
        }

        @Override
        public void start() {
            mob.setTarget(found);
            targetMob = mob.getTarget();
            super.start();
        }

        @Override
        protected double getFollowDistance() {
            return Math.max(Behaviour.HUNT_RANGE, super.getFollowDistance());
        }
    }

    /** For a creature that never had an attack (a cow, a villager): it runs its prey down and strikes. */
    static final class Strike extends Goal {
        private final Mob mob;
        private int cooldown, repath;

        Strike(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = mob.getTarget();
            return t != null && t.isAlive() && !HiveMind.frozen(mob);
        }

        @Override
        public void start() {
            repath = 0;
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            mob.getLookControl().setLookAt(t, 30, 30);
            if (--repath <= 0) {
                repath = 4 + mob.getRandom().nextInt(6);
                mob.getNavigation().moveTo(t, 1.35);
            }
            if (cooldown > 0) cooldown--;
            double reach = mob.getBbWidth() * 2 * mob.getBbWidth() * 2 + t.getBbWidth();
            if (cooldown <= 0 && mob.distanceToSqr(t) <= Math.max(reach, 2.5) && mob.hasLineOfSight(t)) {
                cooldown = adjustedTickDelay(Behaviour.MELEE_COOLDOWN);
                mob.swing(InteractionHand.MAIN_HAND);
                Blight.State s = Blight.get(mob);
                if (s != null) BlightBehaviour.strike(mob, s, t);
            }
        }
    }
}
