package com.jams.relicforge.party;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.party.CrewRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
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
 * normal rate (loot.RelicDropModifier asks {@link #sharers}), and theirs lands for them alone to pick up.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CrewLoot {
    private CrewLoot() {}

    /** How recently (ticks) a blow counts as taking part. */
    static final long TOOK_PART = 30 * 20;

    /** Who in a Crew struck each creature, and when. */
    private static final Map<UUID, Map<UUID, Long>> STRUCK = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || target instanceof Player || event.getAmount() <= 0) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || Crews.of(p) == null) return;
        long now = target.level().getGameTime();
        STRUCK.computeIfAbsent(target.getUUID(), k -> new HashMap<>()).put(p.getUUID(), now);
        if (STRUCK.size() > 4096) {
            STRUCK.values().forEach(m -> m.values().removeIf(t -> now - t > TOOK_PART));
            STRUCK.values().removeIf(Map::isEmpty);
        }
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
