package com.jams.relicforge.grove;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.EmblemNbt;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A grove dies with its relic (Jams, rf463): once a relic's keeper has played {@link #AWAY_LIMIT} without it on them
 * (core, inventory or ender chest), its plants wither, the World Tree too. Time offline doesn't count, so a relic left
 * at home over a break is safe; a relic destroyed, lost or given away takes its garden with it. Also lets a keeper's
 * (and their side's) shots fly through their own plants.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class GroveKeeping {
    private GroveKeeping() {}

    /** How often a keeper's relics are looked for, in ticks. */
    static final int CHECK = 200;
    /** Play time a relic may be away from its keeper before its plants wither: an hour. */
    public static final long AWAY_LIMIT = 72_000;

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % CHECK != 0) return;
        GroveSavedData data = GroveSavedData.get(p.server);
        for (long relic : data.relics(p.getUUID())) {
            if (carried(p, relic)) data.seen(p.getUUID(), relic);
            else if (data.away(p.getUUID(), relic, CHECK) > AWAY_LIMIT) fell(p, data, relic);
        }
    }

    /** Your arrows and bolts pass through your own plants (and your allies' through yours) to what's beyond. */
    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof GrovePlant plant)) return;
        Entity shooter = event.getProjectile().getOwner();
        if (shooter == null) return;
        ServerPlayer keeper = plant.keeper();
        if (plant.keptBy(shooter) || keeper != null && shooter instanceof LivingEntity le && com.jams.relicforge.support.Allies.of(keeper, le)) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
        }
    }

    /** Every plant of {@code relic} withers: loaded ones where they stand, the rest when their chunk loads. */
    static void fell(ServerPlayer p, GroveSavedData data, long relic) {
        for (GroveSavedData.Plant plant : data.of(p.getUUID(), relic)) {
            ServerLevel level = p.server.getLevel(plant.dimension());
            Entity e = level == null ? null : level.getEntity(plant.id());
            if (e instanceof GrovePlant g) g.wither(false);
            else data.remove(plant.id());
        }
        data.forget(p.getUUID(), relic);
        Juice.banner(p, Component.translatable("message.relicforge.grove.lost"),
                Component.translatable("message.relicforge.grove.lost_line"), 0x8A7A5C, null);
    }

    /** Whether the relic with this seed is anywhere on {@code p}: a core seat (emblems included), the inventory or the ender chest. */
    static boolean carried(Player p, long seed) {
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (core != null) {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g != null && g.seed() == seed) return true;
            }
        }
        return holds(p.getInventory(), seed) || holds(p.getEnderChestInventory(), seed);
    }

    private static boolean holds(Container c, long seed) {
        for (int i = 0; i < c.getContainerSize(); i++) if (is(c.getItem(i), seed)) return true;
        return false;
    }

    private static boolean is(ItemStack stack, long seed) {
        if (stack.isEmpty()) return false;
        if (RelicNbt.fromStack(stack).map(g -> g.seed() == seed).orElse(false)) return true;
        return EmblemNbt.fromStack(stack).map(e -> e.members().stream().anyMatch(m -> is(m, seed))).orElse(false);
    }
}
