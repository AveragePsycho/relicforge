package com.jams.relicforge.entity;

import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.particles.DustParticleOptions;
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
import org.joml.Vector3f;

/**
 * A glob of acid from a Facsimile's spit gland: it arcs like a snowball and, on whoever it hits,
 * burns (poison) and blinds them for a moment. It passes harmlessly over whoever its spitter spares
 * (rf295: {@link FacsimileCombat#spares}, so a thrall's spit never lands on its owner's side). Drawn as a glob
 * (client.facsimile.SpitRendering), dripping acid as it flies and bursting in a green spatter that hisses.
 */
public class FacsimileSpit extends ThrowableItemProjectile {
    private static final DustParticleOptions ACID = new DustParticleOptions(new Vector3f(0.55f, 0.85f, 0.12f), 1.0f);
    private static final DustParticleOptions ACID_DARK = new DustParticleOptions(new Vector3f(0.32f, 0.55f, 0.06f), 0.8f);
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
            // A splatter of acid, and the hiss of it eating whatever it landed on.
            for (int i = 0; i < 14; i++) {
                level().addParticle(i % 3 == 0 ? ACID_DARK : ACID, getX() + (random.nextDouble() - 0.5) * 0.3, getY() + random.nextDouble() * 0.2,
                        getZ() + (random.nextDouble() - 0.5) * 0.3, 0, 0, 0);
            }
            for (int i = 0; i < 4; i++) {
                level().addParticle(ParticleTypes.SMOKE, getX() + (random.nextDouble() - 0.5) * 0.3, getY() + 0.05,
                        getZ() + (random.nextDouble() - 0.5) * 0.3, 0, 0.03, 0);
            }
            level().addParticle(ParticleTypes.ITEM_SLIME, getX(), getY(), getZ(), 0, 0.1, 0);
        } else {
            super.handleEntityEvent(id);
        }
    }

    @Override
    public void tick() {
        super.tick();
        // It drips as it flies.
        if (level().isClientSide() && tickCount % 2 == 0) {
            level().addParticle(ACID_DARK, getX(), getY() + 0.1, getZ(), 0, 0, 0);
        }
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        if (!super.canHitEntity(e)) return false;
        if (getOwner() instanceof Facsimile f) return !FacsimileCombat.spares(f, e);
        return !(e instanceof Facsimile);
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
