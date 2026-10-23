package com.jams.relicforge.blight.spine;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SpinePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What each player is shown of the spine (P1a): the threads in their sky (their Crew's whole; a bystander's, or one
 * they're already past, as an echo) and the strain crowns over the Hives round them (E5, a place beat: the same for
 * everyone there). Sent when it changes, looked at every two seconds.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SpineSync {
    private SpineSync() {}

    private static final int EVERY = 40;
    /** Crowns are sent for Hives this close. */
    private static final double CROWN_RANGE = 320;

    private static final Map<UUID, Integer> SENT = new HashMap<>();
    private static boolean dirty;

    static void dirty() {
        dirty = true;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        if (!dirty && server.getTickCount() % EVERY != 0) return;
        dirty = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, false);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) send(p, true);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) send(p, true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    private static void send(ServerPlayer p, boolean force) {
        SpinePacket pkt = build(p);
        int sig = pkt.hashCode();
        Integer was = SENT.get(p.getUUID());
        if (!force && was != null && was == sig) return;
        SENT.put(p.getUUID(), sig);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt);
    }

    static SpinePacket build(ServerPlayer p) {
        List<SpinePacket.Line> lines = new ArrayList<>();
        List<SpinePacket.Crown> crowns = new ArrayList<>();
        ServerLevel level = p.serverLevel();
        if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            boolean past = Spine.has(p, Step.HIVE);
            for (SpineThreads.Thread t : SpineThreads.all(p.server)) {
                boolean crew = SpineThreads.crewOf(p, t);
                if (!crew && !bystander(p, t)) continue;
                lines.add(new SpinePacket.Line(t.id, t.fx, t.fy, t.fz, t.tx, t.ty, t.tz, t.colour, !crew || past, t.start));
            }
        }
        long now = level.getGameTime();
        for (Hives.Hive h : Hives.of(level).all()) {
            if (h.heart.distToCenterSqr(p.position()) > CROWN_RANGE * CROWN_RANGE) continue;
            int strain = h.strain(now);
            // Over the Apex's spine where it stands, just over the Heart where it doesn't (caves, outposts).
            int top = HiveWorks.ready(h, HivePlan.Kind.APEX) ? HivePlan.apexHeight(strain) + 6 : 4;
            crowns.add(new SpinePacket.Crown(h.heart.getX(), h.heart.getY() + top, h.heart.getZ(), SpineRules.band(strain),
                    h.lingering ? SpineRules.pale(h.aspect.colour) : h.aspect.colour));
        }
        return new SpinePacket(lines, crowns);
    }

    /** A bystander: someone in the same level within echo range of one of the thread's Crew. */
    private static boolean bystander(ServerPlayer p, SpineThreads.Thread t) {
        for (ServerPlayer o : p.serverLevel().players()) {
            if (o == p || !SpineThreads.crewOf(o, t)) continue;
            if (o.distanceToSqr(p) <= SpineRules.ECHO_RANGE * SpineRules.ECHO_RANGE) return true;
        }
        return false;
    }
}
