package com.jams.relicforge.entity;

import com.jams.relicforge.manifest.ManifestService;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * A Manifest spirit (core.rite.ManifestRite, manifest.ManifestService): a figure of its owner's will that floats at
 * their shoulder and fights with them. It has no body of its own to hurt: whatever hits it hurts its owner instead (a
 * share set by its Durability), and it is never saved, so a restart sends it back into its relic. It moves where the
 * service puts it each tick, through walls and all, with no gravity and no goals.
 */
public class ManifestSpirit extends PathfinderMob {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(ManifestSpirit.class,
            EntityDataSerializers.OPTIONAL_UUID);
    /** Its element's colour, for the renderer. */
    private static final EntityDataAccessor<Integer> TINT = SynchedEntityData.defineId(ManifestSpirit.class, EntityDataSerializers.INT);
    /** What it's doing ({@link #IDLE}...), for the renderer's pose. */
    private static final EntityDataAccessor<Byte> MODE = SynchedEntityData.defineId(ManifestSpirit.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> EVOLVED = SynchedEntityData.defineId(ManifestSpirit.class, EntityDataSerializers.BOOLEAN);

    public static final byte IDLE = 0, RUSH = 1, GUARD = 2, SENT = 3;

    /** The relic it came out of (server only). */
    private long relic;

    public ManifestSpirit(EntityType<? extends ManifestSpirit> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OWNER, Optional.empty());
        entityData.define(TINT, 0xFFFFFF);
        entityData.define(MODE, IDLE);
        entityData.define(EVOLVED, false);
    }

    public void bind(LivingEntity owner, long relic, int tint, boolean evolved) {
        entityData.set(OWNER, Optional.of(owner.getUUID()));
        entityData.set(TINT, tint & 0xFFFFFF);
        entityData.set(EVOLVED, evolved);
        this.relic = relic;
    }

    public Optional<UUID> ownerId() {
        return entityData.get(OWNER);
    }

    public boolean ownedBy(Entity e) {
        return e != null && ownerId().map(e.getUUID()::equals).orElse(false);
    }

    @Nullable
    public LivingEntity owner() {
        UUID id = ownerId().orElse(null);
        if (id == null) return null;
        return level() instanceof ServerLevel sl && sl.getEntity(id) instanceof LivingEntity le ? le : level().getPlayerByUUID(id);
    }

    public long relic() {
        return relic;
    }

    public int tint() {
        return entityData.get(TINT);
    }

    public byte mode() {
        return entityData.get(MODE);
    }

    public void setMode(byte mode) {
        if (mode() != mode) entityData.set(MODE, mode);
    }

    public boolean evolved() {
        return entityData.get(EVOLVED);
    }

    public void setEvolved(boolean evolved) {
        entityData.set(EVOLVED, evolved);
    }

    @Override
    protected void registerGoals() {}

    @Override
    public void tick() {
        noPhysics = true;
        super.tick();
        if (!level().isClientSide()) ManifestService.tick(this);
    }

    /** It goes where it's put: nothing pushes it, and it pushes nothing. */
    @Override
    public void travel(Vec3 input) {}

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity other) {}

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    /** Blows on it land on its owner (ManifestService.hurt); it is never hurt itself. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide()) return false;
        // /kill and the void end the spirit; they never reach its owner.
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            ManifestService.withdraw(this);
            return false;
        }
        if (source.getEntity() != null && ownedBy(source.getEntity())) return false;
        ManifestService.hurt(this, source, amount);
        return false;
    }

    @Override
    public void kill() {
        if (!level().isClientSide()) ManifestService.withdraw(this);
        else discard();
    }

    /** It has no body for poisons, potions or clouds to work on. */
    @Override
    public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect) {
        return false;
    }

    /** However it leaves the world (its chunk unloads, the server stops), its relic keeps what it learned. */
    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        if (!level().isClientSide()) ManifestService.forget(this);
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        if (ownedBy(other)) return true;
        if (other instanceof ManifestSpirit s && s.ownerId().equals(ownerId())) return true;
        return super.isAlliedTo(other);
    }

    /**
     * Only a spirit sent off on its own stands to be struck: at your shoulder or in a rush it is part of you, and your
     * own swings and shots pass through it.
     */
    @Override
    public boolean isPickable() {
        return !isRemoved() && mode() == SENT;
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
    public boolean isSensitiveToWater() {
        return false;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    // rf557 (audit P11 H): a spirit rings when struck, and makes no sound going (it goes back into its relic)
    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) {
        return net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return null;
    }
}
