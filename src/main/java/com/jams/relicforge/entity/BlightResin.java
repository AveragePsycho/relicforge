package com.jams.relicforge.entity;

import com.jams.relicforge.blight.HiveMind;
import com.jams.relicforge.core.blight.Behaviour;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;

/**
 * A glob of burning resin a blighted creature spits (its RESIN mutation): it arcs like a thrown thing, so you can step
 * out of its way, and where it lands it bursts, slowing and burning everything nearby that isn't the Blight. Drawn by
 * {@code client.blight.BlightResinRenderer}: a black faceted bead with the Hive's light in its seams.
 */
public class BlightResin extends ThrowableItemProjectile {
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightResin.class, EntityDataSerializers.INT);

    private float damage = 3;
    private int slow;

    public BlightResin(EntityType<? extends BlightResin> type, Level level) {
        super(type, level);
    }

    public BlightResin(Level level, LivingEntity owner, float damage, int slow, int colour) {
        super(ModEntities.BLIGHT_RESIN.get(), owner, level);
        this.damage = damage;
        this.slow = slow;
        entityData.set(COLOUR, colour);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(COLOUR, 0x40FFC8);
    }

    /** The Hive's colour, for its seams and splash. */
    public int colour() {
        return entityData.get(COLOUR);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.BLIGHT_ICHOR.get();
    }

    @Override
    protected float getGravity() {
        return 0.04f;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == 3) {
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.jams.relicforge.client.blight.BlightStrikes.splash(this));
        } else {
            super.handleEntityEvent(id);
        }
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && !(e instanceof LivingEntity l && HiveMind.kin(l));
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level().isClientSide()) return;
        Entity owner = getOwner();
        LivingEntity by = owner instanceof LivingEntity l ? l : null;
        AABB around = getBoundingBox().inflate(Behaviour.RESIN_SPLASH);
        for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class, around, v -> v.isAlive() && !HiveMind.kin(v))) {
            if (victim.distanceToSqr(this) > (Behaviour.RESIN_SPLASH + victim.getBbWidth()) * (Behaviour.RESIN_SPLASH + victim.getBbWidth())) continue;
            if (victim.hurt(damageSources().mobProjectile(this, by), damage) && com.jams.relicforge.blight.BlightBrewEffects.ward(victim) < 0) {
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Behaviour.RESIN_SLOW_TICKS, slow), owner);
                victim.setSecondsOnFire(Behaviour.RESIN_BURN_SECONDS);
            }
        }
        level().broadcastEntityEvent(this, (byte) 3);
        playSound(SoundEvents.HONEY_BLOCK_BREAK, 1f, 0.5f + random.nextFloat() * 0.1f);
        playSound(SoundEvents.FIRECHARGE_USE, 0.6f, 0.6f + random.nextFloat() * 0.15f);
        playSound(SoundEvents.SCULK_BLOCK_BREAK, 0.8f, 0.6f);
        discard();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            int c = colour();
            var dust = new net.minecraft.core.particles.DustParticleOptions(
                    new org.joml.Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 0.8f);
            level().addParticle(dust, xo, yo + 0.15, zo, 0, 0, 0);
            if (random.nextInt(3) == 0) level().addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, xo, yo + 0.15, zo, 0, 0.01, 0);
        } else if (tickCount > 100) {
            discard();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Damage", damage);
        tag.putInt("Slow", slow);
        tag.putInt("Colour", colour());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        damage = tag.getFloat("Damage");
        slow = tag.getInt("Slow");
        if (tag.contains("Colour")) entityData.set(COLOUR, tag.getInt("Colour"));
    }
}
