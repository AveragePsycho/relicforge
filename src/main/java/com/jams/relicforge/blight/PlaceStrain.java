package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SkyStrainPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Blight strain round a place (E3, mid-game plan), for the sky screens: the more of it there is about, the more the
 * screens slip, and under a Convergence they now and then show the Lattice. A place beat (P1a): it is read from where a
 * player stands, snapped to a {@link #CELL}-block square, never from who they are, so everyone standing there gets the
 * same number. Only the overworld has the screens.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PlaceStrain {
    private PlaceStrain() {}

    /** How often each player's place is looked at, and how coarse a place is. */
    static final int EVERY = 100, CELL = 64;
    /** A Hive's strain reaches this far past its territory, thinning to nothing. */
    static final double FAR = 768;
    /** How near a Convergence's middle the Lattice can show. */
    static final double LATTICE = 512;

    private static final Map<UUID, SkyStrainPacket> SENT = new HashMap<>();

    /** The strain round ({@code x}, {@code z}): the strongest Hive's, thinned by how far outside its territory this is. */
    public static int at(ServerLevel level, double x, double z) {
        long now = level.getGameTime();
        int best = 0;
        for (Hives.Hive h : Hives.of(level).all()) {
            double d = Math.hypot(h.heart.getX() + 0.5 - x, h.heart.getZ() + 0.5 - z), r = h.radius();
            if (d > r + FAR) continue;
            double w = d <= r ? 1 : 1 - (d - r) / FAR;
            best = Math.max(best, (int) Math.round(h.strain(now) * w));
        }
        return best;
    }

    /** The colour of a Convergence near ({@code x}, {@code z}) that hasn't been unmade, or -1 for none. */
    static int convergence(ServerLevel level, double x, double z) {
        for (Convergences.Convergence c : Convergences.of(level.getServer()).all()) {
            if (!c.active() || !c.dim.equals(level.dimension())) continue;
            if (Math.hypot(c.x - x, c.z - z) <= LATTICE) return c.aspect().colour;
        }
        return -1;
    }

    static SkyStrainPacket of(ServerLevel level, ServerPlayer p) {
        double x = Math.floorDiv(p.getBlockX(), CELL) * CELL + CELL / 2.0, z = Math.floorDiv(p.getBlockZ(), CELL) * CELL + CELL / 2.0;
        int c = convergence(level, x, z);
        return new SkyStrainPacket(at(level, x, z), c >= 0, Math.max(c, 0));
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (level.getGameTime() % EVERY != 37) return;
        for (ServerPlayer p : level.players()) {
            SkyStrainPacket msg = of(level, p);
            if (msg.equals(SENT.get(p.getUUID()))) continue;
            SENT.put(p.getUUID(), msg);
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), msg);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }
}
