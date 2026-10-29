package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Server to one player (rf442, the juice pass): feedback meant only for them, drawn and played by client.juice.JuiceClient.
 * What {@code a}, {@code b}, {@code x} and {@code y} carry is the {@link Kind}'s; {@code title} and {@code line} are text for
 * a banner.
 */
public record JuicePacket(Kind kind, int a, int b, float x, float y, @Nullable Component title, @Nullable Component line) {

    public enum Kind {
        /** Your blows this tick landed: a the heaviest one's target id, b {@link #HIT_KILL} and the other flags, x its weight, y how many. */
        HITS,
        /** A press did nothing: a the seat, b the core.juice.JuiceRules.Refusal. */
        REFUSED,
        /** An overcharge started (b 1, x its full ticks) or ended (b 0) on seat a. */
        CHARGE,
        /** A cast of yours left the hand: a its rarity, x its intensity. */
        CAST,
        /** You picked up something ranked: a its rarity. */
        PICKUP,
        /** A banner across the screen: title and line, a its colour, b its sound (an index into ModSounds.JUICE_NAMES, -1 none). */
        BANNER,
        /** Just a juice sound at your ear: a its index into ModSounds.JUICE_NAMES, x pitch, y volume. */
        SOUND,
        /**
         * P4 (audit 2026-10-25): a small walnut plaque under the crosshair for a few seconds, title over line, a its accent
         * colour. For what a player asked to read (a station used empty-handed), never for warnings.
         */
        PLAQUE,
        /**
         * You were hurt by relic damage or paid health (juice.Pain): a the glow's colour, b the core.juice.PainRules.Kind,
         * x the share of your maximum health it took, y the world yaw it came from (NaN for nowhere).
         */
        PAIN
    }

    /** {@link Kind#HITS} flags. The weapon is in bits 8 and up (an ArtifactKind ordinal + 1, 0 for none). */
    public static final int HIT_KILL = 1, HIT_CRIT = 2, HIT_RELIC = 4, HIT_MELEE = 8, HIT_RANGED = 16;

    public JuicePacket(Kind kind, int a, int b, float x, float y) {
        this(kind, a, b, x, y, null, null);
    }

    public static void encode(JuicePacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.kind);
        buf.writeVarInt(msg.a);
        buf.writeVarInt(msg.b);
        buf.writeFloat(msg.x);
        buf.writeFloat(msg.y);
        buf.writeBoolean(msg.title != null);
        if (msg.title != null) buf.writeComponent(msg.title);
        buf.writeBoolean(msg.line != null);
        if (msg.line != null) buf.writeComponent(msg.line);
    }

    public static JuicePacket decode(FriendlyByteBuf buf) {
        Kind kind = buf.readEnum(Kind.class);
        int a = buf.readVarInt(), b = buf.readVarInt();
        float x = buf.readFloat(), y = buf.readFloat();
        Component title = buf.readBoolean() ? buf.readComponent() : null;
        Component line = buf.readBoolean() ? buf.readComponent() : null;
        return new JuicePacket(kind, a, b, x, y, title, line);
    }

    public static void handle(JuicePacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.client.juice.JuiceClient.accept(msg);
    }
}
