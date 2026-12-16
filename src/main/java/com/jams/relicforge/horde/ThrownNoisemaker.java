package com.jams.relicforge.horde;

import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A thrown noisemaker (N7): where it lands it makes a noise the Bloom goes to see; a brick stays there to pick up. */
public class ThrownNoisemaker extends ThrowableItemProjectile {
    public ThrownNoisemaker(EntityType<? extends ThrownNoisemaker> type, Level level) {
        super(type, level);
    }

    public ThrownNoisemaker(Level level, LivingEntity thrower) {
        super(ModEntities.THROWN_NOISEMAKER.get(), thrower, level);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.EMPTY_BOTTLE.get();
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel level)) return;
        Vec3 at = result.getLocation();
        if (getItem().getItem() instanceof NoisemakerItem n) {
            if (n.breaks) {
                level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, 1f, 0.9f + random.nextFloat() * 0.2f);
                level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, getItem()), at.x, at.y, at.z, 10, 0.1, 0.1, 0.1, 0.08);
            } else {
                level.playSound(null, at.x, at.y, at.z, SoundEvents.STONE_FALL, SoundSource.NEUTRAL, 1.2f, 0.7f + random.nextFloat() * 0.2f);
                Vec3 back = at.subtract(getDeltaMovement().normalize().scale(0.3));
                ItemEntity drop = new ItemEntity(level, back.x, back.y, back.z, getItem().copyWithCount(1));
                drop.setDeltaMovement(Vec3.ZERO);
                level.addFreshEntity(drop);
            }
            HordeService.noise(level, at.x, at.y, at.z, n.radius, n.strength);
        }
        discard();
    }
}
