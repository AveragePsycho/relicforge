package com.jams.relicforge.client.blight;

import com.jams.relicforge.core.blight.works.Notice;
import com.jams.relicforge.network.BlightHushPacket;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * The client's hushes (rf217): where a Hive has noticed someone. Its rotors hold still through the hush and then turn
 * faster ({@link Notice#clock}), and its creatures' light stops low (BlightLayer); the server holds them still.
 */
public final class ClientHush {
    private ClientHush() {}

    private record Hush(long hive, BlockPos heart, int radius, long start) {}

    private static final List<Hush> HUSHES = new ArrayList<>();

    public static void hush(BlightHushPacket msg) {
        HUSHES.removeIf(h -> h.hive == msg.hive());
        if (HUSHES.size() > 32) HUSHES.remove(0);
        HUSHES.add(new Hush(msg.hive(), msg.heart(), msg.radius(), msg.start()));
    }

    /** The Works' clock at {@code pos} (time is game time plus partial tick). */
    public static double clock(BlockPos pos, double time) {
        for (Hush h : HUSHES) if (pos.closerThan(h.heart, h.radius)) return Notice.clock(time, h.start);
        return time;
    }

    /** How far through its hush a creature of {@code hive} is (0 to 1), or -1. */
    static double hushed(long hive, double time) {
        for (Hush h : HUSHES) {
            if (h.hive != hive || time < h.start || time >= h.start + Notice.HUSH) continue;
            return (time - h.start) / Notice.HUSH;
        }
        return -1;
    }

    static void clear() {
        HUSHES.clear();
    }
}
