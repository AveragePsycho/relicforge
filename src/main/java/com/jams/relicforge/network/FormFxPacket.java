package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf87): something happened to a player's form. MISS: a blow passed through it at
 * {@code (x, y, z)}. ZIP: a lightning form jumped from {@code (x, y, z)} to {@code (x2, y2, z2)}.
 */
public record FormFxPacket(int entityId, int kind, double x, double y, double z, double x2, double y2, double z2) {
    public static final int MISS = 0, ZIP = 1;

    public static void encode(FormFxPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.kind);
        buf.writeFloat((float) msg.x);
        buf.writeFloat((float) msg.y);
        buf.writeFloat((float) msg.z);
        if (msg.kind != ZIP) return;
        buf.writeFloat((float) msg.x2);
        buf.writeFloat((float) msg.y2);
        buf.writeFloat((float) msg.z2);
    }

    public static FormFxPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        int kind = buf.readByte();
        double x = buf.readFloat(), y = buf.readFloat(), z = buf.readFloat();
        if (kind != ZIP) return new FormFxPacket(id, kind, x, y, z, 0, 0, 0);
        return new FormFxPacket(id, kind, x, y, z, buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(FormFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientForms.event(msg));
    }
}
