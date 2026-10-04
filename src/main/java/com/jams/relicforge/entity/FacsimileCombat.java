package com.jams.relicforge.entity;

import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.facsimile.FacsimileKit.Move;
import com.jams.relicforge.core.facsimile.FacsimileKit.Phase;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A Facsimile's fighting, beyond a plain blow: the moves its parts give it (core.facsimile.FacsimileKit),
 * run as a goal with a readable wind-up, the move, and a recovery; plus what those moves leave behind:
 * bleeding cuts, a held victim, and its brood. Server side.
 */
final class FacsimileCombat {
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55f, 0.03f, 0.03f), 1.0f);

    private final Facsimile f;
    private final Map<Move, Integer> cooldowns = new EnumMap<>(Move.class);
    /** Cut by a blade: ticks of bleeding left. */
    private final Map<LivingEntity, Integer> bleeding = new HashMap<>();
    /** Held in its grasp, and how much it's been hurt since it took hold. */
    @Nullable
    private LivingEntity pinned;
    private float hurtSinceGrab;
    private final List<UUID> brood = new ArrayList<>();
    /** How many it has birthed in all: a sac is spent after a while, whatever became of them. */
    private int births;
    static final int MAX_BIRTHS = 8;
    /**
     * Who is held, by any Facsimile, and until when they can't be grabbed again (game time): one
     * grasp at a time, and a moment's grace after it lets go, so a pack can't hold you forever.
     */
    private static final Map<LivingEntity, Long> GRASPED = new java.util.WeakHashMap<>();
    private static final long GRAB_GRACE = 80;

    FacsimileCombat(Facsimile f) {
        this.f = f;
    }

    Goal goal() {
        return new MoveGoal();
    }

    /** Once a tick, server side. */
    void tick() {
        cooldowns.replaceAll((m, t) -> Math.max(0, t - 1));
        tickBleeding();
    }

    void onHurt(float amount) {
        if (pinned != null) hurtSinceGrab += amount;
    }

    /** It died: its brood goes with it. */
    void onDeath() {
        release();
        if (!(f.level() instanceof ServerLevel sl)) return;
        for (UUID id : brood) {
            if (sl.getEntity(id) instanceof Facsimile m && m.isAlive()) m.kill();
        }
        brood.clear();
    }

    boolean holding(LivingEntity e) {
        return pinned == e;
    }

    /** Whether {@code e} is held by some Facsimile, or was let go too recently to be grabbed again. */
    private boolean grasped(LivingEntity e) {
        Long until = GRASPED.get(e);
        return until != null && until > f.level().getGameTime();
    }

    /** How many of its brood are still alive (forgetting the rest). */
    int broodAlive() {
        if (!(f.level() instanceof ServerLevel sl)) return brood.size();
        brood.removeIf(id -> !(sl.getEntity(id) instanceof Facsimile m) || !m.isAlive());
        return brood.size();
    }

    void save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (UUID id : brood) list.add(NbtUtils.createUUID(id));
        tag.put("Brood", list);
        tag.putInt("Births", births);
    }

    void load(CompoundTag tag) {
        brood.clear();
        for (Tag t : tag.getList("Brood", Tag.TAG_INT_ARRAY)) brood.add(NbtUtils.loadUUID(t));
        births = tag.getInt("Births");
    }

    // --- what moves leave behind --------------------------------------------------------------------

    private void bleed(LivingEntity e, int ticks) {
        bleeding.merge(e, ticks, Math::max);
    }

    private void tickBleeding() {
        Iterator<Map.Entry<LivingEntity, Integer>> it = bleeding.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<LivingEntity, Integer> e = it.next();
            LivingEntity v = e.getKey();
            int left = e.getValue() - 1;
            if (left <= 0 || !v.isAlive() || v.level() != f.level()) {
                it.remove();
                continue;
            }
            e.setValue(left);
            if (left % 20 == 0) v.hurt(f.damageSources().indirectMagic(f, f), 1.0f);
            if (left % 4 == 0 && f.level() instanceof ServerLevel sl) {
                sl.sendParticles(BLOOD, v.getX(), v.getY(0.5), v.getZ(), 2, v.getBbWidth() * 0.3, v.getBbHeight() * 0.25,
                        v.getBbWidth() * 0.3, 0);
            }
        }
    }

    private void release() {
        if (pinned != null) {
            // (Its slowness wears off by itself in a moment: never strip one the victim had anyway.)
            GRASPED.put(pinned, f.level().getGameTime() + GRAB_GRACE);
            pinned = null;
        }
    }

    // --- the moves ----------------------------------------------------------------------------------

    private final class MoveGoal extends Goal {
        @Nullable
        private Move move, pending, used;
        private Phase phase = Phase.NONE;
        private int ticks;
        @Nullable
        private LivingEntity victim;
        /** Ticks a leap has been off the ground. */
        private int airborne;
        /** Ticks until it next weighs its moves (counted, not taken from tickCount: goals aren't asked every tick). */
        private int think;

        MoveGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            if (--think > 0 || f.holding() || f.stilled()) return false;
            think = 4;
            BodyStats s = f.stats();
            if (s == null || s.moves().isEmpty()) return false;
            LivingEntity t = f.getTarget();
            if (t == null || !t.isAlive()) return false;
            RelicBearer b = RelicBearer.get(f).orElse(null);
            if (b != null && b.busy()) return false; // busy with a relic
            FacsimileKit.Fight fight = new FacsimileKit.Fight((f.distanceTo(t) - t.getBbWidth() / 2) / f.rangeScale(), f.getSensing().hasLineOfSight(t),
                    f.isMinion() || births >= MAX_BIRTHS ? FacsimileKit.MAX_MINIONS : broodAlive(), grasped(t));
            Optional<Move> pick = FacsimileKit.choose(s.moves(), fight, cooldowns, f.getRandom().nextDouble());
            pending = pick.orElse(null);
            return pending != null;
        }

        @Override
        public void start() {
            move = pending;
            used = move;
            pending = null;
            victim = f.getTarget();
            enter(Phase.WINDUP);
            f.getNavigation().stop();
            switch (move) {
                case BLADE -> f.sounds().play(FacsimileSounds.Cue.BLADE_TELL);
                case GRAB -> f.sounds().play(FacsimileSounds.Cue.GRAB_TELL);
                case LUNGE -> f.sounds().play(FacsimileSounds.Cue.LUNGE_TELL);
                case SPIT -> f.sounds().play(FacsimileSounds.Cue.SPIT_TELL);
                case BROOD -> f.sounds().play(FacsimileSounds.Cue.BROOD_BEAT);
                case SLAM -> f.sounds().play(FacsimileSounds.Cue.SLAM_TELL);
                case LEAP -> f.sounds().play(FacsimileSounds.Cue.LEAP_TELL);
                case THROW -> f.sounds().play(FacsimileSounds.Cue.GRAB_TELL);
                case ROAR -> f.sounds().play(FacsimileSounds.Cue.ROAR_TELL);
            }
        }

        private void enter(Phase p) {
            phase = p;
            ticks = 0;
            f.setMove(move, p);
        }

        @Override
        public boolean canContinueToUse() {
            if (move == null || f.holding() || f.stilled()) return false;
            return move == Move.BROOD || (victim != null && victim.isAlive());
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        /** A move once begun is seen through (a relic waits); only a quirk's freeze cuts it short. */
        @Override
        public boolean isInterruptable() {
            return false;
        }

        @Override
        public void tick() {
            if (move == null) return;
            if (victim != null) f.getLookControl().setLookAt(victim, 40f, 40f);
            f.getNavigation().stop();
            ticks++;
            switch (phase) {
                case WINDUP -> {
                    if (move == Move.BROOD && ticks % 10 == 0) f.sounds().play(FacsimileSounds.Cue.BROOD_BEAT, 0.8f + 0.4f * ticks / Math.max(1, move.windup));
                    if (ticks >= move.windup) {
                        enter(Phase.ACTIVE);
                        if (!begin()) enter(Phase.RECOVER);
                    }
                }
                case ACTIVE -> {
                    if (!during() || ticks >= move.active) {
                        release();
                        enter(Phase.RECOVER);
                    }
                }
                case RECOVER -> {
                    if (ticks >= move.recover) move = null; // canContinueToUse ends it
                }
                default -> {}
            }
        }

        @Override
        public void stop() {
            if (used != null) cooldowns.put(used, used.cooldown);
            used = null;
            release();
            move = null;
            phase = Phase.NONE;
            victim = null;
            f.setMove(null, Phase.NONE);
        }

        /** The move itself starts; false if it can't (the victim got away), straight into recovery. */
        private boolean begin() {
            Vec3 at = victim == null ? f.position().add(f.getLookAngle()) : victim.position();
            double rs = f.rangeScale();
            double d = victim == null ? 0 : (f.distanceTo(victim) - victim.getBbWidth() / 2) / rs;
            float damage = (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE);
            switch (move) {
                case BLADE -> {
                    f.swing(InteractionHand.MAIN_HAND);
                    f.sounds().play(FacsimileSounds.Cue.BLADE_SWING);
                    Vec3 aim = flat(at.subtract(f.position()));
                    double reach = Move.BLADE.maxRange * rs + f.getBbWidth() / 2;
                    for (LivingEntity e : f.level().getEntitiesOfClass(LivingEntity.class,
                            f.getBoundingBox().inflate(reach, Math.max(0.5, f.getBbHeight() * 0.3), reach),
                            e -> e != f && e.isAlive() && !(e instanceof Facsimile) && f.hasLineOfSight(e))) {
                        Vec3 to = flat(e.position().subtract(f.position()));
                        double dist = e.position().subtract(f.position()).horizontalDistance() - e.getBbWidth() / 2;
                        if (dist > reach || (dist > 0.6 && to.dot(aim) < 0.34)) continue; // the arc in front
                        if (e.hurt(f.damageSources().mobAttack(f), damage * 1.25f)) bleed(e, 100);
                    }
                    if (f.level() instanceof ServerLevel sl) {
                        Vec3 p = f.position().add(aim.scale(1.6)).add(0, f.getBbHeight() * 0.55, 0);
                        sl.sendParticles(ParticleTypes.SWEEP_ATTACK, p.x, p.y, p.z, 1, 0, 0, 0, 0);
                    }
                    return true;
                }
                case GRAB, THROW -> {
                    if (victim == null || d > move.maxRange + 0.4 || !f.getSensing().hasLineOfSight(victim) || grasped(victim)) {
                        return false;
                    }
                    pinned = victim;
                    GRASPED.put(victim, f.level().getGameTime() + move.active + 5);
                    hurtSinceGrab = 0;
                    f.swing(InteractionHand.MAIN_HAND);
                    f.sounds().play(FacsimileSounds.Cue.GRAB_HOLD);
                    return true;
                }
                case SLAM -> {
                    // Down in front: a shockwave along the ground. Whatever's standing on it is thrown; jump it.
                    Vec3 aim = flat(at.subtract(f.position()));
                    Vec3 hit = f.position().add(aim.scale(f.getBbWidth() / 2 + 1.2 * rs));
                    MutantMoves.shockwave(f, hit, MutantMoves.SLAM_RADIUS * rs, damage * 1.4f, 0.6, true);
                    f.sounds().play(FacsimileSounds.Cue.SLAM);
                    return true;
                }
                case LEAP -> {
                    if (victim == null || !f.getSensing().hasLineOfSight(victim)) return false;
                    MutantMoves.leap(f, victim.position());
                    f.sounds().play(FacsimileSounds.Cue.LEAP);
                    airborne = 0;
                    return true;
                }
                case ROAR -> {
                    MutantMoves.roar(f, MutantMoves.ROAR_RADIUS * rs);
                    f.sounds().play(FacsimileSounds.Cue.ROAR);
                    return true;
                }
                case LUNGE -> {
                    f.sounds().play(FacsimileSounds.Cue.LUNGE_STRIKE);
                    return victim != null && d <= Move.LUNGE.maxRange + 1 && f.getSensing().hasLineOfSight(victim);
                }
                case SPIT -> {
                    if (victim == null) return false;
                    FacsimileSpit spit = new FacsimileSpit(f.level(), f, damage * 0.6f);
                    Vec3 from = f.getEyePosition().add(flat(at.subtract(f.position())).scale(0.4));
                    spit.setPos(from.x, from.y - 0.1, from.z);
                    double dx = victim.getX() - from.x, dz = victim.getZ() - from.z;
                    double dy = victim.getY(0.5) - from.y;
                    double flat = Math.sqrt(dx * dx + dz * dz);
                    spit.shoot(dx, dy + flat * 0.18, dz, 1.15f, 5f);
                    f.level().addFreshEntity(spit);
                    f.sounds().play(FacsimileSounds.Cue.SPIT);
                    return true;
                }
                case BROOD -> {
                    if (births >= MAX_BIRTHS) return false;
                    Facsimile child = f.birth();
                    if (child == null) return false;
                    births++;
                    brood.add(child.getUUID());
                    if (victim != null) child.setTarget(victim);
                    f.sounds().play(FacsimileSounds.Cue.BROOD_BIRTH);
                    if (f.level() instanceof ServerLevel sl) {
                        Vec3 p = child.position();
                        sl.sendParticles(ParticleTypes.ITEM_SLIME, p.x, p.y + 0.3, p.z, 16, 0.3, 0.3, 0.3, 0.05);
                        sl.sendParticles(BLOOD, p.x, p.y + 0.3, p.z, 12, 0.3, 0.3, 0.3, 0);
                    }
                    return true;
                }
            }
            return false;
        }

        /** Each tick of the move; false to end it early. */
        private boolean during() {
            switch (move) {
                case LEAP -> {
                    // In the air until it lands; then everything under it is crushed.
                    if (!f.onGround()) airborne++;
                    if (ticks > 3 && (f.onGround() || f.isInWater()) || ticks >= move.active - 1) {
                        float damage = (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE);
                        MutantMoves.shockwave(f, f.position(), MutantMoves.LAND_RADIUS * f.rangeScale(), damage * 1.6f, 0.9, false);
                        f.sounds().play(FacsimileSounds.Cue.SLAM);
                        return false;
                    }
                    return true;
                }
                case GRAB, THROW -> {
                    LivingEntity v = pinned;
                    if (v == null || !v.isAlive()) return false;
                    double breakFree = Math.min(24, Math.max(4, f.getMaxHealth() * 0.12));
                    if (hurtSinceGrab >= breakFree || f.distanceTo(v) > 4.5 * f.rangeScale()) {
                        f.sounds().play(FacsimileSounds.Cue.GRAB_LET_GO);
                        return false;
                    }
                    // Held up in front of it, in its hands, squeezed.
                    Vec3 hold = f.position().add(flat(f.getLookAngle()).scale(0.7 + f.getBbWidth() / 2 + v.getBbWidth() / 2))
                            .add(0, Math.max(0, f.getBbHeight() * 0.35 - v.getBbHeight() * 0.3), 0);
                    Vec3 pull = hold.subtract(v.position()).scale(0.35);
                    v.setDeltaMovement(pull.x, Math.min(v.getDeltaMovement().y, pull.y + 0.05), pull.z);
                    v.hurtMarked = true;
                    v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 4, false, false), f);
                    if (move == Move.THROW && ticks >= move.active - 1) {
                        // Held long enough: hurled.
                        MutantMoves.hurl(f, v, (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.8f);
                        f.sounds().play(FacsimileSounds.Cue.THROW);
                        return false;
                    }
                    if (ticks % 20 == 10) {
                        v.hurt(f.damageSources().mobAttack(f), (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.35f);
                        f.sounds().play(FacsimileSounds.Cue.GRAB_SQUEEZE);
                    }
                    return true;
                }
                case LUNGE -> {
                    // The mouth arrives a few ticks in: a bite, and it drags you back with it.
                    if (ticks == 3 && victim != null && victim.isAlive()
                            && (f.distanceTo(victim) - victim.getBbWidth() / 2) / f.rangeScale() <= Move.LUNGE.maxRange + 1
                            && f.getSensing().hasLineOfSight(victim)) {
                        float damage = (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.15f;
                        if (victim.hurt(f.damageSources().mobAttack(f), damage)) {
                            Vec3 in = f.position().subtract(victim.position()).normalize();
                            victim.setDeltaMovement(in.x * 0.9, 0.3, in.z * 0.9);
                            victim.hurtMarked = true;
                            f.sounds().play(FacsimileSounds.Cue.LUNGE_BITE);
                        }
                    }
                    return true;
                }
                default -> {
                    return true;
                }
            }
        }
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        double l = h.length();
        return l < 1e-6 ? new Vec3(0, 0, 1) : h.scale(1 / l);
    }
}
