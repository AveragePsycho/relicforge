package com.jams.relicforge.entity;

import com.jams.relicforge.RelicForge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 2026-11-03 (threat package, idea 2): Facsimiles hear the noise players make, the way a Warden does but not as
 * keenly. Loud noises (blocks broken and placed, doors and chests, eating and drinking, a bow, a blow struck, a blast)
 * carry {@link FacsimileHunt#LOUD} blocks; a sprinting player's steps carry {@link FacsimileHunt#QUIET}. Sneaking and
 * walking make no noise it can hear. What it does with a noise is FacsimileHunt's (it goes to see, listens, searches).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FacsimileHearing {
    private FacsimileHearing() {}

    /** When each player's steps were last heard (game time): a step is listened for at most every half second. */
    private static final Map<UUID, Long> LAST_STEP = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onGameEvent(VanillaGameEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getCause() instanceof Player p) || p.isSpectator()) return;
        GameEvent e = event.getVanillaEvent();
        boolean loud = e == GameEvent.BLOCK_DESTROY || e == GameEvent.BLOCK_PLACE || e == GameEvent.BLOCK_OPEN || e == GameEvent.BLOCK_CLOSE
                || e == GameEvent.CONTAINER_OPEN || e == GameEvent.CONTAINER_CLOSE || e == GameEvent.EAT || e == GameEvent.DRINK
                || e == GameEvent.PROJECTILE_SHOOT || e == GameEvent.ENTITY_DAMAGE || e == GameEvent.EXPLODE || e == GameEvent.PRIME_FUSE;
        if (!loud) {
            if (e != GameEvent.STEP || !p.isSprinting()) return;
            long now = level.getGameTime();
            Long last = LAST_STEP.get(p.getUUID());
            if (last != null && now - last < 10 && now >= last) return;
            LAST_STEP.put(p.getUUID(), now);
            if (LAST_STEP.size() > 512) LAST_STEP.clear();
        }
        FacsimileHunt.noise(level, event.getEventPosition(), loud);
    }
}
