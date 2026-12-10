package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (gore impact pass, step 2): one blow on one limb, so every blow carves where it landed. The limb,
 * the face of its box it entered by (body space: 0 -X .. 5 +Z) and where on the box (0..255 a side each), how big the
 * blow was against max health (0..255 = 0..1), its wound style (core.gore.WoundStyle), family, element index
 * (cast.ElementStyle.INDEXED), swing angle (0..255 a half turn), the limb's stage after it and who struck it in
 * melee (-1 none: their weapon takes the blood). A dozen bytes a hit,
 * to those tracking the creature.
 */
public record GoreHitPacket(int entityId, int limb, int face, int fx, int fy, int fz, int share, int style, int family, int element,
                            int angle, int stage, int attackerId) {

    public static void encode(GoreHitPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.entityId);
        buf.writeByte(m.limb);
        buf.writeByte(m.face);
        buf.writeByte(m.fx);
        buf.writeByte(m.fy);
        buf.writeByte(m.fz);
        buf.writeByte(m.share);
        buf.writeByte(m.style);
        buf.writeByte(m.family);
        buf.writeByte(m.element);
        buf.writeByte(m.angle);
        buf.writeByte(m.stage);
        buf.writeVarInt(m.attackerId + 1);
    }

    public static GoreHitPacket decode(FriendlyByteBuf buf) {
        return new GoreHitPacket(buf.readVarInt(), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte(),
                buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte(),
                buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readVarInt() - 1);
    }

    public static void handle(GoreHitPacket m, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.gore.ClientGore.hit(m));
    }
}
