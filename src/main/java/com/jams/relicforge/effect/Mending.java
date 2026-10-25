package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.RelicLook;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.core.compose.MendRules;
import com.jams.relicforge.variant.VariantHealth;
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
        final RelicLook look;
        int left;
        long next;

        Mend(LivingEntity who, double perSecond, int pulses, boolean interrupt, long next, RelicLook look) {
            this.who = who;
            this.perSecond = perSecond;
            this.left = pulses;
            this.interrupt = interrupt;
            this.next = next;
            this.look = look;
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
        mine.put(ctx.genome().seed(), new Mend(who, MendRules.perSecond(total, pulses), pulses, interrupt, next, RelicLook.of(ctx.genome())));
        // rf258: on the stack display while it heals; it goes when the mend is spent or broken.
        long seed = ctx.genome().seed();
        UUID id = who.getUUID();
        Statuses.show(ctx, who, com.jams.relicforge.core.ui.LastingStatus.MEND, (int) (next - now) + (pulses - 1) * 20 + 1,
                w -> mending(id, seed));
        if (!ctx.sustained() || ctx.caster().tickCount % 20 == 0) {
            Visuals.heal(ctx, who);
            RelicSounds.play(ctx.level(), who.getX(), who.getY(), who.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.3f);
        }
    }

    /** Whether the relic {@code seed}'s mend still heals {@code who}. */
    public static boolean mending(UUID who, long seed) {
        Map<Long, Mend> mine = MENDS.get(who);
        return mine != null && mine.containsKey(seed);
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
                    // rf256: each pulse knits in as the cast did (heal chips), in the colours of the relic that gave it.
                    Visuals.send(level, VfxPacket.Kind.HEAL, m.look.seed(), m.look.rarity(), m.look.delivery(), m.look.elements(),
                            who.position(), who.position(), who.getBbWidth(), who.getBbHeight());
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
        if (mine == null) return;
        Mend broken = mine.values().stream().filter(m -> m.interrupt).findFirst().orElse(null);
        if (broken == null) return;
        mine.values().removeIf(m -> m.interrupt);
        LivingEntity e = event.getEntity();
        if (e.level() instanceof ServerLevel level) {
            // rf256: its healing threads snap, with a sound of their own (PowerCueVfx).
            Visuals.cue(level, broken.look, PowerCue.MEND_BREAK, e.getBoundingBox().getCenter(), e.position(), e.getBbWidth(), 0);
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
        tag.put("look", RelicLook.of(ctx.genome()).save()); // rf256: the save is drawn in the relic's colours
        who.getPersistentData().put(UNDYING, tag);
        showUndying(who, (int) Math.max(20, ticks), Statuses.colour(ctx.genome()));
        Visuals.cue(ctx, PowerCue.UNDYING_ARM, who.position(), who.position(), who.getBbHeight(), 0);
    }

    /** rf258: armed undying on the stack display, until it's spent or runs out. */
    private static void showUndying(LivingEntity who, int ticks, int colour) {
        com.jams.relicforge.core.ui.LastingStatus k = com.jams.relicforge.core.ui.LastingStatus.UNDYING;
        Statuses.show(who, k.id(), k, colour, ticks, k.text(), w -> w.getPersistentData().contains(UNDYING));
    }

    /** Undying outlasts a relog; so does its cell. */
    @SubscribeEvent
    public static void loggedIn(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        LivingEntity p = event.getEntity();
        if (p.level().isClientSide() || !p.getPersistentData().contains(UNDYING)) return;
        long left = p.getPersistentData().getCompound(UNDYING).getLong("until") - p.level().getGameTime();
        if (left > 0) showUndying(p, (int) Math.min(Integer.MAX_VALUE, left), 0xFFE8A0);
    }

    /** The blow that would have killed doesn't: undying is spent and its bearer stands on what it left them. */
    /** Whether undying would hold {@code e} up against {@code source} now (party.CrewDowned asks before it downs a player). */
    public static boolean wouldSave(LivingEntity e, net.minecraft.world.damagesource.DamageSource source) {
        if (!e.getPersistentData().contains(UNDYING)) return false;
        return e.getPersistentData().getCompound(UNDYING).getLong("until") > e.level().getGameTime()
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !DuelService.duelling(e);
    }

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
            // rf256: the totem's own moment (its sound, its particles and, for a player, the token rising on screen),
            // then the relic's light thrown off round it.
            level.broadcastEntityEvent(e, (byte) 35);
            RelicLook look = tag.contains("look") ? RelicLook.load(tag.getCompound("look")) : new RelicLook(0, 0, "", java.util.List.of());
            Visuals.cue(level, look, PowerCue.UNDYING_SAVE, e.position(), e.position(), e.getBbHeight(), 0);
            RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.7f, 1.6f);
        }
        if (e instanceof ServerPlayer p) p.displayClientMessage(Component.translatable("message.relicforge.undying"), true);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        MENDS.clear();
    }
}
