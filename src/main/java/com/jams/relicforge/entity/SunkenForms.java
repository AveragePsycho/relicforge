package com.jams.relicforge.entity;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.SeaForm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.UUID;

/**
 * What the Abyss's own Sunken Facsimiles do (Abyss step 3, design section 3; their bodies: core.facsimile.SeaForm):
 * <ul>
 *   <li><b>Bells</b> drift on the beat of their bells, sting whatever touches them, and light up once they've seen you
 *       (the renderer, by the synced target).</li>
 *   <li><b>Fry</b> keep to their school's leader, take up whatever it hunts, and bite harder in the dark.</li>
 *   <li><b>Crawlers</b> cling to the walls of things and to chains: they climb in the water (the climbing every armed
 *       Facsimile has on land), and with nothing to hunt they find a wall and hang on it.</li>
 *   <li><b>Anglers</b> hang back in the dark at the edge of their lure's light, and only come for you once you're close.</li>
 * </ul>
 * Server side, but for the bell's light and the lure's glow.
 */
final class SunkenForms {
    private SunkenForms() {}

    /** A bell's sting: this share of its attack, and poison for this long. Then it can't sting the same thing for a second. */
    static final double STING_SHARE = 0.6;
    static final int STING_POISON = 80, STING_EVERY = 20;
    /** An angler waits between these: it drifts in to {@link #LURK_FAR}, holds there, and comes for you at {@link #LUNGE}. */
    static final double LURK_FAR = 12, LUNGE = 6;
    /** How long an angler stops waiting once it's been hurt, ticks. */
    static final int PROVOKED = 200;
    /** A fry's bite in the dark (block light under {@link #DARK}): this much harder. */
    static final double DARK_BITE = 0.6;
    static final int DARK = 5;
    private static final UUID DARK_BITE_ID = UUID.fromString("5a7d2e61-9b0c-4f3a-8e21-4c1d0f9ab3e7");

    // --- bells -------------------------------------------------------------------------------------------------

    /** A bell swims on its beat: a push as the bell draws in, then it coasts while it opens again. */
    static void bellTravel(Facsimile f, Vec3 input) {
        double beat = BodyAnimator.bellBeat(f.tickCount * BodyAnimator.tempo(f.body() == null ? 1 : f.body().scale()), f.genomeSeed());
        float push = (float) (0.02 * f.traits().swimSpeed() * (0.15 + 1.1 * beat));
        f.moveRelative(push, input);
        f.move(MoverType.SELF, f.getDeltaMovement());
        f.setDeltaMovement(f.getDeltaMovement().scale(0.86));
    }

    /** A bell stings whatever living thing touches it (a thrall's, only what it's hunting). */
    static void sting(Facsimile f) {
        if (f.tickCount % 5 != 0 || !f.isAlive() || f.stilled()) return;
        LivingEntity target = f.getTarget();
        AABB box = f.getBoundingBox().inflate(0.25);
        for (LivingEntity e : f.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != f && e.isAlive() && !(e instanceof Facsimile))) {
            if (f.isThrall() && e != target) continue;
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (e.invulnerableTime > 0 || f.stungAt(e) > f.tickCount - STING_EVERY) continue;
            f.markStung(e);
            float damage = (float) (f.getAttributeValue(Attributes.ATTACK_DAMAGE) * STING_SHARE);
            if (e.hurt(f.damageSources().mobAttack(f), damage)) {
                e.addEffect(new MobEffectInstance(MobEffects.POISON, STING_POISON, 0), f);
                f.sounds().play(FacsimileSounds.Cue.LURCH, 0.6f);
            }
        }
    }

    // --- fry ---------------------------------------------------------------------------------------------------

    /** A fry takes up what its leader hunts, and bites harder in the dark. */
    static void tickFry(Facsimile f) {
        if (f.tickCount % 10 != 0) return;
        Facsimile leader = leader(f);
        if (leader != null && f.getTarget() == null && leader.getTarget() != null && leader.getTarget().isAlive()) f.setTarget(leader.getTarget());
        AttributeInstance attack = f.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack == null) return;
        boolean dark = f.level().getBrightness(LightLayer.BLOCK, f.blockPosition()) < DARK;
        boolean has = attack.getModifier(DARK_BITE_ID) != null;
        if (dark && !has) attack.addTransientModifier(new AttributeModifier(DARK_BITE_ID, "relicforge fry dark bite", DARK_BITE, AttributeModifier.Operation.MULTIPLY_TOTAL));
        else if (!dark && has) attack.removeModifier(DARK_BITE_ID);
    }

    @Nullable
    static Facsimile leader(Facsimile f) {
        UUID id = f.school();
        if (id == null || id.equals(f.getUUID()) || !(f.level() instanceof ServerLevel sl)) return null;
        Entity e = sl.getEntity(id);
        return e instanceof Facsimile l && l.isAlive() && l.distanceToSqr(f) < 48 * 48 ? l : null;
    }

    /** Fry swim as one: each keeps to its own place round the leader. */
    static final class SchoolGoal extends Goal {
        private final Facsimile f;
        private int repath;

        SchoolGoal(Facsimile f) {
            this.f = f;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (f.seaForm() != SeaForm.FRY || f.getTarget() != null || !f.isInWater()) return false;
            Facsimile l = leader(f);
            return l != null && f.distanceToSqr(spot(l)) > 2.5;
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public void tick() {
            if (--repath > 0) return;
            repath = 8;
            Facsimile l = leader(f);
            if (l == null) return;
            Vec3 at = spot(l);
            f.getNavigation().moveTo(at.x, at.y, at.z, 1.25);
        }

        /** Its place in the school: a little behind and beside the leader, its own, from its id. */
        private Vec3 spot(Facsimile l) {
            int h = f.getUUID().hashCode();
            double a = (h & 255) / 255.0 * Math.PI * 2, r = 1.2 + ((h >> 8) & 7) * 0.25;
            Vec3 back = Vec3.directionFromRotation(0, l.getYRot()).scale(-1.5);
            return l.position().add(back).add(Math.cos(a) * r, (((h >> 12) & 7) - 3.5) * 0.3, Math.sin(a) * r);
        }
    }

    // --- anglers -----------------------------------------------------------------------------------------------

    /** An angler waits at the edge of its light: it drifts in to {@link #LURK_FAR}, holds, and turns to watch you come. */
    static final class LurkGoal extends Goal {
        private final Facsimile f;

        LurkGoal(Facsimile f) {
            this.f = f;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (f.seaForm() != SeaForm.ANGLER || !f.isInWater()) return false;
            LivingEntity t = f.getTarget();
            if (t == null || !t.isAlive()) return false;
            if (f.getLastHurtByMob() != null && f.tickCount - f.getLastHurtByMobTimestamp() < PROVOKED) return false;
            return f.distanceToSqr(t) > LUNGE * LUNGE;
        }

        @Override
        public void tick() {
            LivingEntity t = f.getTarget();
            if (t == null) return;
            f.getLookControl().setLookAt(t, 20f, 20f);
            if (f.distanceToSqr(t) > LURK_FAR * LURK_FAR) {
                if (f.getNavigation().isDone() || f.tickCount % 20 == 0) f.getNavigation().moveTo(t, 0.45);
            } else {
                // Holding still in the water, nose on you, only its lure moving.
                f.getNavigation().stop();
                f.setDeltaMovement(f.getDeltaMovement().scale(0.7));
                float yaw = (float) (Mth.atan2(t.getZ() - f.getZ(), t.getX() - f.getX()) * Mth.RAD_TO_DEG) - 90f;
                f.setYRot(Mth.approachDegrees(f.getYRot(), yaw, 4f));
                f.yBodyRot = f.getYRot();
            }
        }

        @Override
        public void stop() {
            // You came close: it comes for you, all at once.
            LivingEntity t = f.getTarget();
            if (t != null && t.isAlive() && f.isInWater() && f.distanceToSqr(t) <= LUNGE * LUNGE) {
                Vec3 to = t.getEyePosition().subtract(f.position()).normalize();
                f.setDeltaMovement(f.getDeltaMovement().add(to.scale(0.9)));
                f.hasImpulse = true;
                f.sounds().play(FacsimileSounds.Cue.LURCH);
            }
        }
    }

    // --- crawlers ----------------------------------------------------------------------------------------------

    /** Whether it's touching something solid: a wall, a chain, the hull of a lifeboat. */
    static boolean touching(Facsimile f) {
        return !f.level().noCollision(f, f.getBoundingBox().inflate(0.12));
    }

    /** A crawler with nothing to hunt finds a wall or a chain nearby and goes to hang on it a while. */
    static final class PerchGoal extends Goal {
        private final Facsimile f;
        @Nullable
        private BlockPos perch;
        private int give;

        PerchGoal(Facsimile f) {
            this.f = f;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (f.seaForm() != SeaForm.CRAWLER || f.getTarget() != null || !f.isInWater() || f.perched() > 0) return false;
            if (f.getRandom().nextInt(touching(f) ? 120 : 20) != 0) return false;
            perch = findPerch(f, 10);
            return perch != null;
        }

        @Override
        public void start() {
            give = 200;
            f.getNavigation().moveTo(perch.getX() + 0.5, perch.getY() + 0.2, perch.getZ() + 0.5, 1.0);
        }

        @Override
        public boolean canContinueToUse() {
            return perch != null && f.getTarget() == null && --give > 0 && f.distanceToSqr(Vec3.atCenterOf(perch)) > 1.6;
        }

        @Override
        public void tick() {
            if (f.getNavigation().isDone() && perch != null) f.getNavigation().moveTo(perch.getX() + 0.5, perch.getY() + 0.2, perch.getZ() + 0.5, 1.0);
        }

        @Override
        public void stop() {
            if (perch != null && f.getTarget() == null && f.distanceToSqr(Vec3.atCenterOf(perch)) <= 2.5) f.perch(300 + f.getRandom().nextInt(500));
            perch = null;
        }
    }

    /** A water block beside something solid (a side or an underside: what a crab hangs on), within {@code r}; null if none. */
    @Nullable
    static BlockPos findPerch(Facsimile f, int r) {
        BlockPos at = f.blockPosition();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int attempt = 0; attempt < 24; attempt++) {
            p.set(at.getX() + f.getRandom().nextInt(2 * r + 1) - r, at.getY() + f.getRandom().nextInt(r + 1) - r / 2,
                    at.getZ() + f.getRandom().nextInt(2 * r + 1) - r);
            if (!f.level().isLoaded(p) || !f.level().getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)) continue;
            for (Direction d : Direction.values()) {
                if (d == Direction.UP) continue;
                BlockPos n = p.relative(d);
                if (!f.level().getBlockState(n).getCollisionShape(f.level(), n).isEmpty()) return p.immutable();
            }
        }
        return null;
    }

    // --- every tick --------------------------------------------------------------------------------------------

    /** Server, every tick after its AI. */
    static void tick(Facsimile f) {
        switch (f.seaForm()) {
            case BELL -> sting(f);
            case FRY -> tickFry(f);
            default -> {}
        }
    }
}
