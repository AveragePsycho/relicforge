package com.jams.relicforge.network;

import com.jams.relicforge.core.workshop.Stage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: open a workshop stage's minigame for the workpiece in {@code offhand ? off : main}
 * hand, at the station at {@code pos}. Carries everything the screen needs to play it.
 *
 * @param window   the station tier's window (the client multiplies in its accessibility setting)
 * @param options  the anvil's patterns (artifact kinds or delivery families), or the quench media on offer
 * @param choices  per rune at the inscription table, the candidates a clean trace can pick from (first is the roll)
 * @param heat     the work's heat now (the quench starts from it)
 */
public record StageOpenPacket(BlockPos pos, Stage stage, boolean offhand, double window, long seed, double volatility,
                              List<String> elements, List<String> options, List<List<Choice>> choices, double heat,
                              int job, int rarity) {
    public record Choice(String id, Component label) {}

    public static void encode(StageOpenPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.stage);
        buf.writeBoolean(p.offhand);
        buf.writeDouble(p.window);
        buf.writeLong(p.seed);
        buf.writeDouble(p.volatility);
        buf.writeCollection(p.elements, FriendlyByteBuf::writeUtf);
        buf.writeCollection(p.options, FriendlyByteBuf::writeUtf);
        buf.writeVarInt(p.choices.size());
        for (List<Choice> l : p.choices) {
            buf.writeVarInt(l.size());
            for (Choice c : l) {
                buf.writeUtf(c.id);
                buf.writeComponent(c.label);
            }
        }
        buf.writeDouble(p.heat);
        buf.writeVarInt(p.job);
        buf.writeVarInt(p.rarity);
    }

    public static StageOpenPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        Stage stage = buf.readEnum(Stage.class);
        boolean offhand = buf.readBoolean();
        double window = buf.readDouble();
        long seed = buf.readLong();
        double vol = buf.readDouble();
        List<String> elements = buf.readList(FriendlyByteBuf::readUtf);
        List<String> options = buf.readList(FriendlyByteBuf::readUtf);
        int n = Math.min(8, buf.readVarInt());
        List<List<Choice>> choices = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int m = Math.min(8, buf.readVarInt());
            List<Choice> l = new ArrayList<>();
            for (int k = 0; k < m; k++) l.add(new Choice(buf.readUtf(), buf.readComponent()));
            choices.add(l);
        }
        return new StageOpenPacket(pos, stage, offhand, window, seed, vol, elements, options, choices, buf.readDouble(),
                buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(StageOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.client.workshop.ClientWorkshop.open(msg);
    }
}
