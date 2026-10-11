package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.compose.MendRules;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Mend and undying in play (rf226, core.compose.MendRules).
 * <ul>
 *   <li>Mends are kept in memory, one per relic on each creature, and heal once a second from the second they
 *   start; a creature that unloads, dies or is gone takes its mends with it, as does the server stopping.</li>
 *   <li>Undying rides in the creature's persistent data ({@code RelicforgeUndying}: until, health), so it holds
 *   across a relog; it's read and spent on the death that would have been.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Mending {
    private Mending() {}

    // --- mend --------------------------------------------------------------------------------------

    private static final class Mend {
        final LivingEntity who;
        final double perSecond;
        final boolean interrupt;
        int left;
        long next;

        Mend(LivingEntity who, double perSecond, int pulses, boolean interrupt, long next) {
            this.who = who;
            this.perSecond = perSecond;
            this.left = pulses;
            this.interrupt = interrupt;
            this.next = next;
        }
    }

    /** Each creature's mends, by the seed of the relic that gave them. */
    private static final Map<UUID, Map<Long, Mend>> MENDS = new HashMap<>();

    /** {@code total} (book-scale health) heals back into {@code who} over {@code seconds}, a pulse a second. */
    public static void mend(CastContext ctx, LivingEntity who, double total, double seconds, boolean interrupt) {
        if (!who.isAlive() || total <= 0) return;
        int pulses = MendRules.pulses(seconds);
        long now = ctx.level().getGameTime();
        Map<Long, Mend> mine = MENDS.computeIfAbsent(who.getUUID(), k -> new HashMap<>());
        // The same relic again (a recast, or a channel or toggle renewing it every few ticks) keeps the pulse it
        // had going: pushing it a second on each time would mean a held mend never healed.
        Mend old = mine.get(ctx.genome().seed());
        long next = old != null ? Math.min(old.next, now + 20) : now + 20;
        mine.put(ctx.genome().seed(), new Mend(who, MendRules.perSecond(total, pulses), pulses, interrupt, next));
        if (!ctx.sustained() || ctx.caster().tickCount % 20 == 0) {
            Visuals.heal(ctx, who);
            RelicSounds.play(ctx.level(), who.getX(), who.getY(), who.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.3f);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || MENDS.isEmpty()) return;
        for (Iterator<Map<Long, Mend>> outer = MENDS.values().iterator(); outer.hasNext(); ) {
            Map<Long, Mend> mine = outer.next();
            for (Iterator<Mend> it = mine.values().iterator(); it.hasNext(); ) {
                Mend m = it.next();
                LivingEntity who = m.who;
                if (who.isRemoved() || !who.isAlive() || !(who.level() instanceof ServerLevel level)) {
                    it.remove();
                    continue;
                }
                if (level.getGameTime() < m.next) continue;
                m.next = level.getGameTime() + 20;
                if (who.getHealth() < who.getMaxHealth()) {
                    VariantHealth.heal(who, m.perSecond);
                    level.sendParticles(ParticleTypes.HAPPY_VILLAGER, who.getX(), who.getY() + who.getBbHeight() * 0.6, who.getZ(),
                            3, who.getBbWidth() * 0.4, who.getBbHeight() * 0.3, who.getBbWidth() * 0.4, 0);
                }
                if (--m.left <= 0) it.remove();
            }
            if (mine.isEmpty()) outer.remove();
        }
    }

    /** Being hurt breaks a mend that asks to be left in peace. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0) return;
        Map<Long, Mend> mine = MENDS.get(event.getEntity().getUUID());
        if (mine == null || !mine.values().removeIf(m -> m.interrupt)) return;
        LivingEntity e = event.getEntity();
        if (e.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SMOKE, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 6, 0.2, 0.3, 0.2, 0.01);
        }
        if (mine.isEmpty()) MENDS.remove(e.getUUID());
    }

    // --- undying -----------------------------------------------------------------------------------

    private static final String UNDYING = "RelicforgeUndying";

    public static void undying(CastContext ctx, LivingEntity who, int ticks, double health) {
        if (!who.isAlive()) return;
        CompoundTag tag = new CompoundTag();
        tag.putLong("until", ctx.level().getGameTime() + Math.max(20, ticks));
        tag.putDouble("health", health);
        who.getPersistentData().put(UNDYING, tag);
        ctx.level().sendParticles(ParticleTypes.END_ROD, who.getX(), who.getY() + who.getBbHeight() / 2, who.getZ(), 16,
                who.getBbWidth() * 0.6, who.getBbHeight() * 0.4, who.getBbWidth() * 0.6, 0.02);
        RelicSounds.play(ctx.level(), who.getX(), who.getY(), who.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6f, 1.5f);
    }

    /** The blow that would have killed doesn't: undying is spent and its bearer stands on what it left them. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void death(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || !e.getPersistentData().contains(UNDYING)) return;
        CompoundTag tag = e.getPersistentData().getCompound(UNDYING);
        e.getPersistentData().remove(UNDYING);
        if (tag.getLong("until") <= e.level().getGameTime() || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || DuelService.duelling(e)) return; // a duel is to the death
        event.setCanceled(true);
        e.setHealth(MendRules.leftOn(e.getMaxHealth(), tag.getDouble("health")));
        e.invulnerableTime = MendRules.UNDYING_GRACE;
        e.clearFire();
        if (e.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 40, 0.4, 0.6, 0.4, 0.4);
            RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1f, 1.6f);
        }
        if (e instanceof ServerPlayer p) p.displayClientMessage(Component.translatable("message.relicforge.undying"), true);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        MENDS.clear();
    }
}
