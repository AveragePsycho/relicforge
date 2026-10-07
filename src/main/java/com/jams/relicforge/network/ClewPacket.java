package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client (rf107): a waymark relic's thread rolling out along this route to the caster's stake. */
public record ClewPacket(List<int[]> route, boolean arrives, int colour) {
    private static final int MAX_ROUTE = 4096;

    public static void encode(ClewPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.route.size());
        for (int[] p : m.route) {
            buf.writeVarInt(p[0]);
            buf.writeVarInt(p[1]);
            buf.writeVarInt(p[2]);
        }
        buf.writeBoolean(m.arrives);
        buf.writeInt(m.colour);
    }

    public static ClewPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<int[]> route = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int[] p = {buf.readVarInt(), buf.readVarInt(), buf.readVarInt()};
            if (k < MAX_ROUTE) route.add(p);
        }
        return new ClewPacket(route, buf.readBoolean(), buf.readInt());
    }

    public static void handle(ClewPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientSurvey.clew(msg));
    }
}
