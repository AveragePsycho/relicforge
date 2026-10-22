package com.jams.relicforge.network;

import com.jams.relicforge.core.ui.StackEntry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf71): everything stacking on one creature, for the stack display. Sent to the
 * creature itself and everyone tracking it when it changes, and now and then to correct timers. An
 * empty list clears it.
 */
public record StackSyncPacket(int entityId, List<StackEntry> entries) {

    private static final StackEntry.Kind[] KINDS = StackEntry.Kind.values();
    /** Longest name sent: room for a lasting status's lang key and arguments (rf258). */
    private static final int NAME = 160;

    public static void encode(StackSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        int n = Math.min(StackEntry.MAX_ROWS, msg.entries.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) write(buf, msg.entries.get(i));
    }

    /** One entry, as this packet writes it (Crews' status reuses it for a Crew-mate's frame). */
    public static void write(FriendlyByteBuf buf, StackEntry e) {
        buf.writeByte(e.kind().ordinal());
        buf.writeLong(e.key());
        buf.writeUtf(e.icon(), 32);
        buf.writeUtf(e.name().length() > NAME ? e.name().substring(0, NAME) : e.name(), NAME);
        buf.writeInt(e.colour());
        buf.writeVarInt(e.stacks());
        buf.writeVarInt(e.max());
        buf.writeVarInt(e.threshold());
        buf.writeVarInt(e.ticksLeft());
        buf.writeBoolean(e.ready());
    }

    public static StackEntry read(FriendlyByteBuf buf) {
        int kind = buf.readByte();
        return new StackEntry(KINDS[Math.floorMod(kind, KINDS.length)], buf.readLong(), buf.readUtf(32), buf.readUtf(NAME),
                buf.readInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
    }

    public static StackSyncPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        int n = Math.min(StackEntry.MAX_ROWS, buf.readVarInt());
        List<StackEntry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) entries.add(read(buf));
        return new StackSyncPacket(id, entries);
    }

    public static void handle(StackSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.ClientStacks.accept(msg.entityId, msg.entries));
    }
}
