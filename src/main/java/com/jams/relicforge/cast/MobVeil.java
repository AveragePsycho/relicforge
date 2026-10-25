package com.jams.relicforge.cast;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The veil (rf557, audit P11 A; Jams Q7 A): a relic never turns a mob invisible. Most mobs draw nothing of themselves
 * under vanilla Invisibility (a Facsimile has no armour to show), so a hurt bearer casting its invisibility relic became an
 * unseen 40 HP biter. A mob gets the veil instead: Resistance I and a smoky shimmer round its body while it lasts, so the
 * relic still means something and the mob can still be seen and fought. Players keep real invisibility.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MobVeil {
    private MobVeil() {}

    /** Veiled mobs and the game time the veil lifts. */
    private static final Map<LivingEntity, Long> VEILED = new WeakHashMap<>();

    /** Whether a relic giving this effect to this entity should give the veil instead. */
    public static boolean replaces(LivingEntity r, MobEffect effect) {
        return effect == MobEffects.INVISIBILITY && !(r instanceof Player);
    }

    /** Veils a mob for this long (never shortening a longer veil). */
    public static void give(LivingEntity mob, int ticks, LivingEntity source) {
        if (ticks <= 0 || !(mob.level() instanceof ServerLevel level)) return;
        mob.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, ticks, 0, false, false), source);
        long until = level.getGameTime() + ticks;
        Long had = VEILED.put(mob, until);
        if (had != null && had > until) VEILED.put(mob, had);
        if (had == null) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(),
                    10, mob.getBbWidth() * 0.4, mob.getBbHeight() * 0.3, mob.getBbWidth() * 0.4, 0.02);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.35f, 0.6f);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || VEILED.isEmpty()) return;
        long now = level.getGameTime();
        if (now % 3 != 0) return;
        for (Iterator<Map.Entry<LivingEntity, Long>> it = VEILED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<LivingEntity, Long> e = it.next();
            LivingEntity m = e.getKey();
            if (m == null || m.isRemoved() || !m.isAlive() || e.getValue() < now) {
                it.remove();
                continue;
            }
            if (m.level() != level) continue;
            // a shimmer that clings to the body: smoke drawn in, never hiding it
            level.sendParticles(ParticleTypes.SMOKE, m.getX(), m.getY() + m.getBbHeight() * 0.5, m.getZ(),
                    3, m.getBbWidth() * 0.45, m.getBbHeight() * 0.4, m.getBbWidth() * 0.45, 0.0);
            if (now % 9 == 0) level.sendParticles(ParticleTypes.REVERSE_PORTAL, m.getX(), m.getY() + m.getBbHeight() * 0.6, m.getZ(),
                    2, m.getBbWidth() * 0.3, m.getBbHeight() * 0.3, m.getBbWidth() * 0.3, 0.01);
        }
    }
}
