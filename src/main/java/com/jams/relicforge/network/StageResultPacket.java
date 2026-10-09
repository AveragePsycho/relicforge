package com.jams.relicforge.network;

import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.workshop.WorkshopService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Client to server: how a stage went.
 *
 * @param skip      the player skipped the minigames (accessibility): a Plain result, finished now
 * @param disaster  the furnace melted down or the altar collapsed: the work shatters
 * @param score     the stage's score, 0..1 (purity, form, stability, or the quench's; the server replays the quench's own)
 * @param aux       the altar's lined-up synergy pairs
 * @param lean      the anvil's pattern
 * @param picks     the inscription table's chosen candidate per rune
 * @param strengths the inscription table's precision per rune
 * @param medium    the quench medium's index
 * @param dips      the quench's dips and lifts, as the tick of each (the server replays them)
 * @param runes     the inscription table's runes as drawn (rf191), as {@code RuneScript.Drawn.encode} writes them; the
 *                  server reads them against the script itself
 */
public record StageResultPacket(BlockPos pos, Stage stage, boolean offhand, boolean skip, boolean disaster, double score, double aux,
                                String lean, List<String> picks, List<Double> strengths, int medium, List<Integer> dips,
                                List<String> runes) {
    public static void encode(StageResultPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.stage);
        buf.writeBoolean(p.offhand);
        buf.writeBoolean(p.skip);
        buf.writeBoolean(p.disaster);
        buf.writeDouble(p.score);
        buf.writeDouble(p.aux);
        buf.writeUtf(p.lean);
        buf.writeCollection(p.picks, FriendlyByteBuf::writeUtf);
        buf.writeCollection(p.strengths, FriendlyByteBuf::writeDouble);
        buf.writeVarInt(p.medium);
        buf.writeCollection(p.dips, FriendlyByteBuf::writeVarInt);
        buf.writeCollection(p.runes, FriendlyByteBuf::writeUtf);
    }

    public static StageResultPacket decode(FriendlyByteBuf buf) {
        return new StageResultPacket(buf.readBlockPos(), buf.readEnum(Stage.class), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                buf.readDouble(), buf.readDouble(), buf.readUtf(64),
                buf.readCollection(FriendlyByteBuf.limitValue(java.util.ArrayList::new, 8), b -> b.readUtf(64)),
                buf.readCollection(FriendlyByteBuf.limitValue(java.util.ArrayList::new, 8), FriendlyByteBuf::readDouble), buf.readVarInt(),
                buf.readCollection(FriendlyByteBuf.limitValue(java.util.ArrayList::new, QuenchGame.MAX_TOGGLES), FriendlyByteBuf::readVarInt),
                buf.readCollection(FriendlyByteBuf.limitValue(java.util.ArrayList::new, 16), b -> b.readUtf(600)));
    }

    public static void handle(StageResultPacket msg, Supplier<NetworkEvent.Context> ctx) {
        if (ctx.get().getSender() != null) WorkshopService.result(ctx.get().getSender(), msg);
    }
}
