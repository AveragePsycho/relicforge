package com.jams.relicforge.entity;

import com.jams.relicforge.alchemy.AlchemyService;
import com.jams.relicforge.alchemy.BrewNbt;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/** A thrown splash flask (rf108): flies like a splash potion and bursts where it lands. */
public class ThrownFlask extends ThrowableItemProjectile {
    public ThrownFlask(EntityType<? extends ThrownFlask> type, Level level) {
        super(type, level);
    }

    public ThrownFlask(Level level, LivingEntity thrower) {
        super(ModEntities.THROWN_FLASK.get(), thrower, level);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.FLASK.get();
    }

    @Override
    protected float getGravity() {
        return 0.05f;
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel level)) return;
        // rf312: it bursts audibly (splash() itself is silent).
        net.minecraft.world.phys.Vec3 at = result.getLocation();
        MobVoice.playAt(level, at.x, at.y, at.z, BlightVoices.FLASK_BURST, net.minecraft.sounds.SoundSource.NEUTRAL, 1f, 1f);
        BrewNbt.fromStack(getItem()).ifPresent(b -> AlchemyService.splash(level, result.getLocation(), b,
                getOwner() instanceof LivingEntity l ? l : null, b.freshness(BrewNbt.daysOld(getItem(), level.getGameTime()))));
        discard();
    }
}
