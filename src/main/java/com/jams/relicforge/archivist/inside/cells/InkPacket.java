package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.network.ModNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/**
 * Server to one player: ring three's ink on them, into {@code client.archivist.inside.cells.InkClient}. {@code struck}
 * is how many ticks they're struck out by a Redactor (their HUD gone; the blindness is vanilla's), {@code pinned} how
 * many a Quill's stroke holds them (no walking, no jumping). Either 0 leaves what they have.
 */
public record InkPacket(int struck, int pinned) {
    public static void encode(InkPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.struck);
        buf.writeVarInt(m.pinned);
    }

    public static InkPacket decode(FriendlyByteBuf buf) {
        return new InkPacket(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(InkPacket m, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.archivist.inside.cells.InkClient.accept(m.struck, m.pinned));
    }

    static void send(ServerPlayer p, int struck, int pinned) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new InkPacket(struck, pinned));
    }
}
