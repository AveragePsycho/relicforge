package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: a player's hands are (or are no longer) infused by a touch relic. Carries
 * the relic's visual identity, like {@link VfxPacket}, so watchers draw the glow in its colours.
 */
public record InfusionPacket(int entityId, boolean active, long seed, int rarity, String delivery, List<String> elements) {

    public static InfusionPacket off(int entityId) {
        return new InfusionPacket(entityId, false, 0, 0, "", List.of());
    }

    public static void encode(InfusionPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.active);
        if (!msg.active) return;
        buf.writeLong(msg.seed);
        buf.writeByte(msg.rarity);
        buf.writeUtf(msg.delivery, 64);
        buf.writeVarInt(msg.elements.size());
        for (String e : msg.elements) buf.writeUtf(e, 32);
    }

    public static InfusionPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        if (!buf.readBoolean()) return off(id);
        long seed = buf.readLong();
        int rarity = buf.readByte();
        String delivery = buf.readUtf(64);
        int n = Math.min(8, buf.readVarInt());
        List<String> elements = new ArrayList<>(n);
        for (int i = 0; i < n; i++) elements.add(buf.readUtf(32));
        return new InfusionPacket(id, true, seed, rarity, delivery, elements);
    }

    public static void handle(InfusionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.InfusionFx.apply(msg));
    }
}
