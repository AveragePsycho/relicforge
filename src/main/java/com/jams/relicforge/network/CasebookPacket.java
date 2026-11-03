package com.jams.relicforge.network;

import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.secret.Casebook;
import com.jams.relicforge.secret.WorldSecrets;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Secrets step 3: a player's Casebook cards, sent when they open the book; the client shows them. {@code pins} (final
 * review Q3 A): their service pins, each a seal kind's ordinal and the secret it was opened under.
 */
public record CasebookPacket(int roll, List<Evidence> cards, int[] pins) {
    public CasebookPacket(int roll, List<Evidence> cards) {
        this(roll, cards, new int[0]);
    }

    public static CasebookPacket of(ServerPlayer p, Object unused) {
        return new CasebookPacket(WorldSecrets.of(p.server).roll(), Casebook.cards(p), Casebook.pins(p));
    }

    public static void encode(CasebookPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.roll);
        writeCards(msg.cards, buf);
        buf.writeVarIntArray(msg.pins);
    }

    public static CasebookPacket decode(FriendlyByteBuf buf) {
        int roll = buf.readVarInt();
        List<Evidence> cards = readCards(buf);
        return new CasebookPacket(roll, cards, buf.readVarIntArray(512));
    }

    static void writeCards(List<Evidence> cards, FriendlyByteBuf buf) {
        buf.writeVarInt(cards.size());
        for (Evidence e : cards) Casebook.encode(e, buf);
    }

    static List<Evidence> readCards(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 1024);
        List<Evidence> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(Casebook.decode(buf));
        return out;
    }

    public static void handle(CasebookPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.secret.CasebookScreen.open(msg.roll, msg.cards, msg.pins));
        ctx.get().setPacketHandled(true);
    }
}
