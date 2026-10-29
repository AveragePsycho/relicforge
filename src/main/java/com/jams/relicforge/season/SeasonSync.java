package com.jams.relicforge.season;

import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SeasonPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

/** Tells a client the season and its player's wipes (the Smith's Guide keeps its read pages by them). */
final class SeasonSync {
    private SeasonSync() {}

    static void send(ServerPlayer p) {
        SeasonData d = SeasonData.of(p.server);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new SeasonPacket(d.season(), d.wipes(p.getUUID())));
    }
}
