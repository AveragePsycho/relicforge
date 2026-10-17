package com.jams.relicforge.archivist.writing;

import com.jams.relicforge.core.archivist.writing.WritingDraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Client to server: a finished draft from the writing screen, to be written if the rules take it ({@link WritingService}). */
public record WritingSubmitPacket(WritingDraft draft) {
    public static void encode(WritingSubmitPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.draft.kind());
        buf.writeLong(msg.draft.seed());
        buf.writeVarInt(msg.draft.values().size());
        msg.draft.values().forEach((k, v) -> {
            buf.writeUtf(k, WritingDraft.MAX_VALUE);
            buf.writeUtf(v, WritingDraft.MAX_VALUE);
        });
    }

    public static WritingSubmitPacket decode(FriendlyByteBuf buf) {
        WritingDraft.Kind kind = buf.readEnum(WritingDraft.Kind.class);
        long seed = buf.readLong();
        int n = Math.min(buf.readVarInt(), WritingDraft.MAX_LINES);
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) values.put(buf.readUtf(WritingDraft.MAX_VALUE), buf.readUtf(WritingDraft.MAX_VALUE));
        return new WritingSubmitPacket(new WritingDraft(kind, seed, values));
    }

    public static void handle(WritingSubmitPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null) WritingService.submit(player, msg.draft);
    }
}
