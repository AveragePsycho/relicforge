package com.jams.relicforge.entity;

import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.facsimile.FacsimileKit.Move;
import com.jams.relicforge.core.facsimile.FacsimileKit.Phase;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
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
    private static final DustParticleOptions CORD = new DustParticleOptions(new Vector3f(0.45f, 0.08f, 0.1f), 0.7f);

    private final Facsimile f;
    private final Map<Move, Integer> cooldowns = new EnumMap<>(Move.class);
    /** Cut by a blade: ticks of bleeding left. */
    private final Map<LivingEntity, Integer> bleeding = new HashMap<>();
    /** Where it took hold (a grab, a thrash, a tether), to drag its victim off from (2026-11-03). */
    @Nullable
    private Vec3 dragFrom;

    /** Held in its grasp, and how much it's been hurt since it took hold. */
    @Nullable
    private LivingEntity pinned;
    private float hurtSinceGrab;
    /** The held player mashed free (core.struggle), or (a Bloomed's hold) a friend of theirs struck it. */
    private boolean struggledFree;
    static final String GRASP = "grasp";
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
        hurtSinceGrab += amount;
    }

    /**
     * Struck by {@code by} while it holds someone: the held player's own blows count toward their struggle; and a
     * Bloomed lets go at once when anyone else lands a blow (outbreak E6: a teammate frees you).
     */
    void onHurtBy(@Nullable Entity by) {
        if (pinned == null || by == null) return;
        if (by == pinned && pinned instanceof ServerPlayer sp) {
            com.jams.relicforge.struggle.Struggles.add(sp, GRASP, com.jams.relicforge.core.struggle.StruggleRules.OWN_HIT);
        } else if (f instanceof BloomedFacsimile && by instanceof Player) {
            struggledFree = true;
        }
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

    /**
     * rf298: whether {@code f}'s area moves (a blade's arc, a slam or landing, a roar, its spit) leave {@code e} alone.
     * A wild one spares the wild (thralls are fair game); a thrall spares its owner, their side (other thralls, pets,
     * summons, whatever serves them), its rider, and every player but the one it has been set on, and that one only
     * where its owner could hurt them themselves (so PvP-off and team rules hold for a thrall's mob damage too).
     */
    static boolean spares(Facsimile f, Entity e) {
        if (e == f || f.hasPassenger(e) || e.hasPassenger(f)) return true;
        UUID owner = f.thrallOwner();
        if (owner == null) return e instanceof Facsimile o && !o.isThrall();
        if (owner.equals(e.getUUID()) || f.isAlliedTo(e)) return true;
        if (e instanceof OwnableEntity pet && owner.equals(pet.getOwnerUUID())) return true;
        if (owner.equals(com.jams.relicforge.effect.Summons.ownerOf(e))) return true;
        Player by = f.level().getPlayerByUUID(owner);
        if (by != null && e instanceof LivingEntity l && com.jams.relicforge.support.Allies.of(by, l) && !(e instanceof Player)) return true;
        if (e instanceof Player p) return p != f.getTarget() || by == null || !com.jams.relicforge.support.Allies.pvp(by, p);
        return false;
    }

    /** rf298: stunned or frightened, it lets go of whatever move it was in, and starts none. */
    private boolean shaken() {
        return f.hasEffect(ModEffects.STUNNED.get()) || f.hasEffect(ModEffects.FEARED.get());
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
            if (pinned instanceof ServerPlayer sp) com.jams.relicforge.struggle.Struggles.end(sp, GRASP);
            struggledFree = false;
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
        /** A swoop has landed its blow. */
        private boolean struck;
        /** Ticks until it next weighs its moves (counted, not taken from tickCount: goals aren't asked every tick). */
        private int think;
        /**
         * rf298: extra wind-up ticks against a player, for their ping (latency/50, at most 3): the tell is seen that much
         * later on their screen, and its range checked against where the server last heard they were.
         */
        private int lag;

        MoveGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            if (--think > 0 || f.holding() || f.stilled() || shaken()) return false;
            think = 4;
            BodyStats s = f.stats();
            if (s == null || s.moves().isEmpty()) return false;
            LivingEntity t = f.getTarget();
            if (t == null || !t.isAlive()) return false;
            RelicBearer b = RelicBearer.get(f).orElse(null);
            if (b != null && b.busy()) return false; // busy with a relic
            FacsimileKit.Fight fight = new FacsimileKit.Fight((f.distanceTo(t) - t.getBbWidth() / 2) / f.rangeScale(), f.getSensing().hasLineOfSight(t),
                    f.isMinion() || births >= MAX_BIRTHS ? FacsimileKit.MAX_MINIONS : broodAlive(), grasped(t), f.isInWater() && t.isInWater(),
                    f.isInWater());
            Optional<Move> pick = FacsimileKit.choose(s.moves(), fight, cooldowns, f.getRandom().nextDouble());
            pending = pick.orElse(null);
            return pending != null;
        }

        @Override
        public void start() {
            move = pending;
            used = move;
            com.jams.relicforge.rite.MimicryService.witnessFacsimile(f, move.id); // rf443: a Mimicry relic can copy it
            pending = null;
            victim = f.getTarget();
            lag = victim instanceof ServerPlayer sp ? Math.min(3, Math.max(0, sp.latency) / 50) : 0;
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
                case SWOOP -> f.sounds().play(FacsimileSounds.Cue.SWOOP_TELL);
                case DROWN -> f.sounds().play(FacsimileSounds.Cue.DROWN_TELL);
                case DEVOUR -> f.sounds().play(FacsimileSounds.Cue.DEVOUR_TELL);
                case TETHER -> f.sounds().play(FacsimileSounds.Cue.TETHER_TELL);
                case RAM -> f.sounds().play(FacsimileSounds.Cue.RAM_TELL);
                case THRASH -> f.sounds().play(FacsimileSounds.Cue.THRASH_TELL);
            }
        }

        private void enter(Phase p) {
            phase = p;
            ticks = 0;
            f.setMove(move, p);
        }

        @Override
        public boolean canContinueToUse() {
            if (move == null || f.holding() || f.stilled() || shaken()) return false;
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
                    if (ticks >= move.windup + lag) {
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
                            e -> e.isAlive() && !spares(f, e) && f.hasLineOfSight(e))) {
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
                case RAM -> {
                    // Off it goes, straight at you, as fast as it can drive itself.
                    if (victim == null || !f.isInWater() || !f.getSensing().hasLineOfSight(victim)) return false;
                    struck = false;
                    f.sounds().play(FacsimileSounds.Cue.RAM);
                    return true;
                }
                case GRAB, THROW, DROWN, THRASH -> {
                    if (victim == null || d > move.maxRange + 0.4 || !f.getSensing().hasLineOfSight(victim) || grasped(victim)) {
                        return false;
                    }
                    if (move == Move.DROWN && !(f.isInWater() && victim.isInWater())) return false;
                    if (move == Move.THRASH) {
                        victim.hurt(f.damageSources().mobAttack(f), damage * 0.8f);
                        f.sounds().play(FacsimileSounds.Cue.THRASH_BITE);
                    }
                    pinned = victim;
                    dragFrom = f.position();
                    GRASPED.put(victim, f.level().getGameTime() + move.active + 5);
                    hurtSinceGrab = 0;
                    struggledFree = false;
                    if (victim instanceof ServerPlayer sp)
                        com.jams.relicforge.struggle.Struggles.start(sp, GRASP, com.jams.relicforge.core.struggle.StruggleRules.GRASP,
                                () -> struggledFree = true);
                    f.swing(InteractionHand.MAIN_HAND);
                    f.sounds().play(FacsimileSounds.Cue.GRAB_HOLD);
                    return true;
                }
                case SWOOP -> {
                    // Up on its wings, high over you; the dive comes once it's climbed (see during).
                    if (victim == null || !f.getSensing().hasLineOfSight(victim)) return false;
                    Vec3 to = flat(victim.position().subtract(f.position()));
                    double rise = Math.max(0, victim.getY() - f.getY());
                    // Already high over you (where it circles): a quick lift, a fold of the wings, and down.
                    boolean high = f.getY() - victim.getY() >= 3;
                    f.setDeltaMovement(to.x * 0.25, high ? 0.25 : Math.min(1.25, 0.85 + rise * 0.08), to.z * 0.25);
                    f.hasImpulse = true;
                    f.getNavigation().stop();
                    f.sounds().play(FacsimileSounds.Cue.WINGBEAT);
                    f.sounds().play(FacsimileSounds.Cue.SWOOP);
                    if (f.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.POOF, f.getX(), f.getY() + 0.2, f.getZ(), 14, f.getBbWidth() * 0.5, 0.1, f.getBbWidth() * 0.5, 0.05);
                    }
                    airborne = 0;
                    struck = false;
                    return true;
                }
                case DEVOUR -> {
                    // The ribs snap shut on you: it tears out a mouthful and feeds on it.
                    if (victim == null || d > move.maxRange + 0.6 || !f.getSensing().hasLineOfSight(victim)) return false;
                    f.swing(InteractionHand.MAIN_HAND);
                    float bite = damage * 1.5f;
                    if (victim.hurt(f.damageSources().mobAttack(f), bite)) {
                        f.heal(bite * 0.5f);
                        victim.addEffect(new MobEffectInstance(MobEffects.HUNGER, 200, 1), f);
                        Vec3 in = f.position().subtract(victim.position()).normalize();
                        victim.setDeltaMovement(in.x * 0.4, 0.1, in.z * 0.4);
                        victim.hurtMarked = true;
                        if (f.level() instanceof ServerLevel sl) {
                            sl.sendParticles(BLOOD, victim.getX(), victim.getY(0.6), victim.getZ(), 20, 0.3, 0.3, 0.3, 0);
                            sl.sendParticles(ParticleTypes.HEART, f.getX(), f.getY(0.7), f.getZ(), 2, 0.3, 0.2, 0.3, 0);
                        }
                    }
                    f.sounds().play(FacsimileSounds.Cue.DEVOUR_BITE);
                    return true;
                }
                case TETHER -> {
                    // The hooked hand flies out on its cord and catches.
                    if (victim == null || d > Move.TETHER.maxRange + 1 || !f.getSensing().hasLineOfSight(victim)) return false;
                    hurtSinceGrab = 0;
                    victim.hurt(f.damageSources().mobAttack(f), damage * 0.5f);
                    victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1, false, false), f);
                    dragFrom = f.position();
                    f.sounds().play(FacsimileSounds.Cue.TETHER_HOOK);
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
                case SWOOP -> {
                    // Climbing until it tops out, then the dive: straight at you, wings swept back.
                    if (!f.onGround()) airborne++;
                    LivingEntity v = victim;
                    if (v == null || !v.isAlive() || ticks >= move.active - 1 || (ticks > 4 && (f.onGround() || f.isInWater()))) return false;
                    Vec3 vel = f.getDeltaMovement();
                    if (ticks > 3 && (vel.y < 0.08 || ticks > 10)) {
                        Vec3 to = v.position().add(0, v.getBbHeight() * 0.5, 0).subtract(f.position().add(0, f.getBbHeight() * 0.5, 0));
                        double len = to.length();
                        if (len > 1e-3) {
                            Vec3 dive = to.scale(1.15 / len);
                            f.setDeltaMovement(vel.scale(0.4).add(dive.scale(0.6)));
                            f.hasImpulse = true;
                        }
                    }
                    if (!struck && f.getBoundingBox().inflate(0.5).intersects(v.getBoundingBox())) {
                        struck = true;
                        float damage = (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.3f;
                        if (v.hurt(f.damageSources().mobAttack(f), damage)) {
                            Vec3 push = flat(v.position().subtract(f.position()));
                            v.setDeltaMovement(push.x * 0.7, -0.4, push.z * 0.7);
                            v.hurtMarked = true;
                            v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1), f);
                        }
                        f.sounds().play(FacsimileSounds.Cue.SWOOP_HIT);
                        // Off you again, back up and away.
                        f.setDeltaMovement(f.getDeltaMovement().scale(-0.3).add(0, 0.5, 0));
                        return false;
                    }
                    return true;
                }
                case TETHER -> {
                    // Reeling you in, hand over hand, until you're at its feet, it loses sight of you, or you cut free.
                    LivingEntity v = victim;
                    if (v == null || !v.isAlive() || !f.getSensing().hasLineOfSight(v)) return false;
                    double gap = f.distanceTo(v) - (f.getBbWidth() + v.getBbWidth()) / 2;
                    if (gap < 1.0 || hurtSinceGrab >= Math.min(24, Math.max(4, f.getMaxHealth() * 0.12))) {
                        return false;
                    }
                    dragAway(v);
                    Vec3 in = f.position().add(0, f.getBbHeight() * 0.4, 0).subtract(v.position()).normalize();
                    v.setDeltaMovement(in.x * 0.5, Math.max(v.getDeltaMovement().y, 0.08 + in.y * 0.25), in.z * 0.5);
                    v.hurtMarked = true;
                    v.fallDistance = 0;
                    if (ticks % 6 == 1) f.sounds().play(FacsimileSounds.Cue.TETHER_REEL);
                    if (ticks % 2 == 0 && f.level() instanceof ServerLevel sl) {
                        // The cord, strung between you.
                        Vec3 a = f.position().add(0, f.getBbHeight() * 0.45, 0), b = v.position().add(0, v.getBbHeight() * 0.5, 0);
                        int n = (int) Math.min(24, a.distanceTo(b) * 2);
                        for (int i = 1; i < n; i++) {
                            Vec3 p = a.lerp(b, i / (double) n);
                            sl.sendParticles(CORD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
                        }
                    }
                    return true;
                }
                case RAM -> {
                    LivingEntity v = victim;
                    if (v == null || !v.isAlive() || ticks > 3 && !f.isInWater()) return false;
                    Vec3 to = v.position().add(0, v.getBbHeight() * 0.5, 0).subtract(f.position().add(0, f.getBbHeight() * 0.5, 0));
                    double len = to.length();
                    if (len > 1e-3) {
                        // Steers a little, but mostly it's committed: a hard push along where it's pointed.
                        Vec3 ahead = f.getDeltaMovement().length() > 0.05 ? f.getDeltaMovement().normalize() : to.scale(1 / len);
                        Vec3 dir = ahead.scale(0.75).add(to.scale(0.25 / len)).normalize();
                        f.setDeltaMovement(f.getDeltaMovement().scale(0.6).add(dir.scale(0.5)));
                        f.hasImpulse = true;
                    }
                    if (ticks % 3 == 0 && f.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.BUBBLE, f.getX(), f.getY(0.5), f.getZ(), 6, f.getBbWidth() * 0.3, f.getBbHeight() * 0.3,
                                f.getBbWidth() * 0.3, 0.05);
                    }
                    if (!struck && f.getBoundingBox().inflate(0.4).intersects(v.getBoundingBox())) {
                        struck = true;
                        float damage = (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.4f;
                        if (v.hurt(f.damageSources().mobAttack(f), damage)) {
                            Vec3 push = f.getDeltaMovement().normalize();
                            double k = 1.1 + 0.25 * Math.max(0, f.rangeScale() - 1);
                            v.setDeltaMovement(push.x * k, 0.35 + push.y * 0.5, push.z * k);
                            v.hurtMarked = true;
                        }
                        f.sounds().play(FacsimileSounds.Cue.RAM_HIT);
                        f.setDeltaMovement(f.getDeltaMovement().scale(-0.25));
                        return false;
                    }
                    return true;
                }
                case GRAB, THROW, DROWN, THRASH -> {
                    LivingEntity v = pinned;
                    if (v == null || !v.isAlive()) return false;
                    double breakFree = Math.min(24, Math.max(4, f.getMaxHealth() * 0.12));
                    if (hurtSinceGrab >= breakFree || struggledFree || f.distanceTo(v) > 4.5 * f.rangeScale()
                            || (move == Move.DROWN && !(f.isInWater() && v.isInWater()))) {
                        f.sounds().play(FacsimileSounds.Cue.GRAB_LET_GO);
                        return false;
                    }
                    // 2026-11-03 (threat package, idea 3): it doesn't hold you where your friends can reach it: it backs off with you.
                    if (move == Move.GRAB || move == Move.THRASH) dragAway(v);
                    if (move == Move.THRASH) {
                        // Clamped on, it shakes you: flung one way, then the other, a bite with every shake.
                        Vec3 side = flat(f.getLookAngle());
                        double way = (ticks / 5) % 2 == 0 ? 1 : -1;
                        Vec3 mouth = f.position().add(side.scale(f.getBbWidth() / 2 + v.getBbWidth() / 2 + 0.2))
                                .add(-side.z * way * 0.9, Math.max(0, f.getBbHeight() * 0.4 - v.getBbHeight() * 0.3), side.x * way * 0.9);
                        Vec3 pull = mouth.subtract(v.position()).scale(0.5);
                        v.setDeltaMovement(pull.x, pull.y, pull.z);
                        v.hurtMarked = true;
                        if (ticks % 5 == 0) {
                            v.hurt(f.damageSources().mobAttack(f), (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.3f);
                            f.sounds().play(FacsimileSounds.Cue.THRASH_SHAKE, 0.8f);
                            if (f.level() instanceof ServerLevel sl) {
                                sl.sendParticles(BLOOD, v.getX(), v.getY(0.6), v.getZ(), 8, 0.25, 0.25, 0.25, 0);
                                if (f.isInWater()) sl.sendParticles(ParticleTypes.BUBBLE, v.getX(), v.getY(0.5), v.getZ(), 6, 0.3, 0.3, 0.3, 0.05);
                            }
                        }
                        return true;
                    }
                    if (move == Move.DROWN) {
                        // Down, and down: it swims for the bottom with you, and your breath goes fast.
                        Vec3 fv = f.getDeltaMovement();
                        f.setDeltaMovement(fv.x * 0.5, -0.09, fv.z * 0.5);
                        v.setAirSupply(Math.max(-20, v.getAirSupply() - 4));
                        if (ticks % 12 == 0) f.sounds().play(FacsimileSounds.Cue.DROWN_HOLD, 0.7f);
                        if (ticks % 3 == 0 && f.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.BUBBLE, v.getX(), v.getEyeY(), v.getZ(), 4, 0.2, 0.2, 0.2, 0.05);
                        }
                    }
                    // Held up in front of it, in its hands, squeezed.
                    Vec3 hold = f.position().add(flat(f.getLookAngle()).scale(0.7 + f.getBbWidth() / 2 + v.getBbWidth() / 2))
                            .add(0, Math.max(0, f.getBbHeight() * 0.35 - v.getBbHeight() * 0.3), 0);
                    Vec3 pull = hold.subtract(v.position()).scale(0.35);
                    v.setDeltaMovement(pull.x, Math.min(v.getDeltaMovement().y, pull.y + 0.05), pull.z);
                    v.hurtMarked = true;
                    if (ticks % 5 == 1) v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 4, false, false), f);
                    if (move == Move.THROW && ticks >= move.active - 1) {
                        // Held long enough: hurled.
                        MutantMoves.hurl(f, v, (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.8f);
                        f.sounds().play(FacsimileSounds.Cue.THROW);
                        return false;
                    }
                    if (ticks % 20 == 10) {
                        // Now and then it doesn't squeeze: it steps back through the wall, and takes you with it.
                        if (move == Move.GRAB && v instanceof net.minecraft.server.level.ServerPlayer sp
                                && com.jams.relicforge.backrooms.Backrooms.tryDrag(sp, f)) {
                            f.sounds().play(FacsimileSounds.Cue.GRAB_LET_GO);
                            return false;
                        }
                        v.hurt(f.damageSources().mobAttack(f), (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE) * (move == Move.DROWN ? 0.25f : 0.35f));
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

    /** Furthest it drags a victim from where it took hold, blocks; and how fast, blocks a tick. */
    static final double DRAG_MAX = 12, DRAG_SPEED = 0.12;

    /**
     * Holding {@code v}, it backs away with them: away from the victim's friends (the other players near by), or failing
     * that the way it came, into the dark. Never further than {@link #DRAG_MAX} from where it took hold, never over a
     * drop of more than three, into lava or fire, or through a wall.
     */
    private void dragAway(LivingEntity v) {
        if (dragFrom == null || f.isInWater() || !f.onGround() || f.position().distanceToSqr(dragFrom) > DRAG_MAX * DRAG_MAX) return;
        Vec3 friends = Vec3.ZERO;
        int n = 0;
        for (net.minecraft.world.entity.player.Player p : f.level().players()) {
            if (p == v || p.isSpectator() || p.distanceToSqr(f) > 20 * 20) continue;
            friends = friends.add(p.position());
            n++;
        }
        Vec3 away = n > 0 ? flat(f.position().subtract(friends.scale(1.0 / n))) : flat(f.getLookAngle()).scale(-1);
        Vec3 step = away.scale(DRAG_SPEED);
        net.minecraft.core.BlockPos ahead = net.minecraft.core.BlockPos.containing(f.position().add(away.scale(f.getBbWidth() * 0.5 + 0.6)));
        net.minecraft.world.level.Level level = f.level();
        if (!level.getBlockState(ahead).getCollisionShape(level, ahead).isEmpty()
                && !level.getBlockState(ahead.above()).getCollisionShape(level, ahead.above()).isEmpty()) return;   // a wall
        int drop = 0;
        net.minecraft.core.BlockPos.MutableBlockPos q = ahead.mutable();
        while (drop < 4 && level.getBlockState(q.move(0, -1, 0)).getCollisionShape(level, q).isEmpty()) drop++;
        if (drop >= 4) return;
        for (net.minecraft.core.BlockPos c : new net.minecraft.core.BlockPos[]{ahead, ahead.below()}) {
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(c);
            if (st.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) || st.is(net.minecraft.tags.BlockTags.FIRE)) return;
        }
        Vec3 dv = f.getDeltaMovement();
        f.setDeltaMovement(step.x, dv.y, step.z);
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        double l = h.length();
        return l < 1e-6 ? new Vec3(0, 0, 1) : h.scale(1 / l);
    }
}
