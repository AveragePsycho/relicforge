package com.jams.relicforge.party;

import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.core.ui.StackEntry;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.effect.Afflictions;
import com.jams.relicforge.network.CrewStatusPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Sends every online Crew member how the rest of their Crew stands ({@link CrewStatusPacket}), for the Crew frames and
 * edge pips. Each Crew is reckoned once and the same list goes to all its members (the client skips its own row).
 */
final class CrewStatus {
    private CrewStatus() {}

    static void send(MinecraftServer server) {
        Crews crews = Crews.of(server);
        for (Crews.Crew c : List.copyOf(crews.crews.values())) {
            List<ServerPlayer> online = new ArrayList<>();
            for (UUID u : c.members) {
                ServerPlayer p = server.getPlayerList().getPlayer(u);
                if (p != null) online.add(p);
            }
            if (online.size() < 2) continue;
            List<CrewStatusPacket.Status> rows = new ArrayList<>(online.size());
            for (ServerPlayer p : online) rows.add(of(p));
            CrewStatusPacket msg = new CrewStatusPacket(rows);
            for (ServerPlayer p : online) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), msg);
        }
    }

    private static CrewStatusPacket.Status of(ServerPlayer p) {
        float mana = 0, stamina = 0;
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (core != null) {
            mana = (float) core.pool(ResourceKind.MANA).current();
            stamina = (float) core.pool(ResourceKind.STAMINA).current();
        }
        List<StackEntry> cells = Afflictions.get(p).map(a -> a.syncedEntries).orElse(List.of());
        if (cells.size() > CrewRules.FRAME_CELLS) cells = cells.subList(0, CrewRules.FRAME_CELLS);
        // G7A: in the Backrooms Crew-mates aren't pointed out; you find each other by sound and sight.
        boolean placed = !Backrooms.inside(p.level());
        return new CrewStatusPacket.Status(p.getUUID(), p.getId(), p.getHealth(), p.getMaxHealth(), mana, (float) SpatialCore.max(p, ResourceKind.MANA),
                stamina, (float) SpatialCore.max(p, ResourceKind.STAMINA), com.jams.relicforge.research.Research.level(p),
                p.level().dimension().location().toString(), placed, p.getX(), p.getY(), p.getZ(), CrewDowned.ticksLeft(p),
                (float) CrewDowned.reviveShare(p), List.copyOf(cells));
    }
}
