package com.jams.relicforge.network;

import com.jams.relicforge.core.emblem.AttunementGame;
import com.jams.relicforge.rune.Concords;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Client to server (Emblems step 3): how an Attunement went, as the tick of each strike (the server replays them).
 *
 * @param skip the player skipped (accessibility): a grade C bind
 * @param aid  the client's accessibility widening, 1 to 2
 * @param quit the player walked away or closed it: the bind fails
 */
public record AttunementResultPacket(BlockPos pos, boolean skip, boolean quit, double aid, List<Integer> strikes) {
    public static void encode(AttunementResultPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.skip);
        buf.writeBoolean(p.quit);
        buf.writeDouble(p.aid);
        buf.writeCollection(p.strikes, FriendlyByteBuf::writeVarInt);
    }

    public static AttunementResultPacket decode(FriendlyByteBuf buf) {
        return new AttunementResultPacket(buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(), buf.readDouble(),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, AttunementGame.MAX_STRIKES), FriendlyByteBuf::readVarInt));
    }

    public static void handle(AttunementResultPacket msg, Supplier<NetworkEvent.Context> ctx) {
        if (ctx.get().getSender() != null) Concords.result(ctx.get().getSender(), msg);
    }
}
