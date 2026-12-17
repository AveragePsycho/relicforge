package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.command.HordeBenchCommand;
import com.jams.relicforge.core.perf.PerfProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The server half of the horde benchmark (W0) on a real server, with a mock player and no client: two stations of 2 s
 * (1 s settle each) produce a report with server tick statistics for each station and overall, written to disk. The
 * yard (130 by 82 blocks) is laid far off in x, in a batch of its own, so it never covers another test's plot.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class HordeBenchGameTests {
    private HordeBenchGameTests() {}

    @GameTest(template = "testbench_empty", timeoutTicks = 600, batch = "horde_bench")
    public static void theHordeBenchWritesAServerReport(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        BlockPos o = t.absolutePos(new BlockPos(0, 1, 0)).offset(4096, 0, 0);
        ServerPlayer p = t.makeMockServerPlayerInLevel();
        p.teleportTo(level, o.getX() + 0.5, o.getY() + 1, o.getZ() + 0.5, 90, 0);
        HordeBenchCommand.Run run = HordeBenchCommand.start(level, p, o, 60, 40, 20, 2, false, null);
        t.succeedWhen(() -> {
            if (!run.finished()) throw new GameTestAssertException("the bench is still running");
            level.getServer().getPlayerList().remove(p);
            var report = run.report();
            if (report.stations.size() != 2) t.fail("expected 2 stations, got " + report.stations.size());
            for (var s : report.stations) {
                PerfProbe.Stats tick = s.server.sections.get("server.tick");
                if (tick == null || tick.count() < 30) t.fail(s.id + ": server tick rows " + (tick == null ? 0 : tick.count()));
                if (tick.max() <= 0) t.fail(s.id + ": server tick times are all zero");
            }
            PerfProbe.Stats all = report.overall.server.sections.get("server.tick");
            if (all == null || all.count() < 60) t.fail("overall server tick rows " + (all == null ? 0 : all.count()));
            if (!report.overall.server.sections.containsKey("horde.instance")) t.fail("no horde.instance section");
            if (report.meta.containsKey("aborted")) t.fail("aborted: " + report.meta.get("aborted"));
            if (run.file() == null || !run.file().isFile()) t.fail("no report file");
        });
    }
}
