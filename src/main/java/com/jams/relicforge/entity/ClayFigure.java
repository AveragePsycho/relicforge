package com.jams.relicforge.entity;

import com.jams.relicforge.clay.ClayService;
import com.jams.relicforge.core.clay.ClayDesign;
import com.jams.relicforge.core.relic.RelicGenome;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * A clay figure (the Clay Art cornerstone, clay.ClayService): a sculpted sparrow, spider, snake, centipede, owl or
 * self-portrait that makes its own way to its mark and bursts there, or when its maker says, or when anything strikes it.
 * Never saved: a figure left behind crumbles. An owl carries its maker, who flies it by looking (the rider's client
 * moves it, as with a horse). How it moves on its own is {@link ClayService#tick}; this class is its body.
 */
public class ClayFigure extends PathfinderMob {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(ClayFigure.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Byte> DESIGN = SynchedEntityData.defineId(ClayFigure.class, EntityDataSerializers.BYTE);
    /** Its clay's colour (plain, or tinted by a shard's element), for the renderer. */
    private static final EntityDataAccessor<Integer> TINT = SynchedEntityData.defineId(ClayFigure.class, EntityDataSerializers.INT);
    /** Ticks it has been swelling to burst (0: not), for the renderer. */
    private static final EntityDataAccessor<Integer> SWELL = SynchedEntityData.defineId(ClayFigure.class, EntityDataSerializers.INT);

    /** Server only: what made it and what it bursts with. */
    public RelicGenome genome;
    public double blast;
    public double radius;
    public String element = "";
    public int life;
    @Nullable public UUID target;
    @Nullable public Vec3 mark;
    /** Set once a rider has been aboard (an owl flown and left glides on, then bursts). */
    public boolean ridden;
    /** Ticks until a chain blast sets it off (0: none pending). */
    public int fuse;
    /** How much bigger a chain made its blast. */
    public double chained = 1;
    public boolean burst;

    public ClayFigure(EntityType<? extends ClayFigure> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 4).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OWNER, Optional.empty());
        entityData.define(DESIGN, (byte) 0);
        entityData.define(TINT, 0xB8A48C);
        entityData.define(SWELL, 0);
    }

    public void setup(LivingEntity owner, RelicGenome genome, ClayDesign design, int tint) {
        entityData.set(OWNER, Optional.of(owner.getUUID()));
        entityData.set(DESIGN, (byte) design.ordinal());
        entityData.set(TINT, tint & 0xFFFFFF);
        this.genome = genome;
        this.life = design.life;
        setNoGravity(design.move == ClayDesign.Move.FLY || design.move == ClayDesign.Move.RIDE);
        refreshDimensions();
    }

    /** Dressed as {@code design} in {@code tint} for a panel's turning preview: no owner, never in a world. */
    public void previewAs(ClayDesign design, int tint) {
        entityData.set(DESIGN, (byte) design.ordinal());
        entityData.set(TINT, tint & 0xFFFFFF);
        refreshDimensions();
    }

    public ClayDesign design() {
        int i = entityData.get(DESIGN);
        ClayDesign[] all = ClayDesign.values();
        return all[Math.max(0, Math.min(all.length - 1, i))];
    }

    public int tint() {
        return entityData.get(TINT);
    }

    public int swell() {
        return entityData.get(SWELL);
    }

    public void setSwell(int ticks) {
        if (swell() != ticks) entityData.set(SWELL, ticks);
    }

    public Optional<UUID> ownerId() {
        return entityData.get(OWNER);
    }

    public boolean ownedBy(@Nullable Entity e) {
        return e != null && ownerId().map(e.getUUID()::equals).orElse(false);
    }

    @Nullable
    public Player owner() {
        UUID id = ownerId().orElse(null);
        return id == null ? null : level().getPlayerByUUID(id);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DESIGN.equals(key)) {
            refreshDimensions();
            ClayDesign d = design();
            setNoGravity(d.move == ClayDesign.Move.FLY || d.move == ClayDesign.Move.RIDE);
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return switch (design()) {
            case SPARROW -> EntityDimensions.scalable(0.5f, 0.4f);
            case SPIDER -> EntityDimensions.scalable(0.7f, 0.4f);
            case SNAKE -> EntityDimensions.scalable(0.5f, 0.3f);
            case CENTIPEDE -> EntityDimensions.scalable(0.8f, 0.4f);
            case OWL -> EntityDimensions.scalable(1.4f, 1.0f);
            case PORTRAIT -> EntityDimensions.scalable(0.6f, 1.8f);
        };
    }

    @Override
    protected void registerGoals() {}

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) ClayService.tick(this);
    }

    // --- riding (the owl) --------------------------------------------------------------------------------------

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        return design() == ClayDesign.OWL && getFirstPassenger() instanceof Player p && ownedBy(p) ? p : null;
    }

    @Override
    protected void tickRidden(Player rider, Vec3 input) {
        super.tickRidden(rider, input);
        setYRot(rider.getYRot());
        yRotO = getYRot();
        setXRot(rider.getXRot() * 0.5f);
        yBodyRot = getYRot();
        yHeadRot = getYRot();
    }

    @Override
    protected Vec3 getRiddenInput(Player rider, Vec3 input) {
        return new Vec3(0, 0, 1);
    }

    /** An owl flies where its rider looks (faster leaning forward, near hovering held back); flying figures glide; the rest walk. */
    @Override
    public void travel(Vec3 input) {
        ClayDesign d = design();
        if (getControllingPassenger() instanceof Player p) {
            Vec3 look = p.getLookAngle();
            double speed = p.zza > 0 ? 0.95 : p.zza < 0 ? 0.12 : 0.55;
            Vec3 want = look.scale(speed);
            setDeltaMovement(getDeltaMovement().lerp(want, 0.18));
            move(MoverType.SELF, getDeltaMovement());
            fallDistance = 0;
            return;
        }
        if (d.move == ClayDesign.Move.FLY || d.move == ClayDesign.Move.RIDE) {
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.98));
            return;
        }
        super.travel(input);
    }

    @Override
    public double getPassengersRidingOffset() {
        return getBbHeight() * 0.75;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return design() == ClayDesign.OWL && getPassengers().isEmpty() && ownedBy(passenger);
    }

    // --- a body of clay ----------------------------------------------------------------------------------------

    /** Anything that strikes it sets it off (its maker's blows too: that's one way to light it). */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide()) return false;
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            discard();
            return false;
        }
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) return false;
        if (source.getEntity() == getControllingPassenger()) return false;
        ClayService.struck(this);
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect) {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return design() == ClayDesign.PORTRAIT;
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        if (ownedBy(other)) return true;
        if (other instanceof ClayFigure f && f.ownerId().equals(ownerId())) return true;
        return super.isAlliedTo(other);
    }

    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        if (!level().isClientSide() && level() instanceof ServerLevel) ClayService.forget(this);
    }

    @Override
    public boolean onClimbable() {
        return design() == ClayDesign.SPIDER && horizontalCollision;
    }

    // rf557 (audit P11 H): it sounds like what it is made of, not a generic "Thing hurts"
    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) {
        return net.minecraft.sounds.SoundEvents.PACKED_MUD_HIT;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return net.minecraft.sounds.SoundEvents.MUD_BRICKS_BREAK;
    }
}
