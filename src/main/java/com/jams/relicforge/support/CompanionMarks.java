package com.jams.relicforge.support;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.covenant.CovenantService;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.CompanionPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.warband.WarbandService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * Polish P10: the cornerstones' companions each get a look of their own, so a friendly creature reads as one at a glance
 * (audit 02 M9/M10): a Warband soldier wears its company's tabard and a helmet for its rank, a puppet a varnish of wood,
 * a Covenant spirit a pale spectral shell. Which creatures those are is known only to the server (persistent data), so
 * once a second each player is told about the ones near them ({@link CompanionPacket}; client.companion draws them).
 * One place to add the next kind (P11 brings the thralls).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CompanionMarks {
    private CompanionMarks() {}

    /** How far from a player companions are told of. */
    static final double REACH = 48;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.overworld().getGameTime() % 20 != 7) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p);
    }

    static void send(ServerPlayer p) {
        int[] ids = new int[CompanionPacket.MAX];
        byte[] kinds = new byte[CompanionPacket.MAX], tiers = new byte[CompanionPacket.MAX];
        int n = 0;
        for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(REACH), Mob::isAlive)) {
            if (n >= CompanionPacket.MAX) break;
            byte kind;
            int tier = 0;
            if (WarbandService.soldier(m)) {
                kind = CompanionPacket.SOLDIER;
                tier = WarbandService.rankOf(m).ordinal();
            } else if (m instanceof Facsimile f && f.isPuppet()) {
                kind = CompanionPacket.PUPPET;
            } else if (m instanceof Facsimile f && CovenantService.isSpirit(f)) {
                kind = CompanionPacket.SPIRIT;
            } else {
                continue;
            }
            ids[n] = m.getId();
            kinds[n] = kind;
            tiers[n] = (byte) tier;
            n++;
        }
        // Nothing near, and nothing was near last time: no packet (the client lets old marks fade by themselves).
        if (n == 0 && !SENT.remove(p.getUUID())) return;
        if (n > 0) SENT.add(p.getUUID());
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                new CompanionPacket(java.util.Arrays.copyOf(ids, n), java.util.Arrays.copyOf(kinds, n), java.util.Arrays.copyOf(tiers, n)));
    }

    /** Players last sent at least one companion (so the next empty list is sent once, to clear them). */
    private static final java.util.Set<java.util.UUID> SENT = java.util.concurrent.ConcurrentHashMap.newKeySet();
}
