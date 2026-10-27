package com.jams.relicforge.sundry;

import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A thrown packet (design v2.1): the tied brick of blocks flies like a snowball and, where it lands, bursts into its relic's
 * shape (a wall, a dome, a bridge, a trap), the relic going off from there facing the way it flew.
 */
public class ThrownSundry extends ThrowableItemProjectile {
    public ThrownSundry(EntityType<? extends ThrownSundry> type, Level level) {
        super(type, level);
    }

    public ThrownSundry(Level level, LivingEntity thrower, ItemStack packet) {
        super(ModEntities.THROWN_SUNDRY.get(), thrower, level);
        setItem(packet);
    }

    @Override
    protected Item getDefaultItem() {
        return com.jams.relicforge.registry.ModItems.SUNDRIES.get(com.jams.relicforge.core.sundry.Chassis.PACKET).get();
    }

    @Override
    protected float getGravity() {
        return 0.05f;
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel level)) return;
        Vec3 at = result.getLocation();
        // Landing on a block's face: the shape stands on it (or against it), not inside it.
        if (result instanceof BlockHitResult b) at = Vec3.atBottomCenterOf(b.getBlockPos().relative(b.getDirection()));
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, getItem()), at.x, at.y + 0.3, at.z, 16, 0.25, 0.2, 0.25, 0.1);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GRAVEL_BREAK, SoundSource.PLAYERS, 1f, 0.7f);
        SundryGenome g = SundryNbt.fromStack(getItem()).orElse(null);
        if (g != null && getOwner() instanceof ServerPlayer p && p.isAlive() && p.level() == level) {
            Vec3 look = getDeltaMovement().lengthSqr() > 1e-6 ? getDeltaMovement() : p.getLookAngle();
            if (!PocketWorks.burst(p, g, at, look)) SundryCaster.fireFrom(p, g.relic(), at, look);
        }
        discard();
    }
}
