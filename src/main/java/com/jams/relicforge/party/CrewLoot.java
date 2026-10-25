package com.jams.relicforge.party;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.party.CrewRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Personal loot (Crews, G10A): on a kill a Crew shared, each Crew-mate who took part rolls their own relic drop at the
 * normal rate (loot.RelicDropModifier asks {@link #sharers}), and theirs lands for them alone to pick up. Audit
 * 2026-10-25 (P1): every player's blows are noted, a pet's, thrall's or summon's for its owner, so a kill's XP and a
 * boss's prizes can go to {@link #strikers everyone who struck it}, Crew or not.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CrewLoot {
    private CrewLoot() {}

    /** How recently (ticks) a blow counts as taking part. */
    public static final long TOOK_PART = 30 * 20;
    /** How recently a blow on a boss counts (a long fight: anyone who struck it in the last ten minutes). */
    public static final long TOOK_PART_BOSS = 10 * 60 * 20;

    /** Who struck each creature (by the player behind the blow), and when. */
    private static final Map<UUID, Map<UUID, Long>> STRUCK = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || target instanceof Player || event.getAmount() <= 0) return;
        Entity by = event.getSource().getEntity();
        UUID side = by == null ? null : Crews.side(by);
        if (side == null || target.getServer() == null || target.getServer().getPlayerList().getPlayer(side) == null) return;
        long now = target.level().getGameTime();
        STRUCK.computeIfAbsent(target.getUUID(), k -> new HashMap<>()).put(side, now);
        if (STRUCK.size() > 4096) {
            STRUCK.values().forEach(m -> m.values().removeIf(t -> now - t > TOOK_PART_BOSS));
            STRUCK.values().removeIf(Map::isEmpty);
            // A server striking more than this in ten minutes keeps only the last half minute's.
            if (STRUCK.size() > 8192) {
                STRUCK.values().forEach(m -> m.values().removeIf(t -> now - t > TOOK_PART));
                STRUCK.values().removeIf(Map::isEmpty);
            }
        }
    }

    /** Once its loot has rolled, a dead creature's blows are forgotten. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (!event.getEntity().level().isClientSide) STRUCK.remove(event.getEntity().getUUID());
    }

    /**
     * Every player who struck {@code target} within {@code window} ticks (themselves or by a creature of theirs), in its
     * level, playing and within {@code range} of it. Doesn't forget the creature (its loot asks next).
     */
    public static List<ServerPlayer> strikers(LivingEntity target, long window, double range) {
        List<ServerPlayer> out = new ArrayList<>();
        Map<UUID, Long> struck = STRUCK.get(target.getUUID());
        if (struck == null || target.getServer() == null) return out;
        long now = target.level().getGameTime();
        for (Map.Entry<UUID, Long> e : struck.entrySet()) {
            if (now - e.getValue() > window) continue;
            ServerPlayer o = target.getServer().getPlayerList().getPlayer(e.getKey());
            if (o == null || o.level() != target.level() || o.isSpectator() || o.distanceTo(target) > range) continue;
            out.add(o);
        }
        return out;
    }

    /**
     * The Crew-mates of {@code killer} who took part in killing {@code target} and are near it, not the killer: each
     * gets a roll of their own. Forgets the creature.
     */
    public static List<ServerPlayer> sharers(Player killer, LivingEntity target) {
        Map<UUID, Long> struck = STRUCK.remove(target.getUUID());
        List<ServerPlayer> out = new ArrayList<>();
        if (struck == null || !(killer instanceof ServerPlayer k)) return out;
        long now = target.level().getGameTime();
        for (ServerPlayer o : Crews.mates(k)) {
            Long t = struck.get(o.getUUID());
            if (t == null || now - t > TOOK_PART || o.level() != target.level() || o.isSpectator()) continue;
            if (o.distanceTo(target) <= CrewRules.SHARE_RANGE) out.add(o);
        }
        return out;
    }

    /** Drops {@code stack} where {@code target} fell, for {@code owner} alone to pick up. */
    public static void dropFor(ServerPlayer owner, LivingEntity target, ItemStack stack) {
        ItemEntity item = new ItemEntity(target.level(), target.getX(), target.getY() + 0.5, target.getZ(), stack);
        item.setTarget(owner.getUUID());
        item.setDefaultPickUpDelay();
        target.level().addFreshEntity(item);
    }
}
