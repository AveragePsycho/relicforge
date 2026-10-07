package com.jams.relicforge.cast;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.network.InfusionPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Touch relics as charged strikes. Casting wreathes the hands in the power for a few seconds or a
 * few hits; each melee hit then delivers the relic's payloads on top of the punch. Watchers see
 * the glowing hands (client.vfx.InfusionFx); the strike itself gets its own swipe and burst.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Infusions {
    private Infusions() {}

    public static final int BASE_STRIKES = DeliveryRules.TOUCH_BASE_STRIKES;
    public static final int DURATION_TICKS = DeliveryRules.TOUCH_DURATION_TICKS;
    /** Each strike delivers this share of a full hit; three strikes come to about 1.8 casts. */
    public static final double STRIKE_INTENSITY = DeliveryRules.STRIKE_INTENSITY;

    private static final class State {
        final RelicGenome genome;
        final CastProfile profile;
        int strikes;
        final long until;

        State(RelicGenome genome, CastProfile profile, int strikes, long until) {
            this.genome = genome;
            this.profile = profile;
            this.strikes = strikes;
            this.until = until;
        }
    }

    private static final Map<UUID, State> ACTIVE = new HashMap<>();

    public static void start(CastContext ctx) {
        LivingEntity p = ctx.caster();
        int strikes = BASE_STRIKES + ctx.profile().extraTargets();
        double scale = DeliveryRules.durationScale(ctx.genome());
        long until = ctx.level().getGameTime() + (long) (DURATION_TICKS * scale);
        State state = new State(ctx.genome(), ctx.profile(), strikes, until);
        ACTIVE.put(p.getUUID(), state);
        Visuals.infuse(ctx, Targeting.handPos(p), ctx.look());
        sync(p, state);
        if (ctx.player() != null) ctx.player().displayClientMessage(Component.translatable("message.relicforge.infused", ctx.genome().name(), strikes)
                .withStyle(ChatFormatting.AQUA), true);
    }

    public static boolean isInfused(LivingEntity p) {
        return ACTIVE.containsKey(p.getUUID());
    }

    /**
     * A melee hit by an infused player (or relic-bearing mob) delivers the relic. Payload damage
     * lands a tick later, past the punch's i-frames.
     */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        DamageSource source = event.getSource();
        if (ACTIVE.isEmpty() || !(source.getEntity() instanceof LivingEntity p) || source.getDirectEntity() != p) return;
        if (!source.is(DamageTypes.PLAYER_ATTACK) && !source.is(DamageTypes.MOB_ATTACK) && !source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)) return;
        State state = ACTIVE.get(p.getUUID());
        if (state == null) return;
        LivingEntity target = event.getEntity();
        CastContext ctx = CastContext.of(p, state.genome, state.profile, STRIKE_INTENSITY, false, 0);
        if (!Targeting.isValidTarget(ctx, target)) return;

        Visuals.strike(ctx, target, p.getEyePosition());
        RelicScheduler.later(1, () -> {
            if (!target.isAlive() || p.isRemoved()) return;
            target.invulnerableTime = 0;
            EffectRunner.resolve(ctx, List.of(target), target.position());
        });
        if (--state.strikes <= 0) end(p);
        else if (p instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable("message.relicforge.strikes_left", state.strikes).withStyle(ChatFormatting.AQUA), true);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        tick(p);
    }

    /** Ends an infusion that has run out. Players tick here; relic bearers call it from their own tick. */
    public static void tick(LivingEntity p) {
        State state = ACTIVE.get(p.getUUID());
        if (state != null && (p.level().getGameTime() > state.until || !p.isAlive())) end(p);
    }

    /** A bearer that dies or unloads mid-infusion. */
    public static void forget(LivingEntity p) {
        ACTIVE.remove(p.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    /** Someone new starts watching an infused player: show them the glow too. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof LivingEntity target && event.getEntity() instanceof ServerPlayer watcher) {
            State state = ACTIVE.get(target.getUUID());
            if (state != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), packet(target, state));
        }
    }

    private static void end(LivingEntity p) {
        if (ACTIVE.remove(p.getUUID()) == null) return;
        com.jams.relicforge.effect.RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4f, 1.6f);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), InfusionPacket.off(p.getId()));
    }

    private static void sync(LivingEntity p, State state) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), packet(p, state));
    }

    private static InfusionPacket packet(LivingEntity p, State state) {
        RelicGenome g = state.genome;
        return new InfusionPacket(p.getId(), true, g.seed(), g.rarity().ordinal(), g.delivery(), g.elements());
    }

    public static void clear() {
        ACTIVE.clear();
    }
}
