package com.jams.relicforge.party;

import com.jams.relicforge.network.CrewActionPacket;
import com.jams.relicforge.network.InspectPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.UUID;

/** What the Crew page asks of the server (network.CrewActionPacket), checked here: a client may ask anything. */
public final class CrewActions {
    private CrewActions() {}

    public static void act(ServerPlayer p, CrewActionPacket.Action action, @Nullable UUID who, String text) {
        Crews crews = Crews.of(p.server);
        ServerPlayer other = who == null ? null : p.server.getPlayerList().getPlayer(who);
        String otherName = other == null ? "?" : other.getGameProfile().getName();
        switch (action) {
            case ACCEPT -> {
                if (who != null) CrewEvents.answer(p, crews.accept(p, who), otherName);
            }
            case IGNORE -> {
                if (who != null) crews.ignore(p, who);
            }
            case INVITE -> {
                // From the page: anyone online in the same dimension (sneak-use reaches only who's in front of you).
                if (other == null || other == p || other.level() != p.level() || other.isSpectator()) return;
                CrewEvents.answer(p, crews.offer(p, other), otherName);
            }
            case LEAVE -> {
                if (Crews.of(p) == null) return;
                if (CrewEvents.fighting(p, Crews.now(p.server))) {
                    CrewEvents.answer(p, Crews.Result.FIGHTING, "");
                    return;
                }
                crews.leave(p.server, p.getUUID());
            }
            case KICK -> {
                if (who != null) CrewEvents.answer(p, crews.kick(p, who), otherName);
            }
            case PROMOTE -> {
                if (who != null) CrewEvents.answer(p, crews.promote(p, who), otherName);
            }
            case RENAME -> CrewEvents.answer(p, crews.rename(p, text), "");
            case INSPECT -> {
                // G5A: a Crew-mate's whole build; a stranger shows only what can be seen of them, which needs no packet.
                if (other == null || !crews.same(p.getUUID(), other.getUUID())) return;
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), InspectPacket.of(other));
            }
        }
    }
}
