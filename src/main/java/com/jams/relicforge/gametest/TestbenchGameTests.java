package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.testbench.Testbench;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The testbench (/relicforge testbench) built for real in an empty plot the size of its plan
 * (structures/testbench_empty.nbt): every station it lays reads its top level the way the station reads itself, every
 * block it names is registered, its chests fill and its yard fills with mobs.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class TestbenchGameTests {
    private TestbenchGameTests() {}

    @GameTest(template = "testbench_empty", timeoutTicks = 200)
    public static void theTestbenchBuildsEveryStationAtItsTopLevel(GameTestHelper t) {
        Testbench.Report r = Testbench.build(t.getLevel(), t.absolutePos(new BlockPos(0, 1, 0)), true);
        if (!r.missing().isEmpty()) t.fail("blocks not registered: " + r.missing());
        if (!r.below().isEmpty()) t.fail("stations below their level: " + r.below());
        if (r.chests() < 6) t.fail("only " + r.chests() + " chests stocked");
        if (r.mobs() < 20) t.fail("only " + r.mobs() + " mobs in the yard");
        t.succeed();
    }
}
