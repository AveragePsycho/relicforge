package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf86): a player has taken an intangible form ({@code form} is its index in
 * {@link com.jams.relicforge.core.form.VeilForm#ALL}) or left it ({@code form} = -1). Carries the relic's
 * identity so watchers draw the form in its colours.
 */
public record FormPacket(int entityId, int form, long seed, int rarity, List<String> elements) {

    public static FormPacket off(int entityId) {
        return new FormPacket(entityId, -1, 0, 0, List.of());
    }

    public static void encode(FormPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.form);
        if (msg.form < 0) return;
        buf.writeLong(msg.seed);
        buf.writeByte(msg.rarity);
        buf.writeVarInt(msg.elements.size());
        for (String e : msg.elements) buf.writeUtf(e, 32);
    }

    public static FormPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        int form = buf.readByte();
        if (form < 0) return off(id);
        long seed = buf.readLong();
        int rarity = buf.readByte();
        int n = buf.readVarInt();
        List<String> elements = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String e = buf.readUtf(32);
            if (i < 8) elements.add(e);
        }
        return new FormPacket(id, form, seed, rarity, elements);
    }

    public static void handle(FormPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientForms.apply(msg));
    }
}
