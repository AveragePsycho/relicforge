package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The giant's carry and throw (the Return reworked, Jams R5A): a player at their own size right-clicks a giant to climb
 * onto a shoulder ({@link ShoulderSeat}, {@link ReturnRules#RIDERS} at most) and fights from there; the giant throws a
 * rider along its look (its right click, when it isn't parrying or wrestling), and a thrown rider lands safely.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Carry {
    private Carry() {}

    /** Thrown riders: the server tick they were thrown, until they've landed. */
    private static final Map<UUID, Integer> THROWN = new ConcurrentHashMap<>();
    /** Throws still to push once the dismount has gone through: the rider and its push. */
    private static final Map<UUID, Vec3> PUSH = new ConcurrentHashMap<>();

    /** The seats on giant {@code g}. */
    static List<ShoulderSeat> seats(ServerPlayer g) {
        List<ShoulderSeat> out = new ArrayList<>();
        for (ShoulderSeat s : g.serverLevel().getEntitiesOfClass(ShoulderSeat.class, g.getBoundingBox().inflate(8, ReturnRules.FIGURE, 8))) {
            if (g.getUUID().equals(s.giant) && s.isAlive()) out.add(s);
        }
        return out;
    }

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer rider) || !(event.getTarget() instanceof ServerPlayer g)) return;
        if (!Ascension.ascended(g) || Ascension.ascended(rider) || rider.isPassenger() || rider.isSpectator()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        List<ShoulderSeat> seats = seats(g);
        if (seats.size() >= ReturnRules.RIDERS) {
            rider.displayClientMessage(Component.translatable("archivist.relicforge.return.shoulders_full"), true);
            return;
        }
        int side = seats.isEmpty() || seats.get(0).side == 1 ? 0 : 1;
        ServerLevel level = g.serverLevel();
        ShoulderSeat seat = new ShoulderSeat(SetPieceContent.SEAT.get(), level).on(g, side);
        level.addFreshEntity(seat);
        rider.startRiding(seat, true);
        SetPieces.tookPart(rider);
        level.playSound(null, g.getX(), g.getY() + ReturnRules.EYE, g.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.5f, 1.2f);
        rider.displayClientMessage(Component.translatable("archivist.relicforge.return.riding", g.getDisplayName()), true);
        g.displayClientMessage(Component.translatable("archivist.relicforge.return.carrying", rider.getDisplayName()), true);
    }

    /** Giant {@code g} throws a rider along its look. False if it carries nobody. */
    static boolean throwRider(ServerPlayer g) {
        for (ShoulderSeat s : seats(g)) {
            for (Entity e : List.copyOf(s.getPassengers())) {
                if (!(e instanceof ServerPlayer rider)) continue;
                rider.stopRiding();
                s.discard();
                Vec3 look = g.getLookAngle();
                Vec3 push = new Vec3(look.x * ReturnRules.THROW, look.y * ReturnRules.THROW + ReturnRules.THROW_UP, look.z * ReturnRules.THROW);
                rider.teleportTo(s.getX(), s.getY() + 1, s.getZ());
                rider.setDeltaMovement(push);
                rider.hurtMarked = true;
                PUSH.put(rider.getUUID(), push);
                THROWN.put(rider.getUUID(), rider.server.getTickCount());
                g.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
                g.serverLevel().playSound(null, g.getX(), g.getY() + ReturnRules.EYE, g.getZ(), SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 3f, 0.5f);
                rider.displayClientMessage(Component.translatable("archivist.relicforge.return.thrown"), true);
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Vec3 push = PUSH.remove(p.getUUID());
        if (push != null) {
            p.setDeltaMovement(push);
            p.hurtMarked = true;
        }
        Integer at = THROWN.get(p.getUUID());
        if (at == null) return;
        int age = p.server.getTickCount() - at;
        if (age > 400 || (age > 6 && (p.onGround() || p.isInWater() || p.isPassenger()))) {
            THROWN.remove(p.getUUID());
            p.resetFallDistance();
        }
    }

    /** A thrown rider lands safely. */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getSource().is(DamageTypes.FALL)
                && (THROWN.containsKey(p.getUUID()) || p.getVehicle() instanceof ShoulderSeat)) {
            THROWN.remove(p.getUUID());
            event.setCanceled(true);
        }
    }

    /** Getting down off a shoulder: they land safely too. */
    @SubscribeEvent
    public static void onMount(net.minecraftforge.event.entity.EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityBeingMounted() instanceof ShoulderSeat && event.getEntityMounting() instanceof ServerPlayer p) {
            THROWN.putIfAbsent(p.getUUID(), p.server.getTickCount());
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        THROWN.remove(event.getEntity().getUUID());
        PUSH.remove(event.getEntity().getUUID());
        if (event.getEntity().getVehicle() instanceof ShoulderSeat) event.getEntity().stopRiding();
    }

    static void clear() {
        THROWN.clear();
        PUSH.clear();
    }
}
