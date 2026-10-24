package com.jams.relicforge.support;

import com.jams.relicforge.RelicForge;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Nothing a rider does hurts what they ride ({@link Allies#mount}): a relic's blast, burst or sweep from horseback
 * passes over the horse. Targeting already leaves the mount out of what a power picks; this catches the rest (block
 * blasts, lingering fields, spawned hazards, sweeps) wherever the damage is put down to the rider.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MountGuard {
    private MountGuard() {}

    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (event.getSource().getEntity() instanceof LivingEntity rider && Allies.mount(rider, victim)) event.setCanceled(true);
    }
}
