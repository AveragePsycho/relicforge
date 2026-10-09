package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the Blight's boss bars (Sovereigns, Hegemons) honest from outside their owners. An owner only updates its bar
 * while it ticks, and it stops ticking the moment nobody is near it: die in a Throne and respawn at home, and the
 * Throne unloads with you still on its bar (and its fog) for good. So here, every half second, a bar drops anyone
 * dead, gone, in another dimension or out of range, and a bar whose owner is gone or no longer ticking is cleared.
 * Dying, respawning and changing dimension also drop you from every bar at once.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlightBossBars {
    private BlightBossBars() {}

    /** Ticks an owner may go without ticking before its bar is cleared. */
    static final int STALE = 40;

    private static final class Watch {
        final Entity owner;
        final double range;
        long seen;

        Watch(Entity owner, double range, long seen) {
            this.owner = owner;
            this.range = range;
            this.seen = seen;
        }
    }

    private static final Map<ServerBossEvent, Watch> BARS = new IdentityHashMap<>();
    private static long now;

    /** Called by an owner each tick it updates {@code bar}: anyone further than {@code range} from it is dropped. */
    public static void tended(ServerBossEvent bar, Entity owner, double range) {
        Watch w = BARS.get(bar);
        if (w == null) BARS.put(bar, new Watch(owner, range, now));
        else w.seen = now;
    }

    /** The owner is done with {@code bar} (dead or removed). */
    public static void done(ServerBossEvent bar) {
        bar.removeAllPlayers();
        BARS.remove(bar);
    }

    private static boolean keeps(ServerPlayer p, Watch w) {
        if (p.isRemoved() || !p.isAlive() || p.isSpectator() || p.hasDisconnected()) return false;
        if (p.level() != w.owner.level()) return false;
        return p.distanceToSqr(w.owner) <= w.range * w.range;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        now++;
        if (now % 10 != 0 || BARS.isEmpty()) return;
        for (var it = BARS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerBossEvent bar = e.getKey();
            Watch w = e.getValue();
            if (w.owner.isRemoved() || !w.owner.isAlive() || now - w.seen > STALE) {
                bar.removeAllPlayers();
                it.remove();
                continue;
            }
            for (ServerPlayer p : List.copyOf(bar.getPlayers())) if (!keeps(p, w)) bar.removePlayer(p);
        }
    }

    private static void drop(ServerPlayer player) {
        for (ServerBossEvent bar : new ArrayList<>(BARS.keySet())) {
            // A respawned player is a new object: drop the old one by who they are.
            for (ServerPlayer p : List.copyOf(bar.getPlayers())) if (p == player || p.getUUID().equals(player.getUUID())) bar.removePlayer(p);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) drop(p);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) drop(p);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) drop(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) drop(p);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        for (ServerBossEvent bar : BARS.keySet()) bar.removeAllPlayers();
        BARS.clear();
    }
}
