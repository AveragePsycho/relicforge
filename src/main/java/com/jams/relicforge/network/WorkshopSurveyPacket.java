package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to one client (rf775): what the Smith's Square read off a station or a kiln. Each mark is a block: a free spot
 * where something could go ({@link #FREE}, its labels the lang keys of what fits), a block that counts ({@link #COUNTS}),
 * one that is close but doesn't ({@link #WRONG}, its label why), the kiln's hollow ({@link #HOLLOW}) or the pour's run
 * ({@link #RUN}). The card is the lines shown beside the crosshair.
 */
public record WorkshopSurveyPacket(BlockPos core, List<Mark> marks, List<Component> card) {
    /**
     * Workshop rooms: {@link #ROOM} is a room part that counts (drawn with a thread to the core), {@link #FLOOR} a floor
     * block that grades the station (its one label the grade, 1, 3 or 5).
     */
    public static final int FREE = 0, COUNTS = 1, WRONG = 2, HOLLOW = 3, RUN = 4, ROOM = 5, FLOOR = 6;
    private static final int MAX = 400;

    public record Mark(long pos, int kind, List<String> labels) {}

    public static void encode(WorkshopSurveyPacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.core);
        buf.writeVarInt(Math.min(MAX, m.marks.size()));
        for (int i = 0; i < Math.min(MAX, m.marks.size()); i++) {
            Mark k = m.marks.get(i);
            buf.writeLong(k.pos);
            buf.writeByte(k.kind);
            int ln = Math.min(16, k.labels.size());
            buf.writeVarInt(ln);
            for (int j = 0; j < ln; j++) buf.writeUtf(k.labels.get(j), 128);
        }
        buf.writeVarInt(Math.min(24, m.card.size()));
        for (int i = 0; i < Math.min(24, m.card.size()); i++) buf.writeComponent(m.card.get(i));
    }

    public static WorkshopSurveyPacket decode(FriendlyByteBuf buf) {
        BlockPos core = buf.readBlockPos();
        int n = Math.min(MAX, buf.readVarInt());
        List<Mark> marks = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            long pos = buf.readLong();
            int kind = buf.readByte();
            int ln = Math.min(16, buf.readVarInt());
            List<String> labels = new ArrayList<>(ln);
            for (int j = 0; j < ln; j++) labels.add(buf.readUtf(128));
            marks.add(new Mark(pos, kind, labels));
        }
        int c = Math.min(24, buf.readVarInt());
        List<Component> card = new ArrayList<>(c);
        for (int i = 0; i < c; i++) card.add(buf.readComponent());
        return new WorkshopSurveyPacket(core, marks, card);
    }

    public static void handle(WorkshopSurveyPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.workshop.ClientSurvey.take(msg));
    }
}
