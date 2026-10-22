package com.jams.relicforge.network;

import com.jams.relicforge.party.CrewActions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server: something done on the Crew page: take or let go an offer, offer someone a place, leave, put out or
 * hand the lead to a member, rename the Crew, or inspect a Crew-mate. {@code who} names the other player where there is
 * one; {@code text} carries a new name.
 */
public record CrewActionPacket(Action action, @Nullable UUID who, String text) {
    public enum Action { ACCEPT, IGNORE, INVITE, LEAVE, KICK, PROMOTE, RENAME, INSPECT }

    private static final Action[] ACTIONS = Action.values();

    public static void encode(CrewActionPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.action.ordinal());
        buf.writeBoolean(msg.who != null);
        if (msg.who != null) buf.writeUUID(msg.who);
        buf.writeUtf(msg.text, 64);
    }

    public static CrewActionPacket decode(FriendlyByteBuf buf) {
        Action a = ACTIONS[Math.floorMod(buf.readByte(), ACTIONS.length)];
        UUID who = buf.readBoolean() ? buf.readUUID() : null;
        return new CrewActionPacket(a, who, buf.readUtf(64));
    }

    public static void handle(CrewActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        if (p != null) CrewActions.act(p, msg.action, msg.who, msg.text);
    }
}
