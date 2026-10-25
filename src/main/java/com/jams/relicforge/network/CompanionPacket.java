package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * Server to client (polish P10): the companions a player can see near them, and whose side each is on, so a friendly
 * creature reads at a glance (client.companion.ClientCompanions). Sent once a second by support.CompanionMarks; a
 * companion nobody mentions again fades from the client after a few seconds.
 *
 * @param ids   each creature's entity id
 * @param kinds what it is ({@link #SOLDIER}, {@link #PUPPET}, {@link #SPIRIT}; more may follow)
 * @param tiers how far up it is (a soldier's rank, 0 recruit to 3 captain; 0 for the rest)
 */
public record CompanionPacket(int[] ids, byte[] kinds, byte[] tiers) {
    public static final byte SOLDIER = 0, PUPPET = 1, SPIRIT = 2;
    public static final int MAX = 256;

    public static void encode(CompanionPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.ids.length);
        for (int i = 0; i < msg.ids.length; i++) {
            buf.writeVarInt(msg.ids[i]);
            buf.writeByte(msg.kinds[i]);
            buf.writeByte(msg.tiers[i]);
        }
    }

    public static CompanionPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(MAX, buf.readVarInt());
        int[] ids = new int[n];
        byte[] kinds = new byte[n], tiers = new byte[n];
        for (int i = 0; i < n; i++) {
            ids[i] = buf.readVarInt();
            kinds[i] = buf.readByte();
            tiers[i] = buf.readByte();
        }
        return new CompanionPacket(ids, kinds, tiers);
    }

    public static void handle(CompanionPacket msg, java.util.function.Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.companion.ClientCompanions.receive(msg));
    }
}
