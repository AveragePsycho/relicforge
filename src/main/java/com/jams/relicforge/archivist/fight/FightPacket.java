package com.jams.relicforge.archivist.fight;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: Act 1 as the client draws it ({@code client.archivist.fight.FightClient}). One packet, a few kinds:
 * <ul>
 *     <li>{@link #ARMS}: how torn the dome is, and every arm reaching into the dish now ({@code ints}: per arm id, kind,
 *     x, z, ground y, how long it lowers, blighted, size; {@code longs}: each one's start in game time);</li>
 *     <li>{@link #CAPTURE}: a core of ground is going ({@code ints}: id, box x0, z0, width, depth, top y, then each
 *     column's bottom y, {@link Integer#MIN_VALUE} for none; {@code time}: when it starts to rise);</li>
 *     <li>{@link #STRIKE}: a blow on the dome ({@code ints}: blows so far, x, z; {@code f}: the tear after it);</li>
 *     <li>{@link #CRACKS} (rf439): every crack in the wall ({@code ints}: per crack id, u, height, width, seed, split),
 *     so the painted wall can show where it has split.</li>
 * </ul>
 */
public record FightPacket(int kind, int[] ints, long[] longs, long time, float f) {
    public static final int ARMS = 0, CAPTURE = 1, STRIKE = 2, CRACKS = 3;

    public static void encode(FightPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(m.kind);
        buf.writeVarIntArray(m.ints);
        buf.writeLongArray(m.longs);
        buf.writeLong(m.time);
        buf.writeFloat(m.f);
    }

    public static FightPacket decode(FriendlyByteBuf buf) {
        return new FightPacket(buf.readVarInt(), buf.readVarIntArray(1 << 16), buf.readLongArray(null, 256), buf.readLong(), buf.readFloat());
    }

    public static void handle(FightPacket m, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.archivist.fight.FightClient.receive(m));
    }
}
