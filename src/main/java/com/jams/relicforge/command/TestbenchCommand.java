package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.testbench.TestbenchPlan;
import com.jams.relicforge.testbench.Testbench;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /relicforge testbench} lays the testbench ({@link TestbenchPlan}) round you, standing you at its store facing
 * the stations: every workshop station at its top level, a foundry, the alchemy lab, stocked chests and a mob yard.
 * {@code testbench mobs} refills the yard and {@code testbench stock} the chests of the last bench in this dimension.
 * For playtesting; op only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TestbenchCommand {
    private TestbenchCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("testbench").executes(TestbenchCommand::build)
                        .then(Commands.literal("mobs").executes(c -> again(c, true)))
                        .then(Commands.literal("stock").executes(c -> again(c, false)))));
    }

    private static int build(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        TestbenchPlan.Plan plan = TestbenchPlan.build();
        BlockPos origin = Testbench.originFor(p.blockPosition(), plan);
        if (origin.getY() + TestbenchPlan.CLEAR >= level.getMaxBuildHeight() || origin.getY() < level.getMinBuildHeight()) {
            c.getSource().sendFailure(Component.literal("No room for the testbench here (it needs " + (TestbenchPlan.CLEAR + 1) + " blocks of height)."));
            return 0;
        }
        Testbench.Report r = Testbench.build(level, origin, true);
        int[] e = plan.entrance();
        BlockPos at = origin.offset(e[0], e[1], e[2]);
        // Stand on the entrance facing the stations (south, away from the store).
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 10);
        StringBuilder msg = new StringBuilder("Testbench built: " + r.stations() + " stations, " + r.chests() + " chests stocked, "
                + r.mobs() + " mobs.");
        if (r.below().isEmpty()) msg.append(" Every station reads its top level.");
        else msg.append(" Below their level: ").append(String.join(", ", r.below())).append('.');
        if (!r.missing().isEmpty()) msg.append(" Unknown blocks skipped: ").append(String.join(", ", r.missing())).append('.');
        c.getSource().sendSuccess(() -> Component.literal(msg.toString()), true);
        return 1;
    }

    private static int again(CommandContext<CommandSourceStack> c, boolean mobs) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos origin = Testbench.last(level);
        if (origin == null) {
            c.getSource().sendFailure(Component.literal("No testbench built in this dimension since the server started; run /relicforge testbench."));
            return 0;
        }
        TestbenchPlan.Plan plan = TestbenchPlan.build();
        int n = mobs ? Testbench.mobs(level, origin, plan) : Testbench.stock(level, origin, plan);
        c.getSource().sendSuccess(() -> Component.literal(mobs ? "Testbench yard refilled: " + n + " mobs." : "Testbench chests restocked: " + n + "."), true);
        return 1;
    }
}
