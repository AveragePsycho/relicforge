package com.jams.relicforge.network;

import com.jams.relicforge.core.emblem.Seats;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client picked a relic in the radial menu: the relic in {@code seat}, or with {@code whole} the slot that seat is in
 * (an emblem then picks its last-picked member, Emblems Q8).
 */
public record SelectSlotPacket(int seat, boolean whole) {
    public static void encode(SelectSlotPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.seat);
        buf.writeBoolean(msg.whole);
    }

    public static SelectSlotPacket decode(FriendlyByteBuf buf) {
        return new SelectSlotPacket(buf.readByte(), buf.readBoolean());
    }

    public static void handle(SelectSlotPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || !Seats.valid(msg.seat)) return;
        SpatialCore.get(player).ifPresent(core -> {
            core.setSelected(msg.whole ? core.seatOf(Seats.slot(msg.seat)) : msg.seat);
            // Only the radial sends a whole slot; a single member comes from an emblem's fan (or the next-in-emblem key).
            if (msg.whole && !core.getSlot(Seats.slot(msg.seat)).isEmpty()) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/radial");
            if (!msg.whole && core.isEmblem(Seats.slot(msg.seat)) && !core.seatStack(msg.seat).isEmpty())
                com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/emblem_fan");
        });
    }
}
