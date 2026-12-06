package com.jams.relicforge.entity;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.blight.Tenders;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A construct (rf211; part 4 step 3; project file blight/blight-works-design.md section 8, Jams's answer 47A): six or
 * more Lancets folded together round an intruder into one Warden-sized body. It is as strong as what went into it, and
 * broken it comes apart into Tenders again (half of them, Lancets, still after whoever broke it).
 */
public class BlightConstruct extends Monster {
    private static final EntityDataAccessor<Byte> PARTS = SynchedEntityData.defineId(BlightConstruct.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> ARMS = SynchedEntityData.defineId(BlightConstruct.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightConstruct.class, EntityDataSerializers.INT);

    /** Its Hive. */
    public long hive;
    private final MobVoice voice = new MobVoice(this, SoundSource.HOSTILE, () -> MobVoice.idVoice(this) * 0.95);

    /** How far it has walked (blocks, along its facing) and how fully it's striding (0-1, eased): its legs' cycle. */
    private double strode, strodeO, pace, paceO;

    /** Its legs' cycle at {@code partial}, in radians: a whole turn per construct cycle walked. */
    public double walkPhase(float partial) {
        return (strodeO + (strode - strodeO) * partial) * 2 * Math.PI / com.jams.relicforge.core.blight.works.Tender.CONSTRUCT_CYCLE;
    }

    public double stride(float partial) {
        return paceO + (pace - paceO) * partial;
    }

    public BlightConstruct(EntityType<? extends BlightConstruct> type, Level level) {
        super(type, level);
        xpReward = 10;
        setPersistenceRequired();
        setMaxUpStep(1.1f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 48)
                .add(Attributes.MOVEMENT_SPEED, 0.27)
                .add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.ATTACK_KNOCKBACK, 1)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PARTS, (byte) 6);
        entityData.define(ARMS, (byte) 6);
        entityData.define(COLOUR, 0x46F0C8);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    /** Sets it up as {@code parts} Tenders of a Hive folded together. */
    public void setup(int parts, int arms, int colour, long hive, int strain) {
        entityData.set(PARTS, (byte) Math.min(48, parts));
        entityData.set(ARMS, (byte) Math.max(3, Math.min(7, arms)));
        entityData.set(COLOUR, colour);
        this.hive = hive;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(8 * parts);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(4 + parts * 0.5 + strain / 20.0);
        setHealth(getMaxHealth());
    }

    public int parts() {
        return entityData.get(PARTS);
    }

    public int arms() {
        return entityData.get(ARMS);
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    @Override
    public void tick() {
        super.tick();
        // rf328: its stride runs on the ground it covers (backing up runs it back), so its feet keep pace.
        double a = Math.toRadians(yBodyRot), dx = getX() - xo, dz = getZ() - zo;
        double moved = Math.hypot(dx, dz) > 2 ? 0 : dx * -Math.sin(a) + dz * Math.cos(a);
        strodeO = strode;
        paceO = pace;
        strode += moved;
        pace += (Math.min(1, Math.abs(moved) / 0.04) - pace) * 0.3;
        if (Math.abs(strode) > 1e4) {
            double k = Math.rint(strode / com.jams.relicforge.core.blight.works.Tender.CONSTRUCT_CYCLE) * com.jams.relicforge.core.blight.works.Tender.CONSTRUCT_CYCLE;
            strode -= k;
            strodeO -= k;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        voice.tick();
        // rf312: a Hive that died while this stood unloaded never came for it; it comes apart on its own.
        if (hive != 0 && tickCount % 100 == 37 && isAlive() && orphaned(sl)) {
            SceneFx.play(sl, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(getX(), getY() + getBbHeight() / 2, getZ()), 0.75f, 8); // was SMOKE
            MobVoice.playAt(sl, getX(), getY(), getZ(), BlightVoices.CONSTRUCT_DEATH, SoundSource.HOSTILE, 0.8f, 1f);
            discard();
        }
    }

    /** Whether its Hive is gone (looked for here and, for one in a Hold, on the overworld). */
    private boolean orphaned(ServerLevel sl) {
        if (Hives.of(sl).byId(hive) != null) return false;
        ServerLevel home = sl.getServer().overworld();
        return home == sl || Hives.of(home).byId(hive) == null;
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel sl && !isRemoved()) {
            Tenders.shatter(sl, this, source.getEntity() instanceof LivingEntity l ? l : getTarget());
        }
        boolean wasDead = dead;
        super.die(source);
        if (!wasDead && !level().isClientSide()) voice.play(BlightVoices.CONSTRUCT_DEATH, getSoundVolume());
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float mult, DamageSource source) {
        return false;
    }

    // rf312: its voice is layered (BlightVoices), so vanilla's single-sound hooks stay quiet.
    @Override
    public void playAmbientSound() {
        voice.play(BlightVoices.CONSTRUCT_AMBIENT, getSoundVolume());
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        voice.play(BlightVoices.CONSTRUCT_HURT, getSoundVolume());
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        voice.play(BlightVoices.CONSTRUCT_STEP, 1f);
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
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("Parts", entityData.get(PARTS));
        tag.putByte("Arms", entityData.get(ARMS));
        tag.putInt("Colour", colour());
        tag.putLong("Hive", hive);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(PARTS, tag.contains("Parts") ? tag.getByte("Parts") : 6);
        entityData.set(ARMS, tag.contains("Arms") ? tag.getByte("Arms") : 6);
        entityData.set(COLOUR, tag.getInt("Colour"));
        hive = tag.getLong("Hive");
    }
}
