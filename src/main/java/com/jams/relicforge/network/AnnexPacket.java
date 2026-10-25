package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (Annex step 3), once a second while you're in the Annex: the region's Attention for the HUD ring,
 * and what the client needs to draw its Purge wall and Collapse fog (rf276): the region's middle, the current Purge's
 * heading and start tick (-1: none crossing), the Collapse's start tick (-1: none) and where its Cataclysm walks
 * round the edge (radians; NaN: nowhere yet). Step 5: its key's risks ({@code KeyRisk} bits; Lightless darkens it).
 * P4 (audit 2026-10-25): the key's main site ({@code AnnexPlan.SiteKind} ordinal, -1 none) and where its yard stands, so
 * the Haul plaque shows the risks and points the way instead of chat lines at arrival.
 */
public record AnnexPacket(float attention, int cx, int cz, float purgeAngle, long purgeStart, long collapseStart, float giant, int risks,
                          int mainKind, int mainX, int mainZ) {
    public static void encode(AnnexPacket m, FriendlyByteBuf buf) {
        buf.writeFloat(m.attention);
        buf.writeInt(m.cx);
        buf.writeInt(m.cz);
        buf.writeFloat(m.purgeAngle);
        buf.writeLong(m.purgeStart);
        buf.writeLong(m.collapseStart);
        buf.writeFloat(m.giant);
        buf.writeVarInt(m.risks);
        buf.writeVarInt(m.mainKind);
        buf.writeInt(m.mainX);
        buf.writeInt(m.mainZ);
    }

    public static AnnexPacket decode(FriendlyByteBuf buf) {
        return new AnnexPacket(buf.readFloat(), buf.readInt(), buf.readInt(), buf.readFloat(), buf.readLong(), buf.readLong(), buf.readFloat(), buf.readVarInt(),
                buf.readVarInt(), buf.readInt(), buf.readInt());
    }

    public static void handle(AnnexPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            com.jams.relicforge.client.blight.HaulHud.attention(msg.attention());
            com.jams.relicforge.client.blight.HaulHud.key(msg.risks(), msg.mainKind(), msg.mainX(), msg.mainZ());
            com.jams.relicforge.client.blight.AnnexFx.update(msg);
        });
    }
}
