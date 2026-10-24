package com.jams.relicforge.entity;

import com.jams.relicforge.RelicForge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Whoever the Leviathan has swallowed is riding it, and the game saves a player's vehicle into their own file: logging
 * out from inside it took the boss with them (its bar stayed up for everyone else, its lair called up a second one, and
 * the first came back on their next login). So it lets them go first, on logout and when the server stops. And every
 * second, Leviathans that have stopped swimming take their bars down.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LeviathanEvents {
    private LeviathanEvents() {}

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Leviathan.letGo(event.getEntity());
    }

    /** Leaving the dimension from inside it (a portal, /tp, a relic): it lets them go first, or the dismount is refused. */
    @SubscribeEvent
    public static void onTravel(net.minecraftforge.event.entity.EntityTravelToDimensionEvent event) {
        Leviathan.letGo(event.getEntity());
    }

    @SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.END && event.getServer().getTickCount() % 20 == 0) Leviathan.dropIdleBars(event.getServer());
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            for (ServerPlayer p : java.util.List.copyOf(level.players())) Leviathan.letGo(p);
        }
    }
}
