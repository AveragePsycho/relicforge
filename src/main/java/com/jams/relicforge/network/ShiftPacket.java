package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: a Backrooms region shifting in sight (backrooms.VisibleShifts). {@link #WARN}: the region's box, the
 * storey's floor and ceiling and a few columns for the dust ({@code ints}). {@link #MOVE}: the blocks moving, each as
 * its position, the state leaving, the state coming, how far it travels (+ up, - down) and its wave delay.
 */
public record ShiftPacket(int kind, int[] ints, long[] positions) {
    public static final int WARN = 0, MOVE = 1;

    public static ShiftPacket warn(int x0, int z0, int x1, int z1, int floor, int ceiling, int[] dust) {
        int[] ints = new int[6 + dust.length];
        ints[0] = x0;
        ints[1] = z0;
        ints[2] = x1;
        ints[3] = z1;
        ints[4] = floor;
        ints[5] = ceiling;
        System.arraycopy(dust, 0, ints, 6, dust.length);
        return new ShiftPacket(WARN, ints, new long[0]);
    }

    /** {@code from} lines up with {@code moves}: what stands at each now. */
    public static ShiftPacket move(List<com.jams.relicforge.backrooms.VisibleShifts.Moving> moves, List<BlockState> from) {
        int n = moves.size();
        long[] positions = new long[n];
        int[] ints = new int[n * 4];
        for (int i = 0; i < n; i++) {
            var mv = moves.get(i);
            positions[i] = mv.pos().asLong();
            ints[i * 4] = Block.getId(from.get(i));
            ints[i * 4 + 1] = Block.getId(mv.to());
            ints[i * 4 + 2] = mv.travel();
            ints[i * 4 + 3] = mv.delay();
        }
        return new ShiftPacket(MOVE, ints, positions);
    }

    public static void encode(ShiftPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.kind);
        buf.writeVarIntArray(msg.ints);
        buf.writeLongArray(msg.positions);
    }

    public static ShiftPacket decode(FriendlyByteBuf buf) {
        int kind = buf.readByte();
        int[] ints = buf.readVarIntArray(1 << 16);
        long[] positions = buf.readLongArray(null, 1 << 14);
        return new ShiftPacket(kind, ints, positions);
    }

    public static void handle(ShiftPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.backrooms.ShiftClient.receive(msg.kind, msg.ints, msg.positions));
    }
}
