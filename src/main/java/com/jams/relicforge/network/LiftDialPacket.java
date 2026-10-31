package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Secrets step 5: a service lift's dial, the floors it goes to (and each one written in the House Script). */
public record LiftDialPacket(BlockPos pos, List<Integer> depths, List<int[]> glyphs) {
    public static void encode(LiftDialPacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.pos);
        buf.writeVarInt(m.depths.size());
        for (int i = 0; i < m.depths.size(); i++) {
            buf.writeVarInt(m.depths.get(i));
            buf.writeVarIntArray(m.glyphs.get(i));
        }
    }

    public static LiftDialPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int n = Math.min(buf.readVarInt(), 16);
        List<Integer> depths = new ArrayList<>();
        List<int[]> glyphs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            depths.add(buf.readVarInt());
            glyphs.add(buf.readVarIntArray(16));
        }
        return new LiftDialPacket(pos, depths, glyphs);
    }

    public static void handle(LiftDialPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.secret.LiftDialScreen.open(msg));
        ctx.get().setPacketHandled(true);
    }
}
