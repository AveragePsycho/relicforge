package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.horde.HordeService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** A noise the Bloom hears (rustling strands, a burst sac): the horde comes to it, and the district's alert rises
 * ({@link HordeService#noise} passes it to {@link DistrictAlert}). */
public final class BloomNoise {
    private BloomNoise() {}

    public static void make(ServerLevel level, BlockPos pos, double radius, float strength) {
        HordeService.noise(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, radius, strength);
    }
}
