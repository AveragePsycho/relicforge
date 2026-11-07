package com.jams.relicforge.withheld.stacks;

import com.jams.relicforge.core.withheld.dungeon.Facing;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;

import java.util.List;

/** {@link WingBuilder}'s pure arithmetic, opened up for tests. */
public final class WingBuilderChecks {
    private WingBuilderChecks() {}

    public static Rotation rotation(int rot) {
        return WingBuilder.rotation(rot);
    }

    public static List<BlockPos> opening(BlockPos c, Facing f, int w, int h) {
        return WingBuilder.opening(c, f, w, h);
    }

    public static int number(String key) {
        return WingBuilder.number(key);
    }
}
