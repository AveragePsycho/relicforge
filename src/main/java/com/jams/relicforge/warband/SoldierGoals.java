package com.jams.relicforge.warband;

import com.jams.relicforge.core.warband.Formation;
import com.jams.relicforge.core.warband.Rank;
import com.jams.relicforge.core.warband.Roster;
import com.jams.relicforge.support.Allies;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * What a Warband soldier does (warband.WarbandService), as goals put on any recruit ahead of its own: keep its place
 * in the formation (round its commander when guarding, round the hold point otherwise), take on what threatens the
 * company, and, for a recruit with no blow of its own (a villager), walk up and strike.
 */
final class SoldierGoals {
    private SoldierGoals() {}

    /** How far from its anchor a soldier goes after a foe: holding, advancing, guarding. */
    static final double HOLD_REACH = 10, ADVANCE_REACH = 24, GUARD_REACH = 14;
    /** A guard this far behind its commander catches up at once (as pets do). */
    static final double CATCH_UP = 28;

    /** Where the soldier should stand now, or null with nowhere to be (its commander away, guarding). */
    @Nullable
    static Vec3 slot(Mob mob, CompoundTag t) {
        String order = t.getString("order");
        int i = t.getInt("slot"), n = Math.max(1, t.getInt("count"));
        String form = t.getString("formation");
        if (Roster.GUARD.equals(order) || !t.contains("dim")) {
            ServerPlayer owner = WarbandService.owner(mob);
            if (owner == null || owner.level() != mob.level()) return null;
            double[] d = Formation.slot(form, i, n, owner.getYRot());
            return owner.position().add(d[0], 0, d[1]);
        }
        if (!mob.level().dimension().location().toString().equals(t.getString("dim"))) return null;
        double[] d = Formation.slot(form, i, n, t.getFloat("yaw"));
        return new Vec3(t.getInt("x") + 0.5 + d[0], t.getInt("y"), t.getInt("z") + 0.5 + d[1]);
    }

    static double reach(CompoundTag t) {
        return switch (t.getString("order")) {
            case Roster.HOLD -> HOLD_REACH;
            case Roster.ADVANCE -> ADVANCE_REACH;
            default -> GUARD_REACH;
        };
    }

    /** Keep its place. */
    static final class Keep extends Goal {
        final Mob mob;
        Vec3 to;
        int repath;

        Keep(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            CompoundTag t = WarbandService.data(mob);
            if (t == null) return false;
            to = slot(mob, t);
            return to != null && mob.position().distanceToSqr(to) > 2.5 * 2.5;
        }

        @Override
        public boolean canContinueToUse() {
            return (mob.getTarget() == null || !mob.getTarget().isAlive()) && to != null && mob.position().distanceToSqr(to) > 1.2 && !mob.getNavigation().isDone();
        }

        @Override
        public void start() {
            repath = 0;
        }

        @Override
        public void tick() {
            if (--repath > 0) return;
            repath = 10;
            CompoundTag t = WarbandService.data(mob);
            if (t == null) return;
            Vec3 now = slot(mob, t);
            if (now == null) return;
            to = now;
            ServerPlayer owner = WarbandService.owner(mob);
            if (Roster.GUARD.equals(t.getString("order")) && owner != null && owner.level() == mob.level()
                    && mob.distanceTo(owner) > CATCH_UP && owner.onGround()) {
                mob.teleportTo(owner.getX(), owner.getY(), owner.getZ());
                mob.getNavigation().stop();
                return;
            }
            mob.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }
    }

    /** Take on what threatens the company: its commander's foes first, then monsters near where it stands. */
    static final class Defend extends Goal {
        final Mob mob;
        int wait;
        LivingEntity found;

        Defend(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (--wait > 0) return false;
            wait = 10;
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            CompoundTag t = WarbandService.data(mob);
            if (t == null) return false;
            found = pick(t);
            return found != null;
        }

        @Nullable
        LivingEntity pick(CompoundTag t) {
            ServerPlayer owner = WarbandService.owner(mob);
            Vec3 anchor = slot(mob, t);
            if (anchor == null) anchor = mob.position();
            double reach = reach(t);
            if (owner != null && owner.level() == mob.level()) {
                for (LivingEntity c : new LivingEntity[] {owner.getLastHurtByMob(), owner.getLastHurtMob()}) {
                    if (c != null && c.isAlive() && c.level() == mob.level() && c.position().distanceTo(anchor) <= reach + 8 && Allies.foe(owner, c)) return c;
                }
            }
            LivingEntity best = null;
            double bestD = reach * reach;
            for (LivingEntity e : mob.level().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(anchor, anchor).inflate(reach),
                    e -> e instanceof Enemy && e.isAlive() && !com.jams.relicforge.cast.Targeting.disguised(e))) {
                if (owner != null && Allies.of(owner, e)) continue;
                double d = e.position().distanceToSqr(anchor);
                if (d < bestD) {
                    best = e;
                    bestD = d;
                }
            }
            return best;
        }

        @Override
        public void start() {
            mob.setTarget(found);
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }
    }

    /** A recruit with no blow of its own walks up and strikes (a villager with a sword in hand hits like one). */
    static final class Strike extends Goal {
        final Mob mob;
        int cooldown, repath;

        Strike(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = mob.getTarget();
            return t != null && t.isAlive() && t.level() == mob.level() && WarbandService.data(mob) != null;
        }

        @Override
        public void tick() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            mob.getLookControl().setLookAt(t, 30, 30);
            double reach = mob.getBbWidth() * 0.5 + t.getBbWidth() * 0.5 + 1.4;
            if (--repath <= 0) {
                repath = 8;
                mob.getNavigation().moveTo(t, 1.15);
            }
            if (--cooldown > 0 || mob.distanceTo(t) > reach) return;
            cooldown = 20;
            mob.swing(InteractionHand.MAIN_HAND);
            t.hurt(mob.damageSources().mobAttack(mob), (float) damage(mob));
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }
    }

    /** What a soldier with no attack attribute hits for: a fist, or what its weapon adds, by its rank. */
    static double damage(Mob mob) {
        double d = 2;
        for (AttributeModifier m : mob.getItemBySlot(EquipmentSlot.MAINHAND).getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)) {
            if (m.getOperation() == AttributeModifier.Operation.ADDITION) d += m.getAmount();
        }
        CompoundTag t = WarbandService.data(mob);
        return d * (t == null ? 1 : Rank.of(t.getInt("xp")).damage()) * WarbandService.standardBonus(mob);
    }
}
