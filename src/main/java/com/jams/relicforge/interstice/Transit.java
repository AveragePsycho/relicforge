package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.plenum.Mains;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether/End step 7 (design 5.1): who has just been carried through the glue, for the "in transit" motif (the caster
 * state {@code in_transit}): any trip to another dimension, a pearl, a chorus fruit, a command, a relic's own teleport,
 * a Gatehouse or Lodestar Gate. And whether a spot is near a Main, for the "plant" world word.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Transit {
    private Transit() {}

    /** How long a trip counts (ticks). */
    public static final int WINDOW = 200;
    /** How near a Main counts as "at the plant" (blocks, level and up or down). */
    public static final int NEAR_MAIN = 24;

    private static final Map<UUID, Long> AT = new ConcurrentHashMap<>();

    /** {@code e} was just carried somewhere. */
    public static void mark(Entity e) {
        AT.put(e.getUUID(), e.getServer() != null ? e.getServer().overworld().getGameTime() : e.level().getGameTime());
    }

    /** Whether {@code e} was carried somewhere in the last {@link #WINDOW} ticks. */
    public static boolean recently(Entity e) {
        Long at = AT.get(e.getUUID());
        if (at == null || e.getServer() == null) return false;
        return e.getServer().overworld().getGameTime() - at <= WINDOW;
    }

    /** Whether {@code pos} in {@code level} is in the Plenum within {@link #NEAR_MAIN} of a Main. */
    public static boolean nearMain(Level level, BlockPos pos) {
        if (!level.dimension().equals(Level.NETHER) || !(level instanceof net.minecraft.server.level.ServerLevel sl)) return false;
        long seed = sl.getSeed();
        for (Mains.Edge e : Mains.edgesNear(seed, pos.getX(), pos.getZ(), NEAR_MAIN)) {
            if (Math.abs(Mains.lineOf(seed, e).y() - pos.getY()) <= NEAR_MAIN) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onTrip(PlayerEvent.PlayerChangedDimensionEvent event) {
        mark(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public static void onTeleport(EntityTeleportEvent event) {
        if (!event.getEntity().level().isClientSide()) mark(event.getEntity());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        AT.remove(event.getEntity().getUUID());
    }
}
