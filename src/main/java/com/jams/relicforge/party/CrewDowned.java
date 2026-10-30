package com.jams.relicforge.party;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.juice.Juice;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Downed, not dead (Crews, G8A). In a Crew, a killing blow with a Crew-mate within {@link CrewRules#DOWNED_RANGE}
 * leaves the player crawling at one health for {@link CrewRules#DOWNED_TICKS}: they can't fight or cast, and any blow
 * from a creature or player finishes them. A Crew-mate holding use on them for {@link CrewRules#REVIVE_TICKS} picks them
 * up at {@link CrewRules#REVIVE_HEALTH} of their health; otherwise they bleed out and die of what downed them.
 *
 * <p>Never in a duel, never from the void or /kill, and not twice in a row: a downed player who is hit dies.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CrewDowned {
    private CrewDowned() {}

    private static final class Down {
        int ticksLeft = CrewRules.DOWNED_TICKS;
        final DamageSource cause;
        /** Game time they went down. */
        final long since;
        @Nullable
        UUID reviver;
        int held;
        long lastHeld = Long.MIN_VALUE / 2;

        Down(DamageSource cause, long since) {
            this.cause = cause;
            this.since = since;
        }
    }

    private static final Map<UUID, Down> DOWN = new HashMap<>();
    /** Players being finished off (their death goes through), with when they went down. */
    private static final Map<UUID, Long> FINISHING = new HashMap<>();

    public static boolean down(ServerPlayer p) {
        return DOWN.containsKey(p.getUUID());
    }

    /** Ticks before {@code p} bleeds out; 0 when standing. */
    public static int ticksLeft(ServerPlayer p) {
        Down d = DOWN.get(p.getUUID());
        return d == null ? 0 : Math.max(1, d.ticksLeft);
    }

    /** How far a pick-up of {@code p} has got, 0 to 1 (0 once the holding has lapsed). */
    public static double reviveShare(ServerPlayer p) {
        Down d = DOWN.get(p.getUUID());
        if (d == null || p.level().getGameTime() - d.lastHeld > CrewRules.REVIVE_GAP) return 0;
        return CrewRules.reviveShare(d.held);
    }

    static void clear() {
        DOWN.clear();
        FINISHING.clear();
    }

    // --- going down ----------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.level().isClientSide) return;
        if (FINISHING.containsKey(p.getUUID()) || DOWN.remove(p.getUUID()) != null) {
            p.setForcedPose(null);
            return;
        }
        if (!ServerConfig.crewDowned() || p.isCreative() || p.isSpectator()) return;
        DamageSource src = event.getSource();
        if (src.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || src.is(DamageTypes.FELL_OUT_OF_WORLD) || src.is(DamageTypes.GENERIC_KILL)) return;
        if (com.jams.relicforge.effect.DuelService.duelling(p)) return;
        if (com.jams.relicforge.phoenix.PhoenixService.ashen(p)) {
            // Dying while Ashen is final (cornerstone 36). Polish P10: the crew-mates who'd have run to them hear the thunk and
            // see why on their bar, so a late joiner learns it from the moment rather than from chat.
            for (ServerPlayer o : Crews.mates(p)) {
                if (o.level() == p.level() && o.distanceTo(p) <= CrewRules.DOWNED_RANGE * 2) {
                    Juice.refused(o, Component.translatable("crew.relicforge.downed.ashen", p.getDisplayName()));
                }
            }
            return;
        }
        if (!mateNear(p)) return;
        if (saved(p, src)) return; // audit 2026-10-25 (Q31 A): a relic's save comes first; downed only when none would
        event.setCanceled(true);
        p.setHealth(1);
        p.clearFire();
        DOWN.put(p.getUUID(), new Down(src, p.level().getGameTime()));
        p.setForcedPose(Pose.SWIMMING);
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, CrewRules.DOWNED_TICKS + 20, 3, false, false, false));
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1.0f, 0.6f);
        Juice.banner(p, Component.translatable("crew.relicforge.downed.title"), null, 0xC04040, "warn");
        for (ServerPlayer o : Crews.mates(p)) {
            if (o.level() == p.level() && o.distanceTo(p) <= CrewRules.DOWNED_RANGE * 2) {
                Juice.banner(o, Component.translatable("crew.relicforge.downed.mate", p.getGameProfile().getName()), null, 0xC04040, "warn");
            }
        }
    }

    /**
     * Whether something of {@code p}'s own would keep them from dying of {@code src}: undying (Mending), a rested fatal
     * rite (Hourglass, Phoenix, Patron...), a spirit's mantle (Covenant) or a dream's waking. Those run later than this
     * and win.
     */
    private static boolean saved(ServerPlayer p, DamageSource src) {
        return com.jams.relicforge.effect.Mending.wouldSave(p, src)
                || com.jams.relicforge.rite.RiteRuntime.fatalReady(p)
                || com.jams.relicforge.covenant.CovenantService.mantled(p.getUUID())
                || com.jams.relicforge.dream.DreamService.dreaming(p.getUUID());
    }

    /** A Crew-mate who could pick {@code p} up: here, standing, playing, within range. */
    private static boolean mateNear(ServerPlayer p) {
        for (ServerPlayer o : Crews.mates(p)) {
            if (o.level() != p.level() || !o.isAlive() || o.isSpectator() || DOWN.containsKey(o.getUUID())) continue;
            if (o.distanceTo(p) <= CrewRules.DOWNED_RANGE) return true;
        }
        return false;
    }

    /** Downed, a blow from anyone finishes them; the world's harms (fire, a fall) pass them by while they crawl. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHurt(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Down d = DOWN.get(p.getUUID());
        if (d == null || FINISHING.containsKey(p.getUUID())) return;
        event.setCanceled(true);
        if (event.getSource().getEntity() != null && event.getSource().getEntity() != p && event.getAmount() > 0
                && !Crews.same(p, event.getSource().getEntity())) {
            finish(p, d, event.getSource());
        }
    }

    /** No swinging at anything while down. */
    @SubscribeEvent
    public static void onSwing(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && DOWN.containsKey(p.getUUID())) event.setCanceled(true);
    }

    /** Nor using things (no eating, no drinking a potion back up: that's what the Crew is for). */
    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer p && DOWN.containsKey(p.getUUID())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Down d = DOWN.get(p.getUUID());
        if (d == null) return;
        if (p.getForcedPose() != Pose.SWIMMING) p.setForcedPose(Pose.SWIMMING);
        if (p.getHealth() > 1) p.setHealth(1);
        if (--d.ticksLeft <= 0) finish(p, d, d.cause);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        // Leaving while down is bleeding out.
        if (event.getEntity() instanceof ServerPlayer p && DOWN.containsKey(p.getUUID())) finish(p, DOWN.get(p.getUUID()), DOWN.get(p.getUUID()).cause);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && DOWN.containsKey(p.getUUID())) finish(p, DOWN.get(p.getUUID()), DOWN.get(p.getUUID()).cause);
    }

    /** Bleeds out: dies of what downed them (or whatever finished them). */
    private static void finish(ServerPlayer p, Down d, DamageSource cause) {
        DOWN.remove(p.getUUID());
        p.setForcedPose(null);
        FINISHING.put(p.getUUID(), d.since);
        p.invulnerableTime = 0;
        try {
            p.hurt(cause, Float.MAX_VALUE);
        } finally {
            // Dead, or a totem saved them (or the blow was turned): either way no longer down.
            FINISHING.remove(p.getUUID());
        }
    }

    /**
     * For death handlers reckoning who did the work over the last few seconds (Backrooms PvP's credit): a player dying
     * after being down is reckoned from when they went down. {@code now} for anyone else.
     */
    public static long reckonFrom(ServerPlayer p, long now) {
        Long since = FINISHING.get(p.getUUID());
        return since == null ? now : since;
    }

    // --- picking up ----------------------------------------------------------------------------------------------------

    /**
     * {@code by} uses {@code target}: if {@code target} is a downed Crew-mate, this is a pick-up (true). Holding use
     * repeats the interaction every few ticks; a gap longer than {@link CrewRules#REVIVE_GAP} starts it over.
     */
    static boolean interact(ServerPlayer by, ServerPlayer target) {
        Down d = DOWN.get(target.getUUID());
        if (d == null || DOWN.containsKey(by.getUUID()) || !Crews.same(by, target)) return false;
        if (by.distanceTo(target) > CrewRules.REVIVE_REACH) return true;
        long now = by.level().getGameTime();
        if (!by.getUUID().equals(d.reviver) || now - d.lastHeld > CrewRules.REVIVE_GAP) {
            d.reviver = by.getUUID();
            d.held = 0;
        } else {
            d.held += (int) (now - d.lastHeld) * com.jams.relicforge.leaf.ascend.AscendHooks.reviveSpeed(by, target);
        }
        d.lastHeld = now;
        if (d.held >= CrewRules.REVIVE_TICKS) revive(target, by);
        else if (d.held == 0) by.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.8f, 0.8f);
        return true;
    }

    private static void revive(ServerPlayer p, ServerPlayer by) {
        DOWN.remove(p.getUUID());
        com.jams.relicforge.advancement.CodeAdvancements.award(by, "workshop/revive");
        com.jams.relicforge.leaf.ascend.AscendHooks.revived(p, by);
        p.setForcedPose(null);
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        p.setHealth((float) Math.max(1, p.getMaxHealth() * CrewRules.REVIVE_HEALTH));
        p.invulnerableTime = 40;
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
        Crews.Crew crew = Crews.of(p);
        if (p.level() instanceof net.minecraft.server.level.ServerLevel level) {
            com.jams.relicforge.cast.Visuals.tinted(level, crew == null ? 0xE0B040 : crew.colour(), com.jams.relicforge.core.visual.PowerCue.CREW_REVIVE,
                    p.position(), by.position(), 0, 0);
        }
        Juice.sound(p, "ready", 1.0f, 0.8f);
        Juice.sound(by, "ready", 1.2f, 0.8f);
    }
}
