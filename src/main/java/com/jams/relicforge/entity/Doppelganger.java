package com.jams.relicforge.entity;

import com.jams.relicforge.bearer.RelicBearer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A Doppelganger (rf126, core.rite.DoppelgangerRite, rank.Doppelgangers): a double of a player, wearing their skin
 * (client.DoppelgangerRenderer) and copies of their armour and weapons. It fights what fights its owner (or what
 * its owner fights, or the nearest monster), stays near them, and casts the relics it was lent through the
 * ordinary bearer goal (at the rite's power, {@link #castPower}). It drops nothing and fades when its time is up
 * or its owner is gone. rf225: it can also be a decoy, a double with no fight in it that only draws the hunt.
 */
public class Doppelganger extends PathfinderMob {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(Doppelganger.class,
            EntityDataSerializers.OPTIONAL_UUID);
    /** rf225: an illusion (effect.Illusions decoy): it only stands there to be hunted, and Truesight sees through it. */
    private static final EntityDataAccessor<Boolean> DECOY = SynchedEntityData.defineId(Doppelganger.class,
            EntityDataSerializers.BOOLEAN);
    /** A blade spirit (release.ReleaseService, release.SpiritTrials): its light, drawn over the owner's shape (0: none). */
    private static final EntityDataAccessor<Integer> SPIRIT = SynchedEntityData.defineId(Doppelganger.class,
            EntityDataSerializers.INT);

    private int left = 400;
    private static final int OWNER_GRACE = 200;
    private double castPower = 0.5;
    /** rf127: the body a possessor left behind (rank.Possession): lying still, no AI, its hurts are theirs. */
    private boolean husk;
    /** Blows a decoy takes before it breaks. */
    private int hits;
    /** Ticks its owner has been nowhere to be found (rf249): after a restart they log in some ticks after it loads. */
    private int ownerless;
    /** A spirit that fights its owner (a duel for a release stage) rather than beside them. */
    private boolean foe;
    /**
     * Strange side OP3, HEAD_COUNT: one more of the Crew than there should be (strange.FloorRules), wearing someone's
     * skin and name; it keeps near and only shows what it is when hurt or alone with somebody.
     */
    private boolean impostor, revealed;

    public Doppelganger(EntityType<? extends Doppelganger> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        for (net.minecraft.world.entity.EquipmentSlot s : net.minecraft.world.entity.EquipmentSlot.values()) setDropChance(s, 0);
    }

    // rf312: a double sounds like the player it doubles (their hurt, death and falls, subtitles and all).
    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) {
        return net.minecraft.sounds.SoundEvents.PLAYER_HURT;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return net.minecraft.sounds.SoundEvents.PLAYER_DEATH;
    }

    @Override
    public LivingEntity.Fallsounds getFallSounds() {
        return new LivingEntity.Fallsounds(net.minecraft.sounds.SoundEvents.PLAYER_SMALL_FALL, net.minecraft.sounds.SoundEvents.PLAYER_BIG_FALL);
    }

    @Override
    public float getVoicePitch() {
        return 0.95f + random.nextFloat() * 0.1f;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.ATTACK_DAMAGE, 2).add(Attributes.FOLLOW_RANGE, 24).add(Attributes.ARMOR, 0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OWNER, Optional.empty());
        entityData.define(DECOY, false);
        entityData.define(SPIRIT, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.25, true));
        goalSelector.addGoal(3, new KeepNearGoal());
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
        targetSelector.addGoal(0, new DefendGoal());
    }

    public void bind(LivingEntity owner, int ticks, double power) {
        entityData.set(OWNER, Optional.of(owner.getUUID()));
        left = ticks;
        castPower = power;
    }

    /** It becomes the body its owner left lying here while they possess something (rf127, rank.Possession). */
    public void makeHusk() {
        husk = true;
        setNoAi(true);
        setPose(net.minecraft.world.entity.Pose.SLEEPING);
        refreshDimensions();
    }

    /**
     * It becomes a decoy (rf225, effect.Illusions): it fights nothing and follows no one, only looks about and watches
     * what hunts it, and {@code hits} blows break it.
     */
    public void makeDecoy(int hits) {
        this.hits = Math.max(1, hits);
        entityData.set(DECOY, true);
        goalSelector.removeAllGoals(g -> true);
        targetSelector.removeAllGoals(g -> true);
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.LookAtPlayerGoal(this, Mob.class, 10, 0.6f));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    /**
     * It becomes a blade spirit in {@code rgb}'s light: beside its owner (Union) or, as a {@code foe}, against them in
     * the duel that teaches a stage. A foe has its own fight (the arena's other side) and no owner to keep near.
     */
    public void makeSpirit(int rgb, boolean foe) {
        entityData.set(SPIRIT, rgb == 0 ? 1 : rgb);
        this.foe = foe;
        if (!foe) return;
        goalSelector.removeAllGoals(g -> true);
        targetSelector.removeAllGoals(g -> true);
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.3, true));
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
    }

    /** Strange side HEAD_COUNT: it becomes the extra one, in {@code copy}'s skin and name. */
    public void makeImpostor(Player copy) {
        entityData.set(OWNER, Optional.of(copy.getUUID()));
        impostor = true;
        foe = true;
        setCustomName(copy.getName());
        setCustomNameVisible(true);
        goalSelector.removeAllGoals(g -> true);
        targetSelector.removeAllGoals(g -> true);
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(3, new MingleGoal());
        goalSelector.addGoal(4, new net.minecraft.world.entity.ai.goal.LookAtPlayerGoal(this, Player.class, 12, 0.8f));
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
    }

    /** It stops pretending: a wrong voice, and it goes for whoever is nearest. */
    public void reveal() {
        if (!impostor || revealed) return;
        revealed = true;
        playSound(net.minecraft.sounds.SoundEvents.WARDEN_NEARBY_CLOSER, 1.4f, 1.4f);
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.35, true));
        targetSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal<>(this, Player.class, false));
    }

    public boolean impostor() {
        return impostor;
    }

    public boolean revealed() {
        return revealed;
    }

    /** Its spirit light, or 0 for an ordinary double. */
    public int spirit() {
        return entityData.get(SPIRIT);
    }

    public boolean foe() {
        return foe;
    }

    public boolean decoy() {
        return entityData.get(DECOY);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (impostor && !level().isClientSide() && source.getEntity() instanceof Player) reveal();
        if (!decoy() || level().isClientSide()) return super.hurt(source, amount);
        if (isInvulnerableTo(source)) return false;
        // Only a blow or a shot finds it out; it doesn't burn, drown or fall.
        if (source.getEntity() == null && source.getDirectEntity() == null) return false;
        if (--hits <= 0) com.jams.relicforge.effect.Illusions.shatter(this);
        else com.jams.relicforge.effect.Illusions.flicker(this);
        return true;
    }

    public boolean husk() {
        return husk;
    }

    @Override
    public net.minecraft.world.entity.EntityDimensions getDimensions(net.minecraft.world.entity.Pose pose) {
        // Lying down, but still as big a target as a body on the ground is (vanilla sleeping is a 0.2 speck).
        return pose == net.minecraft.world.entity.Pose.SLEEPING ? net.minecraft.world.entity.EntityDimensions.scalable(1.4f, 0.45f)
                : super.getDimensions(pose);
    }

    public Optional<UUID> ownerId() {
        return entityData.get(OWNER);
    }

    @Nullable
    public LivingEntity owner() {
        UUID id = ownerId().orElse(null);
        if (id == null) return null;
        return level() instanceof ServerLevel sl && sl.getEntity(id) instanceof LivingEntity le ? le
                : level().getPlayerByUUID(id);
    }

    /** The power its lent relics cast at (see bearer.BearerService.power). */
    public double castPower() {
        return castPower;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) return;
        if (impostor) {
            // Only its floor keeps it: one it doesn't know of (a restart, the floor left behind) goes.
            if (!com.jams.relicforge.strange.FloorRules.knows(this)) discard();
            return;
        }
        if (foe) {
            // A duelling spirit (or a Transcendence Trial's Reflection) answers only to its trial: once that's over (or lost to a restart) it goes back in.
            if (--left <= 0 || !com.jams.relicforge.release.SpiritTrials.known(getUUID()) && !com.jams.relicforge.rune.Reflections.known(getUUID())
                    && !com.jams.relicforge.leaf.LeafHunter.known(getUUID())) {
                com.jams.relicforge.rank.Doppelgangers.fade(this);
            }
            return;
        }
        LivingEntity o = owner();
        // An owner who isn't on the server at all may just not have logged back in yet after a restart; one who is
        // on but elsewhere (another dimension) has left it behind.
        boolean away = o == null && ownerId().map(id -> getServer() != null && getServer().getPlayerList().getPlayer(id) == null).orElse(false);
        ownerless = away ? ownerless + 1 : 0;
        if (--left <= 0 || (o == null ? !away || ownerless > OWNER_GRACE : !o.isAlive() || o.level() != level())) {
            if (decoy()) com.jams.relicforge.effect.Illusions.shatter(this);
            else com.jams.relicforge.rank.Doppelgangers.fade(this);
        }
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        if (foe) return false;
        if (ownerId().isPresent() && other.getUUID().equals(ownerId().get())) return true;
        if (other instanceof Doppelganger d && d.ownerId().equals(ownerId())) return true;
        return super.isAlliedTo(other);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return !isAlliedTo(target) && super.canAttack(target);
    }

    @Override
    public void die(DamageSource source) {
        // Its relics are lent: none of them drop.
        RelicBearer.get(this).ifPresent(RelicBearer::clear);
        super.die(source);
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Left", left);
        tag.putDouble("CastPower", castPower);
        if (husk) tag.putBoolean("Husk", true);
        if (decoy()) tag.putInt("DecoyHits", hits);
        if (spirit() != 0) {
            tag.putInt("SpiritRgb", spirit());
            tag.putBoolean("SpiritFoe", foe);
        }
        ownerId().ifPresent(id -> tag.putUUID("Owner", id));
        if (impostor) tag.putBoolean("Impostor", true);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        left = tag.getInt("Left");
        castPower = tag.contains("CastPower") ? tag.getDouble("CastPower") : 0.5;
        if (tag.getBoolean("Husk")) makeHusk();
        if (tag.contains("DecoyHits")) makeDecoy(tag.getInt("DecoyHits"));
        if (tag.contains("SpiritRgb")) makeSpirit(tag.getInt("SpiritRgb"), tag.getBoolean("SpiritFoe"));
        if (tag.hasUUID("Owner")) entityData.set(OWNER, Optional.of(tag.getUUID("Owner")));
        impostor = tag.getBoolean("Impostor");
    }

    /** HEAD_COUNT: it keeps a few steps off the nearest of them, as a Crew-mate would, never quite with them. */
    private final class MingleGoal extends Goal {
        MingleGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return !revealed;
        }

        @Override
        public void tick() {
            if (tickCount % 10 != 0) return;
            Player near = level().getNearestPlayer(Doppelganger.this, 48);
            if (near == null) return;
            double d = distanceTo(near);
            if (d > 9) getNavigation().moveTo(near, 1.0);
            else if (d < 4) {
                Vec3 away = position().subtract(near.position()).normalize().scale(4);
                getNavigation().moveTo(getX() + away.x, getY(), getZ() + away.z, 0.9);
            } else getNavigation().stop();
        }
    }

    /** Stays within a few blocks of its owner when it has nothing to fight. */
    private final class KeepNearGoal extends Goal {
        KeepNearGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            LivingEntity o = owner();
            return o != null && getTarget() == null && distanceToSqr(o) > 16;
        }

        @Override
        public void tick() {
            LivingEntity o = owner();
            if (o == null) return;
            if (distanceToSqr(o) > 400) teleportTo(o.getX(), o.getY(), o.getZ());
            // A new path every 10 ticks, or when the last ran out (audit 2026-10-25, P3).
            else if (getNavigation().isDone() || tickCount % 10 == 0) getNavigation().moveTo(o, 1.2);
        }
    }

    /** Whatever hurt its owner, else whatever its owner hit, else the nearest monster near them. */
    private final class DefendGoal extends TargetGoal {
        private LivingEntity pick;

        DefendGoal() {
            super(Doppelganger.this, false);
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (tickCount % 5 != 0) return false;
            LivingEntity o = owner();
            if (o == null) return false;
            pick = null;
            if (o.getLastHurtByMob() != null && o.getLastHurtByMob().isAlive() && Doppelganger.this.canAttack(o.getLastHurtByMob())) pick = o.getLastHurtByMob();
            else if (o.getLastHurtMob() != null && o.getLastHurtMob().isAlive() && Doppelganger.this.canAttack(o.getLastHurtMob())) pick = o.getLastHurtMob();
            else {
                List<Mob> near = level().getEntitiesOfClass(Mob.class, o.getBoundingBox().inflate(14),
                        m -> m instanceof Enemy && m.isAlive() && Doppelganger.this.canAttack(m));
                double best = Double.MAX_VALUE;
                for (Mob m : near) {
                    double d = m.distanceToSqr(Doppelganger.this);
                    if (d < best) {
                        best = d;
                        pick = m;
                    }
                }
            }
            return pick != null && pick != getTarget();
        }

        @Override
        public void start() {
            setTarget(pick);
            super.start();
        }
    }
}
