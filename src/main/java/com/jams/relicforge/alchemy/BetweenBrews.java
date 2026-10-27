package com.jams.relicforge.alchemy;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.registry.AlchemyEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Nether/End step 8 (design 4b.2): the Between aspect, from dragon's breath. Under it, a blow from something (a creature,
 * a shot) now and then never lands: you slip out from under it a few blocks away, the way a chorus fruit throws you,
 * then rest a moment before it can happen again. Falls, fire, the void and the like aren't blows.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BetweenBrews {
    private BetweenBrews() {}

    /** How far a slip can throw you, and how many spots it tries. */
    static final double REACH = 6;
    static final int TRIES = 12;

    private static final Map<LivingEntity, Long> RESTING = new WeakHashMap<>();

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel sl) || event.getSource().getEntity() == null
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY) || event.getSource().is(DamageTypeTags.IS_FALL)) return;
        MobEffectInstance between = e.getEffect(AlchemyEffects.BETWEEN.get());
        if (between == null) return;
        long now = sl.getGameTime();
        Long until = RESTING.get(e);
        if (until != null && now < until) return;
        if (e.getRandom().nextDouble() >= Brewing.betweenChance(between.getAmplifier())) return;
        Vec3 from = e.position();
        for (int i = 0; i < TRIES; i++) {
            double x = e.getX() + (e.getRandom().nextDouble() - 0.5) * 2 * REACH;
            double y = e.getY() + e.getRandom().nextInt(5) - 2;
            double z = e.getZ() + (e.getRandom().nextDouble() - 0.5) * 2 * REACH;
            if (e.isPassenger()) e.stopRiding();
            if (!e.randomTeleport(x, y, z, true)) continue;
            RESTING.put(e, now + Brewing.BETWEEN_REST);
            event.setCanceled(true);
            sl.playSound(null, from.x, from.y, from.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1f, 1.3f);
            sl.sendParticles(ParticleTypes.REVERSE_PORTAL, from.x, from.y + 1, from.z, 24, 0.3, 0.6, 0.3, 0.05);
            sl.sendParticles(ParticleTypes.DRAGON_BREATH, e.getX(), e.getY() + 1, e.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
            return;
        }
    }
}
