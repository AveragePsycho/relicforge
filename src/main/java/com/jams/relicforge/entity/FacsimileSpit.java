package com.jams.relicforge.entity;

import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * A glob of acid from a Facsimile's spit gland: it arcs like a snowball and, on whoever it hits,
 * burns (poison) and blinds them for a moment. It passes harmlessly over other Facsimiles.
 */
public class FacsimileSpit extends ThrowableItemProjectile {
    private float damage = 3;

    public FacsimileSpit(EntityType<? extends FacsimileSpit> type, Level level) {
        super(type, level);
    }

    public FacsimileSpit(Level level, LivingEntity owner, float damage) {
        super(ModEntities.FACSIMILE_SPIT.get(), owner, level);
        this.damage = damage;
    }

    @Override
    protected Item getDefaultItem() {
        return Items.SLIME_BALL;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == 3) {
            ItemParticleOption glob = new ItemParticleOption(ParticleTypes.ITEM, getItem());
            for (int i = 0; i < 10; i++) {
                level().addParticle(glob, getX(), getY(), getZ(), (random.nextDouble() - 0.5) * 0.2, random.nextDouble() * 0.15,
                        (random.nextDouble() - 0.5) * 0.2);
            }
        } else {
            super.handleEntityEvent(id);
        }
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && !(e instanceof Facsimile);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level().isClientSide() || !(hit.getEntity() instanceof LivingEntity victim)) return;
        Entity owner = getOwner();
        if (victim.hurt(damageSources().mobProjectile(this, owner instanceof LivingEntity l ? l : null), damage)) {
            victim.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 0), owner);
            victim.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0), owner);
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!level().isClientSide()) {
            level().broadcastEntityEvent(this, (byte) 3);
            // A wet splat with a hiss of acid under it, never one sound you'd know.
            playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.8f, 0.5f + random.nextFloat() * 0.1f);
            playSound(SoundEvents.HONEY_BLOCK_BREAK, 0.7f, 0.5f + random.nextFloat() * 0.1f);
            playSound(SoundEvents.FIRE_EXTINGUISH, 0.35f, 0.6f + random.nextFloat() * 0.2f);
            discard();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Damage", damage);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Damage")) damage = tag.getFloat("Damage");
    }
}
