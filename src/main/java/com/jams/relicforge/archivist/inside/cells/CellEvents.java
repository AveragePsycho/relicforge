package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.Inside;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * The cells' part in the game's events: their adaptive immunity (I5A), an Engulfer's grip, and ring three's sealed
 * districts weakening the cells in them (T3A: they take {@link #WEAK_TAKEN} more and deal {@link #WEAK_DEALT} less).
 *
 * <p>Every blighted cell shrugs off the share of a damage type the ring has learned ({@link Inside#resist}); and while a
 * blighted Scribe lives within {@link #SCRIBE_REACH} of the cell, damage a player dealt is learned ({@link Inside#learn}).
 * The type is the damage type's id (a relic's element hits with its own damage type, so elements are told apart too).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CellEvents {
    private CellEvents() {}

    /** How far a Scribe hears its cells hurt. */
    public static final double SCRIBE_REACH = 48;

    /** In a sealed district of ring three, how much more a cell takes, and how much less it deals. */
    public static final float WEAK_TAKEN = 0.5f, WEAK_DEALT = 0.35f;

    /** What the ring learns a hit as. */
    public static String type(DamageSource source) {
        return source.type().msgId();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Cell cell) || cell.gold() || cell.level().isClientSide) return;
        MinecraftServer server = cell.level().getServer();
        if (server == null) return;
        String type = type(event.getSource());
        float amount = event.getAmount();
        if (amount <= 0) return;
        if (event.getSource().getEntity() instanceof Player) {
            List<Scribe> scribes = cell.level().getEntitiesOfClass(Scribe.class, cell.getBoundingBox().inflate(SCRIBE_REACH),
                    s -> s.isAlive() && !s.gold() && s.distanceToSqr(cell) <= SCRIBE_REACH * SCRIBE_REACH);
            if (!scribes.isEmpty()) {
                Inside.learn(server, type, amount);
                for (Scribe s : scribes) s.wrote();
            }
        }
        double resist = Inside.resist(server, type);
        if (resist > 0) event.setAmount((float) (amount * (1 - resist)));
    }

    /** A cell weakened by its district's seal ({@link Cell#weakened}) takes more, and deals less. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onWeakened(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (event.getEntity() instanceof Cell c && c.weakened()) event.setAmount(event.getAmount() * (1 + WEAK_TAKEN));
        if (event.getSource().getEntity() instanceof Cell c && c.weakened()) event.setAmount(event.getAmount() * (1 - WEAK_DEALT));
    }

    /** Sneaking won't get you out of an Engulfer: hits will (its own, from outside, or yours from inside). */
    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (!event.isDismounting() || !(event.getEntityBeingMounted() instanceof Engulfer e)) return;
        if (!(event.getEntityMounting() instanceof ServerPlayer p)) return;
        if (e.releasing || !e.isAlive() || e.isRemoved() || !p.isAlive() || p.isRemoved()) return;
        if (p.isShiftKeyDown() && !p.isCreative() && !p.isSpectator()) event.setCanceled(true);
    }
}
