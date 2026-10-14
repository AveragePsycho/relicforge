package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (Runeworks step 3): fluid ran along a trough this cycle. {@code fluid} is what (a token amount, for
 * its colour), {@code points} where it ran (x, y, z each, as TransitPacket's), over {@code ticks}.
 */
public record WorksFluidPacket(FluidStack fluid, int ticks, float[] points) {
    private static final int MAX_POINTS = 3 * 1024;

    public static void encode(WorksFluidPacket msg, FriendlyByteBuf buf) {
        buf.writeFluidStack(msg.fluid);
        buf.writeVarInt(msg.ticks);
        buf.writeVarInt(msg.points.length);
        for (float f : msg.points) buf.writeFloat(f);
    }

    public static WorksFluidPacket decode(FriendlyByteBuf buf) {
        FluidStack fluid = buf.readFluidStack();
        int ticks = buf.readVarInt();
        int n = Math.min(buf.readVarInt(), MAX_POINTS);
        float[] pts = new float[n];
        for (int i = 0; i < n; i++) pts[i] = buf.readFloat();
        return new WorksFluidPacket(fluid, ticks, pts);
    }

    public static void handle(WorksFluidPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientWorks.flow(msg));
    }
}
