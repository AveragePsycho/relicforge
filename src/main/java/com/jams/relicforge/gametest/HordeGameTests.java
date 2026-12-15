package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.horde.FlowField;
import com.jams.relicforge.horde.HordeService;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The horde (outbreak brief B) on a real level: its terrain reader sees the plot's blocks as the core's tests assume
 * (stand on a floor, a pane is a wall, a 3-high wall is a climb), and a field spread across them reaches round it.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class HordeGameTests {
    private HordeGameTests() {}

    @GameTest(template = "testbench_empty", timeoutTicks = 100)
    public static void theHordeReadsARealLevel(GameTestHelper t) {
        BlockPos o = t.absolutePos(new BlockPos(0, 1, 0));
        var level = t.getLevel();
        for (int x = 0; x < 32; x++)
            for (int z = 0; z < 32; z++) level.setBlock(o.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
        for (int z = 0; z < 32; z++)
            for (int y = 0; y < 3; y++) level.setBlock(o.offset(16, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        level.setBlock(o.offset(4, 0, 4), Blocks.GLASS_PANE.defaultBlockState(), 2);
        HordeService.Instance in = HordeService.start(level, o.getY() - 3, o.getY() + 8,
                new AABB(o.getX() - 2, o.getY() - 3, o.getZ() - 2, o.getX() + 34, o.getY() + 8, o.getZ() + 34));
        try {
            var nav = in.director.nav;
            for (int cx = o.getX() >> 4; cx <= (o.getX() + 31) >> 4; cx++)
                for (int cz = o.getZ() >> 4; cz <= (o.getZ() + 31) >> 4; cz++) nav.build(cx, cz);
            int a = nav.find(o.getX() + 2, o.getY(), o.getZ() + 2);
            if (a < 0) t.fail("no stand on the stone floor");
            if (nav.find(o.getX() + 4, o.getY(), o.getZ() + 4) >= 0) t.fail("stood inside a glass pane");
            int b = nav.find(o.getX() + 15, o.getY(), o.getZ() + 10);
            if (nav.linkDy(b, 0) != 3) t.fail("the 3-high wall should be a climb of 3, was " + nav.linkDy(b, 0));
            FlowField f = new FlowField(nav);
            int target = nav.find(o.getX() + 2, o.getY(), o.getZ() + 2);
            f.buildNow(new int[]{target}, new int[]{0}, 1, 2000);
            if (f.dist(nav.find(o.getX() + 12, o.getY(), o.getZ() + 12)) == Integer.MAX_VALUE) t.fail("field did not spread");
        } finally {
            HordeService.stop(level);
        }
        t.succeed();
    }
}
