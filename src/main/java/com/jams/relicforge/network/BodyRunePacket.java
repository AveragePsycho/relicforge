package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (armour and flesh awling). {@code fired} false: the runes cut into a creature's flesh
 * (strokes encoded, "|" between; empty when it has none), so the client can draw the scars; armour needs no
 * packet, its runes ride the item. {@code fired} true: one of the creature's body arrays went off ({@code slot}
 * 0-3 its armour, feet to head; 4 its flesh), so its runes flare.
 */
public record BodyRunePacket(int entity, boolean fired, byte slot, String strokes, int color) {
    private static final int MAX_STROKES = 1 << 12;

    public static BodyRunePacket flesh(int entity, String strokes, int color) {
        return new BodyRunePacket(entity, false, (byte) 4, strokes, color);
    }

    public static BodyRunePacket fired(int entity, int slot, int color) {
        return new BodyRunePacket(entity, true, (byte) slot, "", color);
    }

    public static void encode(BodyRunePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entity);
        buf.writeBoolean(msg.fired);
        buf.writeByte(msg.slot);
        buf.writeUtf(msg.strokes, MAX_STROKES);
        buf.writeInt(msg.color);
    }

    public static BodyRunePacket decode(FriendlyByteBuf buf) {
        return new BodyRunePacket(buf.readVarInt(), buf.readBoolean(), buf.readByte(), buf.readUtf(MAX_STROKES), buf.readInt());
    }

    public static void handle(BodyRunePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientBodyRunes.receive(msg));
    }
}
