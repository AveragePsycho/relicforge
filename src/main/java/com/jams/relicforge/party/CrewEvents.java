package com.jams.relicforge.party;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.juice.Juice;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Crews in play: forming them by hand, keeping Crew-mates (and what they own) from harming each other (G4A: none at
 * all), and the housekeeping (offers lapsing, the lead handed on, members told when someone comes or goes).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CrewEvents {
    private CrewEvents() {}

    /** The last game time each player hurt, or was hurt by, another player's side (no joining mid-fight). */
    private static final Map<UUID, Long> PVP = new HashMap<>();

    /** Whether {@code p} has been in a fight with another player within {@link CrewRules#COMBAT_TICKS}. */
    public static boolean fighting(ServerPlayer p, long now) {
        Long t = PVP.get(p.getUUID());
        return t != null && now - t < CrewRules.COMBAT_TICKS;
    }

    // --- forming ------------------------------------------------------------------------------------------------------

    /**
     * Sneak and use an empty hand on a player: offer them a place (or take theirs, if they offered first). On a downed
     * Crew-mate it's a revive instead (CrewDowned), and with a relic in hand it's a hand-off (CrewHandoff).
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof ServerPlayer to)) return;
        if (event.getHand() != InteractionHand.MAIN_HAND || p.isSpectator() || to.isSpectator()) return;
        if (CrewDowned.interact(p, to)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        if (!p.isShiftKeyDown()) return;
        if (CrewHandoff.interact(p, to)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        if (!p.getMainHandItem().isEmpty() || Crews.same(p, to)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        Crews crews = Crews.of(p.server);
        Crews.Result r = crews.offer(p, to);
        answer(p, r, to.getGameProfile().getName());
    }

    /** What an offer or an answer came to, shown to whoever made it: no chat, a sound and (for a refusal) a line. */
    static void answer(ServerPlayer p, Crews.Result r, String other) {
        switch (r) {
            case OFFERED -> Juice.sound(p, "ready", 1.2f, 0.6f);
            case JOINED, FORMED -> {
            }
            case FULL -> Juice.refused(p, Component.translatable("crew.relicforge.refused.full"));
            case LOCKED -> Juice.refused(p, Component.translatable("crew.relicforge.refused.locked"));
            case ALREADY -> Juice.refused(p, Component.translatable("crew.relicforge.refused.already", other));
            case FIGHTING -> Juice.refused(p, Component.translatable("crew.relicforge.refused.fighting"));
            case NO_OFFER -> Juice.refused(p, Component.translatable("crew.relicforge.refused.no_offer"));
            case NOT_LEADER -> Juice.refused(p, Component.translatable("crew.relicforge.refused.not_leader"));
        }
    }

    // --- one side ------------------------------------------------------------------------------------------------------

    /**
     * No harm between Crew-mates (G4A), whatever carries it: a blow, an arrow, a relic power, a pet or a summon. Fights
     * between players (or their things) are noted, so nobody joins or leaves a Crew mid-fight.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        Entity by = event.getSource().getEntity();
        if (by == null || by == victim) return;
        if (Crews.same(victim, by)) {
            event.setCanceled(true);
            return;
        }
        UUID a = Crews.side(victim), b = Crews.side(by);
        if (a != null && b != null && !a.equals(b) && victim.getServer() != null) {
            long now = Crews.now(victim.getServer());
            PVP.put(a, now);
            PVP.put(b, now);
        }
    }

    /** A Crew-mate's creatures never set on the Crew (or each other). */
    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        LivingEntity mob = event.getEntity();
        if (mob.level().isClientSide || event.getNewTarget() == null) return;
        if (Crews.same(mob, event.getNewTarget())) event.setCanceled(true);
    }

    // --- housekeeping ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 == 0) {
            Crews.of(server).tick(server);
            long now = Crews.now(server);
            PVP.values().removeIf(t -> now - t > CrewRules.COMBAT_TICKS * 4);
        }
        if (server.getTickCount() % CrewRules.STATUS_EVERY == 0) CrewStatus.send(server);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Crews crews = Crews.of(p.server);
        crews.seen(p);
        crews.sync(p);
        for (ServerPlayer o : Crews.mates(p)) crews.sync(o);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        PVP.remove(p.getUUID());
        Crews crews = Crews.of(p.server);
        // Told after they're gone from the list, so they show as away.
        p.server.execute(() -> {
            for (ServerPlayer o : Crews.mates(p)) crews.sync(o);
        });
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        PVP.clear();
        Crews.forget();
        CrewDowned.clear();
    }

    /** Whether two players are Crew-mates: for code that has players in hand and no server handy. */
    public static boolean mates(Player a, Player b) {
        return Crews.same(a, b);
    }
}
