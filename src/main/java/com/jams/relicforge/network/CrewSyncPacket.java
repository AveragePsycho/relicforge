package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client: the player's Crew (party.Crews), sent when it changes: its name, colour, leader and members (and
 * whether each is online), the offers waiting for the player, how long before they may join a Crew, and the size cap.
 * {@code id} 0 means no Crew.
 */
public record CrewSyncPacket(int id, String name, int colour, @Nullable UUID leader, List<Member> members, List<OfferView> offers,
                             int lockTicks, int cap) {
    public record Member(UUID id, String name, boolean online) {}

    /** An offer waiting: from whom, their Crew's name (empty: they have none) and ticks left. */
    public record OfferView(UUID from, String name, String crew, int ticksLeft) {}

    private static final int MAX = 32;

    public static void encode(CrewSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.id);
        buf.writeUtf(msg.name, 64);
        buf.writeInt(msg.colour);
        buf.writeBoolean(msg.leader != null);
        if (msg.leader != null) buf.writeUUID(msg.leader);
        int n = Math.min(MAX, msg.members.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            Member m = msg.members.get(i);
            buf.writeUUID(m.id);
            buf.writeUtf(m.name, 32);
            buf.writeBoolean(m.online);
        }
        n = Math.min(MAX, msg.offers.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            OfferView o = msg.offers.get(i);
            buf.writeUUID(o.from);
            buf.writeUtf(o.name, 32);
            buf.writeUtf(o.crew, 64);
            buf.writeVarInt(o.ticksLeft);
        }
        buf.writeVarInt(msg.lockTicks);
        buf.writeVarInt(msg.cap);
    }

    public static CrewSyncPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        String name = buf.readUtf(64);
        int colour = buf.readInt();
        UUID leader = buf.readBoolean() ? buf.readUUID() : null;
        int n = Math.min(MAX, buf.readVarInt());
        List<Member> members = new ArrayList<>(n);
        for (int i = 0; i < n; i++) members.add(new Member(buf.readUUID(), buf.readUtf(32), buf.readBoolean()));
        n = Math.min(MAX, buf.readVarInt());
        List<OfferView> offers = new ArrayList<>(n);
        for (int i = 0; i < n; i++) offers.add(new OfferView(buf.readUUID(), buf.readUtf(32), buf.readUtf(64), buf.readVarInt()));
        return new CrewSyncPacket(id, name, colour, leader, members, offers, buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(CrewSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.crew.ClientCrew.accept(msg));
    }
}
