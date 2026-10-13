package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Defences;
import com.jams.relicforge.core.blight.works.Defence;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A sentry (rf214; part 4 step 4; Jams's answer 42A): a small hovering construct the Apex prints at its galleries'
 * ports, a lit core in two rings, nothing alive inside. It circles its gallery; once the Hive has noticed someone it
 * goes after them, chiming as its inner ring turns toward them, harries them with small zaps and marks them for the
 * turrets (which then lead their shots). Weak: kill it, or keep out of its sight. Its thinking is Defences'.
 */
public class BlightSentry extends FlyingMob implements Enemy {
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightSentry.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> WATCHING = SynchedEntityData.defineId(BlightSentry.class, EntityDataSerializers.INT);

    /** Its Hive, its port, the Hive's strain when it was printed, and when it last had someone to watch. */
    public long hive;
    public BlockPos home = BlockPos.ZERO;
    public int strain;
    public long idleSince;
    public int zapAt;
    /** Where it is heading now (set by Defences). */
    public Vec3 want;
    /** Client: how far its inner ring has turned toward what it watches (0 to 1). */
    public float look, lookO;
    private final MobVoice voice = new MobVoice(this, SoundSource.HOSTILE, () -> MobVoice.idVoice(this));

    public BlightSentry(EntityType<? extends BlightSentry> type, Level level) {
        super(type, level);
        xpReward = 3;
        setNoGravity(true);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 8)
                .add(Attributes.FLYING_SPEED, 0.6)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(COLOUR, 0x46F0C8);
        entityData.define(WATCHING, -1);
    }

    /** Sets it up as its Hive's, printed at {@code port}. */
    public void setup(long hive, BlockPos port, int colour, int strain) {
        this.hive = hive;
        this.home = port.immutable();
        this.strain = strain;
        entityData.set(COLOUR, colour);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(Defence.sentryHealth(strain));
        setHealth(getMaxHealth());
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    /** The entity it is watching (-1: none). */
    public int watching() {
        return entityData.get(WATCHING);
    }

    public void watch(LivingEntity e) {
        entityData.set(WATCHING, e == null ? -1 : e.getId());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) voice.tick();
        if (level().isClientSide) {
            lookO = look;
            look += ((watching() >= 0 ? 1 : 0) - look) * 0.15f;
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        Defences.sentryThink(this);
        if (want == null) return;
        // It flies straight for where it wants to be, easing in as it nears.
        Vec3 d = want.subtract(position());
        double len = d.length();
        Vec3 aim = len < 1e-3 ? Vec3.ZERO : d.scale(Math.min(0.32, len * 0.12) / len);
        setDeltaMovement(getDeltaMovement().lerp(aim, 0.2));
        LivingEntity t = getTarget();
        Vec3 face = t != null ? t.position().subtract(position()) : getDeltaMovement();
        if (face.horizontalDistanceSqr() > 1e-4) {
            setYRot((float) (Math.atan2(face.z, face.x) * 180 / Math.PI) - 90);
            yBodyRot = getYRot();
            yHeadRot = getYRot();
        }
    }

    @Override
    public boolean causeFallDamage(float distance, float mult, DamageSource source) {
        return false;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return true;
    }

    // rf312: layered (BlightVoices), with lines of its own in the subtitles.
    @Override
    public void playAmbientSound() {
        voice.play(BlightVoices.SENTRY_AMBIENT, getSoundVolume());
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        voice.play(BlightVoices.SENTRY_HURT, getSoundVolume());
    }

    @Override
    public void die(DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (!wasDead && !level().isClientSide) voice.play(BlightVoices.SENTRY_DEATH, getSoundVolume());
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return null;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 120;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putLong("Hive", hive);
        tag.putLong("Home", home.asLong());
        tag.putInt("Strain", strain);
        tag.putInt("Colour", colour());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hive = tag.getLong("Hive");
        home = BlockPos.of(tag.getLong("Home"));
        strain = tag.getInt("Strain");
        entityData.set(COLOUR, tag.contains("Colour") ? tag.getInt("Colour") : 0x46F0C8);
    }
}
