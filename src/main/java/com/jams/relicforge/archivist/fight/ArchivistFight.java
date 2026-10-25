package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistStageEvent;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.fight.Pace;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Act 1, the Peel (archivist finale, section 4): the world event that runs while the finale is {@link Stage#OPENING}.
 * Something hits the sky from outside, three blows, and the dome bursts; debris rains; then its arms come through, and
 * take ground, set it down wrong way up, drop field stations and split the wall, and the Backrooms bleed in where it
 * cracks ({@link Pace} keeps the time). Its clock only runs while someone is online (F5), and every block it changes is
 * in the {@link DamageJournal} for the Godbox. The sky itself (the tear, the far body, the arms) is drawn by the sky's
 * part of the finale from what {@link Arms} and {@link FightPacket} say.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ArchivistFight {
    private ArchivistFight() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (ArchivistState.of(server).stage() != Stage.OPENING) return;
        if (server.getPlayerList().getPlayerCount() == 0) return; // nobody online: the fight holds still
        if (!com.jams.relicforge.config.ServerConfig.archivistEnabled()) return; // held by the server (Q7 A)
        ServerLevel level = server.overworld();
        FightData d = FightData.of(server);
        if (!d.begun) begin(level, d);
        d.clock++;
        if (d.clock % 20 == 0) d.setDirty();
        Arms.tick(level, r -> act(level, d, r));
        if (d.clock >= Pace.strikeAt(d.strikes)) strike(level, d);
        Debris.tick(level, d);
        // Audit 2026-10-25 (Q7 A): only players who've come as far as the gate's steps are ever the one it reaches for.
        List<ServerPlayer> here = here(level);
        here.removeIf(p -> !ready(p));
        if (!here.isEmpty()) {
            ServerPlayer someone = here.get(level.getRandom().nextInt(here.size()));
            int online = here.size();
            if (Pace.takeDue(d.clock, d.lastTake, d.taken, online) && !Takings.begin(level, d, someone, true)) d.lastTake = d.clock; // nowhere this time: wait another gap
            if (d.taken / Pace.PUT_BACK_EVERY > d.putBacks && Takings.working() == 0) {
                d.putBacks++;
                d.setDirty();
                Takings.putBack(level, d, here.get(level.getRandom().nextInt(here.size())));
            }
            if (Pace.stationDue(d.clock, d.lastStation, d.dropped, d.standing(), online) && !FieldStations.begin(level, d, someone)) d.lastStation = d.clock;
        }
        while (d.cracks.size() < Pace.cracks(d.clock)) WallCracks.begin(level, d);
        Takings.tick(level, d);
        WallCracks.tick(level, d);
        Bleeds.tick(level, d);
        FieldStations.tick(level, d);
        if (d.clock % 100 == 0) Arms.sync(server, d);
    }

    /**
     * Whether {@code p} has come as far as the finale's gate on their own: been at a Hegemon's unmaking, held a Kernel or
     * gone through a Breach. A newcomer is never the one the takings and field stations land beside.
     */
    static boolean ready(ServerPlayer p) {
        return com.jams.relicforge.blight.spine.Spine.has(p, com.jams.relicforge.core.blight.spine.Step.HEGEMON)
                || com.jams.relicforge.blight.spine.Spine.has(p, com.jams.relicforge.core.blight.spine.Step.KERNEL)
                || com.jams.relicforge.blight.spine.Spine.has(p, com.jams.relicforge.core.blight.spine.Step.BREACH);
    }

    /** Players in the overworld, not watching. */
    static List<ServerPlayer> here(ServerLevel level) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (!p.isSpectator()) out.add(p);
        return out;
    }

    /** The first blow lands where the finale's state chose as the stage opened (over the most people, else spawn). */
    static void begin(ServerLevel level, FightData d) {
        d.begun = true;
        com.jams.relicforge.archivist.ArchivistState s = com.jams.relicforge.archivist.ArchivistState.of(level.getServer());
        if (s.tearX() != 0 || s.tearZ() != 0) {
            d.tearX = s.tearX();
            d.tearZ = s.tearZ();
        } else {
            d.tearX = level.getSharedSpawnPos().getX();
            d.tearZ = level.getSharedSpawnPos().getZ();
        }
        d.setDirty();
    }

    /** Something hits the dome from outside. */
    static void strike(ServerLevel level, FightData d) {
        d.strikes++;
        d.lastStrike = d.clock;
        d.setDirty();
        com.jams.relicforge.archivist.ArchivistState.strike(level.getServer()); // the sky reads the blows from there too
        FightPacket m = new FightPacket(FightPacket.STRIKE, new int[]{d.strikes, d.tearX, d.tearZ}, new long[0], level.getGameTime(), Pace.tear(d.strikes));
        ModNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension), m);
        Arms.sync(level.getServer(), d);
    }

    static void act(ServerLevel level, FightData d, Arms.Reach r) {
        switch (r.kind) {
            case Arms.TAKE -> {
                FightData.Core core = d.core(r.payload);
                if (core != null && !core.lifted) gripped.accept(level, core);
                Takings.grip(level, d, r.payload);
            }
            case Arms.PUT_BACK -> Takings.setDown(level, d, r.payload, (int) Math.floor(r.x), (int) Math.floor(r.z));
            case Arms.DROP -> FieldStations.plant(level, d, r.payload);
            case Arms.CRACK -> WallCracks.split(level, d, r.payload);
            default -> {}
        }
    }

    // ---- the Return (inside the Archivist): it keeps taking ground, and whoever stands on it rides up ---------------

    /** Told when a taking arm closes on its core, before the ground goes (whoever stands on it then rides up with it). */
    public static java.util.function.BiConsumer<ServerLevel, FightData.Core> gripped = (level, core) -> {};

    /** While the Return is fought inside it: its arms and takings carry on (the rest of Act 1 doesn't). */
    public static void returnTick(ServerLevel level) {
        FightData d = FightData.of(level.getServer());
        d.clock++;
        if (d.clock % 20 == 0) d.setDirty();
        Arms.tick(level, r -> act(level, d, r));
        Takings.tick(level, d);
        if (d.clock % 100 == 0) Arms.sync(level.getServer(), d);
    }

    /** Sends an arm down to take ground {@code near} to {@code far} blocks from {@code p}; the core's id, or -1 if nowhere would do. */
    public static int takeNear(ServerLevel level, ServerPlayer p, int near, int far) {
        FightData d = FightData.of(level.getServer());
        int before = d.cores.size();
        if (!Takings.begin(level, d, p, true, near, far)) return -1;
        return d.cores.size() > before ? d.cores.get(d.cores.size() - 1).id : -1;
    }

    /** Whether any taking or setting-down is still under way. */
    public static boolean taking() {
        return Takings.working() > 0;
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.getServer() == null) return;
        if (ArchivistState.of(p.getServer()).stage().fighting()) Arms.sync(p, FightData.of(p.getServer()));
        // the wall stays split after the fight too, until the Godbox mends it
        WallCracks.sync(p, FightData.of(p.getServer()));
    }

    @SubscribeEvent
    public static void onStage(ArchivistStageEvent event) {
        if (event.to() != Stage.OPENING) {
            Arms.clear();
            Arms.sync(event.server(), FightData.of(event.server()));
        }
        WallCracks.sync(event.server(), FightData.of(event.server()));
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        Arms.clear();
        Takings.clear();
        Bleeds.clear();
    }
}
